/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

/**
 * The modules a parsed build says it compiled and tested (Job Runtime § Gate Honesty Verification, item 1).
 * <p>
 * The two states are two types, so an absent population cannot be read as an empty one: a {@link Measured} population
 * always names at least one module, and a parser whose log names none answers {@link Unknown}. That is the
 * absence-of-evidence boundary the examined-population check needs — an empty list read as "nothing examined, nothing
 * wrong" is the laundering of a silent parse into a pass.
 * <p>
 * The population is module-level, never file-level: the build logs of the four families name their projects or the
 * paths of the tests they ran, and a source-file inventory is not derivable from them, so none is faked
 * (ADR {@code core-build/019}). A parser records the module labels its own log prints, in a canonical order, and the
 * settlement maps a label to the module of the plan's realized footprint.
 *
 * @since 0.1
 */
public sealed interface ExaminedPopulation {

    /**
     * The module labels a log named, canonicalised by this constructor: every label is trimmed, the labels are
     * de-duplicated and sorted, so two values naming the same modules are equal and a label the factory built and one a
     * caller built from the same input agree.
     *
     * @param modules the module labels, never empty
     * @since 0.1
     */
    record Measured(List<String> modules) implements ExaminedPopulation {

        /**
         * Validates, canonicalises and freezes the modules.
         *
         * @throws IllegalArgumentException if the population names no module or a module label is blank
         * @throws NullPointerException     if the module list or one of its labels is null
         */
        public Measured {
            List<String> copied = List.copyOf(Objects.requireNonNull(modules, "modules"));
            if (copied.isEmpty()) {
                throw new IllegalArgumentException("an examined population names at least one module");
            }
            var canonical = new TreeSet<String>();
            for (String module : copied) {
                if (Objects.requireNonNull(module, "module").isBlank()) {
                    throw new IllegalArgumentException("an examined module label must not be blank");
                }
                canonical.add(module.strip());
            }
            modules = List.copyOf(canonical);
        }

        /**
         * Returns whether this population covers the given module.
         *
         * @param module the module label to look for
         * @return whether the population names the module
         */
        public boolean covers(String module) {
            return modules.contains(module);
        }
    }

    /**
     * The explicit absence of an examined population: the log named no module, so the run certifies no coverage.
     *
     * @since 0.1
     */
    enum Unknown implements ExaminedPopulation {

        /** The single value of this state. */
        INSTANCE
    }

    /**
     * Builds the population of the labels a log named.
     * <p>
     * The labels are trimmed, the blank ones dropped, the remainder de-duplicated and sorted. A log that leaves no
     * label answers {@link Unknown}, never an empty {@link Measured}: a parser whose log names no module says so itself
     * rather than leaving a reader to infer it from an empty list.
     *
     * @param labels the module labels the log named
     * @return the measured population, or {@link Unknown#INSTANCE} when no label remains
     */
    static ExaminedPopulation of(Collection<String> labels) {
        var modules = new TreeSet<String>();
        for (String label : labels) {
            if (label != null && !label.isBlank()) {
                modules.add(label.strip());
            }
        }
        return modules.isEmpty() ? Unknown.INSTANCE : new Measured(List.copyOf(modules));
    }

    /**
     * Returns the single unknown value.
     *
     * @return {@link Unknown#INSTANCE}
     */
    static ExaminedPopulation unknown() {
        return Unknown.INSTANCE;
    }
}
