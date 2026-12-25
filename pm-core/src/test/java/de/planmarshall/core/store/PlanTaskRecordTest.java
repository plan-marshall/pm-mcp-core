/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.PlanTaskRecord.CostSize;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskRecord.PredictedCostBasis;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.Verification;

/**
 * The plan-task record ({@code PlanTaskRecord}) and its strict codec: round-trip against the
 * {@code task-record.schema.json} file, the status transitions and their refusals, the dependency-ordered selection
 * of the next runnable task, and the infeasible task that stops only its transitive dependents.
 */
@EnableGeneratorController
@DisplayName("Plan-task record and codec")
@SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its arguments hides the case
class PlanTaskRecordTest {

    // The members TaskSnapshotTest and TaskSubmitRecordTest prove in the schema's order.
    private static final List<String> SNAPSHOT_AND_SUBMIT_MEMBERS = List.of("snapshot", "submit",
            "verification_state", "own_calls");

    private static final String SCHEMA = "de/planmarshall/core/store/task-record.schema.json";
    private static final Path FILE = Path.of("tasks/TASK-001.json");
    private static final Instant AT = Instant.parse("2026-12-20T10:15:30Z");

    private static String title() {
        return Generators.letterStrings(5, 20).next();
    }

    private static String path() {
        return "module/" + Generators.letterStrings(3, 10).next() + ".java";
    }

    private static String reason() {
        return Generators.letterStrings(12, 30).next();
    }

    private static Disposition disposition(DispositionBy by, String evidence) {
        return Disposition.builder().by(by).reason(reason()).evidence(evidence).recordedAt(AT).build();
    }

    private static PlanTaskRecord.PlanTaskRecordBuilder base(String taskId, String deliverableId, Status status) {
        var builder = PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId(deliverableId)
                .title(title())
                .profile(Profile.IMPLEMENTATION)
                .status(status)
                .dependsOn(List.of())
                .derivationDependsOn(List.of())
                .skills(List.of("skill:" + path()))
                .targetFiles(List.of(path()))
                .steps(List.of(Step.builder().stepNumber(1).description(title()).status(StepStatus.PENDING).build()));
        if (status == Status.INFEASIBLE) {
            builder.disposition(disposition(DispositionBy.WORKER, reason()));
        } else if (status == Status.REMOVED) {
            builder.disposition(disposition(DispositionBy.MODEL, null));
        }
        return builder;
    }

    private static PlanTaskRecord fullRecord() {
        return base("TASK-001", "D1", Status.PENDING)
                .dependsOn(List.of("TASK-002"))
                .derivationDependsOn(List.of("TASK-002"))
                .disposition(null)
                .costSize(CostSize.M)
                .predictedCostTokens(60_000L)
                .predictedCostBasis(PredictedCostBasis.UNCALIBRATED)
                .envelopeId("envelope-1")
                .declaredPaths(List.of(path(), path()))
                .replaces("TASK-003")
                .verification(Verification.builder()
                        .commands(List.of(title()))
                        .criteria(List.of(title()))
                        .manual(false)
                        .build())
                .build();
    }

    private static PlanTaskRecord pending(String taskId, String deliverableId, List<String> dependsOn) {
        return base(taskId, deliverableId, Status.PENDING).dependsOn(dependsOn).build();
    }

    @Nested
    @DisplayName("round-trip against the schema")
    class RoundTrip {

        @Test
        @DisplayName("a full pending record, which holds no snapshot, is written in schema order and passes the schema")
        void fullRecordPassesSchema() {
            var planTask = fullRecord();

            var document = PlanTaskCodec.write(planTask);
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var schemaObject = SchemaResource.load(SCHEMA);
            var violations = SchemaValidation.validate(schema, new String(document, StandardCharsets.UTF_8));
            var readBack = PlanTaskCodec.read(FILE, document);

            assertAll("The full record",
                    () -> assertTrue(violations.isEmpty(), "The written record passes its schema"),
                    () -> assertEquals(planTask, readBack, "The record round-trips through the codec"),
                    () -> assertEquals(19, SchemaParity.members(document).size(),
                            "The full record writes every schema member"),
                    () -> assertEquals(
                            SchemaParity.properties(schemaObject).stream()
                                    .filter(member -> !SNAPSHOT_AND_SUBMIT_MEMBERS.contains(member)).toList(),
                            SchemaParity.members(document),
                            "The members follow the schema's order"));
        }

        @Test
        @DisplayName("a minimal record omitting optional members passes the schema")
        void minimalRecordPassesSchema() {
            var planTask = base("TASK-007", "D2", Status.PENDING).build();

            var document = PlanTaskCodec.write(planTask);
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var violations = SchemaValidation.validate(schema, new String(document, StandardCharsets.UTF_8));

            assertAll("The minimal record",
                    () -> assertTrue(violations.isEmpty(), "The minimal record passes its schema"),
                    () -> assertEquals(planTask, PlanTaskCodec.read(FILE, document),
                            "The minimal record round-trips"));
        }

