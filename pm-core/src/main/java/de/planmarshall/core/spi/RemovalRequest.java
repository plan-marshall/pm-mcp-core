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

import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

/**
 * The removal request a short landing of kind {@code removal} carries (State Catalogue § Short Landings): the
 * repository-relative paths of the tracked documents moved into a source directory that the landing removes from git.
 * {@code PLAN-CL-61} fills the value with the tracked-path port of the assembly; this type declares it.
 *
 * @param paths the repository-relative paths to remove from git, sorted and distinct
 * @since 0.1
 */
public record RemovalRequest(List<String> paths) {

    /**
     * @throws NullPointerException     if the list or one of its entries is {@code null}
     * @throws IllegalArgumentException if a path is blank, absolute, carries a {@code ..} segment or a backslash
     */
    public RemovalRequest {
        var sorted = new TreeSet<String>();
        for (var path : Objects.requireNonNull(paths, "paths")) {
            Objects.requireNonNull(path, "path");
            if (path.isBlank() || path.startsWith("/") || path.contains("\\") || hasParentSegment(path)) {
                throw new IllegalArgumentException("Not a confined repository-relative removal path: " + path);
            }
            sorted.add(path);
        }
        paths = List.copyOf(sorted);
    }

    private static boolean hasParentSegment(String path) {
        for (var segment : path.split("/", -1)) {
            if ("..".equals(segment) || segment.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** @return whether the request names no path */
    public boolean isEmpty() {
        return paths.isEmpty();
    }
}
