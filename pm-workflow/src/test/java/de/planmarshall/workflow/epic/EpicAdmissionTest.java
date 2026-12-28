/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicSpec.ClaimSectionState;
import de.planmarshall.workflow.epic.EpicLaunchability.Facts;
import de.planmarshall.workflow.epic.EpicLaunchability.LandingState;
import de.planmarshall.workflow.epic.EpicLaunchability.WaitReason;

/**
 * {@link EpicLaunchability} and {@link EpicAdmission} decide the launchable set, derive the wait reasons on read and
 * admit in position order with the overlap limit (Model Work § Server-Started Plans).
 */
@EnableGeneratorController
@DisplayName("Epic launchability and admission")
class EpicAdmissionTest {

    private static final Instant AT = Instant.parse("2026-12-14T09:00:00Z");

    private static String planId(String marker) {
        return marker + Generators.integers(1_000, 999_999).next();
    }

    private static EpicQueueRow row(String planId, int position, EpicQueueRow.Status status, List<String> prereqs,
            EpicQueueRow.DeclaredSurface surface) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(position)
                .status(status)
                .prerequisites(prereqs)
                .declaredSurface(surface)
                .specSection("surface-check")
                .doneWhen("the row reaches its launchable end")
                .stagedAt(AT)
                .updatedAt(AT)
                .build();
    }

    private static EpicQueueRow staged(String planId, int position, List<String> prereqs, List<String> paths) {
        return row(planId, position, EpicQueueRow.Status.STAGED, prereqs,
                new EpicQueueRow.DeclaredSurface(paths, List.of()));
    }

    private static Facts emptyFacts() {
        return new Facts(Map.of(), Map.of(), Set.of(), Set.of());
    }

    @Nested
    @DisplayName("Launchability")
    class Launchability {

        @Test
        @DisplayName("a staged row with shipped prerequisites and recorded landings is launchable")
        void launchablePositive() {
            var prereq = planId("prereq");
            var candidate = staged(planId("cand"), 1, List.of(prereq), List.of("a.java"));
            var prereqRow = row(prereq, 0, EpicQueueRow.Status.MERGED, List.of(),
                    new EpicQueueRow.DeclaredSurface(List.of("p.java"), List.of()));
            var facts = Facts.builder()
                    .landings(Map.of(prereq, new LandingState(true, true, true)))
                    .build();

            var verdict = EpicLaunchability.evaluate(candidate,
                    Map.of(candidate.planId(), candidate, prereq, prereqRow), facts);

            assertInstanceOf(EpicLaunchability.Launchable.class, verdict, "the row should be launchable");
        }

        @Test
        @DisplayName("a row with no prerequisite edge ignores an unanalysed landing")
        void unrelatedLandingDoesNotHold() {
            var candidate = staged(planId("solo"), 1, List.of(), List.of("a.java"));
            var facts = Facts.builder().landings(Map.of(planId("other"),
                    new LandingState(true, false, false))).build();

            var verdict = EpicLaunchability.evaluate(candidate, Map.of(candidate.planId(), candidate), facts);

            assertInstanceOf(EpicLaunchability.Launchable.class, verdict, "an unrelated landing holds nothing");
        }

        @Test
        @DisplayName("a row whose prerequisite is handed_back waits dependency, with a recorded landing as well")
        void handedBackPrerequisiteIsNotShipped() {
            var prereq = planId("prereq");
            var candidate = staged(planId("cand"), 1, List.of(prereq), List.of("a.java"));
            var handedBack = row(prereq, 0, EpicQueueRow.Status.HANDED_BACK, List.of(),
                    new EpicQueueRow.DeclaredSurface(List.of("p.java"), List.of()));
            var facts = Facts.builder().landings(Map.of(prereq, new LandingState(true, true, true))).build();

            var verdict = EpicLaunchability.evaluate(candidate,
                    Map.of(candidate.planId(), candidate, prereq, handedBack), facts);

            assertEquals(new EpicLaunchability.Waiting(WaitReason.DEPENDENCY, prereq, "prerequisite_not_shipped"),
                    verdict, "a handed-back prerequisite is not shipped");
        }

        @Test
        @DisplayName("each negative refuses with its derived wait reason")
        void eachNegative() {
            var prereq = planId("prereq");
            var candidate = staged(planId("cand"), 1, List.of(prereq), List.of("a.java"));
            var shipped = row(prereq, 0, EpicQueueRow.Status.MERGED, List.of(),
                    new EpicQueueRow.DeclaredSurface(List.of("p.java"), List.of()));
            var notShipped = row(prereq, 0, EpicQueueRow.Status.RUNNING, List.of(),
                    new EpicQueueRow.DeclaredSurface(List.of("p.java"), List.of()));
            var heldRow = candidate.withHeld(new EpicQueueRow.Held("operator", AT), AT);
            var lockCandidate = staged(planId("lock-"), 1, List.of(), List.of("a.java"));

            assertAll("the negatives",
                    () -> assertEquals(new EpicLaunchability.Waiting(WaitReason.DEPENDENCY, prereq,
                                    "prerequisite_not_shipped"), EpicLaunchability.evaluate(candidate,
                                    Map.of(candidate.planId(), candidate, prereq, notShipped), emptyFacts()),
                            "a prerequisite not shipped waits dependency"),
                    () -> assertEquals(new EpicLaunchability.Waiting(WaitReason.DEPENDENCY, prereq,
                                    "landing_unrecorded"), EpicLaunchability.evaluate(candidate,
                                    Map.of(candidate.planId(), candidate, prereq, shipped), emptyFacts()),
                            "an unrecorded landing waits dependency"),
                    () -> assertEquals(new EpicLaunchability.Waiting(WaitReason.DEPENDENCY, prereq,
                                    "landing_unanalyzed"), EpicLaunchability.evaluate(candidate,
                                    Map.of(candidate.planId(), candidate, prereq, shipped),
                                    Facts.builder().landings(Map.of(prereq, new LandingState(true, false, true)))
                                            .build()),
                            "an unanalysed landing waits dependency"),
                    () -> assertEquals(new EpicLaunchability.Waiting(WaitReason.DEPENDENCY, prereq,
                                    "recut_pending"), EpicLaunchability.evaluate(candidate,
                                    Map.of(candidate.planId(), candidate, prereq, shipped),
                                    Facts.builder().landings(Map.of(prereq, new LandingState(true, true, false)))
                                            .build()),
                            "a pending re-cut waits dependency"),
                    () -> assertEquals(new EpicLaunchability.Waiting(WaitReason.HELD, null,
                                    EpicLaunchability.CLAIM_SECTION_UNREADABLE), EpicLaunchability.evaluate(candidate,
                                    Map.of(candidate.planId(), candidate),
                                    Facts.builder().claimSections(Map.of(candidate.planId(),
                                            ClaimSectionState.UNREADABLE)).build()),
                            "an unreadable section waits held"),
                    () -> assertEquals(new EpicLaunchability.Waiting(WaitReason.HELD, null, "operator"),
                            EpicLaunchability.evaluate(heldRow, Map.of(heldRow.planId(), heldRow), emptyFacts()),
                            "a held row waits naming its reason"),
                    () -> assertEquals(new EpicLaunchability.Waiting(WaitReason.LOCK, lockCandidate.planId(),
                                    "lock_held"), EpicLaunchability.evaluate(lockCandidate,
                                    Map.of(lockCandidate.planId(), lockCandidate),
                                    Facts.builder().lockedPlanIds(Set.of(lockCandidate.planId())).build()),
                            "a held lock waits lock"));
        }
    }

    @Nested
    @DisplayName("Admission")
    class Admission {

        @Test
        @DisplayName("a row a running plan relies on is admitted beside it, an unordered row on that surface waits")
        void prerequisiteOfARunningPlanIsAdmitted() {
            var followUp = staged(planId("follow"), 1, List.of(), List.of("shared.java"));
            var source = row(planId("run"), 0, EpicQueueRow.Status.RUNNING, List.of(followUp.planId()),
                    new EpicQueueRow.DeclaredSurface(List.of("shared.java"), List.of()));
            var unordered = staged(planId("solo"), 2, List.of(), List.of("shared.java"));

            var decision = EpicAdmission.admit(EpicAdmission.Request.builder().rows(List.of(source, followUp, unordered))
                    .settings(new EpicSettings(4, true, 0)).launchFacts(emptyFacts())
                    .footprints(Map.of(source.planId(), EpicAdmission.Footprint.resolved(Set.of("shared.java"))))
                    .build());

            assertAll("the admission beside the running source",
                    () -> assertEquals(List.of(new EpicAdmission.Admitted(followUp.planId(), 1)),
                            decision.admitted(), "the row the source waits for is admitted"),
                    () -> assertEquals(List.of(unordered.planId()), decision.waiting().stream()
                            .map(EpicAdmission.Waiting::planId).toList(), "the unordered row waits"));
        }

        @Test
        @DisplayName("a row over overlap_max_files waits overlap naming the running plan")
        void overlapWaitsAndEnds() {
            var running = row(planId("run"), 0, EpicQueueRow.Status.RUNNING, List.of(),
                    new EpicQueueRow.DeclaredSurface(List.of("shared.java"), List.of()));
            var candidate = staged(planId("cand"), 1, List.of(), List.of("shared.java"));
            var settings = new EpicSettings(2, true, 0);
            var request = EpicAdmission.Request.builder()
                    .rows(List.of(running, candidate))
                    .settings(settings)
                    .launchFacts(emptyFacts())
                    .declaredSurfaces(Map.of(running.planId(), Set.of("shared.java"),
                            candidate.planId(), Set.of("shared.java")))
                    .footprints(Map.of(running.planId(), EpicAdmission.Footprint.resolved(Set.of("shared.java"))))
                    .build();

            var decision = EpicAdmission.admit(request);

            assertAll("the overlap wait",
                    () -> assertTrue(decision.admitted().isEmpty(), "no row is admitted beside the overlap"),
                    () -> assertEquals(1, decision.waiting().size(), "the candidate is reported waiting"),
                    () -> assertEquals(WaitReason.OVERLAP, decision.waiting().getFirst().reason(),
                            "the wait reason is overlap"),
                    () -> assertEquals(running.planId(), decision.waiting().getFirst().namedPlanId(),
                            "the wait names the running plan"));

            var ended = running.withStatus(EpicQueueRow.Status.MERGED, AT);
            var afterEnd = EpicAdmission.Request.builder()
                    .rows(List.of(ended, candidate))
                    .settings(settings)
                    .launchFacts(emptyFacts())
                    .declaredSurfaces(request.declaredSurfaces())
                    .build();
            var admitted = EpicAdmission.admit(afterEnd);
            assertEquals(candidate.planId(), admitted.admitted().getFirst().planId(),
                    "the row is admitted once the overlapping plan ended");
        }

        @Test
        @DisplayName("an admitted row counts as running for the rows after it in the same pass")
        void admittedRowCountsAsRunning() {
            var shared = planId("shared") + ".java";
            var first = staged(planId("first"), 0, List.of(), List.of(shared));
            var second = staged(planId("second"), 1, List.of(), List.of(shared));
            var apart = staged(planId("apart"), 2, List.of(), List.of(planId("apart") + ".java"));
            var request = EpicAdmission.Request.builder()
                    .rows(List.of(first, second, apart))
                    .settings(new EpicSettings(3, true, 0))
                    .launchFacts(emptyFacts())
                    .build();

            var decision = EpicAdmission.admit(request);

            assertAll("two rows on the same files in one pass",
                    () -> assertEquals(List.of(first.planId(), apart.planId()),
                            decision.admitted().stream().map(EpicAdmission.Admitted::planId).toList(),
                            "the first and the disjoint row are admitted"),
                    () -> assertEquals(List.of(new EpicAdmission.Waiting(second.planId(), WaitReason.OVERLAP,
                                    first.planId(), "overlap_over_limit")), decision.waiting(),
                            "the second waits overlap naming the first"));
        }

        @Test
        @DisplayName("an unresolved footprint falls back to the declared surface, a resolved one does not")
        void unresolvedFootprintFallback() {
            var running = row(planId("run"), 0, EpicQueueRow.Status.RUNNING, List.of(),
                    new EpicQueueRow.DeclaredSurface(List.of("shared.java"), List.of()));
            var candidate = staged(planId("cand"), 1, List.of(), List.of("shared.java"));
            var surfaces = Map.of(running.planId(), Set.of("shared.java"),
                    candidate.planId(), Set.of("shared.java"));

            var unresolved = EpicAdmission.admit(EpicAdmission.Request.builder()
                    .rows(List.of(running, candidate)).settings(new EpicSettings(2, true, 0))
                    .launchFacts(emptyFacts()).declaredSurfaces(surfaces)
                    .footprints(Map.of(running.planId(), EpicAdmission.Footprint.unresolvedFootprint())).build());
            var resolved = EpicAdmission.admit(EpicAdmission.Request.builder()
                    .rows(List.of(running, candidate)).settings(new EpicSettings(2, true, 0))
                    .launchFacts(emptyFacts()).declaredSurfaces(surfaces)
                    .footprints(Map.of(running.planId(),
                            EpicAdmission.Footprint.resolved(Set.of("other.java")))).build());

            assertAll("the footprint fallback",
                    () -> assertEquals(WaitReason.OVERLAP, unresolved.waiting().getFirst().reason(),
                            "the unresolved footprint compares the declared surface"),
                    () -> assertEquals(candidate.planId(), resolved.admitted().getFirst().planId(),
                            "the resolved footprint is compared as it is"));
        }

        @Test
        @DisplayName("duplicate positions are tolerated, reported and ordered by plan_id")
        void duplicatePositionsOrderedByPlanId() {
            var first = staged(planId("second"), 1, List.of(), List.of("a.java"));
            var second = staged(planId("first"), 1, List.of(), List.of("b.java"));
            var decision = EpicAdmission.admit(EpicAdmission.Request.builder()
                    .rows(List.of(first, second))
                    .duplicatePositions(List.of(1))
                    .settings(new EpicSettings(2, true, 0))
                    .launchFacts(emptyFacts()).build());

            assertAll("the tied rows",
                    () -> assertEquals(2, decision.admitted().size(), "both rows are admitted"),
                    () -> assertEquals(second.planId(), decision.admitted().get(0).planId(),
                            "the tie is broken by plan_id ascending"),
                    () -> assertEquals(first.planId(), decision.admitted().get(1).planId(),
                            "the second tied row follows"),
                    () -> assertEquals(List.of(1), decision.duplicatePositions(),
                            "the duplicate position is reported"));
        }

        private static EpicQueueRow counting(String marker, int position, EpicQueueRow.Status status,
                List<String> prereqs) {
            return row(planId(marker), position, status, prereqs,
                    new EpicQueueRow.DeclaredSurface(List.of(marker + ".java"), List.of()));
        }

        @Test
        @DisplayName("at a scope of 1 the follow-up a running source waits for is admitted before a row ahead of it")
        void followUpOfARunningSourceGetsItsPlace() {
            var followUp = staged(planId("follow"), 9, List.of(), List.of("follow.java"));
            var source = counting("source", 0, EpicQueueRow.Status.RUNNING, List.of(followUp.planId()));
            var other = staged(planId("other"), 1, List.of(), List.of("other.java"));

            var decision = EpicAdmission.admit(EpicAdmission.Request.builder().rows(List.of(source, other, followUp))
                    .settings(new EpicSettings(1, true, 0)).launchFacts(emptyFacts()).build());

            assertAll("the admission of the follow-up",
                    () -> assertEquals(List.of(new EpicAdmission.Admitted(followUp.planId(), 9)),
                            decision.admitted(), "only the follow-up is admitted"),
                    () -> assertEquals(List.of(new EpicAdmission.Waiting(other.planId(), WaitReason.SCOPE, null,
                            "scope_full")), decision.waiting(), "the other row waits for scope"));
        }

        @Test
        @DisplayName("a source that relies on the follow-up through another row does not count for it either")
        void followUpThroughAnotherRowGetsItsPlace() {
            var followUp = staged(planId("follow"), 9, List.of(), List.of("follow.java"));
            var between = staged(planId("between"), 8, List.of(followUp.planId()), List.of("between.java"));
            var source = counting("source", 0, EpicQueueRow.Status.RUNNING, List.of(between.planId()));

            var decision = EpicAdmission.admit(EpicAdmission.Request.builder()
                    .rows(List.of(source, between, followUp)).settings(new EpicSettings(1, true, 0))
                    .launchFacts(emptyFacts()).build());

            assertEquals(List.of(followUp.planId()), decision.admitted().stream()
                    .map(EpicAdmission.Admitted::planId).toList(), "the follow-up of the chain is admitted");
        }

        @Test
        @DisplayName("of two follow-ups of one source at a scope of 1 the second waits for scope behind the first")
        void secondFollowUpOfOneSourceWaits() {
            var first = staged(planId("first"), 8, List.of(), List.of("first.java"));
            var second = staged(planId("second"), 9, List.of(), List.of("second.java"));
            var source = counting("source", 0, EpicQueueRow.Status.RUNNING,
                    List.of(first.planId(), second.planId()));

            var decision = EpicAdmission.admit(EpicAdmission.Request.builder().rows(List.of(source, first, second))
                    .settings(new EpicSettings(1, true, 0)).launchFacts(emptyFacts()).build());

            assertAll("the two follow-ups of one source",
                    () -> assertEquals(List.of(new EpicAdmission.Admitted(first.planId(), 8)), decision.admitted(),
                            "only the first follow-up is admitted"),
                    () -> assertEquals(List.of(new EpicAdmission.Waiting(second.planId(), WaitReason.SCOPE, null,
                            "scope_full")), decision.waiting(), "the second follow-up waits for scope"));
        }

        @Test
        @DisplayName("with the follow-up running, the other row waits for scope")
        void otherRowWaitsWhileTheFollowUpRuns() {
            var followUp = counting("follow", 9, EpicQueueRow.Status.RUNNING, List.of());
            var source = counting("source", 0, EpicQueueRow.Status.RUNNING, List.of(followUp.planId()));
            var other = staged(planId("other"), 1, List.of(), List.of("other.java"));

            var decision = EpicAdmission.admit(EpicAdmission.Request.builder().rows(List.of(source, other, followUp))
                    .settings(new EpicSettings(1, true, 0)).launchFacts(emptyFacts()).build());

            assertAll("the scope beside the running follow-up",
                    () -> assertTrue(decision.admitted().isEmpty(), "nothing is admitted over the scope"),
                    () -> assertEquals(WaitReason.SCOPE, decision.waiting().getFirst().reason(),
                            "the other row waits for scope"));
        }

        static List<EpicQueueRow.Status> countedStatuses() {
            return Arrays.stream(EpicQueueRow.Status.values())
                    .filter(EpicQueueRow.Status::countsTowardParallelizationScope).toList();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("countedStatuses")
        @DisplayName("a counted row that relies on no candidate still fills the scope (a control)")
        void rowThatReliesOnNoCandidateFillsTheScope(EpicQueueRow.Status status) {
            var unrelated = counting("busy", 0, status, List.of());
            var candidate = staged(planId("cand"), 1, List.of(), List.of("c.java"));

            var decision = EpicAdmission.admit(EpicAdmission.Request.builder().rows(List.of(unrelated, candidate))
                    .settings(new EpicSettings(1, true, 0)).launchFacts(emptyFacts()).build());

            assertAll("the scope count",
                    () -> assertTrue(decision.admitted().isEmpty(), "the counted row fills the scope"),
                    () -> assertEquals(WaitReason.SCOPE, decision.waiting().getFirst().reason(),
                            "the candidate waits for scope"));
        }

        @Test
        @DisplayName("a paused row counts toward the parallelization scope")
        void pausedRowCountsTowardScope() {
            var paused = row(planId("paused"), 0, EpicQueueRow.Status.PAUSED, List.of(),
                    new EpicQueueRow.DeclaredSurface(List.of("p.java"), List.of()));
            var candidate = staged(planId("cand"), 1, List.of(), List.of("c.java"));
            var decision = EpicAdmission.admit(EpicAdmission.Request.builder()
                    .rows(List.of(paused, candidate)).settings(new EpicSettings(1, true, 0))
                    .launchFacts(emptyFacts()).build());

            assertAll("the scope count",
                    () -> assertTrue(decision.admitted().isEmpty(), "the paused row fills the scope"),
                    () -> assertEquals(WaitReason.SCOPE, decision.waiting().getFirst().reason(),
                            "the candidate waits for scope"));
        }
    }
}
