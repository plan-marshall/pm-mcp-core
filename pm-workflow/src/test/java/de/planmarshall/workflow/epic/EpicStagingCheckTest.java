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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.workflow.epic.DeclaredSurface.Resolved;
import de.planmarshall.workflow.epic.EpicStagingCheck.Outcome;

/**
 * {@link EpicStagingCheck} compares a candidate row's surface with the surface of every other non-terminal row of the
 * epic that it does not skip as ordered (Model Work § Staging-Time Surface Disjointness, item 2). Two surfaces overlap
 * in the tracked files both match plus the untracked entries they share; an overlap is admitted only when the two rows
 * are ordered through {@code prerequisites}, one depending transitively on the other, and an unordered overlap is
 * refused {@code surface_overlap} naming the overlapping plans and paths.
 * <p>
 * A member ordered with the candidate in either direction is never compared, so its undeclarable surface refuses no
 * candidate. The scan evaluates every unordered member: one refusal names every member whose surface cannot be
 * evaluated beside every overlap it found, with every offending entry, so one repair pass covers the population.
 * <p>
 * The population is the {@link EpicPopulation} the caller hands in: it names the epic being staged into and attributes
 * every row to the epic of the queue file it was read from. It carries terminal rows too, because the prerequisite graph
 * is built from all of them; only the comparison is filtered to the live partition, so a terminal row of this epic is not
 * compared.
 */
