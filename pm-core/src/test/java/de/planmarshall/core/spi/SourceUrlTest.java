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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
                        custom.target(), "the custom target is the origin and repository"));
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

    @Test
    @DisplayName("maps each invalid form to its closed failure category")
    void reportsFailureCategories() {
        var owner = segment();
        var name = segment();

        assertAll("The failure categories",
                () -> assertEquals(SourceUrl.Failure.UNKNOWN_FORGE,
                        SourceUrl.resolve("https://unknown.example/%s/%s/issues/1".formatted(owner, name), hosts())
                                .failure(), "an unknown host is unknown_forge"),
                () -> assertEquals(SourceUrl.Failure.MALFORMED_URL,
                        SourceUrl.resolve("http://github.com/%s/%s/issues/1".formatted(owner, name), hosts())
                                .failure(), "cleartext URL is malformed"),
                () -> assertEquals(SourceUrl.Failure.PATH,
                        SourceUrl.resolve("https://github.com/%s/%%5C%s/issues/1".formatted(owner, name), hosts())
                                .failure(), "a backslash path is refused"),
                () -> assertEquals(SourceUrl.Failure.SEGMENTS,
                        SourceUrl.resolve("https://github.com/%s/../%s/issues/1".formatted(owner, name), hosts())
                                .failure(), "a dotted segment is refused"),
                () -> assertEquals(SourceUrl.Failure.GRAMMAR,
                        SourceUrl.resolve("https://github.com/%s/%s/pulls/1".formatted(owner, name), hosts())
                                .failure(), "github plural pulls is refused"),
                () -> assertEquals(SourceUrl.Failure.TAB,
                        SourceUrl.resolve("https://github.com/%s/%s/pull/1/settings".formatted(owner, name),
                                hosts()).failure(), "an unknown tab is refused"),
                () -> assertEquals(SourceUrl.Failure.NON_NUMERIC,
                        SourceUrl.resolve("https://github.com/%s/%s/issues/abc".formatted(owner, name), hosts())
                                .failure(), "a non-numeric number is refused"),
                () -> assertEquals(SourceUrl.Failure.NUMBER_RANGE,
                        SourceUrl.resolve("https://github.com/%s/%s/issues/007".formatted(owner, name), hosts())
                                .failure(), "a padded number is refused"),
                () -> assertEquals(SourceUrl.Failure.NUMBER_RANGE,
                        SourceUrl.resolve("https://github.com/%s/%s/issues/1234567890".formatted(owner, name),
                                hosts()).failure(), "an over-long number is refused"),
                () -> assertEquals(SourceUrl.Failure.REPOSITORY,
                        SourceUrl.resolve("https://github.com/%s/repo%%23suffix/issues/1".formatted(owner), hosts())
                                .failure(), "a decoded fragment delimiter is refused"),
                () -> assertEquals(SourceUrl.Failure.REPOSITORY,
                        SourceUrl.resolve("https://gitlab.com/g1/repo%3Fsuffix/-/issues/1", hosts()).failure(),
                        "a decoded query delimiter is refused"));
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
