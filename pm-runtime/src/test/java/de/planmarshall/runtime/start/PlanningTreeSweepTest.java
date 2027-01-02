/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.workspace.WorktreeRemovals;

/**
 * The step of the periodic sweep for the planning trees. The directory names {@code planning-<plan_id>} are the
 * contract of the directory layout, the reports that of the removal sweeps.
 */
@EnableGeneratorController
@DisplayName("Planning tree sweep")
class PlanningTreeSweepTest {

    @TempDir
    Path temp;

    private final List<AuditEvent> events = new ArrayList<>();
    private final List<Path> reported = new ArrayList<>();
    private final PlanWorktrees worktrees = createStrictMock(PlanWorktrees.class);
    private Instant now;
    private Path base;
    private Path root;
    private String projectId;
    private String planId;
    private PlanningTreeSweep sweep;

    @BeforeEach
    void create() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        base = Files.createDirectories(temp.toRealPath().resolve("base"));
        projectId = CoreGenerators.lowerCaseWords(3, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        var checkout = temp.toRealPath().resolve("checkout");
        root = Files.createDirectories(checkout.resolve(".marshall/local/worktrees"));
        try (var transaction = new FileLockManager(events::add).openTransaction()) {
            new ProjectStore(base, projectId).create(transaction, ProjectStoreIdentity.builder().projectId(projectId)
                    .projectRoot(checkout.toString()).displayName(projectId).createdAt(now).build());
        }
        events.clear();
        sweep = new PlanningTreeSweep(base, _ -> worktrees, new WorktreeRemovals(List.of(reported::add)), events::add,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private String tree(String plan) throws IOException {
        var name = "planning-" + plan;
        Files.createDirectories(root.resolve(name));
        return name;
    }

    private void plan(String plan, @Nullable PlanOutcome outcome, @Nullable String worktree) throws IOException {
        var scope = JournalScope.plan(base, projectId, plan);
        Files.createDirectories(new WorkflowStatusStore(scope).store().getParent());
        Files.write(new WorkflowStatusStore(scope).store(), WorkflowStatusCodec.write(WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN).scopeId(plan)
                .phase(outcome == null ? "phase-3-outline" : outcome.kind().phase()).state("outline.author")
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).createdAt(now)
                .phaseEnteredAt(now).updatedAt(now).retained(Map.of()).outcome(outcome).worktreePath(worktree)
                .build()));
    }

    private RecoveryStep.Outcome run() {
        replay(worktrees);
        var outcome = sweep.run(projectId, now);
        verify(worktrees);
        return outcome;
    }

    @Test
    @DisplayName("removes the tree of a plan that ended, has its worktree or is gone, each with an audit record")
    void removesWhatNoPlanReads() throws Exception {
        var ended = tree("a-" + planId);
        plan("a-" + planId, PlanOutcome.CANCELLED, null);
        var working = tree("b-" + planId);
        plan("b-" + planId, null, root.resolve("b-" + planId).toString());
        var gone = tree("c-" + planId);
        for (var name : List.of(ended, working, gone)) {
            expect(worktrees.discardDetached(name)).andReturn(new Outcome.Done<>(true));
        }

        var listed = sweep.list(projectId, now);
        var outcome = run();

        assertAll(
                () -> assertEquals(new RecoveryStep.Outcome.Done("removed 3 planning trees: "
                        + String.join(", ", ended, working, gone)), outcome, "the three trees are removed"),
                () -> assertEquals(List.of(ended, working, gone),
                        listed.stream().map(ResidueLister.Candidate::id).toList(), "the listing names the same trees"),
                () -> assertEquals(List.of(ended, working, gone),
                        events.stream().map(event -> event.details().get("id")).toList(), "each removal is recorded"),
                () -> assertEquals(Stream.of(ended, working, gone).map(root::resolve).toList(), reported,
                        "a listener is told each removed tree"),
                () -> assertEquals(3, listed.stream().map(ResidueLister.Candidate::evidence).distinct().count(),
                        "each removal names its evidence"));
    }

