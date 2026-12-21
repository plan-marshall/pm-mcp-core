/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The selection of the self-review surfacers and retrospective aspects by the realized footprint (Domain Extensions §
 * Pre-Submission Self-Review Surfacer Extension Point, § Retrospective Aspect Extension Point; Phase Workflows §
 * Finalize Step Ordering Bands, the {@code default:pre-submission-self-review} row).
 * <p>
 * The domains are the ones {@code domain-detect} finds over the realized change at the step (passed in as a value;
 * the detection operation belongs to {@code PLAN-AR-07}), never the plan's recorded domains, so a plan whose change
 * reached a domain its planning did not name is reviewed by that domain's surfacer and its aspect.
 * <p>
 * A round records exactly one of three outcomes:
 * <ul>
 * <li>{@code reviewed}: at least one applicable surfacer ran — registered for a detected domain, with a detector and
 * covering at least one content class of the realized footprint;</li>
 * <li>{@code not_covered}: surfacers are registered for a detected domain but none applies to the footprint, with the
 * reason {@code zero_detectors} when a surfacer covers the footprint without any detector, otherwise
 * {@code no_covered_content_class} with the uncovered content classes;</li>
 * <li>{@code not_run}: no surfacer is registered for any detected domain, with the reason
 * {@code no_domain_surfacer}.</li>
 * </ul>
 * Neither {@code not_covered} nor {@code not_run} is ever clean or passed, and the reasons are a pure function of the
 * inputs, so a re-round at an unchanged {@code HEAD} records the same outcome and reason. AsciiDoc paths
 * ({@code *.adoc}) form their own content class {@code asciidoc}, never {@code other}; a footprint whose paths all
 * fall in {@code other} has no applicable surfacer, and a mixed footprint keeps its uncovered classes beside an
 * applicable surfacer. The selection is a plan for execution: the caller runs the applicable surfacers and records the
 * model's verdict before a round counts as reviewed, and {@link Selection#cleanOrPassed()} proves no execution.
 *
 * @since 0.1
 */
@UtilityClass
public class SurfacerSelection {

    /** The content class of AsciiDoc paths ({@code *.adoc}). */
    public static final String ASCIIDOC = "asciidoc";

    /** The content class of Markdown paths ({@code *.md}). */
    public static final String MARKDOWN = "markdown";

    /** The content class of Java paths ({@code *.java}). */
    public static final String JAVA = "java";

    /** The content class of Python paths ({@code *.py}). */
    public static final String PYTHON = "python";

    /** The content class of structured configuration paths. */
    public static final String STRUCTURED_CONFIG = "structured_config";

    /** The content class of every other path. */
    public static final String OTHER = "other";

    private static final Set<String> STRUCTURED_CONFIG_EXTENSIONS = Set.of(".json", ".yaml", ".yml", ".xml", ".toml",
            ".properties");

    /**
     * The outcome of a self-review round.
     *
     * @since 0.1
     */
    public enum Outcome {

        /** At least one applicable surfacer ran and the model submitted its verdict. */
        REVIEWED("reviewed"),

        /** Registered for a detected domain and none applies to the footprint. */
        NOT_COVERED("not_covered"),

        /** No surfacer is registered for any domain of the realized change. */
        NOT_RUN("not_run");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the outcome in the specification */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Why a round was not {@code reviewed}.
     *
     * @since 0.1
     */
    public enum Reason {

        /** Surfacers are registered for a detected domain, but none covers a content class of the footprint. */
        NO_COVERED_CONTENT_CLASS("no_covered_content_class"),

        /** A registered surfacer covers the footprint, but has no detector. */
        ZERO_DETECTORS("zero_detectors"),

        /** No surfacer is registered for any domain of the realized change. */
        NO_DOMAIN_SURFACER("no_domain_surfacer");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in the specification */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One registered pre-submission self-review surfacer: its domain, the content classes it covers and its compiled
     * detectors.
     *
     * @param domainId       the domain the surfacer is registered for
     * @param contentClasses the content classes it covers
     * @param detectors      its detector names
     * @since 0.1
     */
    public record RegisteredSurfacer(String domainId, Set<String> contentClasses, List<String> detectors) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public RegisteredSurfacer {
            Objects.requireNonNull(domainId, "domainId");
            contentClasses = Set.copyOf(Objects.requireNonNull(contentClasses, "contentClasses"));
            detectors = List.copyOf(Objects.requireNonNull(detectors, "detectors"));
        }
    }

    /**
     * One registered retrospective aspect, keyed by its domain and aspect name.
     *
     * @param domainId the domain the aspect is registered for
     * @param aspect   the aspect name
     * @since 0.1
     */
    public record RegisteredAspect(String domainId, String aspect) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public RegisteredAspect {
            Objects.requireNonNull(domainId, "domainId");
            Objects.requireNonNull(aspect, "aspect");
        }
    }

