/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.qualification.Checkout;
import de.planmarshall.core.role.qualification.ClosingReason;
import de.planmarshall.core.role.qualification.GradingHarness;
import de.planmarshall.core.role.qualification.TokenTotal;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.workspace.WorktreeRemovals;

/**
 * The grading adapter offers a corpus item as a task of the task protocol and runs it through the supervisor: one worker
 * per fresh item, one supervised worker for a warm form until the contamination rule or a changed directory closes it,
 * and a job-private detached worktree for an item of the project's own repository (Model Work § Grading; § Launch
 * Contract; ADR {@code core-role/004}).
 * <p>
 * The task protocol lives above this module, so the tests stand in for it with the offer port, which records the task and
 * answers a scripted submission; the workers are the landed supervisor over the existing worker fixtures.
 */
@DisplayName("Worker grading harness")
@EnableTestLogger
@EnableGeneratorController
class WorkerGradingHarnessTest {

    /** The submitted answer of the scripted task; generated test data. */
    private String submittedAnswer;

    private static final String FIRST = "review-code/first";
    private static final String SECOND = "review-code/second";
    private static final String THIRD = "review-code/third";

    @TempDir
    Path base;

    private final List<ItemTaskOffers.Task> tasks = new ArrayList<>();
    private SupervisorTestFixture fixture;
    private ItemTaskOffers offers;
    private Optional<GradingHarness.Result> outcome;
    private WorkerSupervisor supervisor;

    @BeforeEach
    void setUp() throws IOException {
        submittedAnswer = Generators.letterStrings(6, 20).next();
        fixture = new SupervisorTestFixture(base);
        outcome = Optional.of(new GradingHarness.Result.Submitted(
                new GradingHarness.GradedAnswer(submittedAnswer, TokenTotal.measured(120), 40)));
        offers = createMock(ItemTaskOffers.class);
        expect(offers.offer(anyObject(ItemTaskOffers.Task.class))).andAnswer(() -> {
            tasks.add((ItemTaskOffers.Task) getCurrentArguments()[0]);
            return outcome;
        }).anyTimes();
        replay(offers);
    }