    @Test
    @DisplayName("keeps the tree of a live plan without a worktree, of a plan it cannot read, and what is no such tree")
    void keepsWhatIsRead() throws Exception {
        tree(planId);
        plan(planId, null, null);
        tree("torn-" + planId);
        plan("torn-" + planId, PlanOutcome.CANCELLED, null);
        Files.writeString(new WorkflowStatusStore(JournalScope.plan(base, projectId, "torn-" + planId)).store(), "{");
        tree("new-" + planId);
        Files.createDirectories(JournalScope.plan(base, projectId, "new-" + planId).pathBase());
        // a plan whose own id begins with the prefix, and a name that is no plan id
        var namesake = tree("own-" + planId);
        plan(namesake, null, root.resolve(namesake).toString());
        tree("Upper");
        Files.createDirectories(root.resolve("baseline-" + planId));

        var outcome = run();

        assertAll(
                () -> assertEquals(new RecoveryStep.Outcome.Done("all_kept"), outcome, "every tree of the plans is kept"),
                () -> assertTrue(events.isEmpty(), "nothing is recorded as removed"),
                () -> assertTrue(reported.isEmpty(), "a listener is told no kept tree"));
    }

    @Test
    @DisplayName("a listener is told a removed tree also when its audit record cannot be written")
    void auditFails() throws Exception {
        var gone = tree(planId);
        expect(worktrees.discardDetached(gone)).andReturn(new Outcome.Done<>(true));
        replay(worktrees);
        var unwritable = new PlanningTreeSweep(base, _ -> worktrees, new WorktreeRemovals(List.of(reported::add)),
                _ -> {
                    throw new UncheckedIOException(new IOException(planId));
                }, Clock.fixed(now, ZoneOffset.UTC));

        assertThrows(UncheckedIOException.class, () -> unwritable.run(projectId, now), "the step says that it failed");

        assertEquals(List.of(root.resolve(gone)), reported, "what served the tree ends with it");
    }

    @Test
    @DisplayName("a tree the port refuses is named and not recorded, and the others are removed all the same")
    void refusedTree() throws Exception {
        var reason = Generators.letterStrings(4, 12).next();
        var refused = tree("a-" + planId);
        var foreign = tree("b-" + planId);
        var removed = tree("c-" + planId);
        expect(worktrees.discardDetached(refused)).andReturn(new Outcome.Failed<>(reason));
        expect(worktrees.discardDetached(foreign)).andReturn(new Outcome.Done<>(false));
        expect(worktrees.discardDetached(removed)).andReturn(new Outcome.Done<>(true));

        var failed = assertInstanceOf(RecoveryStep.Outcome.Failed.class, run(), "a refused tree fails the step");

        assertAll(
                () -> assertEquals("removed 1 planning trees; not removed: %s (%s), %s (no worktree of git)"
                        .formatted(refused, reason, foreign), failed.reason(), "the reason names what stays"),
                () -> assertEquals(List.of(removed), events.stream().map(event -> event.details().get("id")).toList(),
                        "the removed tree alone is recorded"),
                () -> assertEquals(List.of(root.resolve(removed)), reported, "a listener is told that one alone"));
    }

    @Test
    @DisplayName("an empty directory, a missing one, a linked one and a project without a store have nothing to remove")
    void nothingThere() throws Exception {
        var empty = sweep.run(projectId, now);
        Files.delete(root);
        var absent = sweep.run(projectId, now);
        var elsewhere = Files.createDirectories(temp.resolve("elsewhere"));
        Files.createDirectories(elsewhere.resolve("planning-" + planId));
        Files.createSymbolicLink(root, elsewhere);
        var linked = sweep.run(projectId, now);

        assertAll(
                () -> assertEquals(new RecoveryStep.Outcome.Done("nothing_listed"), empty, "no planning tree is there"),
                () -> assertEquals(new RecoveryStep.Outcome.Done("root_absent"), absent, "no directory is there"),
                () -> assertEquals(new RecoveryStep.Outcome.Done("root_absent"), linked, "a link is not followed"),
                () -> assertEquals(List.of(), sweep.list("other-" + projectId, now), "an unknown project has none"));
    }
}
