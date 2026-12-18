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

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FindingSourceKey;
import de.planmarshall.core.spi.SourceUrl;

/**
 * The issue or pull-request URL of a source, resolved to its forge, repository and number.
 * <p>
 * Each forge has its own URL grammar: GitHub and Forgejo {@code /<owner>/<name>/issues/<n>} (a pull request
 * {@code /<owner>/<name>/pull/<n>} on GitHub, {@code /<owner>/<name>/pulls/<n>} on Forgejo), GitLab
 * {@code /<group>/…/<project>/-/issues/<n>} (a merge request {@code /-/merge_requests/<n>}). A pull-request URL that
 * was copied from a tab of the forge's web interface carries one trailing tab segment after the number: {@code files},
 * {@code commits} and {@code checks} on GitHub ({@code /pull/<n>/{files,commits,checks}}), {@code files} and
 * {@code commits} on Forgejo ({@code /pulls/<n>/{files,commits}}), and {@code diffs}, {@code commits}, {@code pipelines}
 * and {@code changes} on GitLab ({@code /-/merge_requests/<n>/{diffs,commits,pipelines,changes}}); the segments are the
 * routes of those web interfaces, GitHub's pull-request reference and GitLab's merge-request changes guide document
 * them and Forgejo's web interface shows the same files and commits routes, and a tab adds the one segment the length
 * bound allows above it. An issue path carries
 * no tab. A host-to-forge table,
 * passed by the caller or the {@link #BUILT_IN_HOSTS built-in one}, selects the forge and so the grammar. A URL on a host
 * the table does not name is the outcome {@link Outcome#UNKNOWN_FORGE} as a value; a malformed or hostile URL is
 * {@link Outcome#INVALID}. Neither is thrown.
 *
 * @param forge      the provider id of the forge
 * @param repository the repository the URL names
 * @param number     the issue or pull-request number, at least 1
 * @param kind       whether the URL names an issue or a pull request
 * @since 0.1
 */
@Builder
public record ForgeUrl(String forge, RepositoryRef repository, int number, Kind kind) {

    /** The forges a URL can name. */
    private static final String GITHUB = "github";
    private static final String GITLAB = "gitlab";

    /** The host-to-forge table of the well-known public forges. */
    public static final Map<String, String> BUILT_IN_HOSTS = Map.of(
            "github.com", GITHUB,
            "gitlab.com", GITLAB,
            "codeberg.org", "forgejo");

    /** Whether the URL names an issue or a pull request. */
    public enum Kind {
        /** An issue. */
        ISSUE,
        /** A pull request. */
        PULL_REQUEST
    }

    /** The outcome of resolving a URL. */
    public enum Outcome {
        /** The URL is a known forge's issue or pull-request URL and was resolved. */
        RESOLVED,
        /** The URL's host is not in the host-to-forge table. */
        UNKNOWN_FORGE,
        /** The URL is malformed or hostile. */
        INVALID
    }

    /**
     * The outcome of resolving one URL: the resolved value, or the reason it was not resolved.
     *
     * @param outcome  the outcome
     * @param resolved the resolved URL; {@code null} exactly when the outcome is not {@link Outcome#RESOLVED}
     * @param detail   the host that is unknown, the reason a URL is invalid, or empty
     */
    public record Resolution(Outcome outcome, @Nullable ForgeUrl resolved, String detail) {

        /**
         * @param outcome  the outcome
         * @param resolved the resolved URL
         * @param detail   the detail
         */
        public Resolution {
            Objects.requireNonNull(outcome, "outcome");
            detail = detail == null ? "" : detail;
            if ((outcome == Outcome.RESOLVED) != (resolved != null)) {
                throw new IllegalArgumentException("a resolution carries a URL exactly when it is resolved");
            }
        }

        /**
         * @return the resolved URL; empty unless the outcome is {@link Outcome#RESOLVED}
         */
        public Optional<ForgeUrl> url() {
            return Optional.ofNullable(resolved);
        }

