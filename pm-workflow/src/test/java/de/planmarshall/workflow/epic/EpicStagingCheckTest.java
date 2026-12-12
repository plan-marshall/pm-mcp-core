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
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.workflow.epic.DeclaredSurface.Resolved;
import de.planmarshall.workflow.epic.EpicStagingCheck.Outcome;

/**
 * {@link EpicStagingCheck} compares a candidate row's surface with the surface of every other non-terminal row of the
 * epic (Model Work § Staging-Time Surface Disjointness, item 2). Two surfaces overlap in the tracked files both match
 * plus the untracked entries they share; an overlap is admitted only when the two rows are ordered through
 * {@code prerequisites}, one depending transitively on the other, and an unordered overlap is refused
 * {@code surface_overlap} naming the overlapping plans and paths. The population is exactly the other non-terminal rows
 * handed in: a terminal row, a row of another epic and the epic's own archive are never members (PM-WATCH-DISP-16).
 */
@DisplayName("Epic staging check")
class EpicStagingCheckTest {

    private static final String EPIC_DIR = "pm-workflow/src/main/java/de/planmarshall/workflow/epic";
    private static final String EPIC_TOKENS = EPIC_DIR + "/EpicTokens.java";
    private static final String EPIC_PACKAGE = EPIC_DIR + "/package-info.java";
    private static final String NEW_FILE = EPIC_DIR + "/NewFile.java";
    private static final String QUEUE_ROW = "pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java";
    private static final String POM = "pom.xml";

    private static WorkspaceView view() {
        return new WorkspaceView(
                Set.of(EPIC_TOKENS, EPIC_PACKAGE, QUEUE_ROW, POM),
                Map.of("pm-workflow", "pm-workflow", "pm-core", "pm-core"),
                Set.of(".marshall/local"));
    }

