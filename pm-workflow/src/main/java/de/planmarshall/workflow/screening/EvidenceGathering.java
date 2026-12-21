/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import de.planmarshall.core.build.FailureFingerprint;
import de.planmarshall.core.findings.CheckResults;
import de.planmarshall.core.findings.CheckResults.CheckResult;
import de.planmarshall.core.findings.CheckResults.Status;
import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The pure in-repo evidence gathering of the five remediation facts classes {@code ci}, {@code analysis},
 * {@code review}, {@code merge_conflict} and {@code qgate} (Workflow DSL Specification § Remediation Policy Units; Unit
 * Template item 1). The inputs are the values a gather job hands in; the envelopes are {@link FailureEnvelope} values
 * whose fingerprints are computed by {@link FailureFingerprint} (never a second normalisation). The registration of
 * each gather as a server job, and the fill of the inputs from the provider reads, are the assembly's (Plan Parameters
 * R24: owed to {@code plan-marshall-mcp}).
 * <p>
 * Each class carries its no-verdict kind: a gathering problem is itself remediable as a failure envelope of that kind.
 * The base result is a value the caller hands in ({@link BaseVerdict}) — never computed or fetched here; {@link #route}
 * routes on it only: a red the base verdict shows is {@link Route#BASELINE_RED} and never reaches {@code decide}.
 *
 * @since 0.1
 */
@UtilityClass
public class EvidenceGathering {

    /** The no-verdict kind of the CI class, for a failed gather constituent. */
    public static final String NO_VERDICT_INFRA = "infra";

    /** The no-verdict kind of the analysis class. */
    public static final String NO_VERDICT_UNDECIDABLE = "undecidable";

    /** The no-verdict kind of the review class. */
    public static final String NO_VERDICT_EVIDENCE_MISSING = "evidence_missing";

    /**
     * The no-verdict kind a class maps a failed gather to.
     *
     * @since 0.1
     */
    public enum NoVerdict {
        /** CI constituent failure. */
        INFRA(NO_VERDICT_INFRA),
        /** Analysis or merge-conflict gather that could not decide. */
        UNDECIDABLE(NO_VERDICT_UNDECIDABLE),
        /** Review or Q-Gate evidence that is missing. */
        EVIDENCE_MISSING(NO_VERDICT_EVIDENCE_MISSING);

        private final String wireName;

        NoVerdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the no-verdict kind in the failure envelope */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The result of one gather: the failure envelopes to persist and the class's no-verdict kind.
     *
     * @param envelopes the gathered envelopes, in input order
     * @param noVerdict the no-verdict kind of the class
     * @since 0.1
     */
    public record Gathered(List<FailureEnvelope> envelopes, NoVerdict noVerdict) {

        /** @throws NullPointerException if an argument is {@code null} */
        public Gathered {
            envelopes = List.copyOf(Objects.requireNonNull(envelopes, "envelopes"));
            Objects.requireNonNull(noVerdict, "noVerdict");
        }

        /** @return the no-verdict kind's wire name */
        public String noVerdictKind() {
            return noVerdict.wireName();
        }
    }

    /**
     * The base verdict the caller hands in: the fingerprints the base shows red.
     *
     * @param fingerprints the failure fingerprints the base shows
     * @since 0.1
     */
    public record BaseVerdict(Set<String> fingerprints) {

        /** @throws NullPointerException if the set or an element is {@code null} */
        public BaseVerdict {
            fingerprints = Set.copyOf(Objects.requireNonNull(fingerprints, "fingerprints"));
        }

        /**
         * @param fingerprint a failure fingerprint
         * @return whether the base shows a red with that fingerprint
         */
        public boolean shows(String fingerprint) {
            return fingerprints.contains(Objects.requireNonNull(fingerprint, "fingerprint"));
        }

        /**
         * @param failures the current failures
         * @return whether the base shows every failure with the same fingerprints
         */
        public boolean showsAll(List<FailureEnvelope> failures) {
            return !failures.isEmpty() && failures.stream().allMatch(failure -> shows(failure.fingerprint()));
        }
    }

    /**
     * Where a gathered red routes: {@code resolved} for no failure, {@code baseline_red} for a red the handed-in base
     * verdict shows, and {@code decide} for every other red.
     *
     * @since 0.1
     */
    public enum Route {
        /** No failure remains. */
        RESOLVED("resolved"),
        /** Every failure is shown by the base verdict; kept from {@code decide}. */
        BASELINE_RED("baseline_red"),
        /** At least one failure is not shown by the base verdict; reaches {@code decide}. */
        DECIDE("decide");

        private final String wireName;

        Route(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the route */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One analysis-provider finding or failed gate condition.
     *
     * @param ruleId  the rule or condition identifier
     * @param file    the file the finding concerns, or {@code null}
     * @param line    the 1-based line, or {@code null}
     * @param message the provider message
     * @since 0.1
     */
    @lombok.Builder
    public record ProviderFinding(String ruleId, @Nullable String file, @Nullable Integer line, String message) {
    }

    /**
     * The analysis gather input: every configured provider's failed gate conditions and new findings.
     *
     * @param provider            the provider identifier
     * @param undecidable         whether the provider result could not be decided
     * @param failedGateConditions the failed quality-gate conditions
     * @param findings            the new findings
     * @since 0.1
     */
    @lombok.Builder
    public record AnalysisInput(String provider, boolean undecidable, List<String> failedGateConditions,
    List<ProviderFinding> findings) {

        /** @throws NullPointerException if a collection is {@code null} */
        public AnalysisInput {
            failedGateConditions = List.copyOf(Objects.requireNonNull(failedGateConditions, "failedGateConditions"));
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }
    }

    /**
     * One review finding with its externally authored text.
     *
     * @param id     the finding identity
     * @param kind     the finding kind
     * @param author   the author the text is attributed to
     * @param file     the file, or {@code null}
     * @param line     the 1-based line, or {@code null}
     * @param text     the externally authored text
     * @param security whether the finding is a security finding, which is never waivable
     * @since 0.1
     */
    @lombok.Builder
    public record ReviewFinding(String id, String kind, String author, @Nullable String file,
    @Nullable Integer line, String text, boolean security) {
    }

    /**
     * The review gather input: open findings and the missing-review-evidence states.
     *
     * @param reviewer        the reviewer or bot the input belongs to
     * @param notWired        whether a required reviewer is not wired
     * @param evidenceMissing whether required review evidence is missing
     * @param refusedHard     whether the reviewer refused hard (not retryable)
     * @param findings        the open review findings
     * @since 0.1
     */
    @lombok.Builder
    public record ReviewInput(String reviewer, boolean notWired, boolean evidenceMissing, boolean refusedHard,
    List<ReviewFinding> findings) {

        /** @throws NullPointerException if the findings list is {@code null} */
        public ReviewInput {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }
    }

    /**
     * One conflicted path of the rebase.
     *
     * @param path       the repository-relative path
     * @param baseCommit the base commit that touched the path, or {@code null}
     * @param message    the conflict message
     * @since 0.1
     */
    @lombok.Builder
    public record ConflictedPath(String path, @Nullable String baseCommit, String message) {
    }

    /**
     * The merge-conflict gather input.
     *
     * @param baseSha    the base commit the integration is against
     * @param remoteSha  the observed remote head
     * @param rebaseClean whether the server rebase settled clean
     * @param conflicts  the conflicted paths
     * @since 0.1
     */
    @lombok.Builder
    public record MergeConflictInput(String baseSha, String remoteSha, boolean rebaseClean,
    List<ConflictedPath> conflicts) {

        /** @throws NullPointerException if the conflicts list is {@code null} */
        public MergeConflictInput {
            conflicts = List.copyOf(Objects.requireNonNull(conflicts, "conflicts"));
        }
    }

    /**
     * One blocking Q-Gate finding.
     *
     * @param ruleId  the rule identifier
     * @param file    the file the finding concerns, or {@code null}
     * @param line    the 1-based line, or {@code null}
     * @param message the finding message
     * @since 0.1
     */
    @lombok.Builder
    public record QGateFinding(String ruleId, @Nullable String file, @Nullable Integer line, String message) {
    }

    /**
     * The Q-Gate gather input.
     *
     * @param phase           the calling phase
     * @param evidenceMissing whether the persisted findings could not be read
     * @param findings        the blocking findings
     * @since 0.1
     */
    @lombok.Builder
    public record QGateInput(String phase, boolean evidenceMissing, List<QGateFinding> findings) {

        /** @throws NullPointerException if the findings list is {@code null} */
        public QGateInput {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }
    }

    private static final int MESSAGE_BOUND = FailureEnvelope.MAX_MESSAGE_CODE_POINTS;

    /**
     * Gathers CI failure envelopes from a neutral check-results value.
     *
     * @param gatherStateId the gather state id
     * @param gatherJobId   the gather job id, or {@code null}
     * @param recordedAt    the recording instant
     * @param results       the check results of the head
     * @param baseVerdict   the base verdict handed in, or {@code null} when none was measured
     * @return the CI envelopes and the class's no-verdict kind
     */
    public static Gathered gatherCi(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            CheckResults results, @Nullable BaseVerdict baseVerdict) {
        Objects.requireNonNull(results, "results");
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        for (var check : results.checks()) {
            if (check.status() == Status.SUCCESS) {
                continue;
            }
            final String kind;
            final String message;
            if (check.status() == Status.FAILURE) {
                kind = check.kind() == null ? "unknown" : check.kind();
                message = check.message() != null ? check.message()
                        : "CI check '%s' failed".formatted(check.name());
            } else if (check.status() == Status.TIMED_OUT) {
                kind = "timed_out";
                message = check.message() != null ? check.message()
                        : "CI check '%s' timed out".formatted(check.name());
            } else {
                kind = NO_VERDICT_INFRA;
                message = check.message() != null ? check.message()
                        : "CI check '%s' ended %s".formatted(check.name(), check.status().wireName());
            }
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.CI, kind,
                    results.source() + "/" + check.name(), null, null, message, check.excerptUri(), true, true,
                    baseVerdict, next));
        }
        return new Gathered(envelopes, NoVerdict.INFRA);
    }

    /**
     * Gathers analysis failure envelopes from the configured analysis providers.
     *
     * @param gatherStateId the gather state id
     * @param gatherJobId   the gather job id, or {@code null}
     * @param recordedAt    the recording instant
     * @param input         the analysis input
     * @return the analysis envelopes and the class's no-verdict kind
     */
    public static Gathered gatherAnalysis(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            AnalysisInput input) {
        Objects.requireNonNull(input, "input");
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.undecidable()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.ANALYSIS,
                    NO_VERDICT_UNDECIDABLE, input.provider(), null, null,
                    "analysis provider '%s' is undecidable".formatted(input.provider()), null, false, true, null,
                    next));
            return new Gathered(envelopes, NoVerdict.UNDECIDABLE);
        }
        for (var condition : input.failedGateConditions()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.ANALYSIS, "gate_failed",
                    input.provider(), null, null, "gate condition '%s' failed".formatted(condition), null, false, true,
                    null, next));
        }
        for (var finding : input.findings()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.ANALYSIS, "findings",
                    input.provider(), finding.file(), finding.line(), finding.message(), null, false, true, null,
                    next));
        }
        return new Gathered(envelopes, NoVerdict.UNDECIDABLE);
    }

    /**
     * Gathers review failure envelopes from the review findings and the missing-evidence states.
     *
     * @param gatherStateId the gather state id
     * @param gatherJobId   the gather job id, or {@code null}
     * @param recordedAt    the recording instant
     * @param input         the review input
     * @return the review envelopes and the class's no-verdict kind
     */
    public static Gathered gatherReview(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            ReviewInput input) {
        Objects.requireNonNull(input, "input");
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.notWired()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.REVIEW, "not_wired",
                    input.reviewer(), null, null, "reviewer '%s' is not wired".formatted(input.reviewer()), null,
                    false, true, null, next));
        }
        if (input.evidenceMissing()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.REVIEW,
                    NO_VERDICT_EVIDENCE_MISSING, input.reviewer(), null, null,
                    "review evidence of '%s' is missing".formatted(input.reviewer()), null, false, true, null,
                    next));
        }
        if (input.refusedHard()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.REVIEW, "refused_hard",
                    input.reviewer(), null, null, "reviewer '%s' refused hard".formatted(input.reviewer()), null,
                    false, true, null, next));
        }
        for (var finding : input.findings()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.REVIEW, finding.kind(),
                    input.reviewer() + "/" + finding.author(), finding.file(), finding.line(), finding.text(), null,
                    false, !finding.security(), null, next));
        }
        return new Gathered(envelopes, NoVerdict.EVIDENCE_MISSING);
    }

    /**
     * Gathers merge-conflict failure envelopes from the conflicted paths.
     *
     * @param gatherStateId the gather state id
     * @param gatherJobId   the gather job id, or {@code null}
     * @param recordedAt    the recording instant
     * @param input         the merge-conflict input
     * @return the merge-conflict envelopes and the class's no-verdict kind
     */
    public static Gathered gatherMergeConflict(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            MergeConflictInput input) {
        Objects.requireNonNull(input, "input");
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.rebaseClean()) {
            return new Gathered(envelopes, NoVerdict.UNDECIDABLE);
        }
        if (input.conflicts().isEmpty()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.MERGE_CONFLICT,
                    NO_VERDICT_UNDECIDABLE, "git", null, null,
                    "the merge conflict of '%s' onto '%s' could not be observed".formatted(input.remoteSha(),
                            input.baseSha()), null, false, false, null, next));
            return new Gathered(envelopes, NoVerdict.UNDECIDABLE);
        }
        for (var conflict : input.conflicts()) {
            var message = conflict.message().isBlank()
                    ? "merge conflict in '%s'".formatted(conflict.path()) : conflict.message();
            if (conflict.baseCommit() != null) {
                message = "conflict at '" + conflict.path() + "' (base commit " + conflict.baseCommit() + "): "
                        + message;
            }
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.MERGE_CONFLICT, "conflict",
                    "git", conflict.path(), null, message, null, false, false, null, next));
        }
        return new Gathered(envelopes, NoVerdict.UNDECIDABLE);
    }

    /**
     * Gathers Q-Gate failure envelopes from the phase's blocking findings.
     *
     * @param gatherStateId the gather state id
     * @param gatherJobId   the gather job id, or {@code null}
     * @param recordedAt    the recording instant
     * @param input         the Q-Gate input
     * @return the Q-Gate envelopes and the class's no-verdict kind
     */
    public static Gathered gatherQGate(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            QGateInput input) {
        Objects.requireNonNull(input, "input");
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.evidenceMissing()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.QGATE,
                    NO_VERDICT_EVIDENCE_MISSING, "qgate", null, null,
                    "the Q-Gate findings of phase '%s' are missing".formatted(input.phase()), null, false, true,
                    null, next));
            return new Gathered(envelopes, NoVerdict.EVIDENCE_MISSING);
        }
        for (var finding : input.findings()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, FailureClass.QGATE, "finding",
                    finding.ruleId(), finding.file(), finding.line(), finding.message(), null, false, true, null,
                    next));
        }
        return new Gathered(envelopes, NoVerdict.EVIDENCE_MISSING);
    }

    /**
     * Routes a gathered red on the handed-in base verdict only: no failure is {@link Route#RESOLVED}, a red the base
     * verdict shows with every fingerprint is {@link Route#BASELINE_RED} and never reaches {@code decide}, and any
     * other red reaches {@link Route#DECIDE}.
     *
     * @param failures    the gathered envelopes
     * @param baseVerdict the base verdict handed in
     * @return the route
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Route route(List<FailureEnvelope> failures, BaseVerdict baseVerdict) {
        Objects.requireNonNull(failures, "failures");
        Objects.requireNonNull(baseVerdict, "baseVerdict");
        if (failures.isEmpty()) {
            return Route.RESOLVED;
        }
        return baseVerdict.showsAll(failures) ? Route.BASELINE_RED : Route.DECIDE;
    }

    /**
     * Extracts the external items a review gather hands to the screener, in finding order.
     *
     * @param input the review input
     * @return the external items with their structured fields
     */
    public static List<ScreeningVerdicts.ExternalItem> reviewExternalItems(ReviewInput input) {
        Objects.requireNonNull(input, "input");
        return input.findings().stream()
                .map(finding -> new ScreeningVerdicts.ExternalItem(finding.id(), finding.text(), finding.author(),
                        finding.file(), finding.line(), finding.kind()))
                .toList();
    }

    private static FailureEnvelope envelope(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            FailureClass failureClass, String kind, String source, @Nullable String file, @Nullable Integer line,
            String rawMessage, @Nullable String excerptUri, boolean baselineEligible, boolean waivable,
            @Nullable BaseVerdict baseVerdict, int[] nextId) {
        var message = line(rawMessage);
        var fingerprint = FailureFingerprint.of(failureClass.wireName(), kind, file, message);
        var baseline = baselineEligible && baseVerdict != null && baseVerdict.shows(fingerprint);
        return FailureEnvelope.builder()
                .failureId("FL-" + nextId[0]++)
                .gatherJobId(gatherJobId)
                .gatherStateId(gatherStateId)
                .failureClass(failureClass)
                .kind(kind)
                .source(source)
                .file(file)
                .line(line)
                .message(message)
                .fingerprint(fingerprint)
                .excerptUri(excerptUri)
                .baseline(baseline)
                .gate(null)
                .waivable(waivable)
                .recordedAt(recordedAt)
                .build();
    }

    private static String line(String raw) {
        var cleaned = raw.replace('\r', ' ').replace('\n', ' ').strip();
        if (cleaned.isEmpty()) {
            cleaned = "gathered failure";
        }
        if (cleaned.codePointCount(0, cleaned.length()) > MESSAGE_BOUND) {
            cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, MESSAGE_BOUND));
        }
        return cleaned;
    }
}
