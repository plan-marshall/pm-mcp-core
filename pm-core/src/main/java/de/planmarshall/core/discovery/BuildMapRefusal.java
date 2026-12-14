/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Objects;

/**
 * The refusal of a build-map read (Domain Extensions § Fail-Closed Read Invariant).
 * <p>
 * The two codes are the specification's: {@code build_map_unseeded} for an absent {@code .marshall/config/build-map.json}
 * and {@code build_map_invalid} for a document that breaks the closed schema of {@code config-build-map.schema.json}.
 * Both are explicit refusals of verification derivation and never an empty verification set, so a missing or broken map
 * cannot pass for a map that routes nothing to a build.
 *
 * @param code       the closed refusal code
 * @param file       the path of the file the read could not use, as the caller spelled it
 * @param diagnostic the statement why the map is no verification input, naming the file or the entry at fault
 * @since 0.1
 */
public record BuildMapRefusal(Code code, String file, String diagnostic) {

    /**
     * The closed refusal codes of a build-map read (Domain Extensions § Fail-Closed Read Invariant).
     *
     * @since 0.1
     */
    public enum Code {

        /** The project carries no {@code build-map.json}: the setup state machine has not seeded it. */
        UNSEEDED("build_map_unseeded"),

        /** The document is malformed, at another format version, or carries an entry the schema does not admit. */
        INVALID("build_map_invalid");

        private final String wire;

        Code(String wire) {
            this.wire = wire;
        }

        /** @return the refusal as the specification spells it */
        public String wire() {
            return wire;
        }
    }

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public BuildMapRefusal {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(diagnostic, "diagnostic");
    }
}
