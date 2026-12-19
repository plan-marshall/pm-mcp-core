/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import de.planmarshall.core.store.WorkflowStatus;

/** Shared helpers of the archive deletions of a plan and an epic: sizes, tree removal and the owed-item check. */
final class ArchiveDeletion {

    private static final JsonFactory JSON = new JsonFactory();
    private static final String DELETED_JSON = "deleted.json";

    private ArchiveDeletion() {
    }

    /** @return the size of the regular files below the directory, except the named file */
    static long sizeOf(Path root, String exceptName) {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        try (var paths = Files.walk(root)) {
            long total = 0;
            for (var path : paths.toList()) {
                if (path.equals(root) || path.getFileName().toString().equals(exceptName)) {
                    continue;
                }
                if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    total += Files.size(path);
                }
            }
            return total;
        } catch (IOException e) {
            throw new UncheckedIOException("The size cannot be measured: " + root, e);
        }
    }

    /**
     * Deletes every child of the directory except the named file (and the directory itself), links as links and never
     * following them out of the directory.
     */
    static void deleteChildren(Path root, String exceptName) throws IOException {
        List<Path> paths;
        try (var walk = Files.walk(root)) {
            paths = walk.filter(path -> !path.equals(root))
                    .filter(path -> !path.getFileName().toString().equals(exceptName))
                    .sorted(Comparator.reverseOrder()).toList();
        }
        for (var path : paths) {
            Files.deleteIfExists(path);
        }
    }

    /** Whether the directory holds no entry other than {@code deleted.json}. */
    static boolean holdsOnlyTombstone(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            var names = entries.map(path -> path.getFileName().toString()).toList();
            return names.size() == 1 && DELETED_JSON.equals(names.getFirst());
        }
    }

    static String reasonOf(IOException failure) {
        if (failure instanceof AccessDeniedException) {
            return "access_denied";
        }
        if (failure instanceof NoSuchFileException) {
            return "not_found";
        }
        return "io_failure";
    }

    /**
     * Whether the plan's status carries an owed item that is not discharged. The {@code owed} member is retained raw in
     * the status, as its schema declares it.
     */
    static boolean hasUndischargedOwed(WorkflowStatus status) {
        var owed = status.retained().get("owed");
        if (owed == null) {
            return false;
        }
        try (JsonParser parser = JSON.createParser(owed)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                return false;
            }
            while (parser.nextToken() == JsonToken.START_OBJECT) {
                boolean discharged = false;
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var field = parser.currentName();
                    var token = parser.nextToken();
                    if ("discharged_at".equals(field)) {
                        discharged = token != JsonToken.VALUE_NULL;
                    } else {
                        parser.skipChildren();
                    }
                }
                if (!discharged) {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException("The owed member of the archived status cannot be read", e);
        }
    }
}
