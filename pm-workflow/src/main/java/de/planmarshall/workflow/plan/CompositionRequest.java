/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;

/**
 * Everything one composition reads, passed in as values (PM-IMPL-5, PM-WF-1, PM-EXT-7): the composer reads no store.
 * The facts stay where they are owned; this value is the read of them that one composition rests on.
 * <p>
 * The event decides the version: {@link CompositionEvent#START} composes version 1 and has no previous version, every
 * other event composes the version after the previous one. Whether the event's trigger is the server or the operator
 * follows from the event ({@link CompositionEvent#trigger()}).
 * <p>
 * The event and the {@value PlanFacts#POST_RUN_FACT} fact of the facts agree: {@link CompositionEvent#FALLBACK}
 * composes the post-run-only form {@code returned} or {@code handed_back}, {@link CompositionEvent#EMPTY_HARVEST} the
 * form {@code empty_harvest}, and every other event no post-run-only form, so its facts leave the fact unset. A request
 * whose event and fact disagree is refused.
 * <p>
 * The {@value PlanFacts#REALIZED_FOOTPRINT_FACT} fact is carried by the events {@code config_adopted},
 * {@code waiver}, {@code override}, {@code fallback} and {@code empty_harvest}: where the
 * previous version read a realized footprint (its {@code inputs.realized_footprint_digest} is set), a request of such
 * an event must supply the same footprint, so the prunes that read the plan's change never silently return. A request
 * whose footprint is missing or has another digest is refused. Which events read the fact at all is the composer's
 * decision ({@link PlanInstanceComposer}).
 *
 * @param planId            the id of the plan
 * @param event             the composition event
 * @param template          the plan template, the unit {@code plan} the instance is composed from
 * @param templates         the plan unit's template reference; the composer adds one reference per composed file of
 *                          the version to the header (a phase sub-workflow or a bound axis variant), each with the
 *                          digest of its composed text
 * @param subUnits          every sub-unit a call of the template may reach, with its reference
 * @param facts             the facts of the plan, the effective configuration values and the realized footprint
 *                          included
 * @param configHash        the SHA-256 over the effective configuration
 * @param providersDigest   the SHA-256 over the provider configuration; {@code null} if the composition reads none
 * @param waivers           the waivers in force
 * @param position          the unit and state the plan is in and the call stack of its frames
 * @param previous          the version in force; {@code null} only for {@link CompositionEvent#START}
 * @param verificationSteps the Phase 5 verification step ids of the plan, before pruning
 * @param finalizeSteps     the Phase 6 steps of the plan with their order, before pruning
 * @since 0.1
 */
