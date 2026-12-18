/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One finding of a configuration read (Domain Extensions § Configuration File Kinds): the file, the JSON pointer of the
 * value, the reason in the specification's vocabulary and the consequence class of the kind.
 * <p>
 * The code is the finding's name in the specification ({@code config_invalid}, {@code format_outdated},
 * {@code format_newer}, {@code unknown_config_key}, {@code value_out_of_domain}, {@code redundant_config_key}). The
 * pointer is empty for a finding about the document as a whole and names the JSON pointer of the value for a file
 * finding; the resolver sets the pointer of its redundant-key finding as well, so no finding of this repository
 * carries a {@code null} pointer.
 *
 * @param file             the file the finding names
 * @param pointer          the JSON pointer of the value; empty for a document-wide finding and set for every finding
 *                         this repository raises, resolver findings included
 * @param code             the finding's code
 * @param reason           what is wrong, naming the file, the value and any versions involved
 * @param consequenceClass what an invalid file of the kind does
 * @since 0.1
 */
@Builder
public record ConfigFinding(String file, @Nullable String pointer, Code code, String reason,
ConfigConsequenceClass consequenceClass) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public ConfigFinding {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(consequenceClass, "consequenceClass");
    }

    /** The finding codes of the specification. The set is closed. */
    public enum Code {

        /** A team file does not validate, or the operator file fails validation and is reported as source invalid. */
        CONFIG_INVALID("config_invalid"),

        /** The file declares an older format version. */
        FORMAT_OUTDATED("format_outdated"),

        /** The file declares a newer format version. */
        FORMAT_NEWER("format_newer"),

        /** A key the schema does not declare. */
        UNKNOWN_CONFIG_KEY("unknown_config_key"),

        /** A value outside the domain of its key. */
        VALUE_OUT_OF_DOMAIN("value_out_of_domain"),

        /** An advisory that a value equals its compiled default without it. */
        REDUNDANT_CONFIG_KEY("redundant_config_key"),

        /** An advisory that a configured finalize step is absent from the workflow unit. */
        CONFIG_STEP_NOT_IN_UNIT("config_step_not_in_unit");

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
