/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * The evidence of one detected technology of a module (PM-SKILL-6): the predicate of the technology's detection rule
 * that held, and what it matched.
 * <p>
 * The predicate is the first one present in the rule, in the order of the predicate grammar ({@link WhenPredicate}),
 * of a rule that holds as a whole. What it matched is the build system for {@link Kind#BUILD_SYSTEM}, the module's
 * packaging for {@link Kind#PACKAGING} ({@code none} where a negative packaging predicate held for a module without a
 * packaging), the declared dependency coordinate for {@link Kind#DEPENDENCY_COORDINATE}, the repository-relative module
 * path for {@link Kind#MODULE_PATH_GLOB}, and the repository-relative path of the file for
 * {@link Kind#FILE_EXISTENCE}. A rule holds or does not: the kind of the predicate says nothing about how sure the
 * detection is.
 *
 * @param predicate the kind of the predicate that held
 * @param matched   what the predicate matched
 * @since 0.1
 */
public record TechnologyEvidence(Kind predicate, String matched) {

    /** The kinds of predicate a detection rule is made of, in the order of the predicate grammar. */
    public enum Kind {

        /** The module is attributed the build system. */
        BUILD_SYSTEM("build_system"),

        /** The module's packaging is, or is not, the one the rule names. */
        PACKAGING("packaging"),

        /** A declared dependency coordinate contains the rule's fragment. */
        DEPENDENCY_COORDINATE("dependency_coordinate"),

        /** The module path matches the rule's glob. */
        MODULE_PATH_GLOB("module_path_glob"),

        /** The module carries the file the rule names. */
        FILE_EXISTENCE("file_existence");

        private final String wire;

        Kind(String wire) {
            this.wire = wire;
        }

        /** @return the name of the kind in the module record */
        public String wire() {
            return wire;
        }

        /**
         * @param wire the name of a kind in a module record
         * @return the kind; empty for a name no kind carries
         */
        public static Optional<Kind> ofWire(String wire) {
            return Arrays.stream(values()).filter(kind -> kind.wire.equals(wire)).findFirst();
        }
    }

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public TechnologyEvidence {
        Objects.requireNonNull(predicate, "predicate");
        Objects.requireNonNull(matched, "matched");
    }
}
