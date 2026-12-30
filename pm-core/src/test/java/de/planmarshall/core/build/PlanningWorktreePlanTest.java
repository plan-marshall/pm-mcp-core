/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.PlanningWorktreePlan.Action;
import de.planmarshall.core.build.PlanningWorktreePlan.Decision;
import de.planmarshall.core.build.PlanningWorktreePlan.Need;
import de.planmarshall.core.build.PlanningWorktreePlan.Observed;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.DetachedWorktree;
import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * The decision about the planning tree of a plan and its execution over the worktree port. The directory name
 * {@code planning-<plan_id>} is the contract of the directory layout.
 */
@EnableGeneratorController
@DisplayName("Planning tree")
class PlanningWorktreePlanTest {

    private String planId;
    private String mainSha;
    private String elsewhere;

    @BeforeEach
    void create() {
        planId = "plan-" + Generators.letterStrings(3, 12).next().toLowerCase();
        // two commits that differ in their first digit
        mainSha = "a" + Generators.strings("0123456789abcdef", 39, 39).next();
        elsewhere = "b" + mainSha.substring(1);
    }

    @Nested
    @DisplayName("the decision")
    class TheDecision {

        private Action decide(Need need, Observed observed) {
            return PlanningWorktreePlan.decide(planId, mainSha, need, observed).action();
        }

        @Test
        @DisplayName("creates the tree at the base, reuses it while clean and there, and replaces it otherwise")
        void whilePlanning() {
            assertAll(
                    () -> assertEquals(new Decision(Action.CREATE, ".marshall/local/worktrees/planning-" + planId),
                            PlanningWorktreePlan.decide(planId, mainSha, Need.PLANNING, null),
                            "no tree is there: it is created"),
                    () -> assertEquals(Action.REUSE, decide(Need.PLANNING, new Observed(mainSha, true)),
                            "a clean tree at the base is read"),
                    () -> assertEquals(Action.REPLACE, decide(Need.PLANNING, new Observed(mainSha, false)),
                            "a dirty tree is never read"),
                    () -> assertEquals(Action.REPLACE, decide(Need.PLANNING, new Observed(elsewhere, true)),
                            "a tree at another commit is never read"),
                    () -> assertEquals(Action.REPLACE, decide(Need.PLANNING, new Observed(null, true)),
                            "a tree without a commit is never read"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = Need.class, names = "PLANNING", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("a plan that reads another tree gets none, and one that is there is removed")
        void otherPlans(Need need) {
            assertAll(
                    () -> assertEquals(Action.NONE, decide(need, null), "the plan gets no planning tree"),
                    () -> assertEquals(Action.REMOVE, decide(need, new Observed(mainSha, true)),
                            "a tree that is there is let go"));
        }

        @Test
        @DisplayName("refuses what is no commit and no plan id")
        void refusals() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> PlanningWorktreePlan.decide(planId, "main", Need.PLANNING, null),
                            "a branch name is no commit"),
                    () -> assertThrows(IllegalArgumentException.class, () -> PlanningWorktreePlan.name("../" + planId),
                            "a path is no plan id"));
        }

        @Test
        @DisplayName("names the plan of a directory, and none for every other name")
        void planOfADirectory() {
            assertAll(
                    () -> assertEquals(Optional.of(planId), PlanningWorktreePlan.planOf("planning-" + planId),
                            "the name leads back to the plan"),
                    () -> assertEquals(Optional.empty(), PlanningWorktreePlan.planOf(planId),
                            "a plan worktree is no planning tree"),
                    () -> assertEquals(Optional.empty(), PlanningWorktreePlan.planOf("planning-"),
                            "the prefix alone names no plan"));
        }
    }

    @Nested
    @DisplayName("over the worktree port")
    class OverThePort {

        private final PlanWorktrees worktrees = createStrictMock(PlanWorktrees.class);
        private String name;
        private String path;
        private String reason;
        private JournalScope plan;

        @TempDir
        Path base;

        @BeforeEach
        void createNames() {
            plan = JournalScope.plan(base, "project-" + planId, planId);
            name = "planning-" + planId;
            path = "/" + Generators.letterStrings(4, 12).next();
            reason = Generators.letterStrings(4, 12).next();
        }

        private Outcome<Optional<String>> ready(Need need) {
            replay(worktrees);
            var outcome = PlanningWorktrees.ready(plan, mainSha, need, worktrees);
            verify(worktrees);
            return outcome;
        }

        private void found(String commit, boolean clean) {
            expect(worktrees.detached(name))
                    .andReturn(new Outcome.Done<>(Optional.of(new DetachedWorktree(path, commit, clean))));
        }

