/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.store.WorkflowStatus.RoundRecord;
import de.planmarshall.workflow.ast.CallValue;

/**
 * The pure security-audit calibration helper (Phase Workflows § Security Audit Calibration, items 2 and 3): the
 * evidence level a finding earns and the severity its calibration facts allow. The caller that applies it to a finding
 * at filing is owed to {@code plan-marshall-mcp}.
 * <p>
 * The calibration is pure: the finding, the cap table, the plan's build jobs and the policy counter's round records
 * arrive as values. Only a {@code security_audit} finding is calibrated; every other finding keeps its mapped severity
 * unchanged. {@code test_reproduced} is accepted only when the finding's {@code evidence.ref} names a build job of the
 * plan's run that failed the named reproducing test AND one per-round record of the policy counter binds the finding to
 * that test and to its fix: the {@link RoundRecord} names this test for the finding's id and carries a fix commit. A
 * model-named {@code reproduced_test} that merely appears in a red job's failed tests is not bound to the finding and
 * records {@code reasoned}. A finding whose fix is not committed yet is therefore {@code reasoned}. Once the commit
 * stands in the round's record, the caller calibrates the finding again <em>as it was submitted</em>: the filed record
 * no longer names the test, so calibrating that one leaves it {@code reasoned}. The effective level then decides which
 * caps of the table hold.
 * <p>
 * The severity is the lowest of the submitted severity and every cap whose condition holds. Calibration runs on the
 * finding as submitted: the submitted value is {@code submitted_severity} when already set, and its {@code severity}
 * otherwise, and the caps only lower it. The submitted value is kept in {@code submitted_severity}, and
 * {@code security.cap_rule} carries the rule of the cap that lowered the severity; it is {@code null} when no cap
 * lowered it. A cap never raises a severity: a submission below every applicable cap is kept as submitted.
 * <p>
 * The shipped cap table is the {@code security_severity_caps} declaration of the unit {@code phase-6-finalize},
 * never a table in this class: the caller reads the effective declaration and turns its tokens into
 * {@link Cap} values with {@link #caps(CallValue)}. A token names a field of the {@code security} object, one of
 * its values and the highest severity that condition allows, in the form {@code <field>-<value>-<severity>} (for
 * example {@code evidence_level-reasoned-major}). {@link DeclarationBounds.CapTable} is the compiled bound of the
 * declaration and uses {@link Cap#parse(String)} for its closed shape.
 *
 * @since 0.1
 */
@UtilityClass
public class SecurityCalibration {

    /** The token separator between the field, the value and the severity of a cap row. */
    public static final String TOKEN_SEPARATOR = "-";

    /** The name of the field of the {@code security} object that names the evidence level. */
    public static final String EVIDENCE_LEVEL = "evidence_level";

    /** The name of the field of the {@code security} object that names the required privileges. */
    public static final String PRIVILEGES_REQUIRED = "privileges_required";

    /** The name of the field of the {@code security} object that names the attacker position. */
    public static final String ATTACKER_POSITION = "attacker_position";

    /** The closed fields a cap condition may name, each with the closed values of its field of the security object. */
    private static final Map<String, Set<String>> FIELD_VALUES = fieldValues();

    private static Map<String, Set<String>> fieldValues() {
        var fields = new LinkedHashMap<String, Set<String>>();
        fields.put(EVIDENCE_LEVEL, wireNames(Finding.Security.EvidenceLevel.values(),
                Finding.Security.EvidenceLevel::wireName));
        fields.put(PRIVILEGES_REQUIRED, wireNames(Finding.Security.PrivilegesRequired.values(),
                Finding.Security.PrivilegesRequired::wireName));
        fields.put(ATTACKER_POSITION, wireNames(Finding.Security.AttackerPosition.values(),
                Finding.Security.AttackerPosition::wireName));
        return Map.copyOf(fields);
    }

    private static <E> Set<String> wireNames(E[] values, Function<E, String> wireName) {
        var names = new HashSet<String>();
        for (var value : values) {
            names.add(wireName.apply(value));
        }
        return Set.copyOf(names);
    }

