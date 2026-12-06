/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.service.JobRunner.ProbeRequest;
import de.planmarshall.core.service.JobRunner.StartRequest;
import de.planmarshall.core.service.JobRunner.StartResult;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The service interface of the job runner (PM-EXEC-4): its value types validate their components, the closed cancel
 * causes map to the outcome rows 2 to 4, and the runtime, not the foundation, implements it.
 */
@EnableGeneratorController
@DisplayName("Job runner")
class JobRunnerTest {

    // static: a well-formed scope id carried by every request, never compared on its own
    private static final String PLAN_ID = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final Scope PLAN = new Scope(Scope.Type.PLAN, PLAN_ID);
    // static: an arbitrary request text the request echoes, no assertion compares it
    private static final String REQUEST_TEXT = Generators.letterStrings(3, 10).next();
    private static final BudgetDerivation FLOOR = new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null);

    /** A runner that is no part of the foundation, so the guard below has an implementation it must find. */
    private static final class TestRunner implements JobRunner<String, String> {

        @Override
        public StartResult start(StartRequest<String> request) {
            return new StartResult.Refused("not_started");
        }

        @Override
        public StartResult startProbe(ProbeRequest<String> request) {
            return new StartResult.Refused("not_started");
        }

        @Override
        public boolean cancel(JobId jobId, CancelCause cause) {
            return false;
        }

        @Override
        public Optional<JobRecord> recordOf(JobId jobId) {
            return Optional.empty();
        }
    }

    private static StartRequest<String> request(JobId.Kind kind, String budgetKey, long budgetSeconds) {
        return new StartRequest<>(kind, PLAN, budgetKey, budgetSeconds, FLOOR, REQUEST_TEXT, null);
    }

    private static List<String> implementations(JavaClasses classes) {
        return classes.stream().filter(type -> !type.isInterface() && type.isAssignableTo(JobRunner.class))
                .map(JavaClass::getName).toList();
    }

    @Nested
    @DisplayName("start request")
    class StartRequests {

        @Test
        @DisplayName("a complete request keeps its components")
        void complete() {
            long budgetSeconds = Generators.longs(1, 100_000).next();
            var requestText = Generators.letterStrings(3, 10).next();
            var payload = Generators.letterStrings(1, 30).next();
            var request = new StartRequest<>(JobId.Kind.BUILD, PLAN, "build:verify", budgetSeconds, FLOOR,
                    requestText, payload);

            assertAll(
                    () -> assertEquals(JobId.Kind.BUILD, request.kind(), "start request keeps its job kind"),
                    () -> assertEquals(budgetSeconds, request.budgetSeconds(), "start request keeps its budget"),
                    () -> assertEquals(payload, request.stdin(), "start request keeps the standard input"),
                    () -> assertNull(request(JobId.Kind.BUILD, "build:verify", budgetSeconds).stdin(),
                            "an absent standard input stays null"));
        }

        @Test
        @DisplayName("a missing component is refused")
        void missing() {
            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> new StartRequest<>(null, PLAN, "build:verify", 1, FLOOR, REQUEST_TEXT, null),
                            "start request needs a job kind"),
                    () -> assertThrows(NullPointerException.class, () -> new StartRequest<>(JobId.Kind.BUILD, null,
                                    "build:verify", 1, FLOOR, REQUEST_TEXT, null),
                            "start request needs a scope"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new StartRequest<>(JobId.Kind.BUILD, PLAN, null, 1, FLOOR, REQUEST_TEXT, null),
                            "start request needs a budget key"),
                    () -> assertThrows(NullPointerException.class, () -> new StartRequest<>(JobId.Kind.BUILD, PLAN,
                                    "build:verify", 1, null, "r", null),
                            "start request needs a budget derivation"),
                    () -> assertThrows(NullPointerException.class, () -> new StartRequest<String>(JobId.Kind.BUILD,
                                    PLAN, "build:verify", 1, FLOOR, null, null),
                            "start request needs the request text"));
        }

        @Test
        @DisplayName("a probe, a blank budget key and a budget under one second are refused")
        void invalid() {
            long budgetSeconds = Generators.longs(2, 100).next();
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> request(JobId.Kind.PROBE, "probe:version", budgetSeconds),
                            "a probe is not a start request"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> request(JobId.Kind.BUILD, " ", budgetSeconds),
                            "a blank budget key is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> request(JobId.Kind.BUILD, "build:verify", 0),
                            "a budget under one second is refused"),
                    () -> assertEquals(1, request(JobId.Kind.BUILD, "build:verify", 1).budgetSeconds(),
                            "a budget of one second is accepted"));
        }

        @Test
        @DisplayName("a probe request requires its candidate and carries the consent")
        void probeRequest() {
            var candidate = Generators.letterStrings(3, 10).next();
            var consented = new ProbeRequest<>(candidate, true);

            assertAll(
                    () -> assertTrue(consented.consented(), "a probe request carries consent"),
                    () -> assertThrows(NullPointerException.class, () -> new ProbeRequest<String>(null, true),
                            "a probe request needs its candidate"));
        }
    }

    @Nested
    @DisplayName("start result")
    class StartResults {

        @Test
        @DisplayName("a started job names its id")
        void started() {
            var jobId = new JobId("b-" + "%016x".formatted(Generators.longs().next()));

            assertAll(
                    () -> assertEquals(jobId, new StartResult.Started(jobId).jobId(), "started result names the job"),
                    () -> assertThrows(NullPointerException.class, () -> new StartResult.Started(null),
                            "a started result needs a job id"));
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"", " ", "Digest_mismatch", "has space", "1st", "_leading", "argument-rejected"})
        @DisplayName("a refusal reason outside the lower-case snake-case form is refused")
        void invalidReason(String reason) {
            assertThrows(IllegalArgumentException.class, () -> new StartResult.Refused(reason),
                    "a refusal reason must be lower-case snake-case");
        }

        @Test
        @DisplayName("a refusal carries its reason, and a missing reason is refused")
        void refused() {
            assertAll(
                    () -> assertEquals("executable_digest_mismatch",
                            new StartResult.Refused("executable_digest_mismatch").reason(),
                            "a refusal carries its reason text"),
                    () -> assertThrows(NullPointerException.class, () -> new StartResult.Refused(null),
                            "a refusal needs its reason"));
        }
    }

    @Nested
    @DisplayName("cancel causes")
    class CancelCauses {

        @ParameterizedTest(name = "{0} -> row {1}, {2}")
        @CsvSource({
                "ENGINE_CANCEL, 2, CANCELLED",
                "PLAN_PAUSED_NOW, 2, CANCELLED",
                "SUPERVISOR_END, 2, CANCELLED",
                "BUDGET_EXPIRED, 3, TIMED_OUT",
                "DRAIN, 4, KILLED"})
        @DisplayName("each cause settles the job by its row of the outcome derivation")
        void mapping(CancelCause cause, int row, Fate fate) {
            assertAll(
                    () -> assertEquals(row, cause.outcomeRow(), "the cancel cause settles by its row"),
                    () -> assertEquals(fate, cause.fate(), "the cancel cause settles to its fate"));
        }

        @Test
        @DisplayName("the causes cover exactly the rows 2 to 4")
        void rows() {
            var rows = Arrays.stream(CancelCause.values()).map(CancelCause::outcomeRow)
                    .collect(Collectors.toUnmodifiableSet());

            assertAll(
                    () -> assertEquals(Set.of(2, 3, 4), rows, "the cancel causes cover rows 2 to 4"),
                    () -> assertEquals(5, CancelCause.values().length, "the closed set holds five causes"));
        }
    }

    @Nested
    @DisplayName("implementation")
    class Implementation {

        @Test
        @DisplayName("no class of pm-core implements the job runner")
        void noImplementationInTheFoundation() {
            var production = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                    .importPackages("de.planmarshall.core");

            assertEquals(List.of(), implementations(production), "the foundation implements no job runner");
        }

        @Test
        @DisplayName("the guard finds an implementation where there is one")
        void guardFindsAnImplementation() {
            var withRunner = new ClassFileImporter().importClasses(TestRunner.class, JobRunner.class);

            assertEquals(List.of(TestRunner.class.getName()), implementations(withRunner),
                    "the guard finds the only implementation");
        }
    }
}
