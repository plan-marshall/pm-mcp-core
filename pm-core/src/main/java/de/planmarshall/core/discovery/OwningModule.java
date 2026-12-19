/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.architecture.PathAttributionMerge;

/**
 * The owning module of a worktree path: one longest-prefix lookup over the union of the module roots and the path claims
 * of the path attribution merge (Domain Extensions § Build Map &amp; Deterministic {@code derive-verification}; the
 * owning-module rule of 2026-12-11).
 * <p>
 * The owning module combines both sources: a path is owned by the source whose prefix bounds it longest, compared on
 * the segment boundary ({@code .marshalls/x} never resolves through {@code .marshall}), and a module root winning a tie
 * of equal prefixes — the rule the specification now states (Domain Extensions § Build Map, *The Owning Module*). The
 * lookup is one prefix map built from the sorted sources, with the path and its ancestor prefixes looked up longest
 * first, applying the same segment-boundary rule as {@link PathAttributionMerge#bounds(String, String)}. A root module
 * of the project (path {@code .}) carries the empty prefix and therefore bounds every path. Two sources of one prefix
 * are never decided by insertion order, and a claim the merge dropped owns nothing.
 * <p>
 * A path that leaves the repository is owned by no module: a path with a {@code ..} segment or an absolute spelling (a
 * leading {@code /} or a drive letter, a bare slash or backslash included) is refused before the lookup, by the one
 * policy {@link PathAttributionMerge#isRepositoryRelative(String)} shared with the claim admission and the attribution
 * lookup ({@link PathAttributionMerge.AttributionTable#attributePath(String)}). {@code ..} is never collapsed. The lookup
 * normalises the spelling only as {@link PathAttributionMerge#normalizeSpelling(String)} does: an interior {@code //}
 * and a case variant of a module root are kept as distinct spellings and are not collapsed or folded. A {@code //}
 * inside the root's spelling, or a case variant of the root, is not owned by that root (it may be owned by another root
 * that bounds it, or by nothing); a {@code //} that follows the complete root spelling still matches, because the
 * segment test accepts the {@code /} after the root.
 *
 * @since 0.1
 */
public final class OwningModule {

    /** The lookup order: the longest prefix first, then the prefix itself, then the module root over a claim. */
    private static final Comparator<Source> ORDER = Comparator
            .comparingInt((Source source) -> source.prefix().length()).reversed()
            .thenComparing(Source::prefix)
            .thenComparing(source -> source.moduleRoot() ? 0 : 1)
            .thenComparing(Source::module);

    /** One source of ownership: a bounded prefix, its module and whether it is a module root. */
    private record Source(String prefix, String module, boolean moduleRoot) {
    }

    private final Map<String, String> moduleByPrefix;

    private OwningModule(List<Source> sources) {
        var byPrefix = new HashMap<String, String>();
        for (var source : sources) {
            byPrefix.putIfAbsent(source.prefix(), source.module());
        }
        this.moduleByPrefix = byPrefix;
    }

    /**
     * @param moduleRoots the module roots the crawl found, keyed by their repository-relative path
     * @param attribution the attribution table of the path attribution merge; its surviving claims are the second source
     * @return the lookup over the union of both sources
     */
    public static OwningModule of(Map<String, String> moduleRoots,
            PathAttributionMerge.AttributionTable attribution) {
        Objects.requireNonNull(moduleRoots, "moduleRoots");
        Objects.requireNonNull(attribution, "attribution");
        var sources = new ArrayList<Source>();
        moduleRoots.forEach((path, module) -> {
            // A module root of the project itself ('.' or '') bounds every path, so it carries the empty prefix. The
            // prefix keeps the directory's own spelling: a name that differs only in whitespace stays a distinct root.
            sources.add(new Source(rootPrefix(Objects.requireNonNull(path, "module root")),
                    Objects.requireNonNull(module, "module of " + path), true));
        });
        attribution.claimsByDescendingLength()
                .forEach(claim -> sources.add(new Source(claim.normalizedPrefix(), claim.targetModule(), false)));
        sources.sort(ORDER);
        return new OwningModule(sources);
    }

    /**
     * @param path the repository-relative path of a module root as the crawl states it
     * @return the prefix the root bounds: backslashes folded, {@code ./} runs and trailing slashes removed, and the
     *         project root itself (.) as the empty prefix; the path's own spelling is otherwise kept
     */
    private static String rootPrefix(String path) {
        var spelling = path.replace('\\', '/');
        while (spelling.startsWith("./")) {
            spelling = spelling.substring(2);
        }
        var end = spelling.length();
        while (end > 0 && spelling.charAt(end - 1) == '/') {
            end--;
        }
        spelling = spelling.substring(0, end);
        return ".".equals(spelling) ? "" : spelling;
    }

    /**
     * Applies the spelling normalization of the owning-module lookup without trimming whitespace, so a module root
     * whose name carries a leading or trailing space stays a distinct prefix; a blank path is refused by {@link #owner}.
     *
     * @param raw the repository-relative path
     * @return the path with backslashes folded, leading {@code ./} runs and trailing slashes removed
     */
    static String normalizeSpellingPreservingWhitespace(String raw) {
        var spelling = Objects.requireNonNull(raw, "raw").replace('\\', '/');
        var start = 0;
        while (spelling.startsWith("./", start)) {
            start += 2;
        }
        var leadingSlash = spelling.startsWith("/", start);
        var end = spelling.length();
        var minimumEnd = start + (leadingSlash ? 1 : 0);
        while (end > minimumEnd && spelling.charAt(end - 1) == '/') {
            end--;
        }
        return spelling.substring(start, end);
    }

    /**
     * @param path the worktree path as the caller spells it
     * @return the module that owns the path; empty when no module root and no claim bounds it, or when the path leaves
     *         the repository (a {@code ..} segment or an absolute spelling)
     * @throws NullPointerException if the path is {@code null}
     */
    public Optional<String> owner(String path) {
        Objects.requireNonNull(path, "path");
        if (path.isBlank()) {
            return Optional.empty();
        }
        var normalized = normalizeSpellingPreservingWhitespace(path);
        if (normalized.isEmpty() || !PathAttributionMerge.isRepositoryRelative(normalized)) {
            return Optional.empty();
        }
        var candidate = normalized;
        while (true) {
            var module = moduleByPrefix.get(candidate);
            if (module != null) {
                return Optional.of(module);
            }
            var slash = candidate.lastIndexOf('/');
            if (slash <= 0) {
                break;
            }
            candidate = candidate.substring(0, slash);
        }
        return Optional.ofNullable(moduleByPrefix.get(""));
    }
}
