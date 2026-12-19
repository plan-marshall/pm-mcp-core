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
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The disposition write seam (Store Schemas § Server-Written Resolution, § Closed Suppression Reason, § A
 * {@code FIX} Reply Follows the Fix, § Re-Disposition of a Transmitted Finding, Phase Workflows § Unified Triage):
 * over a stored {@link Finding} and a submitted disposition it refuses a disposition that contradicts the record,
 * refuses any disposition but {@code FIX} of a security finding (source {@code security_audit} or type
 * {@code security_guard_removed}), refuses a {@code SUPPRESS} without a reason or with a reason the record cannot
 * support, derives the {@code resolution} by the specification's table, and reports whether the reply is
 * transmittable (a {@code FIX} reply only once the finding resolves {@code fixed}).
 * <p>
 * A finding whose {@code transmit_outcome} is {@code sent} may be re-dispositioned only together with a new
 * {@code reply_text} (the stored reply is {@code disposition_rationale}); a bare re-disposition, with the same reply
 * or none, is refused with {@code invalid_link_args} naming the finding. With a new reply the recorded disposition and
 * suppress reason no longer contradict the submission, so the resolution is re-derived from the new disposition and
 * the reply is transmittable again when the derivation allows it (a {@code FIX} reply only once the finding resolves
 * {@code fixed}). A record holding a refuted claim and a record resolved {@code rejected} refuse
 * every submission but {@code claim_refuted}, transmitted or not; a finding not yet transmitted still refuses a
 * disposition or suppress reason that contradicts its record.
 * <p>
 * The rules that need evidence outside the record are ports whose adapters belong to the assembly: the job records
 * (a job of the plan executed at or after the raised head, its executed-at instant and cited result, for a
 * {@code claim_refuted} job id), the findings ledger (the named finding of a {@code duplicate}), the delivered skills
 * (a {@code rule_exception}), the git attributes at the finding's raised head (a {@code generated_code}) and the
 * plan's standing decisions (a cited {@code amendments[]} entry or ADR id of an {@code ACCEPT}). For a
 * {@code claim_refuted} job id the seam itself checks that the resolved job's executed-at instant lies at or after
 * the finding's {@code created_at} (the instant it was raised at its {@code raised_at_head}) and that the job cites
 * a result; a job that ran before the finding was raised or cites no result is refused. A refusal carries the code
 * {@code invalid_link_args} and names the finding and the cause; it writes nothing.
 *
 * @since 0.1
 */
@UtilityClass
public class DispositionSeam {

    /** The refusal code of a disposition the seam refuses. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The job-id grammar of a plan job record ({@code ^[bcglpv]-[0-9a-f]{16}$}). */
    private static final Pattern JOB_ID = Pattern.compile("^[bcglpv]-[0-9a-f]{16}$");

    /** The file:line reference grammar of a suppression evidence ref. */
    private static final Pattern FILE_LINE = Pattern.compile("^[^\\s]+:[1-9]\\d*$");

    /** The URL reference grammar of a suppression evidence ref. */
    private static final Pattern URL = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*://[^\\s]+$");

