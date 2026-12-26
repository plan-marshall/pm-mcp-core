/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The shared framework-free forge URL contract: each forge's issue and pull-request grammar, tabs, origin
 * normalization, and the closed failure categories. Hosts and operation segments are contract literals; owners, names
 * and numbers are generated.
 */
@EnableGeneratorController
@DisplayName("Source URL")
class SourceUrlTest {

    private static final Map<String, String> HOSTS = Map.of("github.com", "github", "gitlab.com", "gitlab",
            "codeberg.org", "forgejo");

    private static Function<String, Optional<String>> hosts() {
        return host -> Optional.ofNullable(HOSTS.get(host));
    }

    private static String segment() {
        return Generators.letterStrings(3, 10).next();
    }

    private static String number() {
        return Integer.toString(Generators.integers(1, 999).next());
    }

    @Test
    @DisplayName("resolves each forge grammar and canonicalizes the URL")
    void resolvesEachForge() {
        var owner = segment();
        var name = segment();
        var number = number();
        var githubIssue = SourceUrl.resolve("https://github.com/%s/%s/issues/%s".formatted(owner, name, number),
                hosts()).url().orElseThrow();
        var githubPull = SourceUrl.resolve("https://github.com/%s/%s/pull/%s/files".formatted(owner, name, number),
                hosts()).url().orElseThrow();
        var forgejoPull = SourceUrl.resolve("https://codeberg.org/%s/%s/pulls/%s/commits".formatted(owner, name,
                number), hosts()).url().orElseThrow();
        var gitlabMerge = SourceUrl.resolve("https://gitlab.com/g1/g2/%s/-/merge_requests/%s/changes"
                .formatted(name, number), hosts()).url().orElseThrow();
        var custom = SourceUrl.resolve("https://forge.example.test/%s/%s/issues/%s".formatted(owner, name, number),
                host -> Optional.of("forge.example.test")).url().orElseThrow();
        var customPlural = SourceUrl.resolve("https://forge.example.test/%s/%s/pulls/%s/files"
                .formatted(owner, name, number), host -> Optional.of("forge.example.test")).url().orElseThrow();

        assertAll("The forge grammars",
                () -> assertEquals("github", githubIssue.forge(), "github maps to its provider id"),
                () -> assertEquals(SourceUrl.Kind.ISSUE, githubIssue.kind(), "issues is an issue kind"),
                () -> assertEquals("https://github.com/%s/%s/issues/%s".formatted(owner, name, number),
                        githubIssue.canonicalUrl(), "github issue canonical URL is stable"),
                () -> assertEquals(SourceUrl.Kind.PULL_REQUEST, githubPull.kind(), "pull is a pull request"),
                () -> assertEquals("https://github.com/%s/%s/pull/%s".formatted(owner, name, number),
                        githubPull.canonicalUrl(), "github pull canonical URL drops the tab"),
                () -> assertEquals("forgejo", forgejoPull.forge(), "codeberg maps to forgejo"),
                () -> assertEquals("https://codeberg.org/%s/%s/pulls/%s".formatted(owner, name, number),
                        forgejoPull.canonicalUrl(), "forgejo pulls canonical URL is stable"),
                () -> assertEquals("g1/g2", gitlabMerge.ownerOrPath(), "the GitLab group path is preserved"),
                () -> assertEquals("https://gitlab.com/g1/g2/%s/-/merge_requests/%s".formatted(name, number),
                        gitlabMerge.canonicalUrl(), "GitLab merge request canonical URL drops the tab"),
                () -> assertEquals("forge.example.test", custom.forge(), "a custom host is its own forge"),
                () -> assertEquals("https://forge.example.test/%s/%s".formatted(owner, name),
                        custom.target(), "the custom target is the origin and repository"),
                () -> assertEquals("https://forge.example.test/%s/%s/pulls/%s".formatted(owner, name, number),
                        customPlural.canonicalUrl(), "a custom pulls route is preserved"));
    }

