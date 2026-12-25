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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.FailureFingerprint;
import de.planmarshall.core.findings.CheckResults;
import de.planmarshall.core.findings.CheckResults.Status;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;

/**
 * The pure in-repo evidence gathering of the five remediation facts classes {@code ci}, {@code analysis},
 * {@code review}, {@code merge_conflict} and {@code qgate} (Workflow DSL Specification § Remediation Policy Units; Unit
 * Template item 1). The inputs are the values a gather job hands in; the envelopes are {@link FailureEnvelope} values
 * whose fingerprints are computed by {@link FailureFingerprint} (never a second normalisation). The registration of
 * each gather as a server job, and the fill of the inputs from the provider reads, are the assembly's (Plan Parameters
 * R24: owed to {@code plan-marshall-mcp}).
 * <p>
 * Every kind is one the envelope schema closes for the class ({@link FailureClass#kinds()}); what the schema has no kind
 * for, as a reviewer that is not wired, is told by the message. Each class carries its no-verdict kind: a gathering
 * problem is itself remediable as a failure envelope of that kind.
 * The base result is a value the caller hands in ({@link BaseVerdict}) — never computed or fetched here; {@link #route}
 * routes on it only: a red the base verdict shows is {@link Route#BASELINE_RED} and never reaches {@code decide}.
 *
 * @since 0.1
 */
@UtilityClass
public class EvidenceGathering {

    /** The no-verdict kind of the CI class, for a failed gather constituent. */
    public static final String NO_VERDICT_INFRA = FailureEnvelope.KIND_INFRA;

    /** The input name used by the gather entry points. */
    private static final String INPUT = "input";

    /** The component name of the finding lists. */
    private static final String FINDINGS = "findings";

    /** The no-verdict kind of the analysis class. */
    public static final String NO_VERDICT_UNDECIDABLE = FailureEnvelope.KIND_UNDECIDABLE;

    /** The no-verdict kind of the review class. */
    public static final String NO_VERDICT_EVIDENCE_MISSING = FailureEnvelope.KIND_EVIDENCE_MISSING;

    /**
     * The no-verdict kind a class maps a failed gather to.
     *
     * @since 0.1
     */
    public enum NoVerdict {
        /** CI constituent failure. */
        INFRA(NO_VERDICT_INFRA),
        /** Analysis gather that could not decide. */
        UNDECIDABLE(NO_VERDICT_UNDECIDABLE),
        /** Review evidence that is missing. */
        EVIDENCE_MISSING(NO_VERDICT_EVIDENCE_MISSING),
        /** Integration that did not settle clean and whose conflicts were not observed. */
        UNOBSERVED_CONFLICT(FailureEnvelope.KIND_CONFLICT),
        /** Q-Gate findings that could not be read; the one kind of the class. */
        UNREAD_FINDINGS(FailureEnvelope.KIND_FINDING);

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
     * The base verdict the caller hands in, keyed by the failure source and the fingerprint it shows red: a base red
     * counts for the same check only.
     *
     * @param bySource the failure fingerprints the base shows, by failure source
     * @since 0.1
     */
    public record BaseVerdict(Map<String, Set<String>> bySource) {

        /** @throws NullPointerException if the map, a key, a set or an element is {@code null} */
        public BaseVerdict {
            var copied = new LinkedHashMap<String, Set<String>>();
            Objects.requireNonNull(bySource, "bySource").forEach((source, fingerprints) -> copied.put(
                    Objects.requireNonNull(source, "source"),
                    Set.copyOf(Objects.requireNonNull(fingerprints, "fingerprints"))));
            bySource = Map.copyOf(copied);
        }

        /**
         * @param source      the failure source, for example the provider and check name
         * @param fingerprint a failure fingerprint
         * @return whether the base shows a red of that source with that fingerprint
         */
        public boolean shows(String source, String fingerprint) {
            return bySource.getOrDefault(Objects.requireNonNull(source, "source"), Set.of())
                    .contains(Objects.requireNonNull(fingerprint, "fingerprint"));
        }

