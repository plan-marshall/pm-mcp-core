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

import java.nio.file.Files;
import java.nio.file.Path;
import lombok.experimental.UtilityClass;

/**
 * The third-party trees of a checkout (Domain Extensions § Third-Party Trees): an npm {@code node_modules/} directory
 * and a Python virtual environment, a directory holding a {@code pyvenv.cfg}. A path inside such a tree is third-party
 * content the crawl does not read, whether the descriptor walk or a file-tree scan reaches it.
 *
 * @since 0.1
 */
@UtilityClass
final class ThirdPartyTrees {

    /** The npm directory whose whole tree is third-party content. */
    static final String NODE_MODULES = "node_modules";

    /** The marker file of a Python virtual environment. */
    static final String PYVENV = "pyvenv.cfg";

    /**
     * @param root the project root
     * @param path a file or directory of the project
     * @return whether the path lies inside a third-party tree
     */
    static boolean contains(Path root, Path path) {
        var relative = root.relativize(path);
        for (var segment : relative) {
            if (NODE_MODULES.equals(segment.toString())) {
                return true;
            }
        }
        for (var directory = path; directory != null && directory.startsWith(root); directory = directory.getParent()) {
            if (Files.isRegularFile(directory.resolve(PYVENV))) {
                return true;
            }
        }
        return false;
    }
}