    @Test
    @DisplayName("a fresh form starts one worker per item and offers each as its own task")
    void freshStartsOneWorkerPerItem() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 4);
        var harness = harness(role, ItemWorktrees.none());

        var first = harness.answer(offered(item(FIRST, null), RoleForm.FRESH));
        var second = harness.answer(offered(item(SECOND, null), RoleForm.FRESH));

        assertAll(
                () -> assertTrue(first.isPresent(), "the first item answers"),
                () -> assertTrue(second.isPresent(), "the second item answers"),
                () -> assertEquals(2, fixture.starts.size(), "a fresh worker starts per item"),
                () -> assertEquals(2, tasks.size(), "each item is one task"),
                () -> assertEquals(tasks.get(0).generationId(), fixture.starts.get(0).launch().generationId(),
                        "the first task carries its own generation"),
                () -> assertEquals(tasks.get(1).generationId(), fixture.starts.get(1).launch().generationId(),
                        "the second task carries its own generation"),
                () -> assertNotEquals(tasks.get(0).generationId(), tasks.get(1).generationId(),
                        "two fresh items never share a worker"));
        verify(offers);
    }

    @Test
    @DisplayName("a fresh role at the count bound leaves the next item ungraded while the earlier worker is live")
    void aFreshRoleAtTheCountBoundLeavesTheNextItemUngraded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var harness = harness(role, ItemWorktrees.none());

        var first = harness.answer(offered(item(FIRST, null), RoleForm.FRESH));
        var second = harness.answer(offered(item(SECOND, null), RoleForm.FRESH));

        assertAll(
                () -> assertTrue(first.isPresent(), "the first item answers"),
                () -> assertTrue(second.isEmpty(), "the second item waits for the exit registration"),
                () -> assertEquals(1, fixture.starts.size(), "the count admits no second fresh worker"),
                () -> assertEquals(1, tasks.size(), "the second item is offered no task"));
    }

    @Test
    @DisplayName("both forms of one role go through the one harness the engine holds")
    void bothFormsThroughOneHarness() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var harness = harness(role, ItemWorktrees.none());

        var fresh = harness.answer(offered(item(FIRST, null), RoleForm.FRESH));
        var warm = harness.answer(offered(item(SECOND, null), RoleForm.WARM));

        assertAll(
                () -> assertTrue(fresh.isPresent(), "the fresh item answers"),
                () -> assertTrue(warm.isPresent(), "the warm item answers through the same harness"),
                () -> assertEquals(2, fixture.starts.size(), "each form starts its worker"),
                () -> assertEquals(RoleForm.WARM, fixture.starts.get(1).launch().form(),
                        "the warm offer starts a warm worker"));
    }

    @Test
    @DisplayName("an unanswered fresh offer leaves the warm worker of the run alone")
    void anUnansweredFreshOfferDoesNotRotateTheWarmWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        var harness = harness(role, ItemWorktrees.none());
        harness.answer(offered(item(FIRST, null), RoleForm.WARM));
        outcome = Optional.empty();

        harness.answer(offered(item(SECOND, null), RoleForm.FRESH));

        assertAll(
                () -> assertEquals(2, fixture.starts.size(), "the fresh item starts its own worker"),
                () -> assertTrue(fixture.cancels.isEmpty(), "the fresh answer's absence cancels nothing"));
    }

    @Test
    @DisplayName("a warm form serves the items in order with one worker")
    void warmServesOneWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var harness = harness(role, ItemWorktrees.none());

        harness.answer(offered(item(FIRST, null), RoleForm.WARM));
        harness.answer(offered(item(SECOND, null), RoleForm.WARM));
        harness.answer(offered(item(THIRD, null), RoleForm.WARM));

        assertAll(
                () -> assertEquals(1, fixture.starts.size(), "the warm form starts one worker"),
                () -> assertEquals(1, tasks.stream().map(ItemTaskOffers.Task::generationId).distinct().count(),
                        "every item is served by that worker"));
    }

    @Test
    @DisplayName("a contaminated item starts a replacement worker in the shared directory")
    void contaminationStartsAReplacementInTheSharedDirectory() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 2);
        var harness = harness(role, worktrees(fixture.workdir.resolve("one-worktree")));

        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        var second = harness.answer(offered(item(SECOND, "contaminated by " + FIRST), RoleForm.WARM,
                Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(second.isPresent(), "the item is served by the worker that replaced the ended one"),
                () -> assertEquals(2, fixture.starts.size(), "the ended worker's replacement starts"),
                () -> assertEquals(1, fixture.cancels.size(), "the worker the item may not share is asked to end"),
                () -> assertEquals(2, tasks.size(), "each item is one task"),
                () -> assertEquals(SECOND, tasks.get(1).item().id(), "the replacement serves the contaminated item"));
    }

    @Test
    @DisplayName("a zero-tool role creates no item worktree for an origin commit")
    void aZeroToolRoleCreatesNoWorktree() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertEquals(1, tasks.size(), "the zero-tool item is offered in its own directory"),
                () -> assertNull(tasks.getFirst().workdir(), "a zero-tool task carries no worktree"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a contaminated item starts its own worker in another directory")
    void contaminationStartsAnotherWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 2);
        var first = fixture.workdir.resolve("first-worktree");
        var second = fixture.workdir.resolve("second-worktree");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString()))
                .andReturn(Optional.of(first))
                .andReturn(Optional.of(second))
                .anyTimes();
        worktrees.release(anyObject(Path.class));
        expectLastCall().anyTimes();
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        harness.answer(offered(item(SECOND, "contaminated by " + FIRST), RoleForm.WARM, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertEquals(2, fixture.starts.size(), "the contaminated item starts its own worker"),
                () -> assertEquals(2, tasks.stream().map(ItemTaskOffers.Task::generationId).distinct().count(),
                        "the two items never share a generation"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a warm role whose count is spent asks its worker to end and leaves the item ungraded")
    void contaminationRotatesTheOnlyWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var harness = harness(role, worktrees(fixture.workdir.resolve("one-worktree")));

        var first = harness.answer(offered(item(FIRST, "contaminated by " + SECOND), RoleForm.WARM,
                Checkout.ITEM_COMMIT));
        var second = harness.answer(offered(item(SECOND, null), RoleForm.WARM, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(first.isPresent(), "the first item answers"),
                () -> assertTrue(second.isEmpty(), "the item with no admitted worker is left ungraded"),
                () -> assertEquals(1, fixture.starts.size(), "the spent count admits no second worker"),
                () -> assertEquals(1, fixture.cancels.size(), "the worker the run no longer needs is asked to end"));
    }

    @Test
    @DisplayName("a later item starts a worker after the ended one is counted out")
    void laterItemStartsAfterTheEndedWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var first = fixture.workdir.resolve("first-worktree");
        var second = fixture.workdir.resolve("second-worktree");
        var third = fixture.workdir.resolve("third-worktree");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString()))
                .andReturn(Optional.of(first))
                .andReturn(Optional.of(second))
                .andReturn(Optional.of(third))
                .anyTimes();
        worktrees.release(anyObject(Path.class));
        expectLastCall().anyTimes();
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        var spent = harness.answer(offered(item(SECOND, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        var later = harness.answer(offered(item(THIRD, null), RoleForm.WARM, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(spent.isEmpty(), "the spent count leaves the second ungraded"),
                () -> assertTrue(later.isPresent(), "the later item starts its replacement"),
                () -> assertEquals(2, fixture.starts.size(), "two workers start in the run"),
                () -> assertEquals(1, fixture.cancels.size(), "the ended worker is cancelled once"));
        verify(worktrees);
    }

    @Test
    @DisplayName("an item without a contamination note keeps the warm worker")
    void sameDirectoryWithoutNoteKeepsTheWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 2);
        var harness = harness(role, worktrees(fixture.workdir.resolve("one-worktree")));

        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        harness.answer(offered(item(SECOND, null), RoleForm.WARM, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertEquals(1, fixture.starts.size(), "the same directory admits no second worker"),
                () -> assertEquals(1, tasks.stream().map(ItemTaskOffers.Task::generationId).distinct().count(),
                        "both items are served by the one worker"));
    }

    @Test
    @DisplayName("an item of the project's repository runs in the detached worktree of its origin commit")
    void itemCommitRunsInItsWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree)).anyTimes();
        worktrees.release(anyObject(Path.class));
        expectLastCall().anyTimes();
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertEquals(worktree, fixture.starts.getFirst().launch().workingDirectory(),
                        "the worker is fixed to the origin commit's worktree"),
                () -> assertEquals(worktree, tasks.getFirst().workdir(),
                        "the task names the same worktree"));
        verify(worktrees);
    }

    @Test
    @DisplayName("an origin commit that cannot be materialised leaves the item ungraded")
    void unavailableWorktreeLeavesTheItemUngraded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var harness = harness(role, ItemWorktrees.none());

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(answer.isEmpty(), "the item is ungraded, never run under a false record"),
                () -> assertTrue(fixture.starts.isEmpty(), "no worker starts for it"),
                () -> assertTrue(tasks.isEmpty(), "no task is offered for it"));
    }

    @Test
    @DisplayName("a declined start leaves the item ungraded and offers no task")
    void declinedStartLeavesTheItemUngraded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        fixture.grant = false;
        var harness = harness(role, ItemWorktrees.none());

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH));

        assertAll(
                () -> assertTrue(answer.isEmpty(), "a declined worker grades nothing"),
                () -> assertTrue(tasks.isEmpty(), "no task is offered without a worker"));
    }

    @Test
    @DisplayName("a zero-tool role runs each item in the job-private directory with the fixed prompt")
    void zeroToolRunsInThePrivateDirectory() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var item = item(FIRST, null);
        var harness = harness(role, ItemWorktrees.none());

        harness.answer(offered(item, RoleForm.FRESH));

        assertAll(
                () -> assertTrue(fixture.starts.getFirst().launch().prompt().text().contains(item.input().question()),
                        "the item's server-fixed prompt is carried"),
                () -> assertEquals(base.resolve("run").resolve("jobs")
                                .resolve(fixture.starts.getFirst().launch().generationId()).resolve("cwd"),
                        fixture.starts.getFirst().launch().workingDirectory(),
                        "a zero-tool worker runs in its job-private directory"));
    }

    @Test
    @DisplayName("a fresh item's worktree is released when the item is done")
    void freshItemReleasesItsWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        var harness = harness(role, worktrees);

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(answer.isPresent(), "the item still answers before the release"),
                () -> assertEquals(1, tasks.size(), "the item is offered as one task"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a throwing offer still releases the item's worktree")
    void aThrowingOfferReleasesTheWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        var failure = new IllegalStateException("the offer failed");
        offers = createMock(ItemTaskOffers.class);
        expect(offers.offer(anyObject(ItemTaskOffers.Task.class))).andThrow(failure);
        replay(offers);
        var harness = harness(role, worktrees);
        var offeredItem = offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT);

        var thrown = assertThrows(IllegalStateException.class,
                () -> harness.answer(offeredItem),
                "the offer's failure propagates");

        assertAll(
                () -> assertEquals(failure, thrown, "the offer's own failure is thrown"),
                () -> assertEquals(1, fixture.starts.size(), "the worker started before the offer"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a failed fresh start in the warm worker's directory keeps the checkout the warm worker owns")
    void aFailedFreshStartKeepsTheWarmWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 2);
        var shared = fixture.workdir.resolve("shared-worktree");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(shared)).times(2);
        worktrees.release(shared);
        replay(worktrees);
        var harness = harness(role, worktrees);
        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        fixture.startFailure = new IllegalStateException("the fresh start failed");
        var offeredItem = offered(item(SECOND, null), RoleForm.FRESH, Checkout.ITEM_COMMIT);

        var thrown = assertThrows(IllegalStateException.class, () -> harness.answer(offeredItem),
                "the start's failure propagates");
        harness.close();

        assertAll(
                () -> assertEquals(fixture.startFailure, thrown, "the start's own failure is thrown"),
                () -> assertEquals(1, fixture.cancels.size(), "the warm worker is ended on close"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a replacement hands the shared checkout over instead of releasing it")
    void aReplacementHandsTheSharedCheckoutOver() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 2);
        var shared = fixture.workdir.resolve("shared-worktree");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(shared)).times(2);
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        var second = harness.answer(offered(item(SECOND, "contaminated by " + FIRST), RoleForm.WARM,
                Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(second.isPresent(), "the replacement serves the contaminated item"),
                () -> assertEquals(2, fixture.starts.size(), "the replacement starts in the shared checkout"),
                () -> assertEquals(1, fixture.cancels.size(), "the ended worker is asked to end once"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a refused checkout releases no worktree")
    void refusedCheckoutReleasesNothing() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.empty());
        replay(worktrees);
        var harness = harness(role, worktrees);

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(answer.isEmpty(), "a refused checkout leaves the item ungraded"),
                () -> assertTrue(tasks.isEmpty(), "no task is offered without a worktree"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a released item worktree is reported to the removal seam")
    void releasedWorktreeIsReportedToTheRemovalSeam() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        var removed = new ArrayList<Path>();
        supervisor = fixture.supervisor();
        var harness = QualificationService.harness(role, supervisor,
                new WorkerEnding(supervisor.environment(), () -> false, () -> {
                }), offers, worktrees, fixture.workdir, new WorktreeRemovals(List.of(removed::add)));

        harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertEquals(List.of(worktree.toAbsolutePath().normalize()), removed,
                "the seam hears the released worktree once");
        verify(worktrees);
    }

    @Test
    @DisplayName("a release that failed is not reported to the removal seam")
    void failedReleaseIsNotReportedToTheRemovalSeam() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        // Contract: the release port may fail with any runtime exception
        expectLastCall().andThrow(new IllegalStateException(Generators.letterStrings(8, 24).next()));
        replay(worktrees);
        var removed = new ArrayList<Path>();
        supervisor = fixture.supervisor();
        var harness = new WorkerGradingHarness(role, supervisor,
                new WorkerEnding(supervisor.environment(), () -> false, () -> {
                }), offers, worktrees, fixture.workdir, new WorktreeRemovals(List.of(removed::add)));

        harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertTrue(removed.isEmpty(), "a checkout that stays is no removal");
        verify(worktrees);
    }

    @Test
    @DisplayName("a throwing release does not lose the answer")
    void throwingReleaseKeepsTheAnswer() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        expectLastCall().andThrow(new IllegalStateException("the worktree cannot be removed"));
        replay(worktrees);
        var harness = harness(role, worktrees);

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(answer.isPresent(), "the answer survives a failed release"),
                () -> assertEquals(submittedAnswer,
                        ((GradingHarness.Result.Submitted) answer.orElseThrow()).answer().answer(),
                        "the submitted answer stands"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.WORKTREE_RELEASE_FAILED.resolveIdentifierString());
        verify(worktrees);
    }

    @Test
    @DisplayName("a writer's graded worker runs in the item worktree as its write root")
    void gradedWriterWritesInTheItemWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertEquals(worktree, fixture.starts.getFirst().launch().workingDirectory(),
                        "the worker is fixed to the item worktree"),
                () -> assertEquals(worktree, fixture.starts.getFirst().planWorktree(),
                        "the item worktree is the writer's write root"),
                () -> assertEquals(LaunchRequest.WorkdirKind.PLAN_WORKTREE,
                        supervisor.generations().getFirst().workdirKind(),
                        "the writer starts in the plan-worktree form"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a reader's graded worker carries no plan worktree")
    void readerCarriesNoPlanWorktree() {
        var role = fixture.role(RoleClass.READ_ONLY, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertEquals(worktree, fixture.starts.getFirst().launch().workingDirectory(),
                        "the worker still runs in the item worktree"),
                () -> assertNull(fixture.starts.getFirst().planWorktree(),
                        "a reader writes no project path as its root"),
                () -> assertEquals(LaunchRequest.WorkdirKind.PROJECT_CHECKOUT,
                        supervisor.generations().getFirst().workdirKind(),
                        "a reader keeps the project-checkout form"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a task closed without an answer carries its reason to the engine")
    void closedTaskCarriesItsReason() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        outcome = Optional.of(new GradingHarness.Result.Closed(ClosingReason.ATTEMPTS_SPENT));
        var harness = harness(role, ItemWorktrees.none());

        var result = harness.answer(offered(item(FIRST, null), RoleForm.FRESH));

        assertAll(
                () -> assertInstanceOf(GradingHarness.Result.Closed.class, result.orElseThrow(), "a closed task is never read as an answer"),
                () -> assertEquals(ClosingReason.ATTEMPTS_SPENT,
                        ((GradingHarness.Result.Closed) result.orElseThrow()).reason(),
                        "the engine receives the closing reason"));
    }

    @Test
    @DisplayName("a corpus-context item is left ungraded until its files can travel in-band")
    void corpusContextLeavesTheItemUngraded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        replay(worktrees);
        var harness = harness(role, worktrees);

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.CORPUS_CONTEXT));

        assertAll(
                () -> assertTrue(answer.isEmpty(), "the item never runs in the checkout it does not own"),
                () -> assertTrue(fixture.starts.isEmpty(), "no worker starts for the item"),
                () -> assertTrue(tasks.isEmpty(), "no task is offered for the item"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a zero-tool role's corpus-context item is left ungraded too, because its files cannot travel")
    void corpusContextLeavesAZeroToolItemUngraded() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        replay(worktrees);
        var harness = harness(role, worktrees);

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.CORPUS_CONTEXT));

        assertAll(
                () -> assertTrue(answer.isEmpty(), "the zero-tool context item is left ungraded"),
                () -> assertTrue(fixture.starts.isEmpty(), "no zero-tool worker starts for it"));
        verify(worktrees);
    }

    @Test
    @DisplayName("two items of one commit release the shared checkout once per checkout taken")
    void twoItemsOfOneCommitReleaseTheSharedCheckout() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var worktree = fixture.workdir.resolve("shared-worktree");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree)).times(2);
        worktrees.release(worktree);
        expectLastCall().times(2);
        replay(worktrees);
        var harness = harness(role, worktrees);

        harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));
        harness.answer(offered(item(SECOND, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertEquals(2, fixture.starts.size(), "both items start their worker"),
                () -> assertEquals(2, tasks.size(), "both items are offered as one task"));
        verify(worktrees);
    }

    @ParameterizedTest(name = "a choice ''{0}'' outside the enum grammar")
    @ValueSource(strings = {"with space", "1digit", "An[swer", "an.swer", "an|swer", "an]swer"})
    @DisplayName("a choice outside the enum value grammar leaves the item ungraded before a checkout is taken")
    void aChoiceOutsideTheEnumGrammarIsRefused(String choice) {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        replay(worktrees);
        var harness = harness(role, worktrees);

        var answer = harness.answer(offered(item(FIRST, null, List.of("clean", choice), null),
                RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(answer.isEmpty(), "the inexpressible answer leaves the item ungraded"),
                () -> assertTrue(fixture.starts.isEmpty(), "no worker starts for a refused answer type"),
                () -> assertTrue(tasks.isEmpty(), "no task is offered for a refused answer type"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a warm form grades a choice the enum grammar would refuse, because it renders no enum")
    void warmFormGradesAnInexpressibleChoice() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var harness = harness(role, ItemWorktrees.none());

        var answer = harness.answer(offered(item(FIRST, null, List.of("clean", "with space"), null), RoleForm.WARM));

        assertAll(
                () -> assertTrue(answer.isPresent(), "a warm form renders no enum and grades the item"),
                () -> assertEquals(1, fixture.starts.size(), "the warm worker is started"));
    }

    @Test
    @DisplayName("a zero-tool form grades a choice the enum grammar would refuse, because it renders no enum")
    void zeroToolGradesAnInexpressibleChoice() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var harness = harness(role, ItemWorktrees.none());

        var answer = harness.answer(offered(item(FIRST, null, List.of("clean", "with space"), null), RoleForm.FRESH));

        assertAll(
                () -> assertTrue(answer.isPresent(), "a zero-tool form renders no enum and grades the item"),
                () -> assertEquals(1, fixture.starts.size(), "the zero-tool worker is started"));
    }

    @Test
    @DisplayName("a throwing start releases the fresh item's worktree")
    void aThrowingFreshStartReleasesTheWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        fixture.startFailure = new IllegalStateException("the fresh start failed");
        var harness = harness(role, worktrees);
        var offeredItem = offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT);

        var thrown = assertThrows(IllegalStateException.class, () -> harness.answer(offeredItem),
                "the start's failure propagates");

        assertAll(
                () -> assertEquals(fixture.startFailure, thrown, "the start's own failure is thrown"),
                () -> assertTrue(tasks.isEmpty(), "no task is offered for a failed start"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a throwing start releases the warm item's worktree")
    void aThrowingWarmStartReleasesTheWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        fixture.startFailure = new IllegalStateException("the warm start failed");
        var harness = harness(role, worktrees);
        var offeredItem = offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT);

        var thrown = assertThrows(IllegalStateException.class, () -> harness.answer(offeredItem),
                "the start's failure propagates");

        assertAll(
                () -> assertEquals(fixture.startFailure, thrown, "the start's own failure is thrown"),
                () -> assertTrue(tasks.isEmpty(), "no task is offered for a failed start"));
        verify(worktrees);
    }

    @Test
    @DisplayName("a writer's checkout outside the project leaves the item ungraded")
    void writerCheckoutOutsideTheProjectLeavesTheItemUngraded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var outside = base.resolve("outside-worktree");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(outside));
        worktrees.release(outside);
        replay(worktrees);
        var harness = harness(role, worktrees);

        var answer = harness.answer(offered(item(FIRST, null), RoleForm.FRESH, Checkout.ITEM_COMMIT));

        assertAll(
                () -> assertTrue(answer.isEmpty(), "a write root outside the project is no item to grade"),
                () -> assertTrue(fixture.starts.isEmpty(), "no worker starts in a refused write root"));
        verify(worktrees);
    }

    @Test
    @DisplayName("closing the harness ends the last warm worker and releases its worktree")
    void closingTheHarnessEndsTheLastWarmWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        var harness = harness(role, worktrees);
        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));

        harness.close();

        assertAll(
                () -> assertEquals(1, fixture.cancels.size(), "the last warm worker is asked to end"),
                () -> assertEquals(1, fixture.starts.size(), "the close starts no further worker"));
        verify(worktrees);
    }

    @Test
    @DisplayName("the envelope offers the item's choices and its answer schema")
    void envelopeOffersChoicesAndSchema() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        harness(role, ItemWorktrees.none())
                .answer(offered(item(FIRST, null, List.of("clean", "defective"), null), RoleForm.FRESH));
        harness(role, ItemWorktrees.none())
                .answer(offered(item(SECOND, null, null, "{\"type\":\"object\"}"), RoleForm.FRESH));

        assertAll(
                () -> assertTrue(fixture.starts.get(0).launch().prompt().text()
                                .contains("answer:enum[clean|defective]"),
                        "the choices are the answer's enumeration"),
                () -> assertTrue(fixture.starts.get(1).launch().prompt().text().contains("answer:schema[answer]"),
                        "the answer schema is the answer's type"));
    }

    @Test
    @DisplayName("a warm offer that closes without an answer releases its worktree")
    void aClosedWarmOfferReleasesItsWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(worktree);
        replay(worktrees);
        var harness = harness(role, worktrees);
        outcome = Optional.of(new GradingHarness.Result.Closed(ClosingReason.ATTEMPTS_SPENT));

        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));

        verify(worktrees);
    }

    @Test
    @DisplayName("a throwing close is reported and never escapes the run")
    void aThrowingCloseIsReported() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var worktree = fixture.workdir.resolve("item-commit");
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree));
        worktrees.release(anyObject(Path.class));
        expectLastCall().anyTimes();
        replay(worktrees);
        var harness = harness(role, worktrees);
        harness.answer(offered(item(FIRST, null), RoleForm.WARM, Checkout.ITEM_COMMIT));
        fixture.cancelFailure = new IllegalStateException("the cancel failed");

        assertDoesNotThrow(harness::close, "a failing close never escapes the run");

        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.GRADING_RUN_CLOSE_FAILED.resolveIdentifierString());
    }

    private ItemWorktrees worktrees(Path worktree) {
        ItemWorktrees worktrees = createMock(ItemWorktrees.class);
        expect(worktrees.checkout(anyObject(URI.class), anyString())).andReturn(Optional.of(worktree)).anyTimes();
        worktrees.release(anyObject(Path.class));
        expectLastCall().anyTimes();
        replay(worktrees);
        return worktrees;
    }

    private WorkerGradingHarness harness(EffectiveRole role, ItemWorktrees worktrees) {
        supervisor = fixture.supervisor();
        return new WorkerGradingHarness(role, supervisor,
                new WorkerEnding(supervisor.environment(), () -> false, () -> {
                }), offers, worktrees, fixture.workdir);
    }

    private static GradingHarness.Offered offered(ImportedItem item, RoleForm form) {
        return offered(item, form, Checkout.CURRENT);
    }

    private static GradingHarness.Offered offered(ImportedItem item, RoleForm form, Checkout checkout) {
        return new GradingHarness.Offered(item, form, checkout, 1);
    }

    private static ImportedItem item(String id, String contamination) {
        return item(id, contamination, null, "{\"type\":\"string\"}");
    }

    private static ImportedItem item(String id, String contamination, List<String> choices, String answerSchema) {
        var topic = id.substring(0, id.lastIndexOf('/'));
        var input = new ImportedItem.Input("question " + id, "", choices,
                answerSchema == null ? null : JsonValue.parse(answerSchema.getBytes(StandardCharsets.UTF_8)));
        var target = new ImportedItem.Target("right", "", List.of(), List.of(), false);
        var grading = new ImportedItem.Grading(ImportedItem.GradingMethod.EXACT_CHOICE, null, null);
        var provenance = new ImportedItem.Provenance(LocalDate.ofEpochDay(20_000),
                new ImportedItem.Origin(URI.create("https://example.org/corpus"),
                        "%040x".formatted((long) id.hashCode() & 0xffffffffL), "rows.csv", 1),
                List.of("generated"));
        var review = new ImportedItem.Review(ImportedItem.ReviewStatus.CONFIRMED, "corpus", null, "");
        return new ImportedItem(id, topic, "review-code", "an item", List.of(), null, input, target, grading,
                provenance, review, contamination, "canary");
    }
}
