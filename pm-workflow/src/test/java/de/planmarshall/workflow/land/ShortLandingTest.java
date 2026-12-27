/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.EpicLandingPort.OpenPullRequest;
import de.planmarshall.core.spi.EpicLandingPort.OpenRequest;
import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingGitPort.Result;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitChange;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.store.LifecycleGate;
import de.planmarshall.core.store.LifecycleGate.Decision;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.land.ShortLanding.Landed;
import de.planmarshall.workflow.land.ShortLanding.Left;
import de.planmarshall.workflow.land.ShortLanding.Outcome;
import de.planmarshall.workflow.land.ShortLanding.PullRequestOpened;
import de.planmarshall.workflow.land.ShortLanding.Refused;

/**
 * The short landing's prepare and commit decisions: each kind under each landing in force, the three refusal causes,
 * and the pull request opened or reused through {@code EpicLandingPort}.
 */
@EnableGeneratorController
@DisplayName("ShortLanding")
class ShortLandingTest {

    private static final String MESSAGE = "chore(config): land the changed configuration";
    private static final Path CHECKOUT = Path.of("/tmp/project");
    // the digest of a stored document is 64 hexadecimal digits, the form the removal request checks
    private static final String STORED = "c".repeat(64);
    private static final RemovalRequest REMOVAL =
            new RemovalRequest(List.of(new RemovalRequest.Document(".marshall/old.md", STORED)));
    private static final Supplier<Decision> OPEN = () -> Decision.ADMITTED;
    private static final UnitChange UNIT_TEXT = new UnitChange.Write("# unit");

    private static ShortLanding.Request request(ShortLandingKind kind, String landing) {
        return ShortLanding.Request.builder()
                .kind(kind)
                .landing(landing)
                .primaryCheckout(CHECKOUT)
                .baseBranch("main")
                .branch("pm-mcp/land-" + kind.name().toLowerCase())
                .message(MESSAGE)
                .removal(kind == ShortLandingKind.REMOVAL ? REMOVAL : null)
                .unitPath(kind == ShortLandingKind.UNIT ? ".marshall/config/unit.pmwf" : null)
                .unitChange(kind == ShortLandingKind.UNIT ? UNIT_TEXT : null)
                .setupPaths(kind == ShortLandingKind.SETUP ? List.of(".marshall/config/project.json") : List.of())
                .title("Short landing")
                .body("Body")
                .build();
    }

    private static ShortLandingGitPort.Result gitResult(ShortLandingGitPort.Outcome outcome, String refusal,
            String head, String branch) {
        return Result.builder().outcome(outcome).refusal(refusal).head(head).branch(branch).build();
    }

    @Test
    @DisplayName("every kind under landing.files prepares in the primary checkout and is left uncommitted")
    void filesLeavesUncommitted() {
        for (var kind : ShortLandingKind.values()) {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            expect(git.prepare(PrepareRequest.builder()
                    .kind(kind)
                    .landing("landing.files")
                    .primaryCheckout(CHECKOUT)
                    .baseBranch("main")
                    .branch("pm-mcp/land-" + kind.name().toLowerCase())
                    .message(MESSAGE)
                    .paths(switch (kind) {
                        case REMOVAL -> List.of(".marshall/old.md");
                        case UNIT -> List.of(".marshall/config/unit.pmwf");
                        case SETUP -> List.of(".marshall/config/project.json");
                    })
                    .unitChange(kind == ShortLandingKind.UNIT ? UNIT_TEXT : null)
                    .removalDigests(kind == ShortLandingKind.REMOVAL ? Map.of(".marshall/old.md", STORED)
                            : Map.of())
                    .build())).andReturn(gitResult(ShortLandingGitPort.Outcome.LEFT, null, null, null));
            replay(git, epic);

            var outcome = ShortLanding.land(request(kind, "landing.files"), git, epic, OPEN);
            verify(git, epic);

            assertInstanceOf(Left.class, outcome, "the files landing is left uncommitted");
        }
    }