@Builder
public record CompositionRequest(String planId, CompositionEvent event, WorkflowDefinition template,
List<UnitReference> templates, List<SubUnit> subUnits, PlanFacts facts, String configHash,
@Nullable String providersDigest, List<Waiver> waivers, InstancePosition position, @Nullable PlanInstance previous,
List<String> verificationSteps, List<Step> finalizeSteps) {

    /**
     * The events that carry the realized footprint the previous version read: the operator and configuration events
     * and the post-run-only forms.
     */
    static final Set<CompositionEvent> CARRYING_EVENTS = Collections.unmodifiableSet(EnumSet.of(
            CompositionEvent.CONFIG_ADOPTED, CompositionEvent.WAIVER, CompositionEvent.OVERRIDE,
            CompositionEvent.FALLBACK, CompositionEvent.EMPTY_HARVEST));

    /** The post-run-only form of a fallback that returns the plan. */
    static final String POST_RUN_RETURNED = "returned";
    /** The post-run-only form of a fallback that hands the plan back. */
    static final String POST_RUN_HANDED_BACK = "handed_back";
    /** The post-run-only form of an empty harvest. */
    static final String POST_RUN_EMPTY_HARVEST = "empty_harvest";

    /**
     * Refuses a missing component and an event that does not fit the previous version, and copies the lists into
     * unmodifiable lists that keep their order.
     *
     * @param planId            the id of the plan
     * @param event             the composition event
     * @param template          the plan template
     * @param templates         the plan unit's template reference; the header additionally names the composed files
     *                          of the version
     * @param subUnits          the sub-units
     * @param facts             the facts of the plan
     * @param configHash        the SHA-256 over the effective configuration
     * @param providersDigest   the SHA-256 over the provider configuration, {@code null} if none
     * @param waivers           the waivers in force
     * @param position          the position of the plan
     * @param previous          the version in force, {@code null} for {@link CompositionEvent#START}
     * @param verificationSteps the Phase 5 verification step ids
     * @param finalizeSteps     the Phase 6 steps
     * @throws IllegalArgumentException if {@link CompositionEvent#START} has a previous version, another event has
     *                                  none, the previous version belongs to another plan, two sub-units name the same
     *                                  unit, the event and the {@code post_run} fact disagree, or a carrying event
     *                                  does not supply the realized footprint the previous version read
     */
    public CompositionRequest {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(template, "template");
        templates = List.copyOf(templates);
        subUnits = List.copyOf(subUnits);
        if (subUnits.stream().map(subUnit -> subUnit.definition().id()).distinct().count() != subUnits.size()) {
            throw new IllegalArgumentException("two sub-units of the request name the same unit");
        }
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(configHash, "configHash");
        waivers = List.copyOf(waivers);
        Objects.requireNonNull(position, "position");
        verificationSteps = List.copyOf(verificationSteps);
        finalizeSteps = List.copyOf(finalizeSteps);
        if (event == CompositionEvent.START && previous != null) {
            throw new IllegalArgumentException("the event 'start' composes version 1 and has no previous version");
        }
        if (event != CompositionEvent.START && previous == null) {
            throw new IllegalArgumentException("the event '%s' needs the version in force".formatted(event.wireName()));
        }
        if (previous != null && !previous.header().planId().equals(planId)) {
            throw new IllegalArgumentException("the previous version belongs to the plan '%s'"
                    .formatted(previous.header().planId()));
        }
        checkPostRun(event, facts.postRun());
        checkRealizedFootprint(event, previous, facts);
    }

    /**
     * A carrying event after a version that read a realized footprint supplies the same footprint: present, and of the
     * digest the previous version recorded.
     */
    private static void checkRealizedFootprint(CompositionEvent event, @Nullable PlanInstance previous,
            PlanFacts facts) {
        if (previous == null || !CARRYING_EVENTS.contains(event)) {
            return;
        }
        var read = previous.header().inputs().realizedFootprintDigest();
        if (read == null) {
            return;
        }
        var supplied = facts.realizedFootprintDigest();
        if (supplied.isEmpty()) {
            throw new IllegalArgumentException("the event '%s' carries the %s the version %d read, but it is unset"
                    .formatted(event.wireName(), PlanFacts.REALIZED_FOOTPRINT_FACT, previous.version()));
        }
        if (!supplied.get().equals(read)) {
            throw new IllegalArgumentException(
                    "the event '%s' carries the %s the version %d read (digest %s), but the request supplies digest %s"
                            .formatted(event.wireName(), PlanFacts.REALIZED_FOOTPRINT_FACT, previous.version(), read,
                                    supplied.get()));
        }
    }

    /**
     * The event and the {@value PlanFacts#POST_RUN_FACT} fact agree: {@link CompositionEvent#FALLBACK} composes
     * {@code returned} or {@code handed_back}, {@link CompositionEvent#EMPTY_HARVEST} composes {@code empty_harvest},
     * and every other event composes no post-run-only form.
     */
    private static void checkPostRun(CompositionEvent event, @Nullable String postRun) {
        if (!event.postRunOnly()) {
            if (postRun != null) {
                throw new IllegalArgumentException("the event '%s' has no %s fact, but it is '%s'"
                        .formatted(event.wireName(), PlanFacts.POST_RUN_FACT, postRun));
            }
            return;
        }
        var admitted = event == CompositionEvent.EMPTY_HARVEST ? List.of(POST_RUN_EMPTY_HARVEST)
                : List.of(POST_RUN_RETURNED, POST_RUN_HANDED_BACK);
        if (postRun == null || !admitted.contains(postRun)) {
            throw new IllegalArgumentException("the event '%s' needs the %s fact %s, but it is %s"
                    .formatted(event.wireName(), PlanFacts.POST_RUN_FACT, admitted,
                            postRun == null ? "unset" : "'%s'".formatted(postRun)));
        }
    }

    /**
     * @return the number of the version this request composes: {@code 1} for {@link CompositionEvent#START}, else one
     *         after the previous version
     */
    int nextVersion() {
        return previous == null ? 1 : previous.version() + 1;
    }

    /**
     * One sub-unit a call may reach: its reference, named by digest in the header, and its tree, read by the
     * verification of the version.
     *
     * @param reference  the unit reference
     * @param definition the tree of the unit
     * @since 0.1
     */
    public record SubUnit(UnitReference reference, WorkflowDefinition definition) {

        /**
         * Refuses a missing component and a reference that names another unit.
         *
         * @param reference  the unit reference
         * @param definition the tree of the unit
         * @throws IllegalArgumentException if the reference names another unit than the tree
         */
        public SubUnit {
            Objects.requireNonNull(reference, "reference");
            Objects.requireNonNull(definition, "definition");
            if (!reference.unit().equals(definition.id())) {
                throw new IllegalArgumentException("the reference '%s' names another unit than '%s'"
                        .formatted(reference.unit(), definition.id()));
            }
        }
    }

    /**
     * One Phase 6 step of the plan with its order, which the {@code order<n>} selector of a prune reads.
     *
     * @param id    the step id, {@code default:<name>} or {@code project:<name>}
     * @param order the order of the step in the finalize pipeline
     * @since 0.1
     */
    public record Step(String id, int order) {

        /**
         * Refuses a missing id.
         *
         * @param id    the step id
         * @param order the order of the step
         */
        public Step {
            Objects.requireNonNull(id, "id");
        }
    }
}