        @Test
        @DisplayName("a record written before declared_paths existed decodes and reads as its target_files")
        void recordWithoutDeclaredPathsReadsAsItsTargetFiles() {
            var written = base("TASK-007", "D2", Status.PENDING).build();
            var document = PlanTaskCodec.write(written);

            var readBack = PlanTaskCodec.read(FILE, document);

            assertAll("The record without the member",
                    () -> assertFalse(new String(document, StandardCharsets.UTF_8).contains("declared_paths"),
                            "An absent member is not written"),
                    () -> assertNull(readBack.declaredPaths(), "The decoded record carries no member"),
                    () -> assertEquals(written.targetFiles(), readBack.declaredOrTargetFiles(),
                            "The record reads as its target files"),
                    () -> assertEquals(written.targetFiles(), readBack.derivationPaths(),
                            "The derivation paths are the target files"));
        }

        @Test
        @DisplayName("the round trip keeps declared_paths, and a description's target files are added after them")
        void roundTripKeepsDeclaredPaths() {
            var declared = List.of(path(), path());
            var submitted = path();
            var described = base("TASK-007", "D2", Status.PENDING).declaredPaths(declared)
                    .targetFiles(List.of(declared.getFirst(), submitted)).build();

            var readBack = PlanTaskCodec.read(FILE, PlanTaskCodec.write(described));

            assertAll("The declared paths",
                    () -> assertEquals(declared, readBack.declaredPaths(), "The round trip keeps the member"),
                    () -> assertEquals(List.of(declared.getFirst(), declared.getLast(), submitted),
                            readBack.derivationPaths(), "Declared paths lead, each path once"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"TASK-007", "TASK-7", "D2"})
        @DisplayName("a task replaces another task of the plan, named by its id")
        void refusesNoOtherTaskAsReplaced(String replaces) {
            var task = base("TASK-007", "D2", Status.PENDING).replaces(replaces);

            assertThrows(IllegalArgumentException.class, task::build, "The replaced task is refused");
        }

        @Test
        @DisplayName("a criterion of blanks counts as a missing criterion")
        void blankCriterionCountsAsMissing() {
            var blank = base("TASK-007", "D2", Status.PENDING).verification(Verification.builder()
                    .commands(List.of(title())).criteria(List.of("  ", "\t")).manual(false).build()).build();
            var stated = base("TASK-007", "D2", Status.PENDING).verification(Verification.builder()
                    .commands(List.of(title())).criteria(List.of(" ", title())).manual(false).build()).build();

            assertAll("The criterion of blanks",
                    () -> assertTrue(blank.lacksRequiredCriterion(), "Blank criteria state no criterion"),
                    () -> assertFalse(stated.lacksRequiredCriterion(), "One stated criterion is enough"));
        }

        @Test
        @DisplayName("an infeasible record carries its disposition and passes the schema")
        void infeasibleRecordPassesSchema() {
            var planTask = base("TASK-003", "D3", Status.INFEASIBLE).build();

            var document = PlanTaskCodec.write(planTask);
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var violations = SchemaValidation.validate(schema, new String(document, StandardCharsets.UTF_8));

            assertAll("The infeasible record",
                    () -> assertTrue(violations.isEmpty(), "The infeasible record passes its schema"),
                    () -> assertEquals(planTask, PlanTaskCodec.read(FILE, document),
                            "The infeasible record round-trips"));
        }

        @Test
        @DisplayName("refuses an undeclared member and a missing required member")
        void refusesUndeclaredAndMissingMembers() {
            var document = new String(PlanTaskCodec.write(fullRecord()), StandardCharsets.UTF_8);
            var withUndeclared = document.replaceFirst("\\{", "{\"unexpected\":1,");
            var withoutTitle = document.replaceFirst("\"title\":\"[^\"]*\",", "");

            assertAll("The strict reader",
                    () -> assertTrue(assertThrows(StoreRefusal.class,
                                    () -> PlanTaskCodec.read(FILE,
                                            withUndeclared.getBytes(StandardCharsets.UTF_8)),
                                    "An undeclared member is refused").getMessage()
                                    .contains("undeclared field 'unexpected'"),
                            "The refusal names the undeclared member"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> PlanTaskCodec.read(FILE, withoutTitle.getBytes(StandardCharsets.UTF_8)),
                            "A missing required member is refused"));
        }

        @Test
        @DisplayName("every status round-trips through the schema")
        void everyStatusRoundTrips() {
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            for (var status : Status.values()) {
                var planTask = base("TASK-001", "D1", status).build();
                var document = PlanTaskCodec.write(planTask);
                var violations = SchemaValidation.validate(schema, new String(document, StandardCharsets.UTF_8));
                assertEquals(planTask, PlanTaskCodec.read(FILE, document),
                        "The " + status.wireName() + " record round-trips");
                assertTrue(violations.isEmpty(),
                        "The " + status.wireName() + " record passes its schema");
            }
        }

        @Test
        @DisplayName("refuses a derivation dependency that is not an effective dependency")
        void refusesDerivationDependencyOutsideDependsOn() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> base("TASK-001", "D1", Status.PENDING).dependsOn(List.of())
                            .derivationDependsOn(List.of("TASK-002")).build(),
                    "A derivation dependency must be an effective dependency");