    /**
     * The selection of a round: the surfacers and aspects of the detected domains, the applicable surfacers that ran,
     * the outcome, its reason and the uncovered content classes.
     *
     * @param surfacers               the surfacers registered for the detected domains
     * @param aspects                 the retrospective aspects registered for the detected domains
     * @param applicable              the applicable surfacers that ran; empty unless {@code reviewed}
     * @param outcome                 the outcome of the round
     * @param reason                  why the round was not reviewed; {@code null} when it is {@code reviewed}
     * @param uncoveredContentClasses the footprint content classes no registered surfacer covers
     * @since 0.1
     */
    @Builder
    public record Selection(List<RegisteredSurfacer> surfacers, List<RegisteredAspect> aspects,
    List<RegisteredSurfacer> applicable, Outcome outcome, @Nullable Reason reason,
    Set<String> uncoveredContentClasses) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Selection {
            surfacers = List.copyOf(Objects.requireNonNull(surfacers, "surfacers"));
            aspects = List.copyOf(Objects.requireNonNull(aspects, "aspects"));
            applicable = List.copyOf(Objects.requireNonNull(applicable, "applicable"));
            Objects.requireNonNull(outcome, "outcome");
            uncoveredContentClasses = Set.copyOf(
                    Objects.requireNonNull(uncoveredContentClasses, "uncoveredContentClasses"));
        }

        /** @return whether the round is ever clean or passed; never for {@code not_covered} or {@code not_run} */
        public boolean cleanOrPassed() {
            return outcome == Outcome.REVIEWED;
        }
    }

    /**
     * Selects the surfacers and aspects of the domains detected over the realized change.
     *
     * @param registered            every registered surfacer
     * @param aspects               every registered retrospective aspect
     * @param detectedDomains       the domains detected over the realized footprint at the step, never the plan's
     *                              recorded domains
     * @param footprintContentClasses the content classes of the realized footprint
     * @return the selection of the round
     */
    public static Selection select(Collection<RegisteredSurfacer> registered, Collection<RegisteredAspect> aspects,
            Set<String> detectedDomains, Set<String> footprintContentClasses) {
        Objects.requireNonNull(registered, "registered");
        Objects.requireNonNull(aspects, "aspects");
        Objects.requireNonNull(detectedDomains, "detectedDomains");
        Objects.requireNonNull(footprintContentClasses, "footprintContentClasses");
        var detected = Set.copyOf(detectedDomains);
        var footprint = Set.copyOf(footprintContentClasses);
        var domainSurfacers = registered.stream().filter(surfacer -> detected.contains(surfacer.domainId())).toList();
        var selectedAspects = aspects.stream().filter(aspect -> detected.contains(aspect.domainId())).toList();
        if (domainSurfacers.isEmpty()) {
            return Selection.builder().surfacers(List.of()).aspects(selectedAspects).applicable(List.of())
                    .outcome(Outcome.NOT_RUN).reason(Reason.NO_DOMAIN_SURFACER)
                    .uncoveredContentClasses(footprint).build();
        }
        var covered = new TreeSet<String>();
        for (var surfacer : domainSurfacers) {
            for (var contentClass : surfacer.contentClasses()) {
                if (!OTHER.equals(contentClass) && footprint.contains(contentClass)) {
                    covered.add(contentClass);
                }
            }
        }
        var uncovered = new TreeSet<String>(footprint);
        uncovered.removeAll(covered);
        var applicable = domainSurfacers.stream()
                .filter(surfacer -> !surfacer.detectors().isEmpty()
                        && surfacer.contentClasses().stream()
                        .anyMatch(contentClass -> !OTHER.equals(contentClass)
                                && footprint.contains(contentClass)))
                .toList();
        if (!applicable.isEmpty()) {
            return Selection.builder().surfacers(domainSurfacers).aspects(selectedAspects).applicable(applicable)
                    .outcome(Outcome.REVIEWED).reason(null).uncoveredContentClasses(uncovered).build();
        }
        var reason = covered.isEmpty() ? Reason.NO_COVERED_CONTENT_CLASS : Reason.ZERO_DETECTORS;
        return Selection.builder().surfacers(domainSurfacers).aspects(selectedAspects).applicable(List.of())
                .outcome(Outcome.NOT_COVERED).reason(reason).uncoveredContentClasses(uncovered).build();
    }

    /**
     * @param path a repository-relative path
     * @return the path's content class; an AsciiDoc path is its own class {@code asciidoc}, never {@code other}
     */
    public static String contentClassOf(String path) {
        Objects.requireNonNull(path, "path");
        var lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".adoc")) {
            return ASCIIDOC;
        }
        if (lower.endsWith(".md")) {
            return MARKDOWN;
        }
        if (lower.endsWith(".java")) {
            return JAVA;
        }
        if (lower.endsWith(".py")) {
            return PYTHON;
        }
        for (var extension : STRUCTURED_CONFIG_EXTENSIONS) {
            if (lower.endsWith(extension)) {
                return STRUCTURED_CONFIG;
            }
        }
        return OTHER;
    }

    /**
     * @param paths repository-relative paths of the realized footprint
     * @return the distinct content classes of the paths
     */
    public static Set<String> contentClassesOf(Collection<String> paths) {
        Objects.requireNonNull(paths, "paths");
        var classes = new TreeSet<String>();
        for (var path : paths) {
            classes.add(contentClassOf(Objects.requireNonNull(path, "paths[]")));
        }
        return Set.copyOf(classes);
    }
}
