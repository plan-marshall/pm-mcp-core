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

import java.util.Arrays;
import java.util.Optional;

/**
 * A closed value of a store record that is written under a name of its own, the form the enums of the re-planning
 * records share so one reader resolves every one of them.
 *
 * @since 0.1
 */
interface WireNamed {

    /** @return the name of the value in a record */
    String wireName();

    /**
     * @param values   the values of one closed set
     * @param wireName the name of a value in a record
     * @param <E>      the type of the closed set
     * @return the value of that name; empty if the set has none of it
     */
    static <E extends WireNamed> Optional<E> of(E[] values, String wireName) {
        return Arrays.stream(values).filter(value -> value.wireName().equals(wireName)).findFirst();
    }
}
