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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.net.URI;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The speech provider base URL (Model Work Specification § Speech Transcription (`transcribe`)): an HTTPS URL without
 * user information, query, fragment, whitespace or a path beyond the optional root slash; cleartext HTTP only to a
 * loopback host through the named test seam.
 */
@EnableGeneratorController
@DisplayName("Provider base URL")
class ProviderUrlTest {

    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 10).next();
    }

    @Test
    @DisplayName("an https base URL with or without the root slash is accepted and parsed")
    void acceptsHttpsBaseUrl() {
        var host = word();
        var bare = "https://" + host + ".example:8443";
        var slash = "https://" + host + ".example/";

        assertAll("the https base URL is accepted and parsed",
                () -> assertTrue(ProviderUrl.isHttpsBaseUrl(bare), "the https base URL is accepted"),
                () -> assertEquals(URI.create(bare), ProviderUrl.parseBaseUrl(bare).orElseThrow(),
                        "the parsed https URL is returned"),
                () -> assertTrue(ProviderUrl.parseBaseUrl(slash).isPresent(),
                        "a root slash is part of the base shape"));
    }

    @Test
    @DisplayName("the named seam admits loopback cleartext http and refuses any other host")
    void seamAdmitsOnlyLoopbackCleartext() {
        var host = word();
        ProviderUrl.allowLoopbackCleartextForTests(true);
        try {
            assertAll("the seam admits only loopback cleartext http",
                    () -> assertTrue(ProviderUrl.parseBaseUrl("http://127.0.0.1:8080").isPresent(),
                            "the seam admits loopback IPv4 http"),
                    () -> assertTrue(ProviderUrl.parseBaseUrl("http://[::1]:8080").isPresent(),
                            "the seam admits loopback IPv6 http"),
                    () -> assertTrue(ProviderUrl.parseBaseUrl("http://" + host + ".example").isEmpty(),
                            "the seam refuses non-loopback http hosts"));
        } finally {
            ProviderUrl.allowLoopbackCleartextForTests(false);
        }
    }

    @Test
    @DisplayName("every malformed or non-base URL is refused with an empty answer")
    void refusesNonBaseUrls() {
        var host = word();
        var https = "https://" + host + ".example";

        assertAll("every non-base URL is refused with an empty answer",
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl(null), "a null value is no base URL"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl(""), "an empty value is no base URL"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl(https + " "), "trailing whitespace is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl("https://[bad"),
                        "a malformed URL is refused without throwing"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl("http://127.0.0.1:1@evil.example/"),
                        "user info in the URL is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl(https + "?x=1"), "a query in the URL is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl(https + "#frag"), "a fragment in the URL is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl(https + "/path"), "a path in the URL is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl("http://" + host + ".example"),
                        "a cleartext non-loopback URL is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl("ftp://" + host + ".example"),
                        "a non-http scheme is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl("https://"), "a URL without a host is refused"),
                () -> assertFalse(ProviderUrl.isHttpsBaseUrl("https://" + host + ".example:99999@evil"),
                        "a user-info and port URL is refused"));
    }
}
