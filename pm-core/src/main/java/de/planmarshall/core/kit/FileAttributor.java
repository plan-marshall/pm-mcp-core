/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.GlobPattern;
import de.planmarshall.core.domain.PathClaim;

/**
 * Attributes a changed file to at most one technology (PM-SKILL-6, one technology per file).
 * <p>
 * Two kinds of claim meet on a file: the file globs of the vocabulary's technologies, in the detection glob dialect, and
 * the path claims of Axis D, each of which gives a subtree to a module. The more specific claim wins, and a claim is the
 * more specific the more literal characters it states: a glob counts its characters without the {@code *}, a path claim
 * the characters of its prefix. So {@code CHANGELOG.md} is narrower than {@code *.md}, and the claim of {@code skills}
 * takes a {@code SKILL.md} from {@code *.md}. A path claim binds at a segment boundary, and the file path and the
 * claim's prefix are read in the spelling the Axis-D merge normalizes to
 * ({@link PathAttributionMerge#normalizeSpelling(String)}): backslashes folded, leading {@code ./} and trailing slashes
 * removed. A claim whose prefix names no subtree, the root included, takes no file. Where the most specific claims
 * belong to different owners, a technology and a module of one name included, nothing is chosen: the attribution names
 * the contenders.
 *
 * @param vocabulary the vocabulary whose technologies claim files by their globs
 * @param pathClaims the path claims of Axis D that give a subtree to a module
 * @since 0.1
 */
public record FileAttributor(KitVocabulary vocabulary, List<PathClaim> pathClaims) {

    private static final String SEPARATOR = "/";

    private static final String ROOT = ".";

    /** Two claims of one owner are one contender; a technology and a module of one name are two. */
    private static final Comparator<Claim> OWNER_ORDER = Comparator.comparing(Claim::owner)
            .thenComparing(Claim::technology, Comparator.reverseOrder());

    /**
     * @throws NullPointerException if an argument is {@code null}
     */
    public FileAttributor {
        Objects.requireNonNull(vocabulary, "vocabulary");
        pathClaims = List.copyOf(Objects.requireNonNull(pathClaims, "pathClaims"));
    }

    /**
     * @param path the repository-relative path of a changed file
     * @return what the file is attributed to
     */
    public FileAttribution attribute(String path) {
        Objects.requireNonNull(path, "path");
        var claims = claims(PathAttributionMerge.normalizeSpelling(path));
        var top = claims.stream().mapToInt(Claim::specificity).max().orElse(-1);
        var winners = new TreeSet<>(OWNER_ORDER);
        claims.stream().filter(claim -> claim.specificity() == top).forEach(winners::add);
        var attribution = FileAttribution.builder().path(path).contenders(List.of())
                .contendingTechnologies(List.of());
        if (winners.size() > 1) {
            return attribution.contenders(winners.stream().map(Claim::owner).toList())
                    .contendingTechnologies(winners.stream().filter(Claim::technology).map(Claim::owner).toList())
                    .build();
        }
        if (winners.isEmpty()) {
            return attribution.build();
        }
        var winner = winners.getFirst();
        if (winner.technology()) {
            return attribution.technology(winner.owner())
                    .ecosystem(vocabulary.technology(winner.owner()).orElseThrow().ecosystem()).build();
        }
        return attribution.module(winner.owner()).build();
    }

    /**
     * @param moduleEcosystems the ecosystems of the module the files belong to
     * @param paths            the repository-relative paths of the changed files
     * @return the module's ecosystems and those the files' technologies bring into the task
     */
    public Set<String> ecosystems(Set<String> moduleEcosystems, Collection<String> paths) {
        var ecosystems = new LinkedHashSet<>(Objects.requireNonNull(moduleEcosystems, "moduleEcosystems"));
        for (var path : Objects.requireNonNull(paths, "paths")) {
            attribute(path).ecosystemValue().ifPresent(ecosystems::add);
        }
        return Set.copyOf(ecosystems);
    }

    private List<Claim> claims(String path) {
        var claims = new ArrayList<Claim>();
        for (var name : vocabulary.technologies()) {
            for (var glob : vocabulary.technology(name).orElseThrow().fileGlobs()) {
                if (GlobPattern.detection(glob, path)) {
                    claims.add(new Claim(name, true, glob.replace("*", "").length()));
                }
            }
        }
        for (var claim : pathClaims) {
            var prefix = PathAttributionMerge.normalizeSpelling(claim.pathPrefix());
            if (namesSubtree(prefix) && (path.equals(prefix) || path.startsWith(prefix + SEPARATOR))) {
                claims.add(new Claim(claim.targetModule(), false, prefix.length()));
            }
        }
        return claims;
    }

    private static boolean namesSubtree(String prefix) {
        return !prefix.isBlank() && !ROOT.equals(prefix) && !SEPARATOR.equals(prefix);
    }

    /** One claim that takes a file: its owner, whether the owner is a technology, and how specific the claim is. */
    private record Claim(String owner, boolean technology, int specificity) {
    }
}
