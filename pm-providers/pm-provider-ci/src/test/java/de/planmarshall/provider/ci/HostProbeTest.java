/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The shared host shape and the closed probe answers. The host-shape literals are the contract's boundary values: the
 * label length, the host length, the port range, the DNS label alphabet and the hyphen and dot positions.
 */
@DisplayName("HostProbe")
class HostProbeTest {

    @Test
    @DisplayName("parses a host with its optional port and derives the https origin")
    void parsesHostWithPortAndOrigin() {
        var address = HostProbe.parseHost("Example.COM:8443").orElseThrow();
        var plain = HostProbe.parseHost("Example.COM").orElseThrow();
        var https = HostProbe.parseHost("Example.COM:443").orElseThrow();

        assertAll("the parsed host",
                () -> assertEquals("example.com", address.name(), "the name is lower-cased"),
                () -> assertEquals(8443, address.port().intValue(), "the custom port is kept"),
                () -> assertEquals("https://example.com:8443", address.origin(),
                        "the origin carries the custom port"),
                () -> assertEquals("https://example.com", plain.origin(),
                        "the origin defaults the missing port to https"),
                () -> assertEquals("https://example.com", https.origin(),
                        "the origin drops the default https port"));
    }

    @Test
    @DisplayName("accepts the valid host label boundaries")
    void acceptsValidHostShapes() {
        assertAll("the valid host shapes",
                () -> assertTrue(HostProbe.parseHost("my-host.example").isPresent(),
                        "a hyphenated interior label is valid"),
                () -> assertTrue(HostProbe.parseHost("a.b").isPresent(),
                        "single-character labels are valid"),
                () -> assertTrue(HostProbe.parseHost("a".repeat(63) + ".com").isPresent(),
                        "a 63-character label is valid"));
    }

    @Test
    @DisplayName("refuses a host outside the plain DNS host shape or port range")
    void refusesMalformedHosts() {
        assertAll("the malformed hosts",
                () -> assertTrue(HostProbe.parseHost(null).isEmpty(), "a null host is refused"),
                () -> assertTrue(HostProbe.parseHost(" ").isEmpty(), "a blank host is refused"),
                () -> assertTrue(HostProbe.parseHost("a".repeat(260)).isEmpty(),
                        "an overlong host is refused"),
                () -> assertTrue(HostProbe.parseHost("a".repeat(254) + ":80").isEmpty(),
                        "an overlong host name is refused"),
                () -> assertTrue(HostProbe.parseHost(" example.com").isEmpty(),
                        "a padded host is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com/path").isEmpty(),
                        "a host with a path is refused"),
                () -> assertTrue(HostProbe.parseHost("user@example.com").isEmpty(),
                        "a host with user information is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com:").isEmpty(),
                        "an empty port is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com:123456").isEmpty(),
                        "a too long port is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com:80a").isEmpty(),
                        "a non-numeric port is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com:0").isEmpty(),
                        "a zero port is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com:65536").isEmpty(),
                        "a port above the maximum is refused"),
                () -> assertTrue(HostProbe.parseHost("example..com").isEmpty(),
                        "an empty label is refused"),
                () -> assertTrue(HostProbe.parseHost("-host").isEmpty(),
                        "a leading hyphen label is refused"),
                () -> assertTrue(HostProbe.parseHost("host-").isEmpty(),
                        "a trailing hyphen label is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com-").isEmpty(),
                        "a trailing hyphen final label is refused"),
                () -> assertTrue(HostProbe.parseHost("a".repeat(64) + ".com").isEmpty(),
                        "an overlong label is refused"),
                () -> assertTrue(HostProbe.parseHost("host_name").isEmpty(),
                        "an underscore in a label is refused"),
                () -> assertTrue(HostProbe.parseHost("example.com.").isEmpty(),
                        "a trailing dot is refused"));
    }

    @Test
    @DisplayName("builds the three closed answers with their factories")
    void buildsClosedAnswers() {
        var detected = HostProbe.detected("github");
        var other = HostProbe.notThisProvider();
        var undetermined = HostProbe.undetermined("no answer");

        assertAll("the closed answers",
                () -> assertEquals(new HostProbe.Answer.Detected("github"), detected,
                        "the detected factory builds the detected answer"),
                () -> assertInstanceOf(HostProbe.Answer.NotThisProvider.class, other,
                        "the other-provider factory builds the refusal"),
                () -> assertEquals(new HostProbe.Answer.Undetermined("no answer"), undetermined,
                        "the undetermined factory carries its reason"));
    }
}