    private static EpicQueueRow row(String planId, Status status, List<String> prerequisites, String... paths) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(0)
                .status(status)
                .prerequisites(prerequisites)
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(paths), List.of()))
                .specSection("surface-check")
                .doneWhen("the row's declared surface is disjoint")
                .stagedAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH)
                .build();
    }

    private static DeclaredSurface surface(String... paths) {
        var resolution = DeclaredSurface.resolve(view(),
                new EpicQueueRow.DeclaredSurface(List.of(paths), List.of()));
        return assertInstanceOf(Resolved.class, resolution, "the fixture surface is declared").surface();
    }

    private static Outcome check(EpicQueueRow candidate, EpicQueueRow... population) {
        return EpicStagingCheck.check(candidate, List.of(population), view());
    }

    private static Outcome.Refused refused(Outcome outcome) {
        return assertInstanceOf(Outcome.Refused.class, outcome, "the staging check refuses");
    }

    @Nested
    @DisplayName("Overlap")
    class Overlap {

        @Test
        @DisplayName("an overlap in a tracked file is refused naming the plan and the path")
        void trackedFile() {
            var refused = refused(check(row("plan-a", Status.STAGED, List.of(), POM),
                    row("plan-b", Status.STAGED, List.of(), POM)));

            assertAll(
                    () -> assertEquals(EpicStagingCheck.SURFACE_OVERLAP, refused.refusal(),
                            "the refusal is surface_overlap"),
                    () -> assertEquals(List.of("plan-b"), refused.plans(), "the refusal names the other plan"),
                    () -> assertEquals(Set.of(POM), refused.paths(), "the refusal names the shared path"));
        }

        @Test
        @DisplayName("an overlap in a shared untracked entry is refused naming the path")
        void sharedUntracked() {
            var refused = refused(check(row("plan-a", Status.STAGED, List.of(), NEW_FILE),
                    row("plan-b", Status.STAGED, List.of(), NEW_FILE)));

            assertAll(
                    () -> assertEquals(Set.of(NEW_FILE), refused.paths(), "the refusal names the untracked path"),
                    () -> assertEquals(List.of("plan-b"), refused.plans(), "the refusal names the other plan"));
        }

        @Test
        @DisplayName("an untracked entry the other covers by its directory is an overlap")
        void untrackedCoveredByDirectory() {
            var refused = refused(check(row("plan-a", Status.STAGED, List.of(), NEW_FILE),
                    row("plan-b", Status.STAGED, List.of(), EPIC_DIR)));

            assertEquals(Set.of(NEW_FILE), refused.paths(), "the directory covers the untracked entry");
        }

        @Test
        @DisplayName("two disjoint surfaces are admitted")
        void none() {
            var outcome = check(row("plan-a", Status.STAGED, List.of(), POM),
                    row("plan-b", Status.STAGED, List.of(), QUEUE_ROW));

            assertInstanceOf(Outcome.Admitted.class, outcome, "disjoint surfaces are admitted");
        }

        @Test
        @DisplayName("the shared count is the size of the overlap")
        void sharedFileCount() {
            var count = EpicStagingCheck.sharedFileCount(
                    surface(POM, EPIC_TOKENS), surface(POM, QUEUE_ROW));

            assertEquals(1, count, "only the shared tracked file is counted");
        }
    }

    @Nested
    @DisplayName("Ordering")
    class Ordering {

        @Test
        @DisplayName("an unordered overlap is refused and names its recovery")
        void unordered() {
            var refused = refused(check(row("plan-a", Status.STAGED, List.of(), EPIC_TOKENS),
                    row("plan-b", Status.STAGED, List.of(), EPIC_TOKENS)));

            assertAll(
                    () -> assertEquals(List.of("plan-b"), refused.plans(), "the refusal names the other plan"),
                    () -> assertEquals(Set.of(EPIC_TOKENS), refused.paths(), "the refusal names the shared path"),
                    () -> assertTrue(refused.recovery().contains("re-cut"),
                            "the refusal names the recovery"));
        }

        @Test
        @DisplayName("an overlap ordered directly through prerequisites is admitted")
        void directlyOrdered() {
            var outcome = check(row("plan-a", Status.STAGED, List.of("plan-b"), EPIC_TOKENS),
                    row("plan-b", Status.STAGED, List.of(), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, outcome, "a direct ordering admits the overlap");
        }

        @Test
        @DisplayName("an overlap ordered transitively is admitted")
        void transitivelyOrdered() {
            var outcome = check(row("plan-a", Status.STAGED, List.of("plan-b"), EPIC_TOKENS),
                    row("plan-b", Status.STAGED, List.of("plan-c"), POM),
                    row("plan-c", Status.STAGED, List.of(), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, outcome, "a transitive ordering admits the overlap");
        }

        @Test
        @DisplayName("an overlap where the other row depends on the candidate is admitted")
        void otherWayOrdered() {
            var outcome = check(row("plan-a", Status.STAGED, List.of(), EPIC_TOKENS),
                    row("plan-b", Status.STAGED, List.of("plan-a"), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, outcome, "the reverse ordering admits the overlap");
        }
    }

    @Nested
    @DisplayName("Population")
    class Population {

        @Test
        @DisplayName("a terminal row of another epic is not a population member")
        void terminalRowNotMember() {
            var admitted = check(row("plan-a", Status.STAGED, List.of(), EPIC_TOKENS),
                    row("plan-b", Status.TRANSFERRED, List.of(), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, admitted, "a terminal row is never a member");
        }

        @Test
        @DisplayName("a live local row is a member and refuses the overlap")
        void liveRowIsMember() {
            var refused = refused(check(row("plan-a", Status.STAGED, List.of(), EPIC_TOKENS),
                    row("plan-b", Status.STAGED, List.of(), EPIC_TOKENS)));

            assertEquals(List.of("plan-b"), refused.plans(), "a live local row refuses the overlap");
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("an undeclarable candidate is refused surface_undeclared")
        void undeclarableCandidate() {
            var refused = refused(check(row("plan-a", Status.STAGED, List.of(), ".marshall/local/x.json")));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.paths().contains(".marshall/local/x.json"),
                            "the refusal names the offending entry"));
        }
    }
}
