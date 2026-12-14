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

import java.util.Objects;

/**
 * One match of {@code ci.code-search}: the repository the match lives in, its path and the matched excerpt.
 * <p>
 * The excerpt is remote text: this contract returns it unvalidated and says so, and the consumer runs the level-1
 * validator on it before a model sees it. The excerpt is empty where the forge returned the match without one.
 *
 * @param repository the repository the match lives in
 * @param path       the path of the matched file in that repository
 * @param excerpt    the matched excerpt, remote text; empty where the forge returned none
 * @since 0.1
 */
public record CodeSearchMatch(RepositoryRef repository, String path, String excerpt) {

    /**
     * @param repository the repository
     * @param path       the file path
     * @param excerpt    the excerpt
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the path is blank
     */
    public CodeSearchMatch {
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(excerpt, "excerpt");
        if (path.isBlank()) {
            throw new IllegalArgumentException("a code-search match names its path");
        }
    }
}
