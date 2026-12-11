/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The one path rule of the tree listing and the blame: a path is a literal path or a segment-bounded directory prefix,
 * never a glob.
 * <p>
 * The rule is applied in the style of {@link CommitPathRefusals}: the two readers of a path a tree read narrows or a
 * blame names refuse the same text, and a refused path is {@code PATH_REFUSED}. The rule refuses an empty path, an
 * absolute path, a path that starts with the pathspec magic {@code :}, a path with a backslash or a control character, a
 * path carrying a glob metacharacter ({@code *}, {@code ?}, {@code [}), a trailing separator, and a path with an empty,
 * {@code .} or {@code ..} segment. A {@code ]} or {@code }} is no glob start and stays a literal character. A
 * segment-bounded prefix matches whole path components, so {@code src} matches {@code src/a.txt} and never
 * {@code src2/b.txt}.
 *
 * @since 0.1
 */
@UtilityClass
final class GitPathRule {

    /** The characters that start a glob, so a path carrying one is no literal path or prefix. */
    private static final String GLOB_CHARACTERS = "*?[";

    /**
     * @param path a repository-relative path or segment-bounded directory prefix
     * @return whether the path breaks the rule and must be refused
     */
    static boolean isRefused(String path) {
        Objects.requireNonNull(path, "path");
        if (path.isEmpty() || path.startsWith("/") || path.startsWith(":") || path.endsWith("/")) {
            return true;
        }
        if (path.indexOf('\\') >= 0) {
            return true;
        }
        for (var index = 0; index < path.length(); index++) {
            char character = path.charAt(index);
            if (character < 0x20 || character == 0x7f || GLOB_CHARACTERS.indexOf(character) >= 0) {
                return true;
            }
        }
        for (var segment : path.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return true;
            }
        }
        return false;
    }
}
