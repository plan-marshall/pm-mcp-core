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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The registry of the extension point {@code ext-point-sanity-check-step} (Phase Workflows § Sanity Check, Steps): the
 * compiled steps and the steps a domain extension contributes, each keyed by its stable step id.
 * <p>
 * Registration refuses a step id outside the grammar ({@code unknown step id}) and a duplicate step id, so no
 * registration order decides which step runs. The registry holds at most one step per id and resolves the step list of
 * a unit's {@code sanity-check.pmwf} by id, refusing an id no registration holds.
 *
 * @since 0.1
 */
public final class SanityStepRegistry {

    /** The extension point this registry answers. */
    public static final String EXTENSION_POINT = "ext-point-sanity-check-step";

    private static final Pattern STEP_ID = Pattern.compile("^[a-z][a-z0-9-]{1,63}$");

    private final Map<String, SanityStep> steps;

    /**
     * @param steps the compiled and contributed steps
     * @throws NullPointerException     if the collection or a step is {@code null}
     * @throws IllegalArgumentException if a step id is unknown or registered twice
     */
    public SanityStepRegistry(Collection<SanityStep> steps) {
        Objects.requireNonNull(steps, "steps");
        var registered = new LinkedHashMap<String, SanityStep>();
        for (var step : steps) {
            Objects.requireNonNull(step, "steps[]");
            var id = Objects.requireNonNull(step.id(), "step.id");
            if (!STEP_ID.matcher(id).matches()) {
                throw new IllegalArgumentException("unknown step id: " + id);
            }
            if (registered.putIfAbsent(id, step) != null) {
                throw new IllegalArgumentException("duplicate step id: " + id);
            }
        }
        this.steps = Collections.unmodifiableMap(registered);
    }

    /**
     * @return the registry of the four shipped steps: {@code dependencies}, {@code markers}, {@code added-lines} and
     *         {@code fix-proof}, in the order of the shipped unit
     */
    public static SanityStepRegistry defaults() {
        return new SanityStepRegistry(
                List.of(new DependenciesStep(), new MarkersStep(), new AddedLinesStep(), new FixProofStep()));
    }

    /**
     * @return every registered step, in registration order
     */
    public List<SanityStep> steps() {
        return List.copyOf(steps.values());
    }

    /**
     * @param id a step id
     * @return the registered step of that id; empty when no step has it
     */
    public Optional<SanityStep> step(String id) {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(steps.get(id));
    }

    /**
     * Resolves the step list a unit's {@code sanity-check.pmwf} names.
     *
     * @param ids the step ids in the unit's order
     * @return the registered steps in that order
     * @throws IllegalArgumentException if an id names no registered step
     */
    public List<SanityStep> ordered(List<String> ids) {
        Objects.requireNonNull(ids, "ids");
        var selected = new ArrayList<SanityStep>();
        for (var id : ids) {
            Objects.requireNonNull(id, "ids[]");
            var step = steps.get(id);
            if (step == null) {
                throw new IllegalArgumentException("unknown step id: " + id);
            }
            selected.add(step);
        }
        return List.copyOf(selected);
    }
}
