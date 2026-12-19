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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.build.BaselineVerdict.BaselineDebt;
import de.planmarshall.core.build.BaselineVerdictEngine.BaselineInput;
import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;

/**
 * The baseline verdict engine and the failure fingerprint (PM-TEST-2, Job Runtime § Gate Honesty Verification, item 4):
 * the normalisation and the digest, the four verdict shapes (all-baseline, mixed, none-baseline and unobtainable base),
 * the one-character control and the baseline debt of an unchanged module. The expected values are the plain-file fixture
 * below {@code ported/gate}; the digests are precomputed plain values, so the fixture does not depend on the code.
 *
 * @since 0.1
 */
@DisplayName("Baseline verdict engine")
class BaselineVerdictEngineTest {

    private static final Map<?, ?> FIXTURE = GateFixtures.load("baseline-verdict-cases.json");

    @Nested
    @DisplayName("the failure fingerprint")
    class Fingerprint {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("fingerprint_cases")).stream()
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"), GateFixtures.string(item, "kind"),
                            GateFixtures.string(item, "file"), GateFixtures.string(item, "message"),
                            GateFixtures.string(item, "normalized"), GateFixtures.string(item, "fingerprint")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("the normalised message and the digest are the fixture's")
        void fingerprintMatches(String id, String kind, String file, String message, String normalized,
                String fingerprint) {
            assertAll("the fingerprint of " + id,
                    () -> assertEquals(normalized, FailureFingerprint.normalize(message),
                            "the normalisation matches the fixture"),
                    () -> assertEquals(fingerprint, FailureFingerprint.of("build", kind, file, message),
                            "the digest matches the precomputed value"));
        }

        @Test
        @DisplayName("one visible character changes the digest")
        void oneCharacterChangesTheDigest() {
            String withBar = FailureFingerprint.of("build", "compilation_error",
                    "src/main/java/com/example/Foo.java", "cannot find symbol: class Bar");
            String withBaz = FailureFingerprint.of("build", "compilation_error",
                    "src/main/java/com/example/Foo.java", "cannot find symbol: class Baz");

            assertNotEquals(withBar, withBaz, "a one-character difference is a different failure");
        }

        @Test
        @DisplayName("a failure fingerprint is the schema's lower-case hex SHA-256")
        void fingerprintShape() {
            String fingerprint = FailureFingerprint.of("build", "test_failure", null, "message");

            assertAll("the digest shape",
                    () -> assertEquals(64, fingerprint.length(), "the digest is 32 bytes in hex"),
                    () -> assertEquals(fingerprint.toLowerCase(Locale.ROOT), fingerprint,
                            "the digest is lower-case hex"),
                    () -> assertTrue(fingerprint.matches("[0-9a-f]{64}"), "the digest matches the schema pattern"));
        }

