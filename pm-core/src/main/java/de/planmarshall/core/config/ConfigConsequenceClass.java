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
import java.util.Optional;

/**
 * What an invalid configuration file of one kind does (Domain Extensions § Configuration File Kinds).
 * <p>
 * The class is fixed per kind before any read: a team file refuses the project's scope creations and phase handshakes
 * ({@link #REFUSE_LIFECYCLE}); an operator file is reported with source {@code invalid} and never folded into the
 * defaults, so the next level applies ({@link #DEGRADE}); a file only the act that needs it reads refuses that act
 * ({@link #REFUSE_USE}); and a finding that is no validation failure is {@link #ADVISORY}.
 *
 * @since 0.1
 */
public enum ConfigConsequenceClass {

    /** The project's scope creations and phase handshakes are refused until the file is repaired. */
    REFUSE_LIFECYCLE("refuse_lifecycle"),

    /** Only the act or job that needs the file is refused. */
    REFUSE_USE("refuse_use"),

    /** The file, entry or value is not used and the next level or a conservative value applies. */
    DEGRADE("degrade"),

    /** A finding in the configuration view; nothing is refused. */
    ADVISORY("advisory");

    private final String wireName;

    ConfigConsequenceClass(String wireName) {
        this.wireName = wireName;
    }

    /**
     * @return the name of the class in the specification
     */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a class
     * @return the class of that name; empty if none has it
     */
    public static Optional<ConfigConsequenceClass> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
