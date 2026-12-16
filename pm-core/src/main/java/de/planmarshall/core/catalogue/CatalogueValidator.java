/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.profile.JsonNode;

/**
 * The hand-written validator of one catalogue's effective record (Domain Extensions § Validation), pinned to the closed
 * schema file of the catalogue by a parity test. The loader calls it on the merged record, never on a level entry
 * alone, so a patch that is valid by itself and yields an invalid record is refused.
 *
 * @since 0.1
 */
@FunctionalInterface
@SuppressWarnings("java:S6213") // the specification calls every catalogue entry a record
public interface CatalogueValidator {

    /**
     * @param record the effective record after the merge
     * @return empty when the record is valid, otherwise the first violation
     */
    Optional<Violation> validate(JsonNode record);

    /**
     * One schema violation of a record.
     *
     * @param pointer the JSON pointer relative to the record root; empty for the record itself
     * @param detail  what is wrong
     */
    record Violation(String pointer, String detail) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Violation {
            Objects.requireNonNull(pointer, "pointer");
            Objects.requireNonNull(detail, "detail");
        }

        /**
         * @param pointer the JSON pointer relative to the record root
         * @param detail  what is wrong
         * @return the violation
         */
        public static Violation at(String pointer, String detail) {
            return new Violation(pointer, detail);
        }

        /**
         * @param detail what is wrong
         * @return a violation of the record itself
         */
        public static Violation of(String detail) {
            return new Violation("", detail);
        }
    }
}