    /**
     * One job resolved for a {@code claim_refuted} reference.
     *
     * @param executedAt the instant the job executed
     * @param result     the job's cited result
     */
    public record JobExecution(Instant executedAt, String result) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public JobExecution {
            Objects.requireNonNull(executedAt, "executedAt");
            Objects.requireNonNull(result, "result");
        }
    }

    /** Resolves a job id of the plan to its job's executed-at instant and cited result. */
    @FunctionalInterface
    public interface JobRecordLookup {

        /**
         * Resolves a job of the plan executed at or after the given raised head. The adapter resolves that ordering
         * over the job records; the seam checks the resolved job's executed-at instant against the finding's
         * creation instant and checks the job's cited result.
         *
         * @param jobId        a job id
         * @param raisedAtHead the commit the finding was raised at
         * @return the job; empty when the plan holds no such job executed at or after that head
         */
        Optional<JobExecution> resolveJob(String jobId, String raisedAtHead);
    }

    /** Reads the current record of a finding from the plan's findings ledger. */
    @FunctionalInterface
    public interface FindingLookup {

        /**
         * @param findingId a finding id
         * @return the current record; empty when the ledger holds none
         */
        Optional<Finding> current(String findingId);
    }

    /** Resolves whether a rule of a delivered skill permits a finding. */
    @FunctionalInterface
    public interface RuleExceptionLookup {

        /**
         * @param finding     the finding
         * @param evidenceRef the skill file with its anchor
         * @return whether the rule permits the case
         */
        boolean permits(Finding finding, String evidenceRef);
    }

    /** Checks whether a path is generated or untracked at the finding's raised head. */
    @FunctionalInterface
    public interface GeneratedCodeLookup {

        /**
         * @param commitSha the finding's raised head
         * @param filePath  the finding's path
         * @return whether the path is untracked or marked generated/vendored at that commit
         */
        boolean isGenerated(String commitSha, String filePath);
    }

    /** Resolves whether a triage's evidence reference cites a standing decision of the plan. */
    @FunctionalInterface
    public interface StandingDecisionLookup {

        /**
         * @param finding     the finding
         * @param evidenceRef the cited {@code amendments[]} entry or ADR id
         * @return whether the plan resolves that standing decision
         */
        boolean cites(Finding finding, String evidenceRef);
    }

    /**
     * The ports a {@link DispositionSeam} evaluation reads outside the stored finding.
     *
     * @param jobRecords        the job records of the plan
     * @param findings          the findings ledger of the plan
     * @param ruleExceptions    the delivered-skills rule check
     * @param generatedCode     the git-attributes check
     * @param standingDecisions the plan's standing-decision lookup
     */
    @Builder
    public record Ports(JobRecordLookup jobRecords, FindingLookup findings, RuleExceptionLookup ruleExceptions,
    GeneratedCodeLookup generatedCode, StandingDecisionLookup standingDecisions) {

        /**
         * @throws NullPointerException if a port is {@code null}
         */
        public Ports {
            Objects.requireNonNull(jobRecords, "jobRecords");
            Objects.requireNonNull(findings, "findings");
            Objects.requireNonNull(ruleExceptions, "ruleExceptions");
            Objects.requireNonNull(generatedCode, "generatedCode");
            Objects.requireNonNull(standingDecisions, "standingDecisions");
        }
    }

    /**
     * A submitted triage disposition.
     *
     * @param disposition    the disposition ({@code FIX}, {@code ACCEPT} or {@code SUPPRESS})
     * @param suppressReason the closed suppression reason of a {@code SUPPRESS}; {@code null} otherwise
     * @param evidenceRef    the evidence reference of a {@code SUPPRESS} (job id, finding id, skill anchor, file:line,
     *                       URL) or of a cited standing decision; nullable
     * @param replyText      the reply text; nullable
     */
    @Builder
    public record Submission(Disposition disposition, @Nullable SuppressReason suppressReason,
    @Nullable String evidenceRef, @Nullable String replyText) {

        /**
         * @throws NullPointerException if the disposition is {@code null}
         */
        public Submission {
            Objects.requireNonNull(disposition, "disposition");
        }
    }

    /** The outcome of the disposition write seam check. */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The disposition is consistent and written; the derived resolution and whether the reply is transmittable.
     *
     * @param resolution         the server-derived resolution
     * @param replyTransmittable whether the reply may be transmitted
     */
    public record Accepted(Resolution resolution, boolean replyTransmittable) implements Outcome {
    }

    /**
     * The disposition contradicts the record or lacks its evidence; the detail names the finding and the cause.
     *
     * @param detail the cause, naming the finding
     */
    public record Refused(String detail) implements Outcome {

        /**
         * @throws NullPointerException if the detail is {@code null}
         */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }

        /** @return the refusal code, always {@value #INVALID_LINK_ARGS} */
        public String code() {
            return INVALID_LINK_ARGS;
        }
    }

    /**
     * Checks and derives the resolution of one submitted disposition over a stored finding.
     *
     * @param finding    the stored finding
     * @param submission the submitted disposition
     * @param ports      the lookups outside the record
     * @return the derived resolution and transmittability, or the refusal naming finding and cause
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Outcome evaluate(Finding finding, Submission submission, Ports ports) {
        Objects.requireNonNull(finding, "finding");
        Objects.requireNonNull(submission, "submission");
        Objects.requireNonNull(ports, "ports");
        if (finding.source() == FindingSourceKind.SECURITY_AUDIT && submission.disposition() != Disposition.FIX) {
            return new Refused(refusal(finding, "a security finding accepts only FIX"));
        }
        if (finding.findingType() == FindingType.SECURITY_GUARD_REMOVED
                && submission.disposition() != Disposition.FIX) {
            return new Refused(refusal(finding, "a security_guard_removed finding accepts only FIX"));
        }
        var transmitted = finding.transmitOutcome() == TransmitOutcome.SENT;
        if (transmitted && !hasNewReply(finding, submission)) {
            return new Refused(refusal(finding,
                    "a bare re-disposition of a transmitted finding requires a new reply_text"));
        }
        var contradiction = contradiction(finding, submission, !transmitted);
        if (contradiction.isPresent()) {
            return new Refused(refusal(finding, contradiction.get()));
        }
        return switch (submission.disposition()) {
            case FIX -> fix(finding);
            case ACCEPT -> accept(finding, submission, ports);
            case SUPPRESS -> suppress(finding, submission, ports);
        };
    }

    private static boolean hasNewReply(Finding finding, Submission submission) {
        var reply = submission.replyText();
        if (blank(reply) || finding.dispositionRationale() == null) {
            return !blank(reply);
        }
        return !normalizeReply(reply).equals(normalizeReply(finding.dispositionRationale()));
    }

    private static String normalizeReply(String reply) {
        return reply.strip().replaceAll("\\p{javaWhitespace}+", " ");
    }

    private static Optional<String> contradiction(Finding finding, Submission submission, boolean recordedContradicts) {
        if (finding.evidence() != null && finding.evidence().claimRefuted() && !claimRefuted(submission)) {
            return Optional.of("the record holds a refuted claim, so only claim_refuted is consistent");
        }
        if (finding.resolution() == Resolution.REJECTED && !claimRefuted(submission)) {
            return Optional.of("the finding is recorded rejected, so only claim_refuted is consistent");
        }
        if (recordedContradicts) {
            if (finding.disposition() != null && finding.disposition() != submission.disposition()) {
                return Optional.of("the disposition %s contradicts the recorded disposition %s"
                        .formatted(submission.disposition(), finding.disposition()));
            }
            if (finding.suppressReason() != null && finding.suppressReason() != submission.suppressReason()) {
                return Optional.of("the suppress reason %s contradicts the recorded reason %s"
                        .formatted(submission.suppressReason(), finding.suppressReason()));
            }
        }
        return Optional.empty();
    }

    private static boolean claimRefuted(Submission submission) {
        return submission.disposition() == Disposition.SUPPRESS
                && submission.suppressReason() == SuppressReason.CLAIM_REFUTED;
    }

    private static Outcome fix(Finding finding) {
        if (finding.resolution() == Resolution.FIXED) {
            return new Accepted(Resolution.FIXED, true);
        }
        return new Accepted(Resolution.PENDING, false);
    }

    private static Outcome accept(Finding finding, Submission submission, Ports ports) {
        if (finding.scopeClass() == ScopeClass.OUT_OF_FOOTPRINT) {
            return new Accepted(Resolution.TAKEN_INTO_ACCOUNT, true);
        }
        if (!blank(submission.evidenceRef())) {
            if (!ports.standingDecisions().cites(finding, submission.evidenceRef())) {
                return new Refused(refusal(finding,
                        "the standing decision '%s' does not resolve".formatted(submission.evidenceRef())));
            }
            return new Accepted(Resolution.TAKEN_INTO_ACCOUNT, true);
        }
        return new Accepted(Resolution.ACCEPTED, true);
    }

    private static Outcome suppress(Finding finding, Submission submission, Ports ports) {
        if (submission.suppressReason() == null) {
            return new Refused(refusal(finding, "a SUPPRESS disposition requires a suppress_reason"));
        }
        return switch (submission.suppressReason()) {
            case CLAIM_REFUTED -> claimRefuted(finding, submission, ports);
            case DUPLICATE -> duplicate(finding, submission, ports);
            case RULE_EXCEPTION -> ruleException(finding, submission, ports);
            case GENERATED_CODE -> generatedCode(finding, ports);
            case TOOL_LIMITATION -> toolLimitation(finding, submission);
        };
    }

    private static Outcome claimRefuted(Finding finding, Submission submission, Ports ports) {
        var ref = submission.evidenceRef();
        if (blank(ref)) {
            return new Refused(refusal(finding, "claim_refuted requires an evidence reference"));
        }
        if (FILE_LINE.matcher(ref).matches() || URL.matcher(ref).matches()) {
            return new Accepted(Resolution.SUPPRESSED, true);
        }
        if (!JOB_ID.matcher(ref).matches()) {
            return new Refused(refusal(finding,
                    "claim_refuted evidence '%s' is neither a job id nor a file:line or URL".formatted(ref)));
        }
        if (finding.raisedAtHead() == null) {
            return new Refused(refusal(finding, "claim_refuted requires a raised_at_head"));
        }
        var job = ports.jobRecords().resolveJob(ref, finding.raisedAtHead());
        if (job.isEmpty()) {
            return new Refused(refusal(finding, "the job '%s' does not resolve in the plan".formatted(ref)));
        }
        if (job.get().executedAt().isBefore(finding.createdAt())) {
            return new Refused(refusal(finding,
                    "the job '%s' executed before the finding was raised".formatted(ref)));
        }
        if (blank(job.get().result())) {
            return new Refused(refusal(finding, "the job '%s' cites no result".formatted(ref)));
        }
        return new Accepted(Resolution.REJECTED, true);
    }

    private static Outcome duplicate(Finding finding, Submission submission, Ports ports) {
        var ref = submission.evidenceRef();
        if (blank(ref)) {
            return new Refused(refusal(finding, "duplicate requires the named finding_id"));
        }
        var named = ports.findings().current(ref);
        if (named.isEmpty()) {
            return new Refused(refusal(finding, "the named finding '%s' does not exist".formatted(ref)));
        }
        var other = named.get();
        if (other.findingId().equals(finding.findingId())) {
            return new Refused(refusal(finding, "a finding is no duplicate of itself"));
        }
        if (finding.filePath() == null || !finding.filePath().equals(other.filePath())) {
            return new Refused(refusal(finding, "the named finding '%s' does not share the file_path".formatted(ref)));
        }
        var sameLine = finding.line() != null && finding.line().equals(other.line());
        var sameRule = finding.ruleId() != null && finding.ruleId().equals(other.ruleId());
        if (!sameLine && !sameRule) {
            return new Refused(refusal(finding,
                    "the named finding '%s' shares neither line nor rule_id".formatted(ref)));
        }
        if (other.resolution() == Resolution.SUPPRESSED
                && other.suppressReason() == SuppressReason.DUPLICATE) {
            return new Refused(refusal(finding, "the named finding '%s' is itself a duplicate".formatted(ref)));
        }
        return new Accepted(Resolution.SUPPRESSED, true);
    }

    private static Outcome ruleException(Finding finding, Submission submission, Ports ports) {
        var ref = submission.evidenceRef();
        if (blank(ref)) {
            return new Refused(refusal(finding, "rule_exception requires the skill anchor reference"));
        }
        if (!ports.ruleExceptions().permits(finding, ref)) {
            return new Refused(refusal(finding, "the rule of '%s' does not permit the case".formatted(ref)));
        }
        return new Accepted(Resolution.SUPPRESSED, true);
    }

    private static Outcome generatedCode(Finding finding, Ports ports) {
        var path = finding.filePath();
        if (blank(path)) {
            return new Refused(refusal(finding, "generated_code requires a file_path"));
        }
        if (finding.raisedAtHead() == null) {
            return new Refused(refusal(finding, "generated_code requires a raised_at_head"));
        }
        if (!ports.generatedCode().isGenerated(finding.raisedAtHead(), path)) {
            return new Refused(refusal(finding, "the path '%s' is not generated or untracked".formatted(path)));
        }
        return new Accepted(Resolution.SUPPRESSED, true);
    }

    private static Outcome toolLimitation(Finding finding, Submission submission) {
        if (blank(submission.replyText())) {
            return new Refused(refusal(finding, "tool_limitation requires a reply text saying what"));
        }
        return new Accepted(Resolution.SUPPRESSED, true);
    }

    private static String refusal(Finding finding, String cause) {
        return "finding %s: %s".formatted(finding.findingId(), cause);
    }

    private static boolean blank(@Nullable String value) {
        return value == null || value.isBlank();
    }
}
