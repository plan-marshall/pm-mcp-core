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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The removal request a short landing of kind {@code removal} carries (PM-WF-16; State Catalogue § Short Landings):
 * the tracked documents moved into a source directory that the landing removes from git, each with the SHA-256 of the
 * content the intake stored. The landing removes a document only while the file still holds that content: one the
 * operator edited after the intake is kept and named in the landing's outcome, because the entry holds the earlier
 * content and the newer one exists nowhere else.
 * <p>
 * The request is a value nobody persists: the documents intake returns it and its caller hands it to the landing. A
 * stop between the intake's commit and the landing loses it, and the move of a tracked document is then a copy.
 *
 * @param documents the tracked documents to remove from git, sorted by path, one per path
 * @since 0.1
 */
public record RemovalRequest(List<Document> documents) {

    private static final Pattern SHA_256 = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * One tracked document of a removal.
     *
     * @param path   the repository-relative path, its names joined with {@code /}
     * @param sha256 the SHA-256 of the content the intake stored, 64 lower-case hexadecimal digits
     * @since 0.1
     */
    public record Document(String path, String sha256) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the path is blank, absolute, carries an empty or {@code ..} segment or a
         *                                  backslash, or the digest is no SHA-256
         */
        public Document {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(sha256, "sha256");
            if (path.isBlank() || path.startsWith("/") || path.contains("\\") || hasParentSegment(path)) {
                throw new IllegalArgumentException("Not a confined repository-relative removal path: " + path);
            }
            if (!SHA_256.matcher(sha256).matches()) {
                throw new IllegalArgumentException("Not the SHA-256 of a stored document: " + path);
            }
        }

        private static boolean hasParentSegment(String path) {
            for (var segment : path.split("/", -1)) {
                if ("..".equals(segment) || segment.isEmpty()) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * @throws NullPointerException     if the list or one of its entries is {@code null}
     * @throws IllegalArgumentException if one path is named with two different digests
     */
    public RemovalRequest {
        var sorted = new TreeMap<String, Document>();
        for (var document : Objects.requireNonNull(documents, "documents")) {
            Objects.requireNonNull(document, "document");
            var earlier = sorted.put(document.path(), document);
            if (earlier != null && !earlier.equals(document)) {
                throw new IllegalArgumentException("A removal path is named with two digests: " + document.path());
            }
        }
        documents = List.copyOf(sorted.values());
    }

    /** @return the request that removes nothing */
    public static RemovalRequest none() {
        return new RemovalRequest(List.of());
    }

    /** @return the repository-relative paths to remove from git, sorted and distinct */
    public List<String> paths() {
        return documents.stream().map(Document::path).toList();
    }

    /** @return the SHA-256 of the stored content by path, in the order of the paths */
    public Map<String, String> digests() {
        var digests = new LinkedHashMap<String, String>();
        for (var document : documents) {
            digests.put(document.path(), document.sha256());
        }
        return Collections.unmodifiableMap(digests);
    }

    /** @return whether the request names no document */
    public boolean isEmpty() {
        return documents.isEmpty();
    }
}