        @Test
        @DisplayName("the whitespace normalisation joins the parts; the file is part of the value")
        void fileAndWhitespaceAreFramed() {
            assertAll("the framed components",
                    () -> assertEquals("a b c", FailureFingerprint.normalize("  a \t b\n\nc  "),
                            "a whitespace run becomes one space"),
                    () -> assertNotEquals(FailureFingerprint.of("build", "test_failure", "A.java", "m"),
                            FailureFingerprint.of("build", "test_failure", "B.java", "m"),
                            "the file is part of the digest"),
                    () -> assertNotEquals(FailureFingerprint.of("build", "test_failure", null, "m"),
                            FailureFingerprint.of("build", "compilation_error", null, "m"),
                            "the kind is part of the digest"));
        }
    }

    @Nested
    @DisplayName("the verdict")
    class Verdict {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("verdict_cases")).stream()
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"),
                            diagnostics(item.get("plan")), diagnostics(item.get("base")),
                            GateFixtures.number(item, "baseline"), GateFixtures.number(item, "planCaused"),
                            Boolean.parseBoolean(GateFixtures.string(item, "failClosed"))));
        }

        private static List<Diagnostic> diagnostics(Object value) {
            if (value == null) {
                return null;
            }
            return GateFixtures.objects(value).stream()
                    .map(item -> Diagnostic.builder()
                            .file(GateFixtures.string(item, "file"))
                            .message(GateFixtures.string(item, "message"))
                            .category(Category.valueOf(GateFixtures.string(item, "category")))
                            .severity(Severity.valueOf(GateFixtures.string(item, "severity")))
                            .build())
                    .toList();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("the four shapes give their verdict and state it in the facts")
        void verdictMatches(String id, List<Diagnostic> plan, List<Diagnostic> base, int baseline, int planCaused,
                boolean failClosed) {
            BaselineVerdict verdict = BaselineVerdictEngine.evaluate(new BaselineInput(plan, base, List.of()));

            assertAll("the verdict of " + id,
                    () -> assertEquals(baseline, verdict.baseline().size(), "the baseline count matches"),
                    () -> assertEquals(planCaused, verdict.planCaused().size(), "the plan-caused count matches"),
                    () -> assertEquals(failClosed, verdict.failClosed(), "the fail-closed flag matches"),
                    () -> assertFalse(verdict.facts().isEmpty(), "the verdict states its own facts"));
        }

        @Test
        @DisplayName("an unobtainable base attributes every diagnostic to the plan and says so")
        void unobtainableBaseIsFailClosed() {
            var plan = List.of(Diagnostic.builder().message("boom").category(Category.OTHER)
                    .severity(Severity.ERROR).build());

            BaselineVerdict verdict = BaselineVerdictEngine.evaluate(new BaselineInput(plan, null, List.of()));

            assertAll("the fail-closed verdict",
                    () -> assertTrue(verdict.failClosed(), "the verdict is fail-closed"),
                    () -> assertTrue(verdict.baseline().isEmpty(), "nothing is attributed to the base"),
                    () -> assertEquals(1, verdict.planCaused().size(), "every diagnostic is plan-caused"),
                    () -> assertTrue(verdict.facts().getFirst().contains("could not be obtained"),
                            "the fact names the unobtainable base"));
        }

        @Test
        @DisplayName("an all-baseline red leaves nothing plan-caused")
        void allBaselineLeavesNothingPlanCaused() {
            var diagnostic = Diagnostic.builder().message("boom").category(Category.OTHER)
                    .severity(Severity.ERROR).build();

            BaselineVerdict verdict = BaselineVerdictEngine.evaluate(
                    new BaselineInput(List.of(diagnostic), List.of(diagnostic), List.of()));

            assertAll("the all-baseline verdict",
                    () -> assertEquals(1, verdict.baseline().size(), "the diagnostic is the base's"),
                    () -> assertTrue(verdict.planCaused().isEmpty(), "nothing is plan-caused"),
                    () -> assertFalse(verdict.failClosed(), "the base result was usable"));
        }
    }

    @Nested
    @DisplayName("the baseline debt")
    class Debt {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("debt_cases")).stream()
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"),
                            GateFixtures.objects(item.get("failures")).stream()
                                    .map(failure -> new CoverageFailure(GateFixtures.string(failure, "module"),
                                            Boolean.parseBoolean(
                                                    GateFixtures.string(failure, "mainSourcesChanged"))))
                                    .toList(),
                            GateFixtures.strings(item, "debtModules")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("one non-blocking finding per module whose main sources the plan did not change")
        void debtPerUnchangedModule(String id, List<CoverageFailure> failures, List<String> modules) {
            List<BaselineDebt> debt = BaselineVerdictEngine.baselineDebt(failures);

            assertEquals(modules, debt.stream().map(BaselineDebt::module).toList(),
                    "the debt findings match the fixture modules");
        }

        @Test
        @DisplayName("a debt finding is never fanned out and never blocks")
        void debtIsNotFannedOut() {
            var debt = BaselineVerdictEngine.baselineDebt(List.of(new CoverageFailure("pm-core", false)));

            assertAll("the debt finding",
                    () -> assertEquals(1, debt.size(), "one finding per module"),
                    () -> assertTrue(debt.getFirst().message().contains("did not change"),
                            "the message states why it is debt"));
        }
    }

    @Nested
    @DisplayName("the plan-caused coverage failures")
    class PlanCausedCoverage {

        @Test
        @DisplayName("an unobtainable base keeps an unchanged module's coverage failure as debt")
        void failClosedKeepsUnchangedCoverageAsDebt() {
            var changed = new CoverageFailure("pm-workflow", true);
            var unchanged = new CoverageFailure("pm-core", false);

            BaselineVerdict verdict = BaselineVerdictEngine.evaluate(
                    new BaselineInput(List.of(), null, List.of(changed, unchanged)));

            assertAll("the fail-closed coverage",
                    () -> assertEquals(List.of(changed), verdict.planCausedCoverageFailures(),
                            "a changed module's failure is the plan's"),
                    () -> assertEquals(List.of("pm-core"),
                            verdict.baselineDebt().stream().map(BaselineDebt::module).toList(),
                            "an unchanged module's failure is debt without base evidence"));
        }

        @Test
        @DisplayName("a changed module's coverage failure is plan-caused, an unchanged one is debt")
        void changedModuleIsPlanCaused() {
            var changed = new CoverageFailure("pm-workflow", true);
            var unchanged = new CoverageFailure("pm-core", false);

            BaselineVerdict verdict = BaselineVerdictEngine.evaluate(
                    new BaselineInput(List.of(), List.of(), List.of(changed, unchanged)));

            assertAll("the coverage split",
                    () -> assertEquals(List.of(changed), verdict.planCausedCoverageFailures(),
                            "the changed module's failure is the plan's"),
                    () -> assertEquals(List.of("pm-core"),
                            verdict.baselineDebt().stream().map(BaselineDebt::module).toList(),
                            "the unchanged module's failure is debt"));
        }
    }
}