@EnableGeneratorController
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

    private static String id(String marker) {
        return marker + Generators.integers(1_000, 999_999).next();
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
        return EpicStagingCheck.check(candidate, EpicPopulation.of(id("epic-a"), List.of(population)), view());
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
            var candidate = id("plan-a");
            var other = id("plan-b");
            var refused = refused(check(row(candidate, Status.STAGED, List.of(), POM),
                    row(other, Status.STAGED, List.of(), POM)));

            assertAll(
                    () -> assertEquals(EpicStagingCheck.SURFACE_OVERLAP, refused.refusal(),
                            "the refusal is surface_overlap"),
                    () -> assertEquals(List.of(other), refused.plans(), "the refusal names the other plan"),
                    () -> assertEquals(Set.of(POM), refused.paths(), "the refusal names the shared path"));
        }

        @Test
        @DisplayName("an overlap in a shared untracked entry is refused naming the path")
        void sharedUntracked() {
            var candidate = id("plan-a");
            var other = id("plan-b");
            var refused = refused(check(row(candidate, Status.STAGED, List.of(), NEW_FILE),
                    row(other, Status.STAGED, List.of(), NEW_FILE)));

            assertAll(
                    () -> assertEquals(Set.of(NEW_FILE), refused.paths(), "the refusal names the untracked path"),
                    () -> assertEquals(List.of(other), refused.plans(), "the refusal names the other plan"));
        }

        @Test
        @DisplayName("an untracked entry the other covers by its directory is an overlap")
        void untrackedCoveredByDirectory() {
            var candidate = id("plan-a");
            var other = id("plan-b");
            var refused = refused(check(row(candidate, Status.STAGED, List.of(), NEW_FILE),
                    row(other, Status.STAGED, List.of(), EPIC_DIR)));

            assertEquals(Set.of(NEW_FILE), refused.paths(), "the directory covers the untracked entry");
        }

        @Test
        @DisplayName("two disjoint surfaces are admitted")
        void none() {
            var outcome = check(row(id("plan-a"), Status.STAGED, List.of(), POM),
                    row(id("plan-b"), Status.STAGED, List.of(), QUEUE_ROW));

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
            var candidate = id("plan-a");
            var other = id("plan-b");
            var refused = refused(check(row(candidate, Status.STAGED, List.of(), EPIC_TOKENS),
                    row(other, Status.STAGED, List.of(), EPIC_TOKENS)));

            assertAll(
                    () -> assertEquals(List.of(other), refused.plans(), "the refusal names the other plan"),
                    () -> assertEquals(Set.of(EPIC_TOKENS), refused.paths(), "the refusal names the shared path"),
                    () -> assertTrue(refused.recovery().contains("re-cut"),
                            "the refusal names the recovery"));
        }

        @Test
        @DisplayName("an overlap ordered directly through prerequisites is admitted")
        void directlyOrdered() {
            var candidate = id("plan-a");
            var other = id("plan-b");
            var outcome = check(row(candidate, Status.STAGED, List.of(other), EPIC_TOKENS),
                    row(other, Status.STAGED, List.of(), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, outcome, "a direct ordering admits the overlap");
        }

        @Test
        @DisplayName("an overlap ordered transitively is admitted")
        void transitivelyOrdered() {
            var candidate = id("plan-a");
            var middle = id("plan-b");
            var other = id("plan-c");
            var outcome = check(row(candidate, Status.STAGED, List.of(middle), EPIC_TOKENS),
                    row(middle, Status.STAGED, List.of(other), POM),
                    row(other, Status.STAGED, List.of(), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, outcome, "a transitive ordering admits the overlap");
        }

        @Test
        @DisplayName("a chain through a terminal row keeps the ordering")
        void orderedThroughTerminalRow() {
            var candidate = id("plan-a");
            var terminal = id("plan-b");
            var other = id("plan-c");

            var outcome = check(row(candidate, Status.STAGED, List.of(terminal), EPIC_TOKENS),
                    row(terminal, Status.MERGED, List.of(other), POM),
                    row(other, Status.STAGED, List.of(), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, outcome, "a terminal row still orders the chain");
        }

        @Test
        @DisplayName("an overlap where the other row depends on the candidate is admitted")
        void otherWayOrdered() {
            var candidate = id("plan-a");
            var other = id("plan-b");
            var outcome = check(row(candidate, Status.STAGED, List.of(), EPIC_TOKENS),
                    row(other, Status.STAGED, List.of(candidate), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, outcome, "the reverse ordering admits the overlap");
        }
    }

    @Nested
    @DisplayName("Population")
    class Population {

        @Test
        @DisplayName("a transferred row is terminal and not a member")
        void transferredRowNotMember() {
            var admitted = check(row(id("plan-a"), Status.STAGED, List.of(), EPIC_TOKENS),
                    row(id("plan-b"), Status.TRANSFERRED, List.of(), EPIC_TOKENS));

            assertInstanceOf(Outcome.Admitted.class, admitted, "a transferred row is never a member");
        }

        @Test
        @DisplayName("the population is the live rows handed in, terminal rows excluded")
        void populationIsTheLiveRowsHandedIn() {
            var candidate = id("plan-a");
            var shipped = id("plan-b");
            var transferred = id("plan-c");
            var live = id("plan-d");

            var refused = refused(check(row(candidate, Status.STAGED, List.of(), EPIC_TOKENS),
                    row(shipped, Status.MERGED, List.of(), EPIC_TOKENS),
                    row(transferred, Status.TRANSFERRED, List.of(), EPIC_TOKENS),
                    row(live, Status.STAGED, List.of(), EPIC_TOKENS)));

            assertAll(
                    () -> assertEquals(List.of(live), refused.plans(),
                            "only the live row is a population member"),
                    () -> assertEquals(Set.of(EPIC_TOKENS), refused.paths(), "the live row refuses the overlap"));
        }

        @Test
        @DisplayName("a population holding another epic's row is refused naming it")
        void foreignEpicRowRefused() {
            var epicId = id("epic-a");
            var foreignEpic = id("epic-b");
            var candidate = row(id("plan-a"), Status.STAGED, List.of(), POM);
            var other = id("plan-b");
            var population = new EpicPopulation(epicId, List.of(
                    new EpicPopulation.Member(epicId, candidate),
                    new EpicPopulation.Member(foreignEpic, row(other, Status.STAGED, List.of(), QUEUE_ROW))));

            var refused = refused(EpicStagingCheck.check(candidate, population, view()));

            assertAll(
                    () -> assertEquals(EpicStagingCheck.FOREIGN_POPULATION_ROW, refused.refusal(),
                            "the foreign row refuses the population"),
                    () -> assertEquals(List.of(other), refused.plans(), "the refusal names the foreign row"),
                    () -> assertTrue(refused.recovery().contains("epic's queue"),
                            "the recovery names the population"));
        }

        @Test
        @DisplayName("the same rows attributed to one epic are admitted")
        void oneEpicPopulationAdmitted() {
            var epicId = id("epic-a");
            var candidate = row(id("plan-a"), Status.STAGED, List.of(), POM);
            var other = id("plan-b");
            var population = EpicPopulation.of(epicId, List.of(candidate,
                    row(other, Status.STAGED, List.of(), QUEUE_ROW)));

            var outcome = EpicStagingCheck.check(candidate, population, view());

            assertInstanceOf(Outcome.Admitted.class, outcome, "the same rows of one epic are admitted");
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("an undeclarable candidate is refused surface_undeclared")
        void undeclarableCandidate() {
            var candidate = id("plan-a");
            var refused = refused(check(row(candidate, Status.STAGED, List.of(), ".marshall/local/x.json")));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.paths().contains(".marshall/local/x.json"),
                            "the refusal names the offending entry"),
                    () -> assertTrue(refused.recovery().contains("declare"),
                            "the refusal names its recovery"));
        }

        @Test
        @DisplayName("a single undeclarable member is refused naming the member's row")
        void undeclarableMember() {
            var candidate = id("plan-a");
            var other = id("plan-b");
            var refused = refused(check(row(candidate, Status.STAGED, List.of(), EPIC_TOKENS),
                    row(other, Status.STAGED, List.of(), ".marshall/local/x.json")));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the member's refusal keeps its code"),
                    () -> assertEquals(List.of(other), refused.plans(), "the refusal names the member's row"),
                    () -> assertTrue(refused.paths().contains(".marshall/local/x.json"),
                            "the refusal names the offending entry"),
                    () -> assertTrue(refused.recovery().contains("declare"),
                            "the recovery names the member's repair"));
        }
    }

    @Nested
    @DisplayName("Unevaluable members")
    class UnevaluableMembers {

        @Test
        @DisplayName("an ordered member with an undeclarable surface is admitted")
        void orderedMemberUndeclarable() {
            var candidate = id("plan-a");
            var other = id("plan-b");

            var outcome = check(row(candidate, Status.STAGED, List.of(other), EPIC_TOKENS),
                    row(other, Status.STAGED, List.of(), ".marshall/local/x.json"));

            assertInstanceOf(Outcome.Admitted.class, outcome, "an ordered member never refuses the candidate");
        }

        @Test
        @DisplayName("two undeclarable unordered members are both named in one refusal")
        void twoUndeclarableMembers() {
            var candidate = id("plan-a");
            var first = id("plan-b");
            var second = id("plan-c");

            var refused = refused(check(row(candidate, Status.STAGED, List.of(), EPIC_TOKENS),
                    row(first, Status.STAGED, List.of(), ".marshall/local/one.json"),
                    row(second, Status.STAGED, List.of(), ".marshall/local/two.json")));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal keeps the undeclared code"),
                    () -> assertEquals(Set.of(first, second), Set.copyOf(refused.plans()),
                            "both member rows are named"),
                    () -> assertEquals(Set.of(".marshall/local/one.json", ".marshall/local/two.json"),
                            refused.paths(), "both offending entries are named"));
        }

        @Test
        @DisplayName("an overlap and an undeclarable member are both reported")
        void overlapAndUndeclarableMember() {
            var candidate = id("plan-a");
            var undeclarable = id("plan-b");
            var overlapping = id("plan-c");

            var refused = refused(check(row(candidate, Status.STAGED, List.of(), EPIC_TOKENS),
                    row(undeclarable, Status.STAGED, List.of(), ".marshall/local/x.json"),
                    row(overlapping, Status.STAGED, List.of(), EPIC_TOKENS)));

            assertAll(
                    () -> assertEquals(EpicStagingCheck.SURFACE_OVERLAP, refused.refusal(),
                            "the overlap is the primary refusal"),
                    () -> assertEquals(Set.of(undeclarable, overlapping), Set.copyOf(refused.plans()),
                            "both the member and the overlap are named"),
                    () -> assertEquals(Set.of(".marshall/local/x.json", EPIC_TOKENS), refused.paths(),
                            "both the entry and the shared path are named"));
        }
    }

    @Nested
    @DisplayName("Vocabulary")
    class Vocabulary {

        @Test
        @DisplayName("the refusal codes are the closed vocabulary the specification names")
        void refusalCodes() {
            assertAll(
                    () -> assertEquals("surface_overlap", EpicStagingCheck.SURFACE_OVERLAP,
                            "the overlap code is unchanged"),
                    () -> assertEquals("surface_undeclared", DeclaredSurface.SURFACE_UNDECLARED,
                            "the undeclared code is unchanged"),
                    () -> assertEquals("foreign_population_row", EpicStagingCheck.FOREIGN_POPULATION_ROW,
                            "the foreign row's code is the wire contract"));
        }
    }
}
