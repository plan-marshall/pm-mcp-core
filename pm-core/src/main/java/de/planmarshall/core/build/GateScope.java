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

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The scope a gate invocation ran at (Job Runtime § Gate Honesty Verification, item 2).
 * <p>
 * The scope is computed from the invocation's {@code module} argument, never from its verb: an absent module is the
 * whole tree, a present module is that module only. The verb decides only which gate the run is; a whole-tree gate
 * ({@link WholeTreeGateVerb}) is satisfied only by a whole-tree run of that same verb, so a module-scoped run of any
 * verb never satisfies one and a whole-tree run of a different verb never does either.
 *
 * @param module the module the invocation was scoped to, or {@code null} when it named none
 * @since 0.1
 */
public record GateScope(@Nullable String module) {

    /**
     * The gate verbs that are whole-tree gates: the closed set the specification names. The set is deliberately not
     * {@link de.planmarshall.core.domain.CanonicalBuildVerb}: that enum names the verbs a build system declares a
     * template for and is not widened here.
     *
     * @since 0.1
     */
    public enum WholeTreeGateVerb {

        /** The project's quality gate. */
        QUALITY_GATE("quality-gate"),

        /** The project's full verification. */
        VERIFY("verify"),

        /** The coverage run. */
        COVERAGE("coverage"),

        /** The architectural fitness-function check. */
        ARCH_GATE("arch-gate");

        private final String wire;

        WholeTreeGateVerb(String wire) {
            this.wire = wire;
        }

        /**
         * @return the verb as the specification spells it
         */
        public String wire() {
            return wire;
        }
    }

    /**
     * Validates the module.
     *
     * @throws IllegalArgumentException if the module is present but blank
     */
    public GateScope {
        if (module != null && module.isBlank()) {
            throw new IllegalArgumentException("a gate scope's module must not be blank");
        }
    }

    /**
     * Returns the scope named by a {@code module} argument.
     *
     * @param module the module, or {@code null} when the invocation named none
     * @return the scope
     */
    public static GateScope of(@Nullable String module) {
        return new GateScope(module);
    }

    /**
     * @return whether the invocation ran over the whole tree
     */
    public boolean wholeTree() {
        return module == null;
    }

    /**
     * Whether this invocation satisfies the given whole-tree gate.
     *
     * @param requiredVerb the gate the freshness check requires
     * @param runVerb      the verb this invocation ran
     * @return {@code true} only for a whole-tree run of exactly {@code requiredVerb}
     */
    public boolean satisfiesWholeTreeGate(WholeTreeGateVerb requiredVerb, String runVerb) {
        return wholeTree() && requiredVerb.wire().equals(runVerb.toLowerCase(Locale.ROOT));
    }
}
