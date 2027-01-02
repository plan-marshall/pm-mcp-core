/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.JobRecord.Seccomp;
import de.planmarshall.runtime.job.SelfCheckResult.Check;
import de.planmarshall.runtime.job.SelfCheckResult.Need;
import de.planmarshall.runtime.job.SelfCheckResult.Outcome;
import de.planmarshall.runtime.job.SelfCheckResult.Refusal;

/**
 * The confinement self-check result (PM-SEC-5, Job Runtime § Confinement Self-Check): the one result line of the
 * launcher's {@code --self-check} mode, the effect of a failed check on the level a job records, and the refusal of a
 * job whose profile needs a mechanism the check could not establish.
 * <p>
 * Contract literals that stay: the wire names of the checks and outcomes and the refusal reasons.
 */
@DisplayName("Confinement self-check result")
class SelfCheckResultTest {

    private static final String ALL_ENFORCED = """
            {"pm_exec":"self_check","checks":{"filesystem":"enforced","egress":"enforced","resolver":"enforced",\
            "seccomp":"enforced","signal":"not_applicable","git_metadata":"enforced","withheld":"enforced"}}""";

    private static SelfCheckResult result(String filesystem, String egress, String resolver, String seccomp)
            throws IOException {
        return result(filesystem, egress, resolver, seccomp, "enforced", "enforced");
    }

    private static SelfCheckResult result(String filesystem, String egress, String resolver, String seccomp,
            String gitMetadata, String withheld) throws IOException {
        var outcomes = new EnumMap<Check, String>(Check.class);
        outcomes.put(Check.FILESYSTEM, filesystem);
        outcomes.put(Check.EGRESS, egress);
        outcomes.put(Check.RESOLVER, resolver);
        outcomes.put(Check.SECCOMP, seccomp);
        outcomes.put(Check.GIT_METADATA, gitMetadata);
        outcomes.put(Check.WITHHELD, withheld);
        var checks = new StringBuilder();
        for (var check : Check.values()) {
            if (!checks.isEmpty()) {
                checks.append(',');
            }
            checks.append('"').append(check.wireName()).append("\":\"")
                    .append(outcomes.getOrDefault(check, "not_applicable")).append('"');
        }
        return SelfCheckResult.parse("{\"pm_exec\":\"self_check\",\"checks\":{" + checks + "}}");
    }

    private static SelfCheckResult all(Outcome outcome) {
        Map<Check, Outcome> checks = new EnumMap<>(Check.class);
        for (var check : Check.values()) {
            checks.put(check, outcome);
        }
        return new SelfCheckResult(checks);
    }

    @Nested
    @DisplayName("the line")
    class Line {

        @Test
        @DisplayName("every check of the line is read")
        void everyCheckIsRead() throws Exception {
            var result = SelfCheckResult.parse(ALL_ENFORCED);

            assertAll("the checks and their effects are read",
                    () -> assertEquals(EnumSet.allOf(Check.class),
                            result.checks().keySet(), "every check is present"),
                    () -> assertTrue(result.filesystemEnforced(), "the filesystem check is enforced"),
                    () -> assertTrue(result.egressEnforced(), "the egress and resolver checks are enforced"),
                    () -> assertTrue(result.seccompEnforced(), "the seccomp check is enforced"),
                    () -> assertTrue(result.positiveControlsHeld(), "every positive control held"),
                    () -> assertEquals(Confinement.CONFINED, result.confinement(Confinement.CONFINED),
                            "the applied confinement stands"));
        }