        /**
         * @param failures the current failures
         * @return whether the base shows every failure of its source with the same fingerprint
         */
        public boolean showsAll(List<FailureEnvelope> failures) {
            return !failures.isEmpty()
                    && failures.stream().allMatch(failure -> shows(failure.source(), failure.fingerprint()));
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
    @Builder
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
    @Builder
    public record AnalysisInput(String provider, boolean undecidable, List<String> failedGateConditions,
    List<ProviderFinding> findings) {

        /**
         * @throws NullPointerException     if a collection is {@code null}
         * @throws IllegalArgumentException if a decided result names neither a failed condition nor a finding: it is
         *                                  no failure to gather, and an empty gathering would read as resolved
         */
        public AnalysisInput {
            failedGateConditions = List.copyOf(Objects.requireNonNull(failedGateConditions, "failedGateConditions"));
            findings = List.copyOf(Objects.requireNonNull(findings, FINDINGS));
            if (!undecidable && failedGateConditions.isEmpty() && findings.isEmpty()) {
                throw new IllegalArgumentException("The analysis names no failed condition and no finding");
            }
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
    @Builder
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
    @Builder
    public record ReviewInput(String reviewer, boolean notWired, boolean evidenceMissing, boolean refusedHard,
    List<ReviewFinding> findings) {

        /** @throws NullPointerException if the findings list is {@code null} */
        public ReviewInput {
            findings = List.copyOf(Objects.requireNonNull(findings, FINDINGS));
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
    @Builder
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
    @Builder
    public record MergeConflictInput(String baseSha, String remoteSha, boolean rebaseClean,
    List<ConflictedPath> conflicts) {

        /**
         * @throws NullPointerException     if the conflicts list is {@code null}
         * @throws IllegalArgumentException if a clean rebase names conflicted paths
         */
        public MergeConflictInput {
            conflicts = List.copyOf(Objects.requireNonNull(conflicts, "conflicts"));
            if (rebaseClean && !conflicts.isEmpty()) {
                throw new IllegalArgumentException("A clean rebase names no conflicted path");
            }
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
    @Builder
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
    @Builder
    public record QGateInput(String phase, boolean evidenceMissing, List<QGateFinding> findings) {

        /** @throws NullPointerException if the findings list is {@code null} */
        public QGateInput {
            findings = List.copyOf(Objects.requireNonNull(findings, FINDINGS));
        }
    }

    private static final int MESSAGE_BOUND = FailureEnvelope.MAX_MESSAGE_CODE_POINTS;

    /**
     * Gathers CI failure envelopes from a neutral check-results value. Checks that were not read, and a result
     * without a check, are one failure of the no-verdict kind: nothing says that the head passed.
     *
     * @param gatherStateId the gather state id
     * @param gatherJobId   the gather job id, or {@code null}
     * @param recordedAt    the recording instant
     * @param results       the check results of the head; {@code null} when they could not be read
     * @param baseVerdict   the base verdict handed in, or {@code null} when none was measured
     * @return the CI envelopes and the class's no-verdict kind
     */
    public static Gathered gatherCi(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            @Nullable CheckResults results, @Nullable BaseVerdict baseVerdict) {
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (results == null || results.checks().isEmpty()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.CI).kind(NO_VERDICT_INFRA)
                    .source(results == null ? FailureClass.CI.wireName() : results.source())
                    .rawMessage("no CI check of the head was read").waivable(true).build(), next));
            return new Gathered(envelopes, NoVerdict.INFRA);
        }
        for (var check : results.checks()) {
            if (check.status() != Status.SUCCESS) {
                envelopes.add(ciEnvelope(gatherStateId, gatherJobId, recordedAt, results.source(), check, baseVerdict,
                        next));
            }
        }
        return new Gathered(envelopes, NoVerdict.INFRA);
    }

    private static FailureEnvelope ciEnvelope(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            String source, CheckResults.CheckResult check, @Nullable BaseVerdict baseVerdict, int[] nextId) {
        return envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                .failureClass(FailureClass.CI)
                .kind(ciKind(check))
                .source(source + "/" + check.name())
                .rawMessage(ciMessage(check))
                .excerptUri(check.excerptUri())
                .baselineEligible(true)
                .waivable(true)
                .baseVerdict(baseVerdict)
                .build(), nextId);
    }

    private static String ciKind(CheckResults.CheckResult check) {
        var kind = check.kind();
        if (check.status() == Status.FAILURE) {
            return kind == null ? FailureEnvelope.KIND_UNKNOWN : kind;
        }
        // a timed-out check is a failure class of the finding, never a kind of the envelope
        return check.status() == Status.TIMED_OUT ? FailureEnvelope.KIND_UNKNOWN : NO_VERDICT_INFRA;
    }

    private static String ciMessage(CheckResults.CheckResult check) {
        var message = check.message();
        if (message != null) {
            return message;
        }
        if (check.status() == Status.FAILURE) {
            return "CI check '%s' failed".formatted(check.name());
        }
        if (check.status() == Status.TIMED_OUT) {
            return "CI check '%s' timed out".formatted(check.name());
        }
        return "CI check '%s' ended %s".formatted(check.name(), check.status().wireName());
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
        Objects.requireNonNull(input, INPUT);
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.undecidable()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.ANALYSIS).kind(NO_VERDICT_UNDECIDABLE).source(input.provider())
                    .rawMessage("analysis provider '%s' is undecidable".formatted(input.provider()))
                    .waivable(true).build(), next));
            return new Gathered(envelopes, NoVerdict.UNDECIDABLE);
        }
        for (var condition : input.failedGateConditions()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.ANALYSIS).kind(FailureEnvelope.KIND_GATE_CONDITION).source(input.provider())
                    .rawMessage("gate condition '%s' failed".formatted(condition)).waivable(true).build(), next));
        }
        for (var finding : input.findings()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.ANALYSIS).kind(FailureEnvelope.KIND_ISSUE).source(input.provider())
                    .file(finding.file()).line(finding.line()).rawMessage(finding.message()).waivable(true)
                    .build(), next));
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
        Objects.requireNonNull(input, INPUT);
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.notWired()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                            .failureClass(FailureClass.REVIEW).kind(NO_VERDICT_EVIDENCE_MISSING).source(input.reviewer())
                            .rawMessage("reviewer '%s' is not wired".formatted(input.reviewer())).waivable(true).build(),
                    next));
        }
        if (input.evidenceMissing()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.REVIEW).kind(NO_VERDICT_EVIDENCE_MISSING).source(input.reviewer())
                    .rawMessage("review evidence of '%s' is missing".formatted(input.reviewer())).waivable(true)
                    .build(), next));
        }
        if (input.refusedHard()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                            .failureClass(FailureClass.REVIEW).kind(NO_VERDICT_EVIDENCE_MISSING).source(input.reviewer())
                            .rawMessage("reviewer '%s' refused hard".formatted(input.reviewer())).waivable(true).build(),
                    next));
        }
        for (var finding : input.findings()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.REVIEW).kind(FailureEnvelope.KIND_FINDING)
                    .source(input.reviewer() + "/" + finding.author()).file(finding.file()).line(finding.line())
                    .rawMessage(finding.text()).waivable(!finding.security()).build(), next));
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
        Objects.requireNonNull(input, INPUT);
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.rebaseClean()) {
            return new Gathered(envelopes, NoVerdict.UNOBSERVED_CONFLICT);
        }
        if (input.conflicts().isEmpty()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.MERGE_CONFLICT).kind(FailureEnvelope.KIND_CONFLICT).source("git")
                    .rawMessage("the merge conflict of '%s' onto '%s' could not be observed"
                            .formatted(input.remoteSha(), input.baseSha()))
                    .build(), next));
            return new Gathered(envelopes, NoVerdict.UNOBSERVED_CONFLICT);
        }
        for (var conflict : input.conflicts()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.MERGE_CONFLICT).kind(FailureEnvelope.KIND_CONFLICT).source("git")
                    .file(conflict.path()).rawMessage(conflictMessage(conflict)).build(), next));
        }
        return new Gathered(envelopes, NoVerdict.UNOBSERVED_CONFLICT);
    }

    private static String conflictMessage(ConflictedPath conflict) {
        var message = conflict.message().isBlank()
                ? "merge conflict in '%s'".formatted(conflict.path()) : conflict.message();
        return conflict.baseCommit() == null ? message
                : "conflict at '" + conflict.path() + "' (base commit " + conflict.baseCommit() + "): " + message;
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
        Objects.requireNonNull(input, INPUT);
        var envelopes = new ArrayList<FailureEnvelope>();
        var next = new int[]{1};
        if (input.evidenceMissing()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                    .failureClass(FailureClass.QGATE).kind(FailureEnvelope.KIND_FINDING).source("qgate")
                    .rawMessage("the Q-Gate findings of phase '%s' are missing".formatted(input.phase()))
                    .waivable(true).build(), next));
            return new Gathered(envelopes, NoVerdict.UNREAD_FINDINGS);
        }
        for (var finding : input.findings()) {
            envelopes.add(envelope(gatherStateId, gatherJobId, recordedAt, EnvelopeSpec.builder()
                            .failureClass(FailureClass.QGATE).kind(FailureEnvelope.KIND_FINDING).source(finding.ruleId())
                            .file(finding.file()).line(finding.line()).rawMessage(finding.message()).waivable(true).build(),
                    next));
        }
        return new Gathered(envelopes, NoVerdict.UNREAD_FINDINGS);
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
        Objects.requireNonNull(input, INPUT);
        return input.findings().stream()
                .map(finding -> new ScreeningVerdicts.ExternalItem(finding.id(), finding.text(), finding.author(),
                        finding.file(), finding.line(), finding.kind()))
                .toList();
    }

    private static FailureEnvelope envelope(String gatherStateId, @Nullable String gatherJobId, Instant recordedAt,
            EnvelopeSpec spec, int[] nextId) {
        var message = line(SecretRedactor.redactText(spec.rawMessage()).orElseThrow());
        var failureClass = spec.failureClass();
        var kind = spec.kind();
        var fingerprint = FailureFingerprint.of(failureClass.wireName(), kind, spec.file(), message);
        var baseline = spec.baselineEligible() && spec.baseVerdict() != null
                && spec.baseVerdict().shows(spec.source(), fingerprint);
        return FailureEnvelope.builder()
                .failureId("FL-" + nextId[0]++)
                .gatherJobId(gatherJobId)
                .gatherStateId(gatherStateId)
                .failureClass(failureClass)
                .kind(kind)
                .source(spec.source())
                .file(spec.file())
                .line(spec.line())
                .message(message)
                .fingerprint(fingerprint)
                .excerptUri(spec.excerptUri())
                .baseline(baseline)
                .gate(null)
                .waivable(spec.waivable())
                .recordedAt(recordedAt)
                .build();
    }

    /** The variable fields of one failure envelope before its message and fingerprint are computed. */
    @Builder
    private record EnvelopeSpec(FailureClass failureClass, String kind, String source, @Nullable String file,
    @Nullable Integer line, String rawMessage, @Nullable String excerptUri, boolean baselineEligible,
    boolean waivable, @Nullable BaseVerdict baseVerdict) {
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
