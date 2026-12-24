/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import lombok.experimental.UtilityClass;

/**
 * The two glob dialects of the domain package: the domain-detection glob of Axis A ({@code provides_file_globs},
 * {@code path_matches}) and the {@code fnmatch} route glob of Axis B ({@code classify_globs}).
 * <p>
 * Both dialects share one syntax, stated once in Domain Extensions § Build Map &amp; Deterministic
 * {@code derive-verification}: a single {@code *} matches any sequence of characters, line terminators and the {@code
 * /} included; a glob without a {@code /} is a bare basename and matches that file name at any depth; and {@code **} is
 * no recursive operator. The dialects are kept apart by two entry points and one rule: a build-map route never carries
 * {@code **}, so {@link #buildMapRoute(String, String)} refuses it, while the detection dialect reads {@code **} as the
 * two single stars it is, because the specification gives the detection globs no narrower syntax. A path-bearing route
 * matches the whole repository-relative path.
 * <p>
 * The matcher walks the glob and the text once with one remembered star (the classic wildcard scan), so its cost does
 * not grow with the number of stars: a glob with many {@code *} cannot make Axis A's per-module evaluation stall on a
 * path that does not match.
 *
 * @since 0.1
 */
@UtilityClass
public final class GlobPattern {

    private static final String RECURSIVE = "**";

    /**
     * @param glob the domain-detection glob
     * @param path the repository-relative path it is matched against
     * @return whether the path matches
     */
    public static boolean detection(String glob, String path) {
        return matches(glob, path);
    }

    /**
     * @param glob a domain-detection glob
     * @throws IllegalArgumentException if the glob is blank
     */
    static void requireDetectionGlob(String glob) {
        if (glob.isBlank()) {
            throw new IllegalArgumentException("A detection glob carries a pattern");
        }
    }

    /**
     * @param glob the build-map route glob
     * @param path the repository-relative path it is matched against
     * @return whether the path matches
     * @throws IllegalArgumentException if the glob carries a recursive {@code **}
     */
    static boolean buildMapRoute(String glob, String path) {
        requireBuildMapGlob(glob);
        return matches(glob, path);
    }

    /**
     * @param glob a build-map route glob
     * @throws IllegalArgumentException if the glob is blank or carries a recursive {@code **}
     */
    static void requireBuildMapGlob(String glob) {
        if (glob.isBlank()) {
            throw new IllegalArgumentException("A build-map route carries a glob");
        }
        if (glob.contains(RECURSIVE)) {
            throw new IllegalArgumentException("A build-map route carries no '**': " + glob);
        }
    }

    private static boolean matches(String glob, String path) {
        if (glob.indexOf('/') < 0) {
            return wildcard(glob, path.substring(path.lastIndexOf('/') + 1));
        }
        return wildcard(glob, path);
    }

    private static boolean wildcard(String glob, String text) {
        var globAt = 0;
        var textAt = 0;
        var star = -1;
        var starText = 0;
        while (textAt < text.length()) {
            if (globAt < glob.length() && glob.charAt(globAt) != '*' && glob.charAt(globAt) == text.charAt(textAt)) {
                globAt++;
                textAt++;
            } else if (globAt < glob.length() && glob.charAt(globAt) == '*') {
                star = globAt++;
                starText = textAt;
            } else if (star >= 0) {
                globAt = star + 1;
                textAt = ++starText;
            } else {
                return false;
            }
        }
        while (globAt < glob.length() && glob.charAt(globAt) == '*') {
            globAt++;
        }
        return globAt == glob.length();
    }
}