        // Each first line breaks one rule of the self-check line: contract boundary literals.
        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {
                "",
                "{}",
                "{\"pm_exec\":\"launched\",\"checks\":{\"filesystem\":\"enforced\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"signal\":\"not_applicable\","
                        + "\"git_metadata\":\"enforced\",\"withheld\":\"enforced\"}}",
                "{\"pm_exec\":\"self_check\",\"checks\":{\"filesystem\":\"enforced\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"git_metadata\":\"enforced\","
                        + "\"withheld\":\"enforced\"}}",
                "{\"pm_exec\":\"self_check\",\"checks\":{\"filesystem\":\"enforced\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"signal\":\"not_applicable\","
                        + "\"memory\":\"enforced\"}}",
                "{\"pm_exec\":\"self_check\",\"checks\":{\"filesystem\":\"partial\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"signal\":\"not_applicable\","
                        + "\"git_metadata\":\"enforced\",\"withheld\":\"enforced\"}}",
                "{\"pm_exec\":\"self_check\",\"checks\":{\"filesystem\":\"enforced\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"signal\":\"not_applicable\","
                        + "\"git_metadata\":\"enforced\",\"withheld\":\"enforced\"},\"x\":1}",
                "{\"pm_exec\":\"self_check\",\"checks\":{\"filesystem\":\"enforced\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"signal\":\"not_applicable\","
                        + "\"git_metadata\":\"enforced\"}}",
                "{\"pm_exec\":\"self_check\",\"checks\":{\"filesystem\":\"enforced\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"signal\":\"not_applicable\","
                        + "\"withheld\":\"enforced\"}}",
                "{\"pm_exec\":\"self_check\",\"checks\":{\"filesystem\":\"enforced\",\"egress\":\"enforced\","
                        + "\"resolver\":\"enforced\",\"seccomp\":\"enforced\",\"signal\":\"not_applicable\","
                        + "\"git_metadata\":\"enforced\",\"withheld\":\"enforced\",\"other\":\"enforced\"}}"})
        @DisplayName("a line outside the one shape of a self-check is refused")
        void malformed(String line) {
            assertThrows(IOException.class, () -> SelfCheckResult.parse(line),
                    "the malformed self-check line is refused");
        }
    }

    @Nested
    @DisplayName("the effect on the recorded level")
    class Effects {

        @Test
        @DisplayName("a filesystem check that refused nothing makes the confinement unavailable")
        void filesystemUnavailable() throws Exception {
            var result = result("not_refusing", "enforced", "enforced", "enforced");

            assertAll("the filesystem check downgrades the confinement",
                    () -> assertFalse(result.filesystemEnforced(), "the filesystem check refused nothing"),
                    () -> assertEquals(Confinement.UNAVAILABLE, result.confinement(Confinement.CONFINED),
                            "the confinement is unavailable"));
        }

        @ParameterizedTest(name = "egress {0}, resolver {1}")
        @CsvSource(delimiter = '|', value = {"not_refusing|enforced", "enforced|not_refusing"})
        @DisplayName("a failed egress or resolver check makes the egress unenforced")
        void egressUnenforced(String egress, String resolver) throws Exception {
            var result = result("enforced", egress, resolver, "enforced");

            assertAll("the egress check downgrades the egress",
                    () -> assertFalse(result.egressEnforced(), "the egress or resolver check refused nothing"),
                    () -> assertEquals(Egress.UNENFORCED, result.egress(Egress.ENFORCED),
                            "the egress is unenforced"));
        }

        @Test
        @DisplayName("a seccomp check that refused nothing makes the filter unavailable")
        void seccompUnavailable() throws Exception {
            var result = result("enforced", "enforced", "enforced", "not_refusing");

            assertAll("the seccomp check downgrades the filter",
                    () -> assertFalse(result.seccompEnforced(), "the seccomp check refused nothing"),
                    () -> assertEquals(Seccomp.UNAVAILABLE, result.seccomp(Seccomp.ENFORCED),
                            "the filter is unavailable"));
        }

        @ParameterizedTest(name = "git_metadata {0}, withheld {1}")
        @CsvSource(delimiter = '|', value = {"not_refusing|enforced", "enforced|not_refusing"})
        @DisplayName("a failed git metadata or withheld check makes git_metadata unenforced")
        void gitMetadataUnenforced(String gitMetadata, String withheld) throws Exception {
            var result = result("enforced", "enforced", "enforced", "enforced", gitMetadata, withheld);

            assertAll("either failed check downgrades git metadata",
                    () -> assertFalse(result.gitMetadataEnforced(), "one of the two checks refused nothing"),
                    () -> assertEquals(JobRecord.GitMetadata.UNENFORCED,
                            result.gitMetadata(JobRecord.GitMetadata.ENFORCED),
                            "a job whose report says enforced reads unenforced"));
        }

        @Test
        @DisplayName("both git metadata and withheld checks enforced keep a reported enforced value")
        void gitMetadataEnforced() throws Exception {
            var result = SelfCheckResult.parse(ALL_ENFORCED);

            assertAll("both checks hold",
                    () -> assertTrue(result.gitMetadataEnforced(), "both checks are enforced"),
                    () -> assertEquals(JobRecord.GitMetadata.ENFORCED,
                            result.gitMetadata(JobRecord.GitMetadata.ENFORCED),
                            "the reported enforced value stands"));
        }

        @Test
        @DisplayName("a failed git check leaves the confinement as the filesystem check left it")
        void failedGitCheckKeepsConfinement() throws Exception {
            var result = result("enforced", "enforced", "enforced", "enforced", "not_refusing", "enforced");

            assertAll("only git metadata is downgraded",
                    () -> assertEquals(Confinement.CONFINED, result.confinement(Confinement.CONFINED),
                            "the confinement stays confined"),
                    () -> assertEquals(JobRecord.GitMetadata.UNENFORCED,
                            result.gitMetadata(JobRecord.GitMetadata.ENFORCED),
                            "git metadata becomes unenforced"));
        }
    }

    @Nested
    @DisplayName("the refusal")
    class Refusals {

        @Test
        @DisplayName("a failed positive control refuses every job")
        void positiveControl() {
            var result = all(Outcome.CONTROL_FAILED);

            assertAll("a failed control refuses whatever the profile needs",
                    () -> assertFalse(result.positiveControlsHeld(), "a positive control failed"),
                    () -> assertEquals(Refusal.POSITIVE_CONTROL_FAILED, result.refusal(Set.of()).orElseThrow(),
                            "the refusal names the failed control"));
        }

        @ParameterizedTest(name = "git_metadata {0}, withheld {1}")
        @CsvSource(delimiter = '|', value = {"control_failed|enforced", "enforced|control_failed"})
        @DisplayName("a failed positive control of either new check refuses the start")
        void failedNewControlRefuses(String gitMetadata, String withheld) throws Exception {
            var result = result("enforced", "enforced", "enforced", "enforced", gitMetadata, withheld);

            assertAll("a failed new control refuses",
                    () -> assertFalse(result.positiveControlsHeld(), "the new positive control failed"),
                    () -> assertEquals(Refusal.POSITIVE_CONTROL_FAILED, result.refusal(Set.of()).orElseThrow(),
                            "the refusal names the failed control"));
        }

        @Test
        @DisplayName("a needed mechanism the check did not establish is named")
        void neededMechanism() throws Exception {
            var result = result("not_refusing", "not_refusing", "enforced", "not_refusing");

            assertAll("each unmet need is named",
                    () -> assertEquals(Refusal.CONFINEMENT_UNAVAILABLE,
                            result.refusal(Set.of(Need.FILESYSTEM)).orElseThrow(),
                            "the filesystem need names confinement_unavailable"),
                    () -> assertEquals(Refusal.EGRESS_UNENFORCED,
                            result.refusal(Set.of(Need.EGRESS)).orElseThrow(),
                            "the egress need names egress_unenforced"),
                    () -> assertEquals(Refusal.SECCOMP_UNAVAILABLE,
                            result.refusal(Set.of(Need.SECCOMP)).orElseThrow(),
                            "the seccomp need names seccomp_unavailable"));
        }

        @Test
        @DisplayName("a job whose every needed mechanism holds is admitted")
        void everyNeedMet() throws Exception {
            var result = SelfCheckResult.parse(ALL_ENFORCED);

            assertTrue(result.refusal(Set.of(Need.values())).isEmpty(),
                    "no need is refused when every mechanism holds");
        }
    }
}
