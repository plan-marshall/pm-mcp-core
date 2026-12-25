/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.attribute.BasicFileAttributeView;
import java.util.ArrayList;
import lombok.experimental.UtilityClass;

/**
 * Removes the directory a harness keeps for one probe workspace, with what the harness wrote into it (ADR
 * runtime-worker/034). A worker that was not confirmed ended may still write there, so every directory is opened from
 * the one above it and without following a link: a directory replaced by a link between two steps fails the removal
 * and never leads it into the target of the link.
 */
@UtilityClass
class ProbeDirectoryRemoval {

    /**
     * @param directory the directory to remove
     * @throws IOException if an entry cannot be removed, or if the file system cannot open a directory from the one
     *                     above it; what is left stays
     */
    static void remove(Path directory) throws IOException {
        try (var parent = Files.newDirectoryStream(directory.getParent())) {
            if (!(parent instanceof SecureDirectoryStream<Path> holder)) {
                throw new IOException("The file system cannot bind the removal to the directory: " + directory);
            }
            removeEntry(holder, directory.getFileName());
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }
    }

    private static void removeEntry(SecureDirectoryStream<Path> holder, Path name) throws IOException {
        var attributes = holder.getFileAttributeView(name, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                .readAttributes();
        if (!attributes.isDirectory()) {
            holder.deleteFile(name);
            return;
        }
        try (var entries = holder.newDirectoryStream(name, LinkOption.NOFOLLOW_LINKS)) {
            var names = new ArrayList<Path>();
            entries.forEach(entry -> names.add(entry.getFileName()));
            for (var entry : names) {
                removeEntry(entries, entry);
            }
        }
        holder.deleteDirectory(name);
    }
}
