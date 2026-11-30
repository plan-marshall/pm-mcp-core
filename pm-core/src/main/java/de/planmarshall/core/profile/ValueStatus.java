/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Arrays;
import java.util.Optional;

/**
 * The status of one profile value in the verification record (PM-CLIENT-5, Harness Profiles § Profile Verification): the
 * closed four values {@code values[].status} carries, and the rule that decides each.
 *
 * @since 0.1
 */
public enum ValueStatus {

    /** The tool determined the value. */
    MEASURED("measured"),
    /** A proposal of the tool the operator confirmed at install. */
    CONFIRMED("confirmed"),
    /** Taken from the draft, because the tool cannot test it. */
    DECLARED("declared"),
    /** The value's stage failed or did not run, so nothing settles it. */
    NOT_MEASURED("not_measured");

    private final String wireName;

    ValueStatus(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the status in a record */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a status in a record
     * @return the status of that name; empty for a name the specification does not declare
     */
    public static Optional<ValueStatus> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(status -> status.wireName.equals(wireName)).findFirst();
    }
}