    @Test
    @DisplayName("landing.main asks the port to prepare, commit and push onto the base branch")
    void mainLands() {
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(gitResult(ShortLandingGitPort.Outcome.LANDED, null, "abc123", "main"));
        replay(git, epic);

        var outcome = ShortLanding.land(request(ShortLandingKind.SETUP, "landing.main"), git, epic, OPEN);
        verify(git, epic);

        assertAll("the main landing",
                () -> assertInstanceOf(Landed.class, outcome, "the main landing lands"),
                () -> assertEquals("abc123", ((Landed) outcome).head(), "the landed head is reported"));
    }

    @Test
    @DisplayName("landing.pull-request pushes a branch and opens one pull request through EpicLandingPort")
    void pullRequestOpensOne() {
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        var branch = "pm-mcp/land-setup";
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(gitResult(ShortLandingGitPort.Outcome.BRANCH_PUSHED, null, "abc123", branch));
        expect(epic.openPullRequest(branch)).andReturn(Optional.empty());
        expect(epic.openPullRequest(OpenRequest.builder().branch(branch).baseBranch("main").head("abc123")
                .title("Short landing").body("Body").build()))
                .andReturn(new OpenPullRequest(7, "abc123", branch));
        replay(git, epic);

        var outcome = ShortLanding.land(request(ShortLandingKind.SETUP, "landing.pull-request"), git, epic, OPEN);
        verify(git, epic);

        var opened = assertInstanceOf(PullRequestOpened.class, outcome, "one pull request is opened");
        assertEquals(7, opened.pullRequest().number(), "the opened pull request is reported");
    }

    @Test
    @DisplayName("a crash between the push and the open is resumed by reusing the pull request the provider shows")
    void resumeReusesOpenPullRequest() {
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        var branch = "pm-mcp/land-unit";
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(gitResult(ShortLandingGitPort.Outcome.BRANCH_PUSHED, null, "abc123", branch));
        expect(epic.openPullRequest(branch)).andReturn(Optional.of(new OpenPullRequest(9, "abc123", branch)));
        replay(git, epic);

        var outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.pull-request"), git, epic, OPEN);
        verify(git, epic);

        var opened = assertInstanceOf(PullRequestOpened.class, outcome, "the open pull request is reused");
        assertEquals(9, opened.pullRequest().number(), "no second pull request is opened");
    }

    @Test
    @DisplayName("a unit removal is handed to the port as an explicit removal, never as an absent text")
    void unitRemovalIsExplicit() {
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        var captured = EasyMock.<PrepareRequest>newCapture();
        expect(git.prepare(EasyMock.capture(captured)))
                .andReturn(gitResult(ShortLandingGitPort.Outcome.LEFT, null, null, null));
        replay(git, epic);
        var request = ShortLanding.Request.builder().kind(ShortLandingKind.UNIT).landing("landing.files")
                .primaryCheckout(CHECKOUT).baseBranch("main").message(MESSAGE)
                .unitPath(".marshall/config/unit.pmwf").unitChange(new UnitChange.Remove()).build();

        ShortLanding.land(request, git, epic, OPEN);
        verify(git, epic);

        assertEquals(new UnitChange.Remove(), captured.getValue().unitChange(),
                "the port receives the explicit removal");
    }

    @Test
    @DisplayName("a unit request that names a path and no change is refused when it is built")
    void unitWithoutChangeIsNoRequest() {
        var builder = ShortLanding.Request.builder().kind(ShortLandingKind.UNIT).landing("landing.files")
                .primaryCheckout(CHECKOUT).baseBranch("main").message(MESSAGE)
                .unitPath(".marshall/config/unit.pmwf");

        var failure = assertThrows(IllegalArgumentException.class, builder::build,
                "an absent change never means a removal");

        assertTrue(failure.getMessage().contains("names its change"), "the refusal asks for the change");
    }