    /**
     * One cap of the table: the field and value of the {@code security} object it holds for, and the highest severity
     * it allows.
     *
     * @param field    one of {@code evidence_level}, {@code privileges_required} or {@code attacker_position}
     * @param value    a value of that field's closed enumeration
     * @param severity the highest severity the cap allows
     * @since 0.1
     */
    public record Cap(String field, String value, Severity severity) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the field is no field of the {@code security} object, the value is no
         *                                  value of that field, or the severity is not a value of the severity
         *                                  enumeration
         */
        public Cap {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(severity, "severity");
            var values = FIELD_VALUES.get(field);
            if (values == null) {
                throw new IllegalArgumentException("'%s' is no field of the security object".formatted(field));
            }
            if (!values.contains(value)) {
                throw new IllegalArgumentException(
                        "'%s' is no value of the security field '%s'".formatted(value, field));
            }
        }

        /**
         * @return the rule of the cap as the finding's {@code security.cap_rule} names it, {@code <field>: <value>}
         */
        public String rule() {
            return field + ": " + value;
        }

        /**
         * @return the declaration token of the cap, {@code <field>-<value>-<severity>}
         */
        public String token() {
            return field + TOKEN_SEPARATOR + value + TOKEN_SEPARATOR + severity.wireName();
        }

        /**
         * @param security the security facts of a finding
         * @return whether the cap's condition holds for those facts
         * @throws NullPointerException if the security facts are {@code null}
         */
        public boolean holds(Finding.Security security) {
            Objects.requireNonNull(security, "security");
            return switch (field) {
                case EVIDENCE_LEVEL -> security.evidenceLevel().wireName().equals(value);
                case PRIVILEGES_REQUIRED -> security.privilegesRequired().wireName().equals(value);
                case ATTACKER_POSITION -> security.attackerPosition().wireName().equals(value);
                default -> throw new IllegalStateException("unexpected security field: " + field);
            };
        }

