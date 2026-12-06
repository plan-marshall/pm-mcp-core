/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Reads the version a harness's version probe printed (PM-CLIENT-5, Harness Profiles § Harness Scan): the last version
 * on the line that names the harness, and the last version anywhere in the output when no line names it. A warning line
 * that carries another program's version therefore does not win over the harness's own line, and a wrapper that prints
 * its own version after the harness's does not either.
 *
 * @since 0.1
 */
@UtilityClass
final class Versions {

    /** The longest version the scan keeps. */
    private static final int MAX_LENGTH = 64;

    /** Every quantifier is bounded, so the match cannot backtrack super-linearly on untrusted text. */
    private static final Pattern VERSION = Pattern
            .compile("\\d{1,9}\\.\\d{1,9}\\.\\d{1,9}(?:-[A-Za-z0-9](?:[A-Za-z0-9.-]{0,62}))?");

    /**
     * @param output    the untrusted output of a version probe
     * @param harnessId the harness the probe ran
     * @return the version the probe printed; empty when it printed none
     */
    static Optional<String> version(String output, String harnessId) {
        var name = harnessId.toLowerCase(Locale.ROOT);
        String preferred = null;
        String fallback = null;
        for (var line : output.lines().toList()) {
            var matcher = VERSION.matcher(line);
            String last = null;
            while (matcher.find()) {
                last = matcher.group();
            }
            if (last == null || last.length() > MAX_LENGTH) {
                continue;
            }
            if (line.toLowerCase(Locale.ROOT).contains(name)) {
                preferred = last;
            }
            fallback = last;
        }
        return Optional.ofNullable(preferred != null ? preferred : fallback);
    }
}
