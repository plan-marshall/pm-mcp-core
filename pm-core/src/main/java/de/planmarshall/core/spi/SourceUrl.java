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

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The framework-free contract for resolving a forge issue or pull-request URL to its forge, repository and number.
 * <p>
 * The contract is shared by the provider URL parser and the start sources so both read one grammar: GitHub and
 * Forgejo {@code /<owner>/<name>/issues/<n>} (a pull request {@code /<owner>/<name>/pull/<n>} on GitHub,
 * {@code /<owner>/<name>/pulls/<n>} on Forgejo), GitLab {@code /<group>/…/<project>/-/issues/<n>} (a merge request
 * {@code /-/merge_requests/<n>}), and a pull-request URL copied from a tab of the web interface with one trailing tab
 * segment after the number ({@code files}, {@code commits}, {@code checks} on GitHub; {@code files}, {@code commits} on
 * Forgejo; {@code diffs}, {@code commits}, {@code pipelines}, {@code changes} on GitLab). An issue path carries no tab.
 * The origin keeps a non-default HTTPS port and drops the default 443. The forge lookup is the caller's; a URL whose
 * host it does not know is {@link Outcome#UNKNOWN_FORGE}, a malformed or hostile URL is {@link Outcome#INVALID}.
 *
 * @param forge       the provider id of the forge, or the host for a custom forge resolved by the caller
 * @param origin      the normalized web origin, for example {@code https://github.com} or with a non-default port
 * @param ownerOrPath the owner of a GitHub or Forgejo repository, or the group path of a GitLab project
 * @param name        the repository or project name
 * @param number      the issue or pull-request number, at least 1
 * @param kind        whether the URL names an issue or a pull request
 * @param pluralPull  whether a custom forge's pull request uses the plural {@code /pulls/} route
 * @since 0.1
 */
@Builder
public record SourceUrl(String forge, String origin, String ownerOrPath, String name, int number, Kind kind,
boolean pluralPull) {

    private static final String HTTPS = "https://";
    private static final String PRIMARY_PROVIDER = "github";
    private static final String NAMESPACED_PROVIDER = "gitlab";
    private static final String SECONDARY_PROVIDER = "forgejo";
    private static final String NAMESPACE_SEPARATOR = "-";
    private static final String NUMBER_ERROR = "the number is not a positive integer";
    private static final int MAX_PATH_LENGTH = 2048;
    /** The most path segments: 21 GitLab group segments, a project and {@code /-/issues/<n>}; a tab adds one. */
    private static final int MAX_SEGMENTS = 25;
    private static final int MAX_SEGMENT_LENGTH = 255;
    private static final int MAX_NUMBER_DIGITS = 9;
    private static final String COMMITS = "commits";
    private static final List<String> PRIMARY_PULL_REQUEST_TABS = List.of("files", COMMITS, "checks");
    private static final List<String> SECONDARY_PULL_REQUEST_TABS = List.of("files", COMMITS);
    private static final List<String> NAMESPACED_PULL_REQUEST_TABS = List.of("diffs", COMMITS, "pipelines", "changes");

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
        /** The URL's host is not in the caller's host-to-forge table. */
        UNKNOWN_FORGE,
        /** The URL is malformed or hostile. */
        INVALID
    }

    /** The category of a failed resolution, for callers that map it to their own closed cause set. */
    public enum Failure {
        /** Not a failure. */
        NONE,
        /** The host is not known to the caller's table. */
        UNKNOWN_FORGE,
        /** The reference is no URL, names no scheme or no host, or is opaque. */
        MALFORMED_URL,
        /** The URL has another scheme than https. */
        NOT_HTTPS,
        /** The authority of the URL carries user information; no detail repeats it. */
        USER_INFO,
        /** The path is not a plain URL path. */
        PATH,
        /** The path has a segment {@code .} or {@code ..}, written plainly or percent-encoded. */
        DOTTED_SEGMENT,
        /** The path has no segment, or an empty, over-long or too numerous one. */
        SEGMENTS,
        /** The path is not the issue or pull-request grammar of the forge. */
        GRAMMAR,
        /** The number is not a decimal digit sequence. */
        NON_NUMERIC,
        /** The number is zero, leading-zero padded, or longer than nine digits. */
        NUMBER_RANGE,
        /** The trailing tab is not a tab of the forge's pull-request web interface. */
        TAB,
        /** The repository or forge value was refused. */
        REPOSITORY
    }

    /**
     * The outcome of resolving one URL: the resolved value, or the reason it was not resolved.
     *
     * @param outcome  the outcome
     * @param resolved the resolved URL; {@code null} exactly when the outcome is not {@link Outcome#RESOLVED}
     * @param detail   the host that is unknown, the reason a URL is invalid, or empty
     * @param failure  the failure category; {@link Failure#NONE} exactly when resolved
     */
    @Builder
    public record Resolution(Outcome outcome, @Nullable SourceUrl resolved, String detail, Failure failure) {

        /**
         * @param outcome  the outcome
         * @param resolved the resolved URL
         * @param detail   the detail
         * @param failure  the failure category
         */
        public Resolution {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(failure, "failure");
            detail = detail == null ? "" : detail;
            if ((outcome == Outcome.RESOLVED) != (resolved != null)) {
                throw new IllegalArgumentException("a resolution carries a URL exactly when it is resolved");
            }
            if ((outcome == Outcome.RESOLVED) != (failure == Failure.NONE)) {
                throw new IllegalArgumentException("a resolved outcome carries no failure");
            }
        }

        /** @return the resolved URL; empty unless the outcome is {@link Outcome#RESOLVED} */
        public Optional<SourceUrl> url() {
            return Optional.ofNullable(resolved);
        }

        /**
         * @param url the resolved URL
         * @return a resolved outcome
         */
        public static Resolution resolved(SourceUrl url) {
            return new Resolution(Outcome.RESOLVED, url, "", Failure.NONE);
        }

        /**
         * @param host the host the caller's table does not name
         * @return an unknown-forge outcome
         */
        public static Resolution unknownForge(String host) {
            return new Resolution(Outcome.UNKNOWN_FORGE, null, "unknown_forge: " + host, Failure.UNKNOWN_FORGE);
        }

        /**
         * @param failure the failure category
         * @param reason  the reason the URL is invalid
         * @return an invalid outcome
         */
        public static Resolution invalid(Failure failure, String reason) {
            return new Resolution(Outcome.INVALID, null, reason, failure);
        }
    }

    /**
     * @param forge       the provider id or custom host key
     * @param origin      the normalized web origin
     * @param ownerOrPath the owner or group path
     * @param name        the repository or project name
     * @param number      the number, at least 1
     * @param kind        the kind
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the number is below 1
     */
    public SourceUrl {
        Objects.requireNonNull(forge, "forge");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(ownerOrPath, "ownerOrPath");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        if (number < 1) {
            throw new IllegalArgumentException("a source number is at least 1, was " + number);
        }
    }

    /**
     * @param forge       the provider id or custom host key
     * @param origin      the normalized web origin
     * @param ownerOrPath the owner or group path
     * @param name        the repository or project name
     * @param number      the number, at least 1
     * @param kind        the kind
     */
    public SourceUrl(String forge, String origin, String ownerOrPath, String name, int number, Kind kind) {
        this(forge, origin, ownerOrPath, name, number, kind, false);
    }

    /** @return the host, with a non-default port when the origin carries one */
    public String hostPort() {
        return origin.startsWith(HTTPS) ? origin.substring(HTTPS.length()) : origin;
    }

    /** @return the repository's normalized web target, for example {@code https://github.com/o/r} */
    public String target() {
        return origin + "/" + ownerOrPath + "/" + name;
    }

    /** @return the canonical issue or pull-request URL of the resolved reference */
    public String canonicalUrl() {
        var base = target();
        if (NAMESPACED_PROVIDER.equals(forge)) {
            return base + (kind == Kind.PULL_REQUEST ? "/-/merge_requests/" : "/-/issues/") + number;
        }
        if (SECONDARY_PROVIDER.equals(forge) || kind == Kind.PULL_REQUEST && pluralPull) {
            return base + (kind == Kind.PULL_REQUEST ? "/pulls/" : "/issues/") + number;
        }
        return base + (kind == Kind.PULL_REQUEST ? "/pull/" : "/issues/") + number;
    }

    /**
     * Resolves a URL against the caller's host-to-forge lookup.
     *
     * @param url          the issue or pull-request URL
     * @param forgeForHost maps a lower-case host to its forge id; an empty answer is the unknown-forge outcome
     * @return the resolution
     */
    public static Resolution resolve(String url, Function<String, Optional<String>> forgeForHost) {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(forgeForHost, "forgeForHost");
        URI uri;
        try {
            uri = new URI(url.strip());
        } catch (URISyntaxException e) {
            return Resolution.invalid(Failure.MALFORMED_URL,
                    "not a URL: " + (e.getReason() == null ? "malformed" : e.getReason()));
        }
        var refusal = originRefusal(uri);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var path = uri.getPath();
        if (path == null || !path.startsWith("/") || path.contains("\\") || path.length() > MAX_PATH_LENGTH) {
            return Resolution.invalid(Failure.PATH, "the path is not a plain URL path");
        }
        var segments = List.of(path.substring(1).split("/", -1));
        if (segments.stream().anyMatch(SourceUrl::isDotted)) {
            return Resolution.invalid(Failure.DOTTED_SEGMENT, "the path has a segment '.' or '..'");
        }
        segments = withoutTrailingSlash(segments);
        if (!areUsable(segments)) {
            return Resolution.invalid(Failure.SEGMENTS, "the path has no segment, or an empty, over-long or "
                    + "too numerous one");
        }
        var host = uri.getHost().toLowerCase(Locale.ROOT);
        var forge = forgeForHost.apply(host);
        if (forge.isEmpty()) {
            return Resolution.unknownForge(host);
        }
        var origin = origin(uri, host);
        return NAMESPACED_PROVIDER.equals(forge.get()) ? resolveNamespacedPath(forge.get(), origin, segments)
                : resolvePathStyle(forge.get(), origin, segments);
    }

    /**
     * @param uri the parsed reference
     * @return why its scheme and authority name no forge; empty when they do. The authority is judged as it is written,
     *         because a host the URL grammar does not accept leaves the user information unparsed
     */
    private static Optional<Resolution> originRefusal(URI uri) {
        if (uri.isOpaque() || uri.getScheme() == null) {
            return Optional.of(Resolution.invalid(Failure.MALFORMED_URL, "not a URL with a scheme and a host"));
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            return Optional.of(Resolution.invalid(Failure.NOT_HTTPS, "the URL is not an https URL"));
        }
        var authority = uri.getRawAuthority();
        if (authority != null && authority.indexOf('@') >= 0) {
            return Optional.of(Resolution.invalid(Failure.USER_INFO, "the URL carries user information"));
        }
        if (uri.getHost() == null) {
            return Optional.of(Resolution.invalid(Failure.MALFORMED_URL, "the URL names no host"));
        }
        return Optional.empty();
    }

    private static String origin(URI uri, String host) {
        var port = uri.getPort();
        return port == -1 || port == 443 ? HTTPS + host : HTTPS + host + ":" + port;
    }

    private static boolean isDotted(String segment) {
        return ".".equals(segment) || "..".equals(segment);
    }

    private static List<String> withoutTrailingSlash(List<String> segments) {
        return segments.getLast().isEmpty() ? segments.subList(0, segments.size() - 1) : segments;
    }

    /** @return whether there are segments, no more than the longest forge path has, each of a usable length */
    private static boolean areUsable(List<String> segments) {
        if (segments.isEmpty() || segments.size() > MAX_SEGMENTS && !tabOfAny(segments)
                || segments.size() > MAX_SEGMENTS + 1) {
            return false;
        }
        return segments.stream().noneMatch(segment -> segment.isEmpty() || segment.length() > MAX_SEGMENT_LENGTH);
    }

    private static Resolution resolvePathStyle(String forge, String origin, List<String> segments) {
        if (segments.size() != 4 && segments.size() != 5) {
            return Resolution.invalid(Failure.GRAMMAR,
                    "a GitHub or Forgejo source URL has four path segments or five with a tab");
        }
        var marker = segments.get(2);
        Kind kind = switch (marker) {
            case "issues" -> segments.size() == 4 ? Kind.ISSUE : null;
            case "pull" -> PRIMARY_PROVIDER.equals(forge)
                    || (!SECONDARY_PROVIDER.equals(forge) && !NAMESPACED_PROVIDER.equals(forge))
                    ? Kind.PULL_REQUEST : null;
            case "pulls" -> PRIMARY_PROVIDER.equals(forge) ? null : Kind.PULL_REQUEST;
            default -> null;
        };
        if (kind == null) {
            return Resolution.invalid(Failure.GRAMMAR, "the path is neither an issue nor a pull-request path");
        }
        if (segments.size() == 5 && !tabOf(forge).contains(segments.get(4))) {
            return Resolution.invalid(Failure.TAB, "the tab is not a tab of the pull request's web interface");
        }
        var number = parseNumber(segments.get(3));
        if (number.failure() != Failure.NONE) {
            return Resolution.invalid(number.failure(), number.detail());
        }
        if (!isPlainSegment(segments.get(0)) || !isPlainSegment(segments.get(1))) {
            return Resolution.invalid(Failure.REPOSITORY, "the repository contains a non-plain segment");
        }
        return new Resolution(Outcome.RESOLVED,
                new SourceUrl(forge, origin, segments.get(0), segments.get(1), number.value(), kind,
                        "pulls".equals(marker)),
                "", Failure.NONE);
    }

    /** @return the one tab segment the forge's pull-request web interface puts after the number */
    private static List<String> tabOf(String forge) {
        if (PRIMARY_PROVIDER.equals(forge)
                || (!SECONDARY_PROVIDER.equals(forge) && !NAMESPACED_PROVIDER.equals(forge))) {
            return PRIMARY_PULL_REQUEST_TABS;
        }
        return SECONDARY_PULL_REQUEST_TABS;
    }

    /**
     * @param segments the path segments
     * @return whether the last segment is a pull-request tab of one of the forges
     */
    private static boolean tabOfAny(List<String> segments) {
        var last = segments.getLast();
        return PRIMARY_PULL_REQUEST_TABS.contains(last) || SECONDARY_PULL_REQUEST_TABS.contains(last)
                || NAMESPACED_PULL_REQUEST_TABS.contains(last);
    }

    private static Resolution resolveNamespacedPath(String forge, String origin, List<String> segments) {
        int operation;
        boolean tabbed;
        if (segments.size() >= 5 && NAMESPACE_SEPARATOR.equals(segments.get(segments.size() - 3))) {
            operation = segments.size() - 2;
            tabbed = false;
        } else if (segments.size() >= 6 && NAMESPACE_SEPARATOR.equals(segments.get(segments.size() - 4))) {
            operation = segments.size() - 3;
            tabbed = true;
        } else {
            return Resolution.invalid(Failure.GRAMMAR, "a GitLab source URL ends with /-/issues/<n> or "
                    + "/-/merge_requests/<n>, or with one tab after a merge-request number");
        }
        Kind kind = switch (segments.get(operation)) {
            case "issues" -> Kind.ISSUE;
            case "merge_requests" -> Kind.PULL_REQUEST;
            default -> null;
        };
        if (kind == null) {
            return Resolution.invalid(Failure.GRAMMAR, "the path is neither an issue nor a merge-request path");
        }
        if (tabbed && (kind != Kind.PULL_REQUEST || !NAMESPACED_PULL_REQUEST_TABS.contains(segments.getLast()))) {
            return Resolution.invalid(Failure.TAB,
                    "an issue path carries no tab and no other tab is a merge-request tab");
        }
        var number = parseNumber(segments.get(operation + 1));
        if (number.failure() != Failure.NONE) {
            return Resolution.invalid(number.failure(), number.detail());
        }
        var repository = segments.subList(0, operation - 1);
        var name = repository.getLast();
        var ownerOrPath = String.join("/", repository.subList(0, repository.size() - 1));
        if (!isPlainPath(ownerOrPath) || !isPlainSegment(name)) {
            return Resolution.invalid(Failure.REPOSITORY, "the repository contains a non-plain segment");
        }
        return new Resolution(Outcome.RESOLVED,
                new SourceUrl(forge, origin, ownerOrPath, name, number.value(), kind), "", Failure.NONE);
    }

    private static boolean isPlainPath(String path) {
        for (var part : path.split("/", -1)) {
            if (!isPlainSegment(part)) {
                return false;
            }
        }
        return !path.isEmpty();
    }

    private static boolean isPlainSegment(String segment) {
        if (segment.isEmpty() || segment.length() > MAX_SEGMENT_LENGTH || isDotted(segment)) {
            return false;
        }
        return segment.codePoints().allMatch(character -> Character.isLetterOrDigit(character)
                || character == '.' || character == '-' || character == '_');
    }

    private record ParsedNumber(int value, Failure failure, String detail) {
    }

    private static ParsedNumber parseNumber(String segment) {
        if (segment.isEmpty()) {
            return new ParsedNumber(0, Failure.NON_NUMERIC, NUMBER_ERROR);
        }
        for (int index = 0; index < segment.length(); index++) {
            var digit = segment.charAt(index);
            if (digit < '0' || digit > '9') {
                return new ParsedNumber(0, Failure.NON_NUMERIC, NUMBER_ERROR);
            }
        }
        if (segment.length() > MAX_NUMBER_DIGITS || segment.charAt(0) == '0') {
            return new ParsedNumber(0, Failure.NUMBER_RANGE, NUMBER_ERROR);
        }
        return new ParsedNumber(Integer.parseInt(segment), Failure.NONE, "");
    }
}
