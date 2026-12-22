/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.runtime.kit.KitItemFixtures.commit;
import static de.planmarshall.runtime.kit.KitItemFixtures.digest;
import static de.planmarshall.runtime.kit.KitItemFixtures.httpsUrl;
import static de.planmarshall.runtime.kit.KitItemFixtures.repository;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.net.URI;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The pinned source of a kit item (PM-SKILL-6): each kind has one location form and one pin form, a source without a
 * pin is refused as {@code pin_missing}, and an archive or release asset states its release URL or an explicit none.
 * The kinds, the reason codes and the location forms are contracts; hosts, paths and digests are generated.
 */
@EnableGeneratorController
@DisplayName("Kit source")
class KitSourceTest {

    private static KitRefusal.Reason refused(KitSourceKind kind, String location, String subpath, String pin,
            KitReleaseUrl releaseUrl) {
        return assertThrows(KitRefusal.class, () -> new KitSource(kind, location, subpath, pin, releaseUrl),
                "the source should be refused").reason();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(KitSourceKind.class)
    @DisplayName("every kind without a pin is refused as pin_missing")
    void pinMissing(KitSourceKind kind) {
        var valid = KitItemFixtures.source(kind, Map.of("SKILL.md", digest(), KitDigests.TOOL_LIST, digest()));

        assertAll(
                () -> assertEquals(KitRefusal.Reason.PIN_MISSING, refused(kind, valid.location(), valid.subpath(),
                        null, valid.releaseUrl()), "an absent pin is pin_missing"),
                () -> assertEquals(KitRefusal.Reason.PIN_MISSING, refused(kind, valid.location(), valid.subpath(),
                        " ", valid.releaseUrl()), "a blank pin is pin_missing too"),
                () -> assertEquals(KitRefusal.Reason.PIN_INVALID, refused(kind, valid.location(), valid.subpath(),
                        "main", valid.releaseUrl()), "a branch name is no pin of any kind"),
                () -> assertEquals("pin_missing", KitRefusal.Reason.PIN_MISSING.wire(),
                        "the wire code is the specified one"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = KitSourceKind.class, names = {"ARCHIVE", "RELEASE_ASSET"})
    @DisplayName("an archive or release asset states a release URL or an explicit none")
    void releaseUrlStated(KitSourceKind kind) {
        var location = httpsUrl().toString();

        assertAll(
                () -> assertEquals(KitRefusal.Reason.RELEASE_URL_MISSING,
                        refused(kind, location, null, digest(), null), "a missing statement is refused"),
                () -> assertTrue(new KitSource(kind, location, null, digest(), KitReleaseUrl.none())
                        .releaseUrlValue().isEmpty(), "an explicit none carries no URL"),
                () -> assertTrue(new KitSource(kind, location, null, digest(), KitReleaseUrl.of(httpsUrl()))
                        .releaseUrlValue().isPresent(), "a stated release URL is carried"));
    }

    @Test
    @DisplayName("a release URL is refused beside a kind that has none, and one that is not HTTPS always")
    void releaseUrlRefused() {
        var plain = URI.create("http://releases.example/latest");
        var withUser = URI.create("https://user:secret@releases.example/latest");

        assertAll(
                () -> assertEquals(KitRefusal.Reason.SOURCE_INVALID,
                        refused(KitSourceKind.GIT, repository(), null, commit(), KitReleaseUrl.none()),
                        "a git source states no release URL"),
                () -> assertThrows(KitRefusal.class, () -> KitReleaseUrl.of(plain),
                        "a plain HTTP release URL is refused"),
                () -> assertEquals(-1, assertThrows(KitRefusal.class, () -> KitReleaseUrl.of(withUser),
                                "a release URL with userinfo is refused").getMessage().indexOf("secret"),
                        "the refusal never names the secret"));
    }

    static Stream<Arguments> invalidLocations() {
        return Stream.of(
                Arguments.of(KitSourceKind.GIT, "https://github.com/owner/repo"),
                Arguments.of(KitSourceKind.GIT, "github.com/owner"),
                Arguments.of(KitSourceKind.GIT, "github.com/owner/../repo"),
                Arguments.of(KitSourceKind.GIT, "user@github.com/owner/repo"),
                Arguments.of(KitSourceKind.ARCHIVE, "http://host.example/a.zip"),
                Arguments.of(KitSourceKind.ARCHIVE, "https://user:secret@host.example/a.zip"),
                Arguments.of(KitSourceKind.ARCHIVE, "HTTPS://host.example/a.zip"),
                Arguments.of(KitSourceKind.ARCHIVE, "https://host.example/a.zip#part"),
                Arguments.of(KitSourceKind.RELEASE_ASSET, "https://"),
                Arguments.of(KitSourceKind.DIRECTORY, "relative/path"),
                Arguments.of(KitSourceKind.DIRECTORY, "/srv/../etc"),
                Arguments.of(KitSourceKind.CHECKOUT, ""),
                Arguments.of(KitSourceKind.REMOTE, "http://host.example/mcp"),
                Arguments.of(KitSourceKind.TEMPLATE, "browser"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("invalidLocations")
    @DisplayName("a location outside the form of its kind is refused without its userinfo")
    void locationRefused(KitSourceKind kind, String location) {
        var pin = kind.acceptsPin(commit()) ? commit() : digest();
        var release = kind.statesReleaseUrl() ? KitReleaseUrl.none() : null;

        var refusal = assertThrows(KitRefusal.class, () -> new KitSource(kind, location, null, pin, release),
                "the location should be refused");

        assertAll(
                () -> assertEquals(KitRefusal.Reason.SOURCE_INVALID, refusal.reason(),
                        "the reason names the source"),
                () -> assertEquals(-1, refusal.getMessage().indexOf("secret"),
                        "the refusal never names the secret"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/absolute", "../up", "a/../b", "a//b", "a\\b", "", "a/."})
    @DisplayName("a subpath that leaves its source is refused")
    void subpathRefused(String subpath) {
        assertEquals(KitRefusal.Reason.SOURCE_INVALID,
                refused(KitSourceKind.GIT, repository(), subpath, commit(), null),
                "the subpath should be refused");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = KitSourceKind.class, names = {"RELEASE_ASSET", "DIRECTORY", "REMOTE", "TEMPLATE"})
    @DisplayName("a subpath is refused beside a kind whose source is the item itself")
    void subpathWithoutUse(KitSourceKind kind) {
        var source = KitItemFixtures.source(kind, Map.of(KitDigests.TOOL_LIST, digest()));

        assertEquals(KitRefusal.Reason.SOURCE_INVALID,
                refused(kind, source.location(), "skills/a", source.pin(), source.releaseUrl()),
                "the subpath should be refused");
    }

    @Test
    @DisplayName("a location of many parts is read without a stack overflow")
    void deepLocation() {
        var location = "host.example" + "/part".repeat(20_000);

        var source = assertDoesNotThrow(() -> new KitSource(KitSourceKind.GIT, location, null, commit(), null),
                "a deep repository path is only long");

        assertEquals(location, source.location(), "the location is kept as it is");
    }

    @Test
    @DisplayName("the text form is the specification's spelling of a pinned source")
    void textForm() {
        var pin = commit();
        var git = new KitSource(KitSourceKind.GIT, "github.com/owner/repo", "skills/a", pin, null);
        var checkout = new KitSource(KitSourceKind.CHECKOUT, "/srv/repo", null, pin, null);
        var nested = assertDoesNotThrow(() -> new KitSource(KitSourceKind.GIT, "gitlab.com/group/sub/repo", null,
                pin, null), "a nested group is a valid repository path");

        assertAll(
                () -> assertEquals("github.com/owner/repo@" + pin, git.text(), "a git source names its commit"),
                () -> assertEquals("checkout:/srv/repo@" + pin, checkout.text(), "a checkout names its commit"),
                () -> assertEquals("gitlab.com/group/sub/repo@" + pin, nested.text(),
                        "a nested repository names its commit"));
    }
}
