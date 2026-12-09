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

import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The two glob dialects of the domain package: the domain-detection glob of Axis A ({@code provides_file_globs},
 * {@code path_matches}) and the {@code fnmatch} route glob of Axis B ({@code classify_globs}).
 * <p>
 * Both dialects share one syntax, stated once in Domain Extensions § Build Map &amp; Deterministic
 * {@code derive-verification}: a single {@code *} matches any sequence of characters, the {@code /} included; a glob
 * without a {@code /} is a bare basename and matches that file name at any depth; and {@code **} is no recursive
 * operator. The dialects are kept apart by two entry points and one rule: a build-map route never carries {@code **},
 * so {@link #buildMapRoute(String, String)} refuses it, while the detection dialect reads {@code **} as the two single
 * stars it is, because the specification gives the detection globs no narrower syntax. A path-bearing route matches the
 * whole repository-relative path.
 *
 * @since 0.1
 */
@UtilityClass
final class GlobPattern {

    private static final String RECURSIVE = "**";

    /**
     * @param glob the domain-detection glob
     * @param path the repository-relative path it is matched against
     * @return whether the path matches
     */
    static boolean detection(String glob, String path) {
        return matches(glob, path);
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
            var name = path.substring(path.lastIndexOf('/') + 1);
            return pattern(glob).matcher(name).matches();
        }
        return pattern(glob).matcher(path).matches();
    }

    private static Pattern pattern(String glob) {
        var regex = new StringBuilder();
        var literal = new StringBuilder();
        for (var index = 0; index < glob.length(); index++) {
            var character = glob.charAt(index);
            if (character == '*') {
                flush(literal, regex);
                regex.append(".*");
            } else {
                literal.append(character);
            }
        }
        flush(literal, regex);
        return Pattern.compile(regex.toString());
    }

    private static void flush(StringBuilder literal, StringBuilder regex) {
        if (literal.isEmpty()) {
            return;
        }
        regex.append(Pattern.quote(literal.toString()));
        literal.setLength(0);
    }
}
