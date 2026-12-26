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
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.attribute.BasicFileAttributeView;
import java.util.ArrayList;
import lombok.experimental.UtilityClass;

/**
 * Removes the directory a harness keeps for one probe workspace, with what the harness wrote into it (ADR
 * runtime-worker/034). A worker that was not confirmed ended may still write there, so every directory below the home
 * is opened from the one above it and without following a link: a directory that became a link since the placement
 * fails the removal and never leads it into the target of the link.
 */
@UtilityClass
class ProbeDirectoryRemoval {

    /**
     * @param realHome  the real home, the anchor of the removal
     * @param directory the directory to remove, below the home and named by the real path it was created at; one that
     *                  is gone counts as removed
     * @throws IOException if an entry cannot be removed, if a directory on the way became a link, or if the file system
     *                     cannot open a directory from the one above it; what is left stays
     */
    static void remove(Path realHome, Path directory) throws IOException {
        try (var home = Files.newDirectoryStream(realHome)) {
            if (!(home instanceof SecureDirectoryStream<Path> holder)) {
                throw new IOException("The file system cannot bind the removal to the directory: " + directory);
            }
            removeBelow(holder, realHome.relativize(directory));
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }
    }

    private static void removeBelow(SecureDirectoryStream<Path> holder, Path relative) throws IOException {
        var name = relative.getName(0);
        if (!exists(holder, name)) {
            return;
        }
        if (relative.getNameCount() == 1) {
            removeEntry(holder, name);
            return;
        }
        try (var next = holder.newDirectoryStream(name, LinkOption.NOFOLLOW_LINKS)) {
            removeBelow(next, relative.subpath(1, relative.getNameCount()));
        }
    }

    private static boolean exists(SecureDirectoryStream<Path> holder, Path name) throws IOException {
        try {
            holder.getFileAttributeView(name, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).readAttributes();
            return true;
        } catch (NoSuchFileException _) {
            return false;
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