        @Test
        @DisplayName("creates the first tree detached at the base and answers its path")
        void creates() {
            expect(worktrees.detached(name)).andReturn(new Outcome.Done<>(Optional.empty()));
            expect(worktrees.detachedAt(name, mainSha)).andReturn(new Outcome.Done<>(path));

            assertEquals(Optional.of(Optional.of(path)), ready(Need.PLANNING).done(), "the new tree is answered");
        }

        @Test
        @DisplayName("reads a clean tree again without touching it")
        void reuses() {
            found(mainSha, true);

            assertEquals(Optional.of(Optional.of(path)), ready(Need.PLANNING).done(), "the tree is read again");
        }

        @ParameterizedTest(name = "at the base: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("discards a dirty tree and one that stands elsewhere before it creates a new one")
        void replaces(boolean atBase) {
            found(atBase ? mainSha : elsewhere, !atBase);
            expect(worktrees.discardDetached(name)).andReturn(new Outcome.Done<>(true));
            expect(worktrees.detachedAt(name, mainSha)).andReturn(new Outcome.Done<>(path));

            assertEquals(Optional.of(Optional.of(path)), ready(Need.PLANNING).done(), "the new tree is answered");
        }

        @Test
        @DisplayName("lets the tree of a plan with its own worktree go and names no tree to read")
        void removes() {
            found(mainSha, true);
            expect(worktrees.discardDetached(name)).andReturn(new Outcome.Done<>(true));

            assertEquals(Optional.of(Optional.empty()), ready(Need.HAS_WORKTREE).done(), "no planning tree is read");
        }

        @Test
        @DisplayName("a plan whose change exists already gets no tree")
        void none() {
            expect(worktrees.detached(name)).andReturn(new Outcome.Done<>(Optional.empty()));

            assertEquals(Optional.of(Optional.empty()), ready(Need.CHANGE_EXISTS).done(), "nothing is created for the plan");
        }

        private void namesake(byte[] status) throws IOException {
            var store = new WorkflowStatusStore(plan.ofPlan(name)).store();
            Files.createDirectories(store.getParent());
            Files.write(store, status);
        }

        private byte[] statusWith(String worktree) {
            var at = Instant.parse("2026-12-29T10:00:00Z");
            return WorkflowStatusCodec.write(WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(name)
                    .phase("phase-5-execute").state("execute.implement").callStack(List.of()).policyCounters(Map.of())
                    .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                    .activeTasks(Map.of()).createdAt(at).phaseEnteredAt(at).updatedAt(at).retained(Map.of())
                    .worktreePath(worktree).build());
        }

        @ParameterizedTest(name = "the record of the plan ''planning-<id>'' holds {0}")
        @ValueSource(strings = {"its worktree", "no path", "no document"})
        @DisplayName("never touches the worktree of a plan whose id is the name of the planning tree")
        void namesakes(String content) throws Exception {
            namesake(switch (content) {
                case "its worktree" -> statusWith("/project/.marshall/local/worktrees/" + name);
                case "no path" -> statusWith("/project/\0" + name);
                default -> new byte[]{'{'};
            });

            assertAll(
                    () -> assertEquals(new Outcome.Failed<>("worktree_of_a_plan"), ready(Need.PLANNING),
                            "a plan that would read the tree is refused"),
                    () -> assertEquals(new Outcome.Done<>(Optional.empty()),
                            PlanningWorktrees.ready(plan, mainSha, Need.ENDED, worktrees),
                            "an ended plan has no tree"));
        }

        @Test
        @DisplayName("a namesake with its worktree elsewhere does not hold the planning tree")
        void namesakeElsewhere() throws Exception {
            namesake(statusWith("/project/.marshall/local/worktrees/other"));
            found(mainSha, true);

            assertEquals(Optional.of(Optional.of(path)), ready(Need.PLANNING).done(), "the planning tree is read");
        }

        @ParameterizedTest(name = "failing step {0}")
        @ValueSource(strings = {"detached", "create", "replace", "remove"})
        @DisplayName("a failure of git is the outcome, and a dirty tree that stays is never read")
        void failures(String step) {
            switch (step) {
                case "detached" -> expect(worktrees.detached(name)).andReturn(new Outcome.Failed<>(reason));
                case "create" -> {
                    expect(worktrees.detached(name)).andReturn(new Outcome.Done<>(Optional.empty()));
                    expect(worktrees.detachedAt(name, mainSha)).andReturn(new Outcome.Failed<>(reason));
                }
                default -> {
                    found(mainSha, false);
                    expect(worktrees.discardDetached(name)).andReturn(new Outcome.Failed<>(reason));
                }
            }

            var outcome = ready("remove".equals(step) ? Need.ENDED : Need.PLANNING);

            assertAll(
                    () -> assertEquals(new Outcome.Failed<Optional<String>>(reason), outcome, "git's reason is kept"),
                    () -> assertTrue(outcome.done().isEmpty(), "no tree is named to be read"));
        }
    }
}
