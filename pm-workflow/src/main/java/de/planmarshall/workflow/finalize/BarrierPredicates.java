/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.store.WaiverRecord;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The two fail-closed predicates of the Pre-Merge Review Barrier (Phase Workflows § Two Fail-Closed Barrier
 * Predicates): Predicate 1, zero unhandled findings, and Predicate 2, required-bot review participation on the current
 * {@code HEAD}.
 * <p>
 * Both decisions are pure: findings, participation records, waivers, the head and the evaluation instant enter as
 * values. A findings store that cannot be evaluated is {@link Verdict#INDETERMINATE}, neither a pass nor a waivable
 * failure. The landing figures count every finding per {@link Resolution} with stated zeros and list the late
 * {@code ACCEPT} findings filed or answered after the last evaluation.
 *
 * @since 0.1
 */
@UtilityClass
public class BarrierPredicates {

    /** The finding sources whose every finding falls under Predicate 1. */
    public static final Set<FindingSourceKind> BARRIER_SOURCES = Set.of(FindingSourceKind.GITHUB_PR,
            FindingSourceKind.GITLAB_MR, FindingSourceKind.ANALYSIS);

    /** The name of Predicate 1 as the barrier facts and the remediation route carry it. */
    public static final String FINDINGS_UNTRIAGED = "findings_untriaged";

    /** The name of Predicate 2 as the barrier facts and the remediation route carry it. */
    public static final String EVIDENCE_MISSING = "evidence_missing";

    private static final Set<FindingStatus> TERMINAL_STATUSES = EnumSet.of(FindingStatus.TRIAGED_FIX,
            FindingStatus.TRIAGED_DISMISS, FindingStatus.TRIAGED_ACCEPT, FindingStatus.RESOLVED);

    private static final Set<Disposition> TERMINAL_DISPOSITIONS = EnumSet.of(Disposition.FIX, Disposition.SUPPRESS,
            Disposition.ACCEPT);

    /** The three-valued verdict of a predicate. */
    public enum Verdict {
        /** The predicate holds. */
        SATISFIED("satisfied"),
        /** The predicate fails on the evaluated values. */
        UNSATISFIED("unsatisfied"),
        /** The store or read could not be evaluated; neither a pass nor a waivable failure. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Verdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the verdict */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The findings store as the predicate reads it: evaluated findings, or the reason it cannot be evaluated.
     */
    public sealed interface FindingsRead permits EvaluatedFindings, IndeterminateFindings {
    }

    /**
     * An evaluated findings store.
     *
     * @param findings the findings of the store
     */
    public record EvaluatedFindings(List<Finding> findings) implements FindingsRead {

        /**
         * @throws NullPointerException if the list or an element is {@code null}
         */
        public EvaluatedFindings {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            findings.forEach(finding -> Objects.requireNonNull(finding, "finding"));
        }
    }

    /**
     * A findings store that could not be evaluated.
     *
     * @param reason the reason the store could not be read
     */
    public record IndeterminateFindings(String reason) implements FindingsRead {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public IndeterminateFindings {
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("an indeterminate findings read names its reason");
            }
        }
    }

    /**
     * One unhandled finding as the barrier facts list it: its id, its source, its severity, its age and the failing
     * predicate, never a count alone.
     *
     * @param findingId        the id of the finding
     * @param source           the source of the finding
     * @param provider         the analysis provider of an analysis finding; {@code null} for another source
     * @param severity         the severity of the finding
     * @param age              the time between the filing of the finding and the evaluation
     * @param failingPredicate the failing predicate, {@value #FINDINGS_UNTRIAGED}
     * @param reason           why the finding was not handled
     */
    @Builder
    public record UnhandledFinding(String findingId, String source, @Nullable String provider, Severity severity,
    Duration age, String failingPredicate, String reason) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public UnhandledFinding {
            Objects.requireNonNull(findingId, "findingId");
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(severity, "severity");
            Objects.requireNonNull(age, "age");
            Objects.requireNonNull(failingPredicate, "failingPredicate");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * A finding admitted by a {@code findings:<class>} or {@code findings:<provider>} waiver.
     *
     * @param findingId the id of the finding
     * @param waiverId  the id of the waiver that admitted it
     * @param gate      the gate of the waiver
     */
    public record CoveredFinding(String findingId, String waiverId, String gate) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public CoveredFinding {
            Objects.requireNonNull(findingId, "findingId");
            Objects.requireNonNull(waiverId, "waiverId");
            Objects.requireNonNull(gate, "gate");
        }
    }

    /**
     * One {@code ACCEPT} filed or answered after the last evaluation, surfaced with its resolution and rationale.
     *
     * @param findingId  the id of the finding
     * @param resolution the server-written resolution
     * @param disposition the triage disposition, {@code ACCEPT}
     * @param rationale  the rationale of the disposition; {@code null} when none is recorded
     * @param createdAt  the instant the finding was filed
     * @param updatedAt  the instant of the last change; {@code null} when none is recorded
     */
    @Builder
    public record LateAccept(String findingId, Resolution resolution, Disposition disposition,
    @Nullable String rationale, Instant createdAt, @Nullable Instant updatedAt) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public LateAccept {
            Objects.requireNonNull(findingId, "findingId");
            Objects.requireNonNull(resolution, "resolution");
            Objects.requireNonNull(disposition, "disposition");
            Objects.requireNonNull(createdAt, "createdAt");
        }
    }

    /**
     * The result of Predicate 1: the verdict, the unhandled facts, the waiver coverage, the landing figures per
     * resolution and the late {@code ACCEPT} findings.
     *
     * @param verdict              the predicate verdict
     * @param indeterminateReason  the reason the store could not be evaluated; {@code null} unless indeterminate
     * @param unhandled            the unhandled findings, in the order of the store
     * @param coveredByWaiver      the findings admitted by a waiver, in the order of the store
     * @param resolutionCounts     every {@link Resolution} member tallied, with stated zeros
     * @param lateAccepts          the late {@code ACCEPT} findings
     */
    @Builder
    public record Result(Verdict verdict, @Nullable String indeterminateReason, List<UnhandledFinding> unhandled,
    List<CoveredFinding> coveredByWaiver, Map<Resolution, Integer> resolutionCounts, List<LateAccept> lateAccepts) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Result {
            Objects.requireNonNull(verdict, "verdict");
            unhandled = List.copyOf(Objects.requireNonNull(unhandled, "unhandled"));
            coveredByWaiver = List.copyOf(Objects.requireNonNull(coveredByWaiver, "coveredByWaiver"));
            var counts = new EnumMap<Resolution, Integer>(Resolution.class);
            counts.putAll(Objects.requireNonNull(resolutionCounts, "resolutionCounts"));
            resolutionCounts = Collections.unmodifiableMap(counts);
            lateAccepts = List.copyOf(Objects.requireNonNull(lateAccepts, "lateAccepts"));
        }

        /** @return whether Predicate 1 holds */
        public boolean satisfied() {
            return verdict == Verdict.SATISFIED;
        }
    }

    /**
     * Evaluates Predicate 1 over the findings store without the late-accept boundary.
     *
     * @param findings    the evaluated findings or the indeterminate store
     * @param waivers     the waiver log lines of the plan
     * @param evaluatedAt the instant of the evaluation, for the age of each unhandled finding
     * @return the predicate result
     */
    public static Result unhandledFindings(FindingsRead findings, List<WaiverRecord> waivers, Instant evaluatedAt) {
        return unhandledFindings(findings, waivers, evaluatedAt, null);
    }

    /**
     * Evaluates Predicate 1 over the findings store.
     *
     * @param findings         the evaluated findings or the indeterminate store
     * @param waivers          the waiver log lines of the plan
     * @param evaluatedAt      the instant of the evaluation, for the age of each unhandled finding
     * @param lastEvaluatedAt  the instant of the last evaluation, for the late-accept figures; {@code null} when none
     * @return the predicate result
     */
    public static Result unhandledFindings(FindingsRead findings, List<WaiverRecord> waivers, Instant evaluatedAt,
            @Nullable Instant lastEvaluatedAt) {
        Objects.requireNonNull(findings, "findings");
        Objects.requireNonNull(waivers, "waivers");
        Objects.requireNonNull(evaluatedAt, "evaluatedAt");
        if (findings instanceof IndeterminateFindings indeterminate) {
            return Result.builder().verdict(Verdict.INDETERMINATE)
                    .indeterminateReason(indeterminate.reason()).unhandled(List.of()).coveredByWaiver(List.of())
                    .resolutionCounts(statedZeros()).lateAccepts(List.of()).build();
        }
        var evaluated = (EvaluatedFindings) findings;
        var counts = new EnumMap<Resolution, Integer>(Resolution.class);
        for (var resolution : Resolution.values()) {
            counts.put(resolution, 0);
        }
        var lateAccepts = new ArrayList<LateAccept>();
        var unhandled = new ArrayList<UnhandledFinding>();
        var covered = new ArrayList<CoveredFinding>();
        var currentWaivers = currentMetWaivers(waivers);
        for (var finding : evaluated.findings()) {
            counts.merge(finding.resolution(), 1, Integer::sum);
            if (isLateAccept(finding, lastEvaluatedAt)) {
                lateAccepts.add(new LateAccept(finding.findingId(), finding.resolution(), finding.disposition(),
                        finding.dispositionRationale(), finding.createdAt(), finding.updatedAt()));
            }
            if (!isConsidered(finding)) {
                continue;
            }
            var reason = unhandledReason(finding);
            if (reason == null) {
                continue;
            }
            var waiver = coveringWaiver(finding, currentWaivers);
            if (waiver.isPresent()) {
                var record = waiver.get();
                covered.add(new CoveredFinding(finding.findingId(), record.waiverId(), record.gate()));
                continue;
            }
            unhandled.add(new UnhandledFinding(finding.findingId(), finding.source().wireName(), finding.provider(),
                    finding.severity(), ageOf(finding, evaluatedAt), FINDINGS_UNTRIAGED, reason));
        }
        var verdict = unhandled.isEmpty() ? Verdict.SATISFIED : Verdict.UNSATISFIED;
        return Result.builder().verdict(verdict).indeterminateReason(null).unhandled(unhandled)
                .coveredByWaiver(covered).resolutionCounts(counts).lateAccepts(lateAccepts).build();
    }

    /**
     * Evaluates Predicate 1 over a list of findings.
     *
     * @param findings    the findings of the store
     * @param waivers     the waiver log lines of the plan
     * @param evaluatedAt the instant of the evaluation, for the age of each unhandled finding
     * @return the predicate result
     */
    public static Result unhandledFindings(List<Finding> findings, List<WaiverRecord> waivers, Instant evaluatedAt) {
        return unhandledFindings(new EvaluatedFindings(findings), waivers, evaluatedAt, null);
    }

    /**
     * Returns whether a finding falls under Predicate 1: every finding of a barrier source and every blocking finding
     * of any source.
     *
     * @param finding the finding
     * @return whether Predicate 1 evaluates the finding
     */
    public static boolean isConsidered(Finding finding) {
        Objects.requireNonNull(finding, "finding");
        return BARRIER_SOURCES.contains(finding.source()) || finding.blocking();
    }

    /**
     * Returns whether a finding is a security finding, for which no finding waiver exists.
     *
     * @param finding the finding
     * @return whether the source is {@code security_audit} or the type is {@code security_guard_removed}
     */
    public static boolean isSecurityFinding(Finding finding) {
        Objects.requireNonNull(finding, "finding");
        return finding.source() == FindingSourceKind.SECURITY_AUDIT
                || finding.findingType() == FindingType.SECURITY_GUARD_REMOVED;
    }

    private static @Nullable String unhandledReason(Finding finding) {
        var dispositionTerminal = finding.disposition() != null
                && TERMINAL_DISPOSITIONS.contains(finding.disposition())
                && TERMINAL_STATUSES.contains(finding.status());
        if (!dispositionTerminal) {
            return "no_terminal_disposition";
        }
        if (finding.resolution() == Resolution.PENDING) {
            return "resolution_pending";
        }
        if (finding.providerRef() != null && finding.transmitOutcome() != TransmitOutcome.SENT) {
            return "response_not_transmitted";
        }
        return null;
    }

    private static boolean isLateAccept(Finding finding, @Nullable Instant lastEvaluatedAt) {
        if (lastEvaluatedAt == null || finding.disposition() != Disposition.ACCEPT) {
            return false;
        }
        var filedLate = finding.createdAt().isAfter(lastEvaluatedAt);
        var answeredLate = finding.updatedAt() != null && finding.updatedAt().isAfter(lastEvaluatedAt);
        return filedLate || answeredLate;
    }

    private static Duration ageOf(Finding finding, Instant evaluatedAt) {
        var age = Duration.between(finding.createdAt(), evaluatedAt);
        return age.isNegative() ? Duration.ZERO : age;
    }

    /** Folds the waiver log lines to the current state of each waiver and keeps the current {@code met} ones. */
    private static List<WaiverRecord> currentMetWaivers(List<WaiverRecord> waivers) {
        var current = new LinkedHashMap<String, WaiverRecord>();
        for (var waiver : waivers) {
            Objects.requireNonNull(waiver, "waiver");
            current.put(waiver.waiverId(), waiver);
        }
        var met = new ArrayList<WaiverRecord>();
        for (var waiver : current.values()) {
            if (waiver.event() == WaiverRecord.Event.WAIVED && waiver.mode() == WaiverRecord.Mode.MET) {
                met.add(waiver);
            }
        }
        return met;
    }

    private static Optional<WaiverRecord> coveringWaiver(Finding finding, List<WaiverRecord> currentMet) {
        if (isSecurityFinding(finding)) {
            return Optional.empty();
        }
        var bySource = "findings:" + finding.source().wireName();
        for (var waiver : currentMet) {
            var gate = waiver.gate();
            if (gate == null) {
                continue;
            }
            if (gate.equals(bySource)) {
                return Optional.of(waiver);
            }
            if (finding.source() == FindingSourceKind.ANALYSIS && gate.equals("findings:" + finding.provider())) {
                return Optional.of(waiver);
            }
        }
        return Optional.empty();
    }

    private static Map<Resolution, Integer> statedZeros() {
        var counts = new EnumMap<Resolution, Integer>(Resolution.class);
        for (var resolution : Resolution.values()) {
            counts.put(resolution, 0);
        }
        return counts;
    }
}
