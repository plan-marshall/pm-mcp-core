/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import java.util.Arrays;
import java.util.Optional;

/**
 * The status of one stage of the profile verification (PM-CLIENT-5, Harness Profiles § Profile Verification): the closed
 * three values the record's {@code stages.<stage>.status} carries.
 *
 * @since 0.1
 */
public enum StageStatus {

    /** The stage settled its values. */
    PASSED("passed"),
    /** The stage ran and did not settle its values. */
    FAILED("failed"),
    /** The stage did not run, because its prerequisite did not pass or the draft declares nothing to run it on. */
    NOT_RUN("not_run");

    private final String wireName;

    StageStatus(String wireName) {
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
    public static Optional<StageStatus> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(status -> status.wireName.equals(wireName)).findFirst();
    }
}