    @Test
    @DisplayName("normalizes origin, port, trailing slash and query")
    void normalizesOriginAndPort() {
        var owner = segment();
        var name = segment();
        var number = number();
        var ported = SourceUrl.resolve("https://GitHub.com:8443/%s/%s/issues/%s?view=full"
                .formatted(owner, name, number), hosts()).url().orElseThrow();
        var defaultPort = SourceUrl.resolve("https://github.com:443/%s/%s/issues/%s/?"
                .formatted(owner, name, number), hosts()).url().orElseThrow();

        assertAll("The origin normalization",
                () -> assertEquals("https://github.com:8443", ported.origin(), "a non-default port is kept"),
                () -> assertEquals("github.com:8443", ported.hostPort(), "hostPort keeps the non-default port"),
                () -> assertEquals("https://github.com:8443/%s/%s".formatted(owner, name), ported.target(),
                        "the target keeps the non-default port"),
                () -> assertEquals("https://github.com", defaultPort.origin(), "the default port is dropped"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"https://github.com%s/%s/%s/issues/%s", "https://github.com%s/%s/%s/pull/%s",
            "https://gitlab.com%s/%s/%s/-/issues/%s", "https://codeberg.org%s/%s/%s/pulls/%s"})
    @DisplayName("an origin with the default port 443 equals the origin without a port; another port does not")
    void defaultPortEqualsNoPort(String form) {
        var owner = segment();
        var name = segment();
        var number = number();

        var withPort = SourceUrl.resolve(form.formatted(":443", owner, name, number), hosts()).url().orElseThrow();
        var without = SourceUrl.resolve(form.formatted("", owner, name, number), hosts()).url().orElseThrow();
        var another = SourceUrl.resolve(form.formatted(":8443", owner, name, number), hosts()).url().orElseThrow();

        assertAll("The default port",
                () -> assertEquals(without, withPort, "port 443 names the same source"),
                () -> assertEquals(without.canonicalUrl(), withPort.canonicalUrl(), "both have one canonical URL"),
                () -> assertNotEquals(without, another, "control: another port is another origin"));
    }

    private static Stream<Arguments> failureCategories() {
        var owner = segment();
        var name = segment();
        return Stream.of(
                Arguments.of("an unknown host is unknown_forge",
                        "https://unknown.example/%s/%s/issues/1".formatted(owner, name),
                        SourceUrl.Failure.UNKNOWN_FORGE),
                Arguments.of("cleartext URL is not https",
                        "http://github.com/%s/%s/issues/1".formatted(owner, name),
                        SourceUrl.Failure.NOT_HTTPS),
                Arguments.of("text without a scheme is malformed", "%s/%s#1".formatted(owner, name),
                        SourceUrl.Failure.MALFORMED_URL),
                Arguments.of("an opaque URL is malformed", "https:%s".formatted(name),
                        SourceUrl.Failure.MALFORMED_URL),
                Arguments.of("a URL without a host is malformed", "https:///%s/%s/issues/1".formatted(owner, name),
                        SourceUrl.Failure.MALFORMED_URL),
                Arguments.of("user information is refused",
                        "https://user:secret@github.com/%s/%s/issues/1".formatted(owner, name),
                        SourceUrl.Failure.USER_INFO),
                Arguments.of("empty user information is refused",
                        "https://@github.com/%s/%s/issues/1".formatted(owner, name), SourceUrl.Failure.USER_INFO),
                Arguments.of("user information of an odd host is refused",
                        "https://user@git_hub.com/%s/%s/issues/1".formatted(owner, name),
                        SourceUrl.Failure.USER_INFO),
                Arguments.of("a backslash path is refused",
                        "https://github.com/%s/%%5C%s/issues/1".formatted(owner, name), SourceUrl.Failure.PATH),
                Arguments.of("a dotted segment is refused",
                        "https://github.com/%s/../%s/issues/1".formatted(owner, name),
                        SourceUrl.Failure.DOTTED_SEGMENT),
                Arguments.of("an encoded dotted segment is refused",
                        "https://github.com/%s/%%2E%%2e/%s/issues/1".formatted(owner, name),
                        SourceUrl.Failure.DOTTED_SEGMENT),
                Arguments.of("an empty segment is refused",
                        "https://github.com/%s//%s/issues/1".formatted(owner, name), SourceUrl.Failure.SEGMENTS),
                Arguments.of("an over-long segment is refused",
                        "https://github.com/%s/%s/issues/1".formatted(owner, "a".repeat(256)),
                        SourceUrl.Failure.SEGMENTS),
                Arguments.of("a path without a segment is refused", "https://github.com/",
                        SourceUrl.Failure.SEGMENTS),
                Arguments.of("a plural pulls path is refused",
                        "https://github.com/%s/%s/pulls/1".formatted(owner, name), SourceUrl.Failure.GRAMMAR),
                Arguments.of("an unknown tab is refused",
                        "https://github.com/%s/%s/pull/1/settings".formatted(owner, name),
                        SourceUrl.Failure.TAB),
                Arguments.of("a non-numeric number is refused",
                        "https://github.com/%s/%s/issues/abc".formatted(owner, name),
                        SourceUrl.Failure.NON_NUMERIC),
                Arguments.of("a prefixed number is not numeric",
                        "https://github.com/%s/%s/issues/0x1".formatted(owner, name),
                        SourceUrl.Failure.NON_NUMERIC),
                Arguments.of("a padded number is refused",
                        "https://github.com/%s/%s/issues/007".formatted(owner, name),
                        SourceUrl.Failure.NUMBER_RANGE),
                Arguments.of("an over-long number is refused",
                        "https://github.com/%s/%s/issues/1234567890".formatted(owner, name),
                        SourceUrl.Failure.NUMBER_RANGE),
                Arguments.of("a decoded fragment delimiter is refused",
                        "https://github.com/%s/repo%%23suffix/issues/1".formatted(owner),
                        SourceUrl.Failure.REPOSITORY),
                Arguments.of("a decoded query delimiter is refused",
                        "https://gitlab.com/g1/repo%3Fsuffix/-/issues/1", SourceUrl.Failure.REPOSITORY));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failureCategories")
    @DisplayName("maps each invalid form to its closed failure category")
    void reportsFailureCategories(String label, String url, SourceUrl.Failure expected) {
        assertEquals(expected, SourceUrl.resolve(url, hosts()).failure(), label);
    }

    @Test
    @DisplayName("no refusal repeats the user information of the URL")
    void refusalKeepsUserInformation() {
        var secret = segment();
        var urls = List.of("https://user:%s@github.com/o/r/issues/1", "http://user:%s@github.com/o/r/issues/1",
                "https://user:%s@git_hub.com/o/r/issues/1", "https://user:%s@github.com/o r/issues/1",
                "https://user:%s@unknown.example/o/r/issues/1");

        assertAll("the details", urls.stream().map(url -> () -> assertFalse(
                SourceUrl.resolve(url.formatted(secret), hosts()).detail().contains(secret),
                "the detail does not hold the secret")));
    }

    @Test
    @DisplayName("refuses null arguments and constructs canonical number URLs")
    void refusesNullsAndBuildsCanonicalUrls() {
        var owner = segment();
        var name = segment();
        var number = Generators.integers(1, 999).next();
        var issue = new SourceUrl("github", "https://github.com", owner, name, number, SourceUrl.Kind.ISSUE);
        var pull = new SourceUrl("gitlab", "https://gitlab.com", owner, name, number, SourceUrl.Kind.PULL_REQUEST);
        var lookup = hosts();

        assertThrows(NullPointerException.class, () -> SourceUrl.resolve(null, lookup),
                "a null URL is refused");
        assertThrows(NullPointerException.class, () -> SourceUrl.resolve("https://github.com/o/r/issues/1", null),
                "a null host lookup is refused");
        assertThrows(IllegalArgumentException.class,
                () -> new SourceUrl("github", "https://github.com", owner, name, 0, SourceUrl.Kind.ISSUE),
                "a zero number is refused");
        assertAll("The value contract",
                () -> assertEquals("https://github.com/%s/%s/issues/%d".formatted(owner, name, number),
                        issue.canonicalUrl(), "the number issue URL is canonical"),
                () -> assertEquals("https://gitlab.com/%s/%s/-/merge_requests/%d".formatted(owner, name, number),
                        pull.canonicalUrl(), "the GitLab merge URL is canonical"),
                () -> assertTrue(pull.target().endsWith("/" + name), "the target ends with the repository"));
    }
}
