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

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;

/**
 * The quality chain of a quality report (PM-WF-30, Phase Workflows § Post-Run Quality Report): which finding-filing
 * steps fired, what they found, and at which stage each finding was caught. Coverage and yield stand beside each other
 * and are never one score.
 *
 * @param steps              one row per plan and finding-filing step
 * @param coverage           the steps that fired, over every finding-filing step of the window; a step that is switched
 *                           off stays in the population, so no switch raises the figure
 * @param admitted           the admitted steps, over the same population
 * @param found              what the steps that fired found
 * @param unattributed       the findings no fired step of the roster filed
 * @param secondReadingYield the committed findings only the second code reading had, over those of both readings
 * @param escapeDistance     the findings per stage that caught them, in the order of their cost
 * @param apart              the findings of the sources that have no place in that order
 * @since 0.1
 */
@Builder
public record ReportQualityChain(List<StepRow> steps, ReportCount coverage, ReportCount admitted, YieldFigures found,
ReportCount unattributed, ReportCount secondReadingYield, Map<Stage, ReportCount> escapeDistance,
Map<FindingSourceKind, ReportCount> apart) {

    /** The sources that have no place in the order of the stages. */
    public static final Set<FindingSourceKind> SOURCES_APART = Arrays.stream(FindingSourceKind.values())
            .filter(source -> Stage.of(source, true).isEmpty()).collect(Collectors.toUnmodifiableSet());

    private static final Pattern STEP_ID = Pattern.compile("^(default|project):[a-z][a-z0-9-]{0,63}$");

    /**
     * Copies the collections; the maps keep the order of their enumerations.
     *
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a stage or a source apart has no figure
     */
    public ReportQualityChain {
        steps = List.copyOf(steps);
        Objects.requireNonNull(coverage, "coverage");
        Objects.requireNonNull(admitted, "admitted");
        Objects.requireNonNull(found, "found");
        Objects.requireNonNull(unattributed, "unattributed");
        Objects.requireNonNull(secondReadingYield, "secondReadingYield");
        escapeDistance = tallied(Stage.class, Set.of(Stage.values()), escapeDistance);
        apart = tallied(FindingSourceKind.class, SOURCES_APART, apart);
    }

    static <E extends Enum<E>> Map<E, ReportCount> tallied(Class<E> type, Set<E> members, Map<E, ReportCount> figures) {
        if (!figures.keySet().equals(members)) {
            throw new IllegalArgumentException("every member of %s has its figure, and no other".formatted(
                    type.getSimpleName()));
        }
        return Collections.unmodifiableMap(new EnumMap<>(figures));
    }

    static void requireStepId(String stepId) {
        if (!STEP_ID.matcher(stepId).matches()) {
            throw new IllegalArgumentException("this is the id of no step: " + stepId);
        }
    }

    /** Whether a step of the roster ran. */
    public enum Presence implements WireNamed {
        /** The plan instance in force left it out. */
        NOT_ADMITTED("not_admitted"),
        /** It was admitted and never ran, also when it was skipped or is still running. */
        ADMITTED_NOT_FIRED("admitted_not_fired"),
        /** It ran. */
        FIRED("fired"),
        /** It ran, and the outcome of its current firing was refused. */
        FIRED_BUT_REFUSED("fired_but_refused"),
        /** It is ordered after the report. */
        AFTER_WINDOW("after_window"),
        /** The plan has no plan instance or no step records that would say. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Presence(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /** The stages that catch a finding, the cheapest first. */
    public enum Stage implements WireNamed {
        /** The compiler, the tests, CI, the architecture gate and mutation. */
        BUILD("build"),
        /** The self-review of the plan. */
        SELF_REVIEW("self_review"),
        /** A review comment by a bot. */
        AUTOMATIC_REVIEW("automatic_review"),
        /** A review comment by a person. */
        HUMAN("human");

        private final String wireName;

        Stage(String wireName) {
            this.wireName = wireName;
        }

        /**
         * The one place that says at which stage a source catches its findings.
         *
         * @param source  the source
         * @param isByBot whether a review bot made the finding, which only a review comment asks for
         * @return the stage; empty for a source that has no place in the order
         */
        public static Optional<Stage> of(FindingSourceKind source, boolean isByBot) {
            return switch (source) {
                case COMPILER, CI, ARCH_GATE, MUTATION -> Optional.of(BUILD);
                case SELF_REVIEW -> Optional.of(SELF_REVIEW);
                case REVIEW -> Optional.of(isByBot ? AUTOMATIC_REVIEW : HUMAN);
                case QGATE, CODE_REVIEW, SECURITY_AUDIT, ANALYSIS -> Optional.empty();
            };
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One finding-filing step of one plan.
     *
     * @param planId           the plan
     * @param stepId           the step
     * @param presence         whether it ran
     * @param reason           why it was not admitted, or why an admitted step did not run when its record says so;
     *                         {@code null} for every other presence
     * @param firings          how often it ran
     * @param assuranceVerdict how far its examination went, {@link #UNADJUDICATED} when its record does not say;
     *                         {@code null} for a step without a record
     * @param structuralLimit  what the step can never find; {@code null} when it declares no limit
     * @param versions         the versions the step had, in their order, each with those of the reviewers that
     *                         took part in it
     * @param found            what it found; {@code null} for a step that did not run
     */
    @Builder
    public record StepRow(String planId, String stepId, Presence presence, @Nullable String reason, int firings,
    @Nullable String assuranceVerdict, @Nullable String structuralLimit, List<String> versions,
    @Nullable YieldFigures found) {

        /** The verdict of a step whose record has none; it is never a pass. */
        public static final String UNADJUDICATED = "unadjudicated";

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the step or its verdict is none, or the presence contradicts the firings,
         *                                  the yield or the reason
         */
        public StepRow {
            Objects.requireNonNull(planId, "planId");
            requireStepId(stepId);
            if (assuranceVerdict != null && !UNADJUDICATED.equals(assuranceVerdict)
                    && !StepRecord.ASSURANCE_VERDICTS.contains(assuranceVerdict)) {
                throw new IllegalArgumentException("this is no assurance verdict: " + assuranceVerdict);
            }
            Objects.requireNonNull(presence, "presence");
            versions = List.copyOf(versions);
            if (hasFired(presence) != (found != null) || hasFired(presence) && firings < 1 || firings < 0) {
                throw new IllegalArgumentException("a step that fired, and only that, has its yield and its firings");
            }
            if (!hasFired(presence) && presence != Presence.INDETERMINATE && firings > 0) {
                throw new IllegalArgumentException("a step that did not run has no firing");
            }
            if (presence == Presence.NOT_ADMITTED && reason == null
                    || reason != null && presence != Presence.NOT_ADMITTED && presence != Presence.ADMITTED_NOT_FIRED) {
                throw new IllegalArgumentException("a step that was not admitted names its reason, one that ran none");
            }
        }

        /** @return whether the step ran, also when the outcome of its current firing was refused */
        public boolean fired() {
            return hasFired(presence);
        }

        private static boolean hasFired(Presence presence) {
            return presence == Presence.FIRED || presence == Presence.FIRED_BUT_REFUSED;
        }
    }

    /**
     * What steps found, split in every way the report shows it. The population of each figure is the firings the
     * findings come from, so a step that ran and found nothing reads zero and not unmeasurable.
     *
     * @param byResolution      the findings per resolution
     * @param bySource          the findings per source
     * @param bySeverity        the findings per severity
     * @param bySuppressReason  the released findings per reason
     * @param scored            the findings that were fixed or rejected
     * @param recordedDecisions the findings that were accepted, taken into account or suppressed
     * @param committed         the findings that were fixed, accepted or taken into account
     * @param released          the findings that were rejected or suppressed
     */
    @Builder
    public record YieldFigures(Map<Resolution, ReportCount> byResolution, Map<FindingSourceKind, ReportCount> bySource,
    Map<Severity, ReportCount> bySeverity, Map<SuppressReason, ReportCount> bySuppressReason, ReportCount scored,
    ReportCount recordedDecisions, ReportCount committed, ReportCount released) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a member of an enumeration has no figure
         */
        public YieldFigures {
            byResolution = tallied(Resolution.class, Set.of(Resolution.values()), byResolution);
            bySource = tallied(FindingSourceKind.class, Set.of(FindingSourceKind.values()), bySource);
            bySeverity = tallied(Severity.class, Set.of(Severity.values()), bySeverity);
            bySuppressReason = tallied(SuppressReason.class, Set.of(SuppressReason.values()), bySuppressReason);
            Objects.requireNonNull(scored, "scored");
            Objects.requireNonNull(recordedDecisions, "recordedDecisions");
            Objects.requireNonNull(committed, "committed");
            Objects.requireNonNull(released, "released");
        }
    }
}
