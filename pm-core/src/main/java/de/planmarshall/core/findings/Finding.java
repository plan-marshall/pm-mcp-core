/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One finding as the findings ledger records it (PM-IMPL-1, PM-IMPL-2): a provider-neutral, normalized finding from
 * a quality gate, a review, a code analysis provider, a CI check or another producer of the closed
 * {@link FindingSourceKind} vocabulary. The components are exactly the members of the schema {@code FindingRecord}
 * (Store Schemas § Findings Ledger Record), in schema order, with {@code format_version} among them.
 * <p>
 * The compact constructor checks every rule the schema states and refuses a violation with an
 * {@link IllegalArgumentException} naming the rule. A required member that is {@code null} is refused with a
 * {@link NullPointerException} naming the member. Writing the record to the ledger is not part of this type.
 *
 * @param formatVersion        the version of the record format; always 1
 * @param findingId            the id of the finding, {@code F-} followed by digits
 * @param source               the kind of producer that filed the finding
 * @param findingType          the type of a finding whose producer declares one: a {@code mutation} finding carries
 *                             {@code surviving_mutant} or {@code not_mutated}; {@code security_guard_removed} is
 *                             carried by a {@code self_review} or {@code security_audit} source; every other finding
 *                             carries {@code null}
 * @param provider             the id of the provider iff {@code source} is {@link FindingSourceKind#ANALYSIS} (the
 *                             code analysis provider) or {@link FindingSourceKind#REVIEW} (the forge of the review
 *                             comment); {@code null} otherwise
 * @param ciFailure            the failed check iff {@code source} is {@link FindingSourceKind#CI}; {@code null}
 *                             otherwise
 * @param phase                the phase the finding was filed against; required for
 *                             {@link FindingSourceKind#QGATE}, else nullable
 * @param queueTaskId          the queue task whose submit filed the finding; nullable
 * @param batchId              the screening batch that ingested the finding's external text; nullable
 * @param screen               the screen of the finding's external text; {@code null} without external text
 * @param requirementRefs      the requirement ids or specification anchors the finding bears on; nullable
 * @param severity             the severity, set at creation; only the security calibration sets it once more, when the
 *                             fix commit of the finding's round exists
 * @param submittedSeverity    the severity the producer submitted, kept when the security calibration capped it; set
 *                             only for source {@link FindingSourceKind#SECURITY_AUDIT}, else {@code null}
 * @param security             the calibration facts of a security-audit finding; required for that source, {@code null}
 *                             for every other
 * @param blocking             whether the finding blocks its gate
 * @param status               the status in the finding's lifecycle
 * @param ruleId               the producer's identifier of the rule that created the finding; nullable
 * @param domain               the domain of the rule that created the finding; nullable
 * @param disposition          the triage disposition; nullable
 * @param suppressReason       the closed reason of a {@link Disposition#SUPPRESS}; {@code null} otherwise
 * @param introducedBy         the remediation fix whose changed lines the finding is located in; nullable
 * @param resolution           the server-written outcome of the finding
 * @param scopeClass           the classification of the finding's path against the footprint; nullable
 * @param carriedTo            where the finding was carried out of the plan; nullable
 * @param filePath             the path the finding names; nullable
 * @param line                 the line the finding names, at least 1; nullable
 * @param summary              the non-empty summary of the finding
 * @param body                 the full text of the finding, untrusted content; nullable
 * @param author               the structured provider login of the author of a review comment; nullable
 * @param botKind              the review-bot registry key resolved from the author; nullable
 * @param raisedAtHead         the HEAD the finding was raised against, 40 lower-case hexadecimal digits; required
 *                             for self-review, quality-gate, code-review, security-audit, architecture-gate and CI
 *                             findings, else nullable
 * @param reading              which of two review-code readings of a round filed the finding; nullable
 * @param reviewedCommitSha    the commit the reviewer covered, 40 lower-case hexadecimal digits; nullable
 * @param editMarker           the provider's update instant of an edited comment; nullable
 * @param evidence             the evidence a resolution rested on; nullable
 * @param providerRef          the coordinates of the finding on its provider; nullable
 * @param dispositionRationale the rationale of the disposition; nullable
 * @param transmitOutcome      the outcome of the outbound reply or dismissal
 * @param transmitReason       the reason the transmission did not fully succeed; {@code null} while
 *                             {@code transmitOutcome} is {@link TransmitOutcome#PENDING} or
 *                             {@link TransmitOutcome#SENT}
 * @param transmitDisposition  the disposition the last transmission carried; nullable
 * @param respondedAt          the instant the provider accepted the reply; nullable
 * @param resolveState         the state of the finding's provider thread
 * @param createdAt            the instant the finding was created
 * @param updatedAt            the instant of the last change of the finding; nullable
 * @since 0.1
 */
@Builder(toBuilder = true)
public record Finding(
int formatVersion,
String findingId,
FindingSourceKind source,
@Nullable FindingType findingType,
@Nullable String provider,
@Nullable CiFailure ciFailure,
@Nullable FindingPhase phase,
@Nullable String queueTaskId,
@Nullable String batchId,
@Nullable Screen screen,
@Nullable List<String> requirementRefs,
Severity severity,
@Nullable Severity submittedSeverity,
@Nullable Security security,
boolean blocking,
FindingStatus status,
@Nullable String ruleId,
@Nullable String domain,
@Nullable Disposition disposition,
@Nullable SuppressReason suppressReason,
@Nullable IntroducedBy introducedBy,
Resolution resolution,
@Nullable ScopeClass scopeClass,
@Nullable CarriedTo carriedTo,
@Nullable String filePath,
@Nullable Integer line,
String summary,
@Nullable String body,
@Nullable String author,
@Nullable String botKind,
@Nullable String raisedAtHead,
@Nullable Reading reading,
@Nullable String reviewedCommitSha,
@Nullable Instant editMarker,
@Nullable Evidence evidence,
@Nullable ProviderRef providerRef,
@Nullable String dispositionRationale,
TransmitOutcome transmitOutcome,
@Nullable TransmitReason transmitReason,
@Nullable String transmitDisposition,
@Nullable Instant respondedAt,
ResolveState resolveState,
Instant createdAt,
@Nullable Instant updatedAt) {

    /** The only version of the record format. */
    public static final int FORMAT_VERSION = 1;

    private static final Pattern FINDING_ID = Pattern.compile("^F-\\d+$");
    private static final Pattern QUEUE_TASK_ID = Pattern.compile("^qt-[0-9a-f]{16}$");
    private static final Pattern BATCH_ID = Pattern.compile("^BT-\\d+$");
    private static final Pattern BOT_KIND = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");
    /** 40 digits only: the schema {@code FindingRecord} admits no other length for a commit of the ledger. */
    private static final Pattern COMMIT_SHA = Pattern.compile("^[0-9a-f]{40}$");
    private static final int REQUIREMENT_REF_MAX_LENGTH = 120;
    private static final String CHARACTERS = " characters";
    private static final Set<FindingSourceKind> HEAD_REQUIRED = EnumSet.of(FindingSourceKind.SELF_REVIEW,
            FindingSourceKind.QGATE, FindingSourceKind.CODE_REVIEW, FindingSourceKind.SECURITY_AUDIT,
            FindingSourceKind.ARCH_GATE, FindingSourceKind.CI);

    /**
     * @throws NullPointerException     if a required member is {@code null}
     * @throws IllegalArgumentException if a rule of the schema is violated; the message names the rule
     */
    public Finding {
        Objects.requireNonNull(findingId, "finding_id");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(resolution, "resolution");
        Objects.requireNonNull(summary, "summary");
        Objects.requireNonNull(transmitOutcome, "transmit_outcome");
        Objects.requireNonNull(resolveState, "resolve_state");
        Objects.requireNonNull(createdAt, "created_at");
        requireThat(formatVersion == FORMAT_VERSION, "format_version must be " + FORMAT_VERSION);
        requireMatch(FINDING_ID, findingId, "finding_id");
        checkSourceMembers(source, provider, ciFailure, phase, raisedAtHead, providerRef);
        checkFindingType(source, findingType);
        requireThat((source == FindingSourceKind.SECURITY_AUDIT) == (security != null),
                "security is required iff source is security_audit");
        requireThat(source == FindingSourceKind.SECURITY_AUDIT || submittedSeverity == null,
                "submitted_severity is set only for source security_audit");
        requireThat(ruleId == null || !ruleId.isEmpty(), "rule_id must not be empty");
        requireThat(domain == null || !domain.isEmpty(), "domain must not be empty");
        requireMatchIfSet(QUEUE_TASK_ID, queueTaskId, "queue_task_id");
        requireMatchIfSet(BATCH_ID, batchId, "batch_id");
        if (requirementRefs != null) {
            requirementRefs = List.copyOf(requirementRefs);
            requireThat(requirementRefs.stream().allMatch(
                            ref -> !ref.isEmpty() && ref.length() <= REQUIREMENT_REF_MAX_LENGTH),
                    "every requirement_refs item must be 1 to " + REQUIREMENT_REF_MAX_LENGTH + CHARACTERS);
        }
        requireThat(line == null || line >= 1, "line must be at least 1");
        requireThat(!summary.isEmpty(), "summary must not be empty");
        requireThat((disposition == Disposition.SUPPRESS) == (suppressReason != null),
                "suppress_reason is set exactly for a SUPPRESS disposition");
        requireThat(resolution != Resolution.REJECTED || suppressReason == SuppressReason.CLAIM_REFUTED,
                "a rejected resolution requires suppress_reason claim_refuted");
        requireThat(suppressReason != SuppressReason.CLAIM_REFUTED
                || resolution == Resolution.REJECTED || resolution == Resolution.SUPPRESSED,
                "claim_refuted resolves rejected for a job id and suppressed for a file:line or URL");
        requireMatchIfSet(BOT_KIND, botKind, "bot_kind");
        requireMatchIfSet(COMMIT_SHA, raisedAtHead, "raised_at_head");
        requireMatchIfSet(COMMIT_SHA, reviewedCommitSha, "reviewed_commit_sha");
        requireThat(transmitReason == null
                || transmitOutcome != TransmitOutcome.PENDING && transmitOutcome != TransmitOutcome.SENT,
                "transmit_reason must be null when transmit_outcome is pending or sent");
    }

    private static void checkSourceMembers(FindingSourceKind source, @Nullable String provider, CiFailure ciFailure,
            FindingPhase phase, String raisedAtHead, ProviderRef providerRef) {
        var analysis = source == FindingSourceKind.ANALYSIS;
        requireThat(source.carriesProvider() == (provider != null),
                "provider is required iff source is analysis or review");
        requireThat(provider == null || FindingSourceKey.isProviderId(provider),
                "provider must match the provider id pattern");
        requireThat((source == FindingSourceKind.CI) == (ciFailure != null),
                "ci_failure is required iff source is ci");
        requireThat(source != FindingSourceKind.QGATE || phase != null, "phase is required for source qgate");
        requireThat(!HEAD_REQUIRED.contains(source) || raisedAtHead != null,
                "raised_at_head is required for source " + source.wireName());
        requireThat(analysis || providerRef == null || providerRef.issueKey() == null,
                "provider_ref.issue_key is set only for source analysis");
    }

    private static void checkFindingType(FindingSourceKind source, @Nullable FindingType findingType) {
        if (source == FindingSourceKind.MUTATION) {
            requireThat(findingType == FindingType.SURVIVING_MUTANT || findingType == FindingType.NOT_MUTATED,
                    "finding_type must be surviving_mutant or not_mutated for source mutation");
        } else if (findingType == FindingType.SECURITY_GUARD_REMOVED) {
            requireThat(source == FindingSourceKind.SELF_REVIEW || source == FindingSourceKind.SECURITY_AUDIT,
                    "finding_type security_guard_removed is limited to self_review or security_audit");
        } else {
            requireThat(findingType == null, "finding_type is null for a source other than mutation");
        }
    }

    private static void requireMatchIfSet(Pattern pattern, @Nullable String value, String member) {
        if (value != null) {
            requireMatch(pattern, value, member);
        }
    }

    private static void requireMatch(Pattern pattern, String value, String member) {
        requireThat(pattern.matcher(value).matches(), member + " must match " + pattern.pattern());
    }

    // javabugs:S6416 does not apply: the dataflow read the reproduced-test tie refusal as always throwing, but both
    // arms (`test_reproduced` with a test identity and `reasoned` without one) are reachable and tested.
    @SuppressWarnings("javabugs:S6416")
    private static void requireThat(boolean rule, String message) {
        if (!rule) {
            throw new IllegalArgumentException(message);
        }
    }

    /**
     * The remediation fix whose changed lines the finding is located in (member {@code introduced_by}, see Fix
     * Attribution).
     *
     * @param remediationClass the class of the remediation fix
     * @param round            the remediation round, at least 1
     * @param commitSha        the fix commit, 40 lower-case hexadecimal digits
     */
    public record IntroducedBy(RemediationClass remediationClass, Integer round, String commitSha) {

        private static final Pattern SHA = Pattern.compile("^[0-9a-f]{40}$");

        /**
         * @throws NullPointerException     if a member is {@code null}
         * @throws IllegalArgumentException if the round is below 1 or the commit is not a full SHA
         */
        public IntroducedBy {
            Objects.requireNonNull(remediationClass, "remediation_class");
            Objects.requireNonNull(round, "round");
            Objects.requireNonNull(commitSha, "commit_sha");
            requireThat(round >= 1, "introduced_by.round must be at least 1");
            requireThat(SHA.matcher(commitSha).matches(), "introduced_by.commit_sha must be a 40-digit SHA");
        }
    }

    /**
     * The failed CI check a finding of {@link FindingSourceKind#CI} reports (member {@code ci_failure}).
     *
     * @param checkName     the non-empty provider name of the failed check or pipeline job
     * @param failureClass  the class of the failure, from the provider's conclusion
     * @param failureKind   the kind of the failure, from the check's log
     * @param requiredCheck whether the check is required for the base branch, from the checks read at that moment; a
     *                      check the read does not mark required is filed with {@code blocking: false}
     */
    @Builder
    public record CiFailure(String checkName, FailureClass failureClass, FailureKind failureKind,
    boolean requiredCheck) {

        /**
         * @throws NullPointerException     if a member is {@code null}
         * @throws IllegalArgumentException if the check name is empty
         */
        public CiFailure {
            Objects.requireNonNull(checkName, "check_name");
            Objects.requireNonNull(failureClass, "failure_class");
            Objects.requireNonNull(failureKind, "failure_kind");
            requireThat(!checkName.isEmpty(), "ci_failure.check_name must not be empty");
        }

        /**
         * The closed class of a CI failure, from the provider's conclusion.
         */
        public enum FailureClass {
            /** The check failed. */
            FAILURE("failure"),
            /** The check was cancelled. */
            CANCELLED("cancelled"),
            /** The check timed out. */
            TIMED_OUT("timed_out"),
            /** The check waits for an action. */
            ACTION_REQUIRED("action_required"),
            /** The check is stale. */
            STALE("stale"),
            /** The check failed to start. */
            STARTUP_FAILURE("startup_failure"),
            /** The check was not triggered. */
            NOT_TRIGGERED("not_triggered"),
            /** The change has no checks. */
            NO_CHECKS("no_checks");

            private final String wireName;

            FailureClass(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<FailureClass> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /**
         * The closed kind of a CI failure, parsed from the check's log; {@link #UNKNOWN} is handled fail-closed.
         */
        public enum FailureKind {
            /** The build did not compile. */
            COMPILE("compile"),
            /** A test failed. */
            TEST("test"),
            /** A linter reported a violation. */
            LINT("lint"),
            /** A policy check failed. */
            POLICY("policy"),
            /** No parser recognised the log, or the log is unreadable. */
            UNKNOWN("unknown");

            private final String wireName;

            FailureKind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<FailureKind> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * The calibration facts of a security-audit finding (member {@code security}): required exactly for source
     * {@link FindingSourceKind#SECURITY_AUDIT} and null for every other source (Phase Workflows § Security Audit
     * Calibration).
     *
     * @param ingress            where attacker-controlled data enters on the path to the flaw
     * @param attackerPosition   the position of the attacker relative to the system
     * @param privilegesRequired the privileges the attacker needs
     * @param evidenceLevel      the strength of the evidence the finding rests on
     * @param reproducedTest     the failing test that reproduces the weakness; required exactly when
     *                           {@code evidenceLevel} is {@code test_reproduced}, else {@code null}
     * @param capRule            the server-written cap-table rule that lowered the severity; {@code null} when none
     *                           applied
     */
    @Builder
    public record Security(Ingress ingress, AttackerPosition attackerPosition,
    PrivilegesRequired privilegesRequired, EvidenceLevel evidenceLevel, @Nullable String reproducedTest,
    @Nullable String capRule) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if {@code reproducedTest} is blank or not tied to {@code test_reproduced}
         */
        public Security {
            Objects.requireNonNull(ingress, "security.ingress");
            Objects.requireNonNull(attackerPosition, "security.attacker_position");
            Objects.requireNonNull(privilegesRequired, "security.privileges_required");
            Objects.requireNonNull(evidenceLevel, "security.evidence_level");
            requireThat((evidenceLevel == EvidenceLevel.TEST_REPRODUCED) == (reproducedTest != null),
                    "reproduced_test is required iff evidence_level is test_reproduced");
            requireThat(reproducedTest == null || !reproducedTest.isBlank(),
                    "reproduced_test must not be blank");
        }

        /**
         * Where attacker-controlled data enters on the path to the flaw (member {@code security.ingress}).
         *
         * @param filePath the file of the ingress, non-empty
         * @param line     the line of the ingress, at least 1
         */
        public record Ingress(String filePath, Integer line) {

            /**
             * @throws NullPointerException     if a component is {@code null}
             * @throws IllegalArgumentException if the path is empty or the line is below 1
             */
            public Ingress {
                Objects.requireNonNull(filePath, "security.ingress.file_path");
                Objects.requireNonNull(line, "security.ingress.line");
                requireThat(!filePath.isEmpty(), "security.ingress.file_path must not be empty");
                requireThat(line >= 1, "security.ingress.line must be at least 1");
            }
        }

        /** The position of the attacker relative to the system (member {@code security.attacker_position}). */
        public enum AttackerPosition {
            /** An unauthenticated attacker over a network. */
            REMOTE_UNAUTHENTICATED("remote_unauthenticated"),
            /** An authenticated attacker over a network. */
            REMOTE_AUTHENTICATED("remote_authenticated"),
            /** An attacker adjacent to the system. */
            ADJACENT("adjacent"),
            /** A local attacker. */
            LOCAL("local"),
            /** A trusted operator. */
            TRUSTED_OPERATOR("trusted_operator");

            private final String wireName;

            AttackerPosition(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<AttackerPosition> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /** The privileges the attacker needs (member {@code security.privileges_required}). */
        public enum PrivilegesRequired {
            /** No privileges. */
            NONE("none"),
            /** Low privileges. */
            LOW("low"),
            /** High privileges. */
            HIGH("high");

            private final String wireName;

            PrivilegesRequired(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<PrivilegesRequired> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /** The strength of the evidence (member {@code security.evidence_level}). */
        public enum EvidenceLevel {
            /** Reasoned from the code. */
            REASONED("reasoned"),
            /** Reproduced by a test. */
            TEST_REPRODUCED("test_reproduced");

            private final String wireName;

            EvidenceLevel(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<EvidenceLevel> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * Which of two review-code readings of a round filed the finding (member {@code reading}); the wire
     * representation is the integer {@code 1} or {@code 2}.
     */
    public enum Reading {
        /** The first reading. */
        FIRST("1", 1),
        /** The second reading. */
        SECOND("2", 2);

        private final String wireName;
        private final int value;

        Reading(String wireName, int value) {
            this.wireName = wireName;
            this.value = value;
        }

        /** @return the name of the value in the findings store */
        public String wireName() {
            return wireName;
        }

        /** @return the integer the findings store records for this value */
        public int value() {
            return value;
        }

        /**
         * @param wireName the name of a value in the findings store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Reading> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }

        /**
         * @param value the integer a findings store records
         * @return the value of that integer; empty if no value has it
         */
        public static Optional<Reading> fromValue(int value) {
            return Arrays.stream(values()).filter(reading -> reading.value == value).findFirst();
        }
    }

    /**
     * The level-2 screen of a finding's external text (member {@code screen}).
     *
     * @param verdict  the verdict of the screen
     * @param withheld whether the text is withheld from every model; true iff the verdict is
     *                 {@link Verdict#SUSPICIOUS}
     * @param spans    the flagged spans of a suspicious text, operator and audit data only; empty if none
     */
    public record Screen(Verdict verdict, boolean withheld, List<Span> spans) {

        /**
         * @throws NullPointerException     if the verdict is {@code null}
         * @throws IllegalArgumentException if {@code withheld} disagrees with the verdict
         */
        public Screen {
            Objects.requireNonNull(verdict, "verdict");
            requireThat(withheld == (verdict == Verdict.SUSPICIOUS),
                    "screen.withheld must be true iff verdict is suspicious");
            spans = spans == null ? List.of() : List.copyOf(spans);
        }

        /**
         * One flagged span of a suspicious text.
         *
         * @param start  the start offset, at least 0
         * @param end    the end offset, at least 0
         * @param reason why the span is flagged, at most 200 characters
         */
        public record Span(int start, int end, String reason) {

            private static final int REASON_MAX_LENGTH = 200;

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if an offset is negative or the reason is too long
             */
            public Span {
                Objects.requireNonNull(reason, "reason");
                requireThat(start >= 0, "screen.spans.start must be at least 0");
                requireThat(end >= 0, "screen.spans.end must be at least 0");
                requireThat(reason.length() <= REASON_MAX_LENGTH,
                        "screen.spans.reason must be at most " + REASON_MAX_LENGTH + CHARACTERS);
            }
        }

        /**
         * The closed verdict of a screen; a missing or unparseable verdict is recorded {@link #SUSPICIOUS}.
         */
        public enum Verdict {
            /** The text is clean. */
            CLEAN("clean"),
            /** The text is suspicious and withheld. */
            SUSPICIOUS("suspicious");

            private final String wireName;

            Verdict(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<Verdict> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * Where a finding still pending after the merge was carried out of the plan (member {@code carried_to}).
     *
     * @param target    the kind of destination
     * @param ref       the inbox message id or lesson id
     * @param carriedAt the instant the destination accepted the record
     */
    public record CarriedTo(Target target, String ref, Instant carriedAt) {

        /**
         * @throws NullPointerException if a member is {@code null}
         */
        public CarriedTo {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(carriedAt, "carried_at");
        }

        /**
         * The closed kind of destination of a carried finding.
         */
        public enum Target {
            /** The inbox of the parent epic. */
            EPIC_INBOX("epic_inbox"),
            /** A lesson. */
            LESSON("lesson");

            private final String wireName;

            Target(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<Target> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * The evidence a resolution rested on (member {@code evidence}).
     *
     * @param evidenceClass the class of the evidence (member {@code class})
     * @param ref           the file and line, job id or URL the resolution rests on; nullable
     * @param claimRefuted  whether the evidence refutes the finding's claim
     */
    public record Evidence(EvidenceClass evidenceClass, @Nullable String ref, boolean claimRefuted) {

        /**
         * @throws NullPointerException if the class is {@code null}
         */
        public Evidence {
            Objects.requireNonNull(evidenceClass, "class");
        }

        /**
         * The closed class of evidence.
         */
        public enum EvidenceClass {
            /** No evidence. */
            NONE("none");

            private final String wireName;

            EvidenceClass(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<EvidenceClass> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * The coordinates of a finding on its provider, for the outbound reply or dismissal (member
     * {@code provider_ref}).
     *
     * @param prNumber    the number of the pull request, at least 1; nullable
     * @param threadId    the id of the review thread; nullable
     * @param commentId   the id of the comment; nullable
     * @param commentKind the kind of the comment; nullable
     * @param issueKey    the analysis provider's own key of the issue, at most 256 characters, set only for an
     *                    analysis finding; nullable
     */
    @Builder
    public record ProviderRef(@Nullable Integer prNumber, @Nullable String threadId, @Nullable String commentId,
    @Nullable CommentKind commentKind, @Nullable String issueKey) {

        private static final int ISSUE_KEY_MAX_LENGTH = 256;

        /**
         * @throws IllegalArgumentException if the pull-request number is less than 1 or the issue key is too long
         */
        public ProviderRef {
            requireThat(prNumber == null || prNumber >= 1, "provider_ref.pr_number must be at least 1");
            requireThat(issueKey == null || issueKey.length() <= ISSUE_KEY_MAX_LENGTH,
                    "provider_ref.issue_key must be at most " + ISSUE_KEY_MAX_LENGTH + CHARACTERS);
        }

        /**
         * The closed kind of a provider comment.
         */
        public enum CommentKind {
            /** A comment in a review thread. */
            REVIEW_THREAD("review_thread"),
            /** A comment on the issue of the pull request. */
            ISSUE_COMMENT("issue_comment"),
            /** The body of a review. */
            REVIEW_BODY("review_body");

            private final String wireName;

            CommentKind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the findings store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the findings store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<CommentKind> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }
}
