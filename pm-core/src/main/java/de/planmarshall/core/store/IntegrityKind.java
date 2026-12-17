/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;
import java.util.Optional;

/**
 * The closed list of kinds an integrity cause of the condition {@code integrity_breach} carries (State Catalogue §
 * {@code integrity_breach}). It is the one typed definition; {@link WorkflowStatus.Integrity} validates against it.
 *
 * @since 0.1
 */
public enum IntegrityKind {

    /** A store differs from its recorded digest. */
    STORE_TAMPERED("store_tampered"),

    /** An enrolment file of the project does not verify. */
    ENROLMENT_TAMPERED("enrolment_tampered"),

    /** The project's git metadata differs from its baseline. */
    GIT_METADATA_CHANGED("git_metadata_changed");

    private final String wireName;

    IntegrityKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the kind in a record */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName a candidate wire name; may be {@code null}
     * @return the kind of that name; empty for a value the closed list does not admit
     */
    public static Optional<IntegrityKind> of(String wireName) {
        Objects.requireNonNull(wireName, "wireName");
        for (var kind : values()) {
            if (kind.wireName.equals(wireName)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
