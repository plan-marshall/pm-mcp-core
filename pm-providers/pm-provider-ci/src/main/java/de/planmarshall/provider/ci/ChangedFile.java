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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One entry of a forge's list of the files a pull request changes. A renamed file is one entry with two paths, and both
 * count as changed, as the realized footprint of a plan counts them: a pull request that renames a workflow or an
 * instruction file away changes that file. A provider therefore compares the number of entries, never the number of
 * paths, with the count the forge reports.
 *
 * @param path    the path of the file at the head of the pull request, or the path it had when it was deleted
 * @param oldPath the path the file had before, where the forge names one; it may equal the path
 * @param renamed whether the forge says that the file was renamed
 * @since 0.1
 */
public record ChangedFile(String path, @Nullable String oldPath, boolean renamed) {

    /** @throws NullPointerException if the path is {@code null} */
    public ChangedFile {
        Objects.requireNonNull(path, "path");
    }

    /**
     * @param files the entries in the forge's order
     * @return every changed path: the path of each entry, followed by its old one where no other entry names it already
     */
    public static List<String> paths(List<ChangedFile> files) {
        Objects.requireNonNull(files, "files");
        var known = new HashSet<String>();
        files.forEach(file -> known.add(file.path()));
        var paths = new ArrayList<String>();
        for (var file : files) {
            paths.add(file.path());
            if (file.oldPath() != null && known.add(file.oldPath())) {
                paths.add(file.oldPath());
            }
        }
        return List.copyOf(paths);
    }

    /**
     * @param files the entries
     * @return whether the entries name every path they change; {@code false} where the forge says that a file was
     *         renamed and does not say from where
     */
    public static boolean nameEveryPath(List<ChangedFile> files) {
        return Objects.requireNonNull(files, "files").stream()
                .noneMatch(file -> file.renamed() && (file.oldPath() == null || file.oldPath().equals(file.path())));
    }
}