            assertTrue(refusal.getMessage().contains("derivation dependency"),
                    "The refusal names the derivation dependency");
        }

        @Test
        @DisplayName("refuses a disposition on a task that is not terminal")
        void refusesDispositionOnOpenTask() {
            var declaration = assertThrows(IllegalArgumentException.class,
                    () -> base("TASK-001", "D1", Status.PENDING)
                            .disposition(disposition(DispositionBy.WORKER, null)).build(),
                    "A pending task refuses a disposition").getMessage();

            assertTrue(declaration.contains("disposition"), "The refusal names the disposition rule");
        }
    }

    @Nested
    @DisplayName("status transitions")
    class Transitions {

        @Test
        @DisplayName("allows pending to in progress to completed")
        void allowsTheForwardChain() {
            var started = pending("TASK-001", "D1", List.of()).start();
            var completed = started.complete();

            assertAll("The forward chain",
                    () -> assertEquals(Status.IN_PROGRESS, started.status(), "The task enters in progress"),
                    () -> assertEquals(Status.COMPLETED, completed.status(), "The task completes the forward chain"),
                    () -> assertTrue(completed.status().terminal(), "Completed is terminal"));
        }

        @Test
        @DisplayName("allows the terminal exits from pending and in progress")
        void allowsTheTerminalExits() {
            var pendingTask = pending("TASK-001", "D1", List.of());
            var started = pendingTask.start();

            assertAll("The terminal exits",
                    () -> assertEquals(Status.INFEASIBLE,
                            pendingTask.infeasible(disposition(DispositionBy.WORKER, reason())).status(),
                            "A pending task may end infeasible"),
                    () -> assertEquals(Status.REMOVED,
                            pendingTask.removed(disposition(DispositionBy.OUTLINE_GATE, null)).status(),
                            "A pending task may be removed"),
                    () -> assertEquals(Status.INFEASIBLE,
                            started.infeasible(disposition(DispositionBy.WORKER, reason())).status(),
                            "An in-progress task may end infeasible"),
                    () -> assertEquals(Status.REMOVED,
                            started.removed(disposition(DispositionBy.OPERATOR, null)).status(),
                            "An in-progress task may be removed"));
        }

        @Test
        @DisplayName("refuses every transition out of a terminal or backwards")
        void refusesInvalidTransitions() {
            var pendingTask = pending("TASK-001", "D1", List.of());
            var started = pendingTask.start();
            var completed = started.complete();
            var infeasible = started.infeasible(disposition(DispositionBy.WORKER, reason()));
            var removed = pendingTask.removed(disposition(DispositionBy.MODEL, null));

            assertAll("The refused transitions",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> pendingTask.transitioned(Status.COMPLETED, null),
                            "Pending cannot complete directly"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> started.transitioned(Status.PENDING, null),
                            "In progress cannot return to pending"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> completed.transitioned(Status.IN_PROGRESS, null),
                            "Completed is terminal"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> infeasible.transitioned(Status.COMPLETED, null),
                            "Infeasible is terminal"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> removed.transitioned(Status.COMPLETED, null),
                            "Removed status is terminal"));
        }

        @Test
        @DisplayName("refuses a terminal target without a disposition and a completed with one")
        void refusesMismatchedDisposition() {
            var pendingTask = pending("TASK-001", "D1", List.of());
            var started = pendingTask.start();

            assertAll("The disposition checks",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> started.transitioned(Status.COMPLETED,
                                    disposition(DispositionBy.WORKER, reason())),
                            "Completed refuses a disposition"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> started.transitioned(Status.INFEASIBLE, null),
                            "Infeasible requires a disposition"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> pendingTask.transitioned(Status.IN_PROGRESS,
                                    disposition(DispositionBy.WORKER, null)),
                            "In progress refuses a disposition"));
        }
    }

    @Nested
    @DisplayName("dependency-ordered selection")
    class DependencyOrder {

        @Test
        @DisplayName("selects the dependency before its dependent")
        void selectsByDependencyOrder() {
            var first = pending("TASK-001", "D1", List.of());
            var second = pending("TASK-002", "D1", List.of("TASK-001"));
            var third = pending("TASK-003", "D1", List.of("TASK-002"));

            var next = PlanTaskRecord.nextRunnable(List.of(third, second, first));
            var afterFirst = PlanTaskRecord.nextRunnable(List.of(third, second, first.start().complete()));
            var afterSecond = PlanTaskRecord.nextRunnable(
                    List.of(third, second.start().complete(), first.start().complete()));

            assertAll("The dependency order",
                    () -> assertEquals("TASK-001", next.orElseThrow().taskId(),
                            "The dependency is selected first"),
                    () -> assertEquals("TASK-002", afterFirst.orElseThrow().taskId(),
                            "The dependent follows its completed dependency"),
                    () -> assertEquals("TASK-003", afterSecond.orElseThrow().taskId(),
                            "The chain advances in dependency order"));
        }

        @Test
        @DisplayName("breaks ties by task id and returns empty when nothing is runnable")
        void breaksTiesAndReportsEmpty() {
            var second = pending("TASK-002", "D1", List.of());
            var first = pending("TASK-001", "D1", List.of());
            var blocked = pending("TASK-003", "D1", List.of("TASK-004"));
            var waiting = pending("TASK-004", "D1", List.of());

            assertAll("The tie break and the empty answer",
                    () -> assertEquals("TASK-001",
                            PlanTaskRecord.nextRunnable(List.of(second, first)).orElseThrow().taskId(),
                            "The smaller task id wins the tie"),
                    () -> assertTrue(PlanTaskRecord.nextRunnable(List.of(waiting.start()))
                                    .isEmpty(),
                            "No pending task is runnable when all are started"),
                    () -> assertEquals(Optional.of("TASK-004"),
                            PlanTaskRecord.nextRunnable(List.of(blocked, waiting))
                                    .map(PlanTaskRecord::taskId),
                            "An unmet dependency keeps the dependent out"));
        }

        @Test
        @DisplayName("an infeasible task stops only its transitive dependents")
        void infeasibleStopsOnlyTransitiveDependents() {
            var a = pending("TASK-001", "D1", List.of())
                    .infeasible(disposition(DispositionBy.WORKER, reason()));
            var b = pending("TASK-002", "D1", List.of("TASK-001"));
            var c = pending("TASK-003", "D1", List.of("TASK-002"));
            var independent = pending("TASK-004", "D2", List.of());

            var runnable = PlanTaskRecord.runnableTasks(List.of(a, b, c, independent));

            assertAll("The transitive dependents",
                    () -> assertEquals(List.of("TASK-004"),
                            runnable.stream().map(PlanTaskRecord::taskId).toList(),
                            "Only the independent task remains runnable"),
                    () -> assertFalse(runnable.stream().anyMatch(task -> "TASK-002".equals(task.taskId())),
                            "The direct dependent is stopped"),
                    () -> assertFalse(runnable.stream().anyMatch(task -> "TASK-003".equals(task.taskId())),
                            "The transitive dependent is stopped too"));
        }

        @Test
        @DisplayName("a removed task stops its dependents as infeasible does")
        void removedStopsItsDependents() {
            var removed = pending("TASK-001", "D1", List.of())
                    .removed(disposition(DispositionBy.MODEL, null));
            var dependent = pending("TASK-002", "D1", List.of("TASK-001"));

            assertTrue(PlanTaskRecord.runnableTasks(List.of(removed, dependent)).isEmpty(),
                    "A removed dependency stops its dependents");
        }

        @Test
        @DisplayName("refuses a cycle and an unresolved dependency as corrupt")
        void refusesCyclesAndUnresolvedDependencies() {
            var cycleA = pending("TASK-001", "D1", List.of("TASK-002"));
            var cycleB = pending("TASK-002", "D1", List.of("TASK-001"));
            var dangling = pending("TASK-003", "D1", List.of("TASK-404"));

            var cycle = assertThrows(IllegalArgumentException.class,
                    () -> PlanTaskRecord.nextRunnable(List.of(cycleA, cycleB)),
                    "A cycle is refused as corrupt").getMessage();
            var unresolved = assertThrows(IllegalArgumentException.class,
                    () -> PlanTaskRecord.nextRunnable(List.of(dangling)),
                    "An unresolved dependency is refused").getMessage();

            assertAll("The corrupt record refusals",
                    () -> assertTrue(cycle.contains("task_dependency_cycle"),
                            "The cycle refusal names task_dependency_cycle"),
                    () -> assertTrue(unresolved.contains("task_dependency_unresolved"),
                            "The unresolved refusal names task_dependency_unresolved"));
        }
    }
}
