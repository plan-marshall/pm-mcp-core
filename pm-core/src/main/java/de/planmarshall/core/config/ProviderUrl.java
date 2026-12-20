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

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.experimental.UtilityClass;

/**
 * The base URL of a speech provider (Model Work Specification § Speech Transcription (`transcribe`)): an HTTPS URL
 * without user information, query, fragment, whitespace or a path beyond the optional root slash. The URL is parsed
 * once and its parts are checked, never tested by a prefix.
 *
 * @since 0.1
 */
@UtilityClass
public class ProviderUrl {

    /**
     * The named test seam that admits cleartext HTTP to a loopback host for the mock web server; production never
     * enables it.
     */
    private static final AtomicBoolean LOOPBACK_CLEARTEXT_FOR_TESTS = new AtomicBoolean(false);

    /**
     * Enables or disables the named test seam of cleartext loopback HTTP; production code never calls it.
     *
     * @param allowed whether loopback cleartext HTTP is admitted for this test
     */
    public static void allowLoopbackCleartextForTests(boolean allowed) {
        LOOPBACK_CLEARTEXT_FOR_TESTS.set(allowed);
    }

    /**
     * @param value a provider base URL
     * @return whether the value is a valid HTTPS base URL of a speech provider (loopback HTTP only through the test
     *         seam)
     */
    public static boolean isHttpsBaseUrl(String value) {
        return parseBaseUrl(value).isPresent();
    }

    /**
     * Parses a provider base URL under the current test seam: HTTPS always, loopback HTTP only while the seam is on.
     *
     * @param value a provider base URL
     * @return the parsed URL, or empty when it is not a valid base URL
     */
    public static Optional<URI> parseBaseUrl(String value) {
        return valid(value, LOOPBACK_CLEARTEXT_FOR_TESTS.get());
    }

    /**
     * Parses and validates a provider base URL.
     *
     * @param value           a provider base URL
     * @param loopbackAllowed whether cleartext HTTP to a loopback host is admitted (only a test seam)
     * @return the parsed URL, or empty when the value is not a valid base URL
     */
    public static Optional<URI> valid(String value, boolean loopbackAllowed) {
        if (value == null || value.isEmpty() || value.chars().anyMatch(Character::isWhitespace)) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException _) {
            return Optional.empty();
        }
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            return Optional.empty();
        }
        var authority = uri.getRawAuthority();
        if (authority == null || authority.isEmpty() || authority.indexOf('@') >= 0) {
            return Optional.empty();
        }
        var path = uri.getRawPath();
        if (path != null && !path.isEmpty() && !"/".equals(path)) {
            return Optional.empty();
        }
        var host = uri.getHost();
        if (host == null || host.isEmpty()) {
            return Optional.empty();
        }
        var scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if ("https".equals(scheme)) {
            return Optional.of(uri);
        }
        if (loopbackAllowed && "http".equals(scheme) && ("127.0.0.1".equals(host) || "::1".equals(host)
                || "[::1]".equals(host))) {
            return Optional.of(uri);
        }
        return Optional.empty();
    }
}
