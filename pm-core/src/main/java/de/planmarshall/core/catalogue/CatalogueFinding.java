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

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One finding of a catalogue load (Domain Extensions § Validation, § Owner Classes per Member): its code in the
 * specification's vocabulary, the catalogue, the level, the file, the JSON pointer of the value that broke the rule and
 * the record key the refused entry names.
 *
 * @param code      the finding code
 * @param catalogue the catalogue's name
 * @param level     the level the finding belongs to
 * @param file      the file the finding names
 * @param pointer   the JSON pointer of the value, or {@code null} for a finding about the whole file
 * @param key       the key the refused entry names, or {@code null} for an entry that names none and for a finding about
 *                  the whole file; a reader that misses a key cannot rule out that such a finding is about it
 * @param reason    what is wrong
 * @since 0.1
 */
@Builder
public record CatalogueFinding(Code code, String catalogue, CatalogueLevel level, String file,
@Nullable String pointer, @Nullable String key, String reason) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public CatalogueFinding {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(catalogue, "catalogue");
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(reason, "reason");
    }

    /** The finding codes of the catalogue contract. The set is closed. */
    public enum Code {

        /** A level entry is invalid against the closed schema of the effective record. */
        CATALOGUE_RECORD_INVALID("catalogue_record_invalid"),

        /** An entry of a key no lower level holds is not a complete record. */
        UNKNOWN_CATALOGUE_RECORD("unknown_catalogue_record"),

        /** A level entry names a key the shipped catalogue retired; it is ignored. */
        RETIRED_CATALOGUE_RECORD("retired_catalogue_record"),

        /** An implementation member names no registered id of the closed compiled set. */
        UNKNOWN_IMPLEMENTATION("unknown_implementation"),

        /** A sealed level file's HMAC sidecar does not verify, or is absent. */
        CATALOGUE_TAMPERED("catalogue_tampered");

        private final String wireName;

        Code(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the name of the code in the specification
         */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a code
         * @return the code of that name; empty if none has it
         */
        public static Optional<Code> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }
}