    @Test
    @DisplayName("a worktree left after the push is named in the successful outcome, which stays a success")
    void leftoverWorktreeIsNamedInTheSuccess() {
        var leftover = "worktree_not_removed: WORKTREE_DIRTY";
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.LANDED).head("abc123")
                        .detail(leftover).build());
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.BRANCH_PUSHED).head("abc123")
                        .branch("pm-mcp/land-removal").detail(leftover).build());
        expect(epic.openPullRequest("pm-mcp/land-removal"))
                .andReturn(Optional.of(new OpenPullRequest(4, "abc123", "pm-mcp/land-removal")));
        replay(git, epic);

        var landed = ShortLanding.land(request(ShortLandingKind.REMOVAL, "landing.main"), git, epic, OPEN);
        var opened = ShortLanding.land(request(ShortLandingKind.REMOVAL, "landing.pull-request"), git, epic, OPEN);
        verify(git, epic);

        assertAll("the cleanup status beside the publication",
                () -> assertEquals(new Landed("abc123", List.of(), leftover), landed,
                        "the main landing is landed and names it"),
                () -> assertEquals(leftover, assertInstanceOf(PullRequestOpened.class, opened,
                        "the pull request is opened").leftover(), "the pull-request landing names it"));
    }

    @Test
    @DisplayName("the documents a removal kept are named in the outcome of every landing variant")
    void keptDocumentsAreNamed() {
        var kept = List.of(".marshall/old.md");
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.LEFT).kept(kept).build());
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.LANDED).head("abc123").kept(kept)
                        .build());
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.BRANCH_PUSHED).head("abc123")
                        .branch("pm-mcp/land-removal").kept(kept).build());
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.REFUSED)
                        .refusal(ShortLanding.NOTHING_TO_LAND).kept(kept).build());
        expect(epic.openPullRequest("pm-mcp/land-removal"))
                .andReturn(Optional.of(new OpenPullRequest(4, "abc123", "pm-mcp/land-removal")));
        replay(git, epic);

        var left = ShortLanding.land(request(ShortLandingKind.REMOVAL, "landing.files"), git, epic, OPEN);
        var landed = ShortLanding.land(request(ShortLandingKind.REMOVAL, "landing.main"), git, epic, OPEN);
        var opened = ShortLanding.land(request(ShortLandingKind.REMOVAL, "landing.pull-request"), git, epic, OPEN);
        var refused = ShortLanding.land(request(ShortLandingKind.REMOVAL, "landing.main"), git, epic, OPEN);
        verify(git, epic);

        assertAll("the kept documents",
                () -> assertEquals(new Left(kept), left, "the files landing names them"),
                () -> assertEquals(new Landed("abc123", kept, null), landed, "the main landing names them"),
                () -> assertEquals(kept, assertInstanceOf(PullRequestOpened.class, opened,
                        "the pull request is opened").kept(), "the pull-request landing names them"),
                () -> assertEquals(kept, assertInstanceOf(Refused.class, refused,
                                "a removal with every file changed lands nothing").kept(),
                        "the refusal names them"));
    }

    @Test
    @DisplayName("the repeat of a finished unit landing is passed on: left in the checkout, nothing_to_land on the base")
    void theRepeatOfAFinishedLandingIsNoConflict() {
        // the detail prefix is the git half's contract word for a directory an addition that stopped left behind
        var leftBehind = "leftover_initializing: /tmp/project/.marshall/local/worktrees/_short-landing-unit-0";
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.LEFT).build());
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.REFUSED)
                        .refusal(ShortLandingGitPort.NOTHING_TO_LAND).detail(leftBehind).build());
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(Result.builder().outcome(ShortLandingGitPort.Outcome.LANDED).head("abc123")
                        .detail(leftBehind).build());
        replay(git, epic);

        var files = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.files"), git, epic, OPEN);
        var repeated = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.main"), git, epic, OPEN);
        var landed = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.main"), git, epic, OPEN);
        verify(git, epic);

        assertAll("what the git half answered for a repeat",
                () -> assertEquals(new Left(List.of()), files, "the files landing is left as it is"),
                () -> assertEquals(Refused.builder().cause(ShortLanding.NOTHING_TO_LAND).path(leftBehind).build(),
                        repeated, "the repeat on the base is nothing_to_land"),
                () -> assertEquals(new Landed("abc123", List.of(), leftBehind), landed,
                        "a landing names the directory left behind"));
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("a refused push carries its cause and the commit that was not pushed")
        void refusedPushCarriesTheHead() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                    .andReturn(gitResult(ShortLandingGitPort.Outcome.REFUSED, ShortLanding.REFUSED_PUSH, "abc123",
                            null));
            replay(git, epic);

            var outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.main"), git, epic, OPEN);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the refused push is a refusal");
            assertAll("the refused push",
                    () -> assertEquals("refused_push", refused.cause(), "the cause is the hold's refused_push"),
                    () -> assertEquals("abc123", refused.head(), "the unpushed commit is named"));
        }

        @Test
        @DisplayName("an open pull request reporting another head is refused instead of reused")
        void pullRequestHeadMismatchRefused() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            var branch = "pm-mcp/land-unit";
            expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                    .andReturn(gitResult(ShortLandingGitPort.Outcome.BRANCH_PUSHED, null, "abc123", branch));
            expect(epic.openPullRequest(branch)).andReturn(Optional.of(new OpenPullRequest(9, "other", branch)));
            replay(git, epic);

            var outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.pull-request"), git, epic, OPEN);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the mismatched pull request is refused");
            assertAll("the refusal after the push",
                    () -> assertEquals(ShortLanding.PULL_REQUEST_HEAD_MISMATCH, refused.cause(),
                            "the cause names the head mismatch"),
                    () -> assertEquals("other", refused.head(), "the pull request's other head is named"),
                    () -> assertEquals("abc123", refused.pushed(), "the pushed commit is named as well"),
                    () -> assertNull(refused.leftover(), "a removed worktree leaves no leftover"));
        }

        @Test
        @DisplayName("a head mismatch after the push still names the worktree the git half could not remove")
        void pullRequestHeadMismatchKeepsTheLeftover() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            var branch = "pm-mcp/land-unit";
            var leftover = Generators.letterStrings(8, 20).next();
            expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                    .andReturn(ShortLandingGitPort.Result.builder().outcome(ShortLandingGitPort.Outcome.BRANCH_PUSHED)
                            .head("abc123").branch(branch).detail(leftover).build());
            expect(epic.openPullRequest(branch)).andReturn(Optional.of(new OpenPullRequest(9, "other", branch)));
            replay(git, epic);

            var outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.pull-request"), git, epic, OPEN);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the mismatched pull request is refused");
            assertAll("the refusal with a leftover worktree",
                    () -> assertEquals(leftover, refused.leftover(), "the leftover is not lost in the refusal"),
                    () -> assertEquals("abc123", refused.pushed(), "the pushed commit is named"));
        }

        @Test
        @DisplayName("an empty change set is refused nothing_to_land without a git call")
        void emptyChangeSet() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            replay(git, epic);
            var request = ShortLanding.Request.builder().kind(ShortLandingKind.REMOVAL)
                    .landing("landing.files").primaryCheckout(CHECKOUT).baseBranch("main").message(MESSAGE)
                    .removal(RemovalRequest.none()).build();

            var outcome = ShortLanding.land(request, git, epic, OPEN);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the empty set is refused");
            assertEquals(ShortLanding.NOTHING_TO_LAND, refused.cause(), "the cause is nothing_to_land");
        }

        @Test
        @DisplayName("a setup path under recipes is refused path_outside_set while a unit admits it")
        void pathOutsideTheKindSet() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            replay(git, epic);
            var setup = ShortLanding.Request.builder().kind(ShortLandingKind.SETUP).landing("landing.files")
                    .primaryCheckout(CHECKOUT).baseBranch("main").message(MESSAGE)
                    .setupPaths(List.of(".marshall/recipes/a.md")).build();

            var refused = assertInstanceOf(Refused.class, ShortLanding.land(setup, git, epic, OPEN),
                    "the recipe path is outside the setup set");
            assertEquals(ShortLanding.PATH_OUTSIDE_SET, refused.cause(), "the cause is path_outside_set");
            assertAll("the unit kind admits the recipe path",
                    () -> assertTrue(ShortLandingKind.UNIT
                            .admits(".marshall/recipes/a.md"), "the unit admits the recipe path"));
            verify(git, epic);
        }

        @Test
        @DisplayName("base_unreachable from the git port is carried as the refusal cause")
        void baseUnreachable() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                    .andReturn(gitResult(ShortLandingGitPort.Outcome.REFUSED, ShortLanding.BASE_UNREACHABLE,
                            null, null));
            replay(git, epic);

            Outcome outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.main"), git, epic, OPEN);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the unreachable base is refused");
            assertEquals(ShortLanding.BASE_UNREACHABLE, refused.cause(), "the cause is base_unreachable");
        }

        @ParameterizedTest(name = "{0} under {1}")
        @CsvSource({"REMOVAL, landing.files", "UNIT, landing.main", "SETUP, landing.pull-request"})
        @DisplayName("a closed lifecycle refuses the prepare lifecycle_closed and nothing is prepared")
        void lifecycleClosed(ShortLandingKind kind, String landing) {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            replay(git, epic);

            var outcome = ShortLanding.land(request(kind, landing), git, epic, () -> Decision.LIFECYCLE_CLOSED);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "a closed lifecycle refuses the landing");
            assertEquals("lifecycle_closed", refused.cause(), "the cause is lifecycle_closed");
        }

        @Test
        @DisplayName("a landing whose enrolment was read before a release ended is refused and prepares nothing")
        void aLandingBesideAReleaseThatEndsIsRefused() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            replay(git, epic);
            var gate = LifecycleGate.RELEASE;
            var before = CoreGenerators.projectEnrolments().next().toBuilder().releasedAt(null).build();
            var release = gate.startReleasing(before.projectId());

            // the read answers the copy from before the release, which ends while the read is made
            var outcome = ShortLanding.land(request(ShortLandingKind.SETUP, "landing.files"), git, epic,
                    () -> gate.decideLanding(before.projectId(), () -> {
                        release.close();
                        return before;
                    }));
            release.close();
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the landing is refused");
            assertEquals("lifecycle_closed", refused.cause(), "the cause is lifecycle_closed");
        }

        @Test
        @DisplayName("the lifecycle is read once per landing, and not for a change set refused before the prepare")
        void lifecycleReadAtThePrepare() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            var asked = new AtomicInteger();
            expect(git.prepare(EasyMock.anyObject(PrepareRequest.class))).andAnswer(() -> {
                assertEquals(1, asked.get(), "the gate answers before the port prepares");
                return gitResult(ShortLandingGitPort.Outcome.LEFT, null, null, null);
            });
            replay(git, epic);
            Supplier<Decision> gate = () -> {
                asked.incrementAndGet();
                return Decision.ADMITTED;
            };
            var empty = ShortLanding.Request.builder().kind(ShortLandingKind.SETUP).landing("landing.files")
                    .primaryCheckout(CHECKOUT).baseBranch("main").message(MESSAGE).setupPaths(List.of()).build();

            ShortLanding.land(empty, git, epic, gate);
            var askedForNothing = asked.get();
            ShortLanding.land(request(ShortLandingKind.SETUP, "landing.files"), git, epic, gate);
            verify(git, epic);

            assertAll("the reads of the lifecycle",
                    () -> assertEquals(0, askedForNothing, "an empty change set asks no gate"),
                    () -> assertEquals(1, asked.get(), "one landing asks the gate once"));
        }
    }
}