        /**
         * Parses one declaration token of the cap table.
         *
         * @param token a token of the form {@code <field>-<value>-<severity>}; {@code null} is refused as empty
         * @return the cap the token names, or empty when the token is no cap of the closed shape
         */
        public static Optional<Cap> parse(@Nullable String token) {
            if (token == null) {
                return Optional.empty();
            }
            var parts = token.split(TOKEN_SEPARATOR, -1);
            if (parts.length != 3) {
                return Optional.empty();
            }
            var severity = Severity.fromWireName(parts[2]).orElse(null);
            var values = FIELD_VALUES.get(parts[0]);
            if (severity == null || values == null || !values.contains(parts[1])) {
                return Optional.empty();
            }
            return Optional.of(new Cap(parts[0], parts[1], severity));
        }
    }

    /**
     * One build job of the plan's run, as the calibration sees it: its job id and the failed tests its run reported.
     *
     * @param jobId       the identifier of the build job
     * @param failedTests the identities of the failed tests of its run; empty when the run reported none
     * @since 0.1
     */
    public record PlanBuildJob(String jobId, List<String> failedTests) {

        /**
         * @throws NullPointerException     if a component or an element is {@code null}
         * @throws IllegalArgumentException if the job id is blank or a failed test identity is blank
         */
        public PlanBuildJob {
            Objects.requireNonNull(jobId, "jobId");
            failedTests = List.copyOf(Objects.requireNonNull(failedTests, "failedTests"));
            if (jobId.isBlank()) {
                throw new IllegalArgumentException("jobId must not be blank");
            }
            for (var test : failedTests) {
                if (test.isBlank()) {
                    throw new IllegalArgumentException("a failed test identity must not be blank");
                }
            }
        }
    }

    /**
     * Calibrates one finding: the effective evidence level and the severity the cap table allows.
     *
     * @param finding       the finding as submitted, also when it is calibrated again
     * @param caps          the cap table in declaration order
     * @param planBuildJobs the build jobs of the plan's run
     * @param rounds        the policy counter's per-round records; the reproduced test is bound to the finding only
     *                      through a record that names it for the finding's id and carries a fix commit
     * @return the calibrated finding; a finding of another source than {@code security_audit} is returned unchanged
     * @throws NullPointerException     if an argument, an element or the security facts of a security-audit finding is
     *                                  {@code null}
     * @throws IllegalArgumentException if a security-audit finding carries no security facts
     */
    public static Finding calibrate(Finding finding, List<Cap> caps, List<PlanBuildJob> planBuildJobs,
            List<RoundRecord> rounds) {
        Objects.requireNonNull(finding, "finding");
        var table = List.copyOf(Objects.requireNonNull(caps, "caps"));
        var buildJobs = List.copyOf(Objects.requireNonNull(planBuildJobs, "planBuildJobs"));
        var roundRecords = List.copyOf(Objects.requireNonNull(rounds, "rounds"));
        if (finding.source() != FindingSourceKind.SECURITY_AUDIT) {
            return finding;
        }
        var security = finding.security();
        if (security == null) {
            throw new IllegalArgumentException("a security_audit finding carries its security facts");
        }
        var level = effectiveEvidenceLevel(finding, security.evidenceLevel(), buildJobs, roundRecords);
        var facts = securityWith(security, level, security.capRule());
        var submitted = finding.submittedSeverity() != null ? finding.submittedSeverity() : finding.severity();
        var severity = submitted;
        String capRule = null;
        for (var cap : table) {
            if (cap.holds(facts) && isLessSevere(cap.severity(), severity)) {
                severity = cap.severity();
                capRule = cap.rule();
            }
        }
        return finding.toBuilder()
                .severity(severity)
                .submittedSeverity(submitted)
                .security(securityWith(security, level, capRule))
                .build();
    }

    /**
     * Parses the declaration value of {@code security_severity_caps} into its caps, in declared order.
     *
     * @param value the declared value
     * @return the caps the value declares, in declaration order
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is no list of valid cap tokens
     */
    public static List<Cap> caps(CallValue value) {
        Objects.requireNonNull(value, "value");
        if (!(value instanceof CallValue.EnumList(var tokens))) {
            throw new IllegalArgumentException("security_severity_caps must be a list of cap tokens");
        }
        var caps = new ArrayList<Cap>(tokens.size());
        for (var token : tokens) {
            caps.add(Cap.parse(token).orElseThrow(
                    () -> new IllegalArgumentException("'%s' is no security cap token".formatted(token))));
        }
        return List.copyOf(caps);
    }

    private static Finding.Security.EvidenceLevel effectiveEvidenceLevel(Finding finding,
            Finding.Security.EvidenceLevel submitted, List<PlanBuildJob> planBuildJobs, List<RoundRecord> rounds) {
        if (submitted != Finding.Security.EvidenceLevel.TEST_REPRODUCED) {
            return submitted;
        }
        var evidence = finding.evidence();
        if (evidence == null || evidence.ref() == null) {
            return Finding.Security.EvidenceLevel.REASONED;
        }
        var ref = evidence.ref();
        var reproducedTest = finding.security().reproducedTest();
        var reproduced = reproducedTest != null && planBuildJobs.stream()
                .anyMatch(job -> job.jobId().equals(ref) && job.failedTests().contains(reproducedTest));
        var bound = rounds.stream()
                .anyMatch(round -> round.fixCommit() != null && reproducedTest != null
                        && reproducedTest.equals(round.reproducedTests().get(finding.findingId())));
        return reproduced && bound ? Finding.Security.EvidenceLevel.TEST_REPRODUCED
                : Finding.Security.EvidenceLevel.REASONED;
    }

    private static Finding.Security securityWith(Finding.Security security,
            Finding.Security.EvidenceLevel level, @Nullable String capRule) {
        return Finding.Security.builder()
                .ingress(security.ingress())
                .attackerPosition(security.attackerPosition())
                .privilegesRequired(security.privilegesRequired())
                .evidenceLevel(level)
                .reproducedTest(level == Finding.Security.EvidenceLevel.TEST_REPRODUCED
                        ? security.reproducedTest() : null)
                .capRule(capRule)
                .build();
    }

    private static boolean isLessSevere(Severity candidate, Severity current) {
        return candidate.ordinal() > current.ordinal();
    }
}
