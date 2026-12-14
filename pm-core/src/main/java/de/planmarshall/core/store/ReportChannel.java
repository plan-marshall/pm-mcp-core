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
import java.util.Objects;
import java.util.Optional;

/**
 * How the operator marked reports read: in the terminal client ({@code cli}) or in the web client ({@code web}). A
 * read state is the machine's, so a report marked read on one device is read on every device.
 *
 * @since 0.1
 */
public enum ReportChannel {
    /** The terminal client. */
    CLI("cli"),
    /** The web client. */
    WEB("web");

    private final String wireName;

    ReportChannel(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the channel in the schema file and the document */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName a value of the schema file
     * @return the channel; empty for an undeclared value
     */
    public static Optional<ReportChannel> of(String wireName) {
        Objects.requireNonNull(wireName, "wireName");
        return Arrays.stream(values()).filter(channel -> channel.wireName.equals(wireName)).findFirst();
    }
}
