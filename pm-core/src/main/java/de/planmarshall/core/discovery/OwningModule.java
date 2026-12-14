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
 * The specification names both sources — the module roots the crawl found and the claims Axis D's attributors contributed
 * (merged by {@link PathAttributionMerge}) — but not how they combine. This class states the combination: a path is owned
 * by the source whose prefix bounds it longest, the comparison being the segment-boundary rule of {@link
 * PathAttributionMerge.AttributionTable#attributePath(String)} ({@code .marshalls/x} never resolves through {@code
 * .marshall}), and a module root winning a tie of equal prefixes. Two sources of one prefix are therefore never decided by
 * insertion order, and a claim the merge dropped owns nothing.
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

    private final List<Source> sources;

    private OwningModule(List<Source> sources) {
        this.sources = List.copyOf(sources);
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
            // A module root of the project itself ('.' or '') bounds every path, so it carries the empty prefix.
            var normalized = PathAttributionMerge.normalizeSpelling(Objects.requireNonNull(path, "module root"));
            var prefix = ".".equals(normalized) ? "" : normalized;
            sources.add(new Source(prefix, Objects.requireNonNull(module, "module of " + path), true));
        });
        attribution.claimsByDescendingLength()
                .forEach(claim -> sources.add(new Source(claim.normalizedPrefix(), claim.targetModule(), false)));
        sources.sort(ORDER);
        return new OwningModule(sources);
    }

    /**
     * @param path the worktree path as the caller spells it
     * @return the module that owns the path; empty when no module root and no claim bounds it
     */
    public Optional<String> owner(String path) {
        var normalized = PathAttributionMerge.normalizeSpelling(Objects.requireNonNull(path, "path"));
        for (var source : sources) {
            if (source.prefix().isEmpty() || PathAttributionMerge.bounds(source.prefix(), normalized)) {
                return Optional.of(source.module());
            }
        }
        return Optional.empty();
    }
}