        /**
         * @param url the resolved URL
         * @return a resolved outcome
         */
        public static Resolution resolved(ForgeUrl url) {
            return new Resolution(Outcome.RESOLVED, url, "");
        }

        /**
         * @param host the host the table does not name
         * @return an unknown-forge outcome
         */
        public static Resolution unknownForge(String host) {
            return new Resolution(Outcome.UNKNOWN_FORGE, null, "unknown_forge: " + host);
        }

        /**
         * @param reason the reason the URL is invalid
         * @return an invalid outcome
         */
        public static Resolution invalid(String reason) {
            return new Resolution(Outcome.INVALID, null, reason);
        }
    }

    /**
     * @param forge      the provider id
     * @param repository the repository
     * @param number     the issue or pull-request number
     * @param kind       the kind of source
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the forge does not match the provider id pattern, the number is below 1, or
     *                                  the repository names another forge
     */
    public ForgeUrl {
        Objects.requireNonNull(forge, "forge");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(kind, "kind");
        if (!FindingSourceKey.isProviderId(forge)) {
            throw new IllegalArgumentException("the forge '%s' does not match the provider id pattern".formatted(forge));
        }
        if (number < 1) {
            throw new IllegalArgumentException("a source number is at least 1, was " + number);
        }
        if (!forge.equals(repository.forge())) {
            throw new IllegalArgumentException("the repository names the forge '%s', not '%s'"
                    .formatted(repository.forge(), forge));
        }
    }

    /**
     * @return the pull request the URL names; present exactly when the kind is {@link Kind#PULL_REQUEST}
     */
    public Optional<PullRequestRef> pullRequest() {
        return kind == Kind.PULL_REQUEST ? Optional.of(new PullRequestRef(repository, number)) : Optional.empty();
    }

    /**
     * @return the issue the URL names; present exactly when the kind is {@link Kind#ISSUE}
     */
    public Optional<IssueRef> issue() {
        return kind == Kind.ISSUE ? Optional.of(new IssueRef(repository, number)) : Optional.empty();
    }

    /**
     * Resolves a URL against the {@link #BUILT_IN_HOSTS built-in host table}.
     *
     * @param url the issue or pull-request URL
     * @return the resolution
     */
    public static Resolution resolve(String url) {
        return resolve(url, BUILT_IN_HOSTS);
    }

    /**
     * Resolves a URL against a host-to-forge table.
     *
     * @param url         the issue or pull-request URL
     * @param hostToForge the host-to-forge table; a host is matched case-insensitively
     * @return the resolution
     */
    public static Resolution resolve(String url, Map<String, String> hostToForge) {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(hostToForge, "hostToForge");
        var resolution = SourceUrl.resolve(url, host -> forgeOf(hostToForge, host));
        return switch (resolution.outcome()) {
            case RESOLVED -> {
                var value = resolution.resolved();
                try {
                    var parsed = new ForgeUrl(value.forge(),
                            new RepositoryRef(value.forge(), value.origin(), value.ownerOrPath(), value.name()),
                            value.number(), value.kind() == SourceUrl.Kind.ISSUE ? Kind.ISSUE : Kind.PULL_REQUEST);
                    yield Resolution.resolved(parsed);
                } catch (IllegalArgumentException e) {
                    yield Resolution.invalid(e.getMessage());
                }
            }
            case UNKNOWN_FORGE -> new Resolution(Outcome.UNKNOWN_FORGE, null, resolution.detail());
            case INVALID -> Resolution.invalid(resolution.detail());
        };
    }

    private static Optional<String> forgeOf(Map<String, String> hostToForge, String host) {
        for (Map.Entry<String, String> entry : hostToForge.entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).equals(host)) {
                return Optional.of(entry.getValue());
            }
        }
        return Optional.empty();
    }
}
