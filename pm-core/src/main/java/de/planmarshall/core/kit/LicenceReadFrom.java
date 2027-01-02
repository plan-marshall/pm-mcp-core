/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Arrays;
import java.util.Optional;

/**
 * What a stated licence was read from (Kits § The Licence Is the Pinned Artefact's): the artefact the pin names itself,
 * or only the source repository its source is developed in. A licence read from the source repository alone is not
 * established for the artefact; the confirmation shows the difference.
 *
 * @since 0.1
 */
public enum LicenceReadFrom {

    /** Read from the artefact the pin names: the package, archive, file or executable installed or started. */
    ARTEFACT("artefact"),
    /** Read from the source repository the artefact is developed in alone. */
    SOURCE_REPOSITORY("source_repository");

    private final String wireName;

    LicenceReadFrom(String wireName) {
        this.wireName = wireName;
    }

    /** @return the value of {@code read_from} in the registry and the intake request */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName a value of {@code read_from}
     * @return the source the licence was read from, or empty for a value outside the closed list
     */
    public static Optional<LicenceReadFrom> of(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
