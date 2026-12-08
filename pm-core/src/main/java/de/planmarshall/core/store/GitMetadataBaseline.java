/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The persisted baseline of a project's git metadata (PM-WATCH-JOB-48, Store Schemas § Git Metadata Baseline): the part
 * names with their digests, never their contents, and the fail-closed marking {@code withheld} of a project whose
 * metadata could not be read when a baseline would have been taken.
 * <p>
 * The baseline lives at {@code <PM_MCP_BASE>/projects/<project_id>/git-metadata/baseline.json} and is read and written
 * by {@link GitMetadataBaselineStore} through {@link GitMetadataBaselineCodec}. It holds the same part names and digests
 * the in-memory baseline of {@code GitMetadataGuard} held before it was persisted (ADR {@code runtime-job/026}).
 * <p>
 * A withheld baseline names no part: the guard answers {@code Changed} with the fail-closed part until the operator's
 * {@code rebaseline} stores the accepted state. A part name is a normalized path relative to the project root, or an
 * absolute path for a linked worktree outside it; a digest is the SHA-256 of the part's bytes, with the mode of a hook
 * file appended.
 *
 * @since 0.1
 */
public record GitMetadataBaseline(boolean withheld, SortedMap<String, String> parts) {

    /** The current format version of the baseline document; nothing is released, so it stays at 1. */
    public static final int FORMAT_VERSION = 1;

    /** The largest part name the reader accepts, long enough for an absolute path outside the project root. */
    public static final int MAX_PART_NAME = 4096;

    /** The largest digest value the reader accepts: a SHA-256 with the mode of a hook file appended. */
    public static final int MAX_DIGEST = 255;

    /**
     * The digest a part carries: the lower-case SHA-256 of its bytes, and for a hook file its POSIX mode after a colon
     * (or {@code unknown} where the file system names no mode, {@code unreadable} where it could not be read).
     */
    public static final String DIGEST_PATTERN = "^[0-9a-f]{64}(:([rwx-]{9}|unknown|unreadable))?$";

    private static final Pattern DIGEST = Pattern.compile(DIGEST_PATTERN);

    /**
     * @throws NullPointerException     if the parts are {@code null}
     * @throws IllegalArgumentException if a part name or digest is empty or over its bound, a digest is no SHA-256 with
     *                                  an optional mode, or a withheld baseline names a part
     */
    public GitMetadataBaseline {
        Objects.requireNonNull(parts, "parts");
        var sorted = new TreeMap<String, String>();
        for (Map.Entry<String, String> entry : parts.entrySet()) {
            var name = Objects.requireNonNull(entry.getKey(), "part name");
            var digest = Objects.requireNonNull(entry.getValue(), "digest of " + name);
            if (name.isEmpty() || name.codePointCount(0, name.length()) > MAX_PART_NAME) {
                throw new IllegalArgumentException("A part name is empty or over %d characters: %d"
                        .formatted(MAX_PART_NAME, name.codePointCount(0, name.length())));
            }
            if (digest.isEmpty() || digest.codePointCount(0, digest.length()) > MAX_DIGEST) {
                throw new IllegalArgumentException("The digest of '%s' is empty or over %d characters: %d"
                        .formatted(name, MAX_DIGEST, digest.codePointCount(0, digest.length())));
            }
            if (!DIGEST.matcher(digest).matches()) {
                throw new IllegalArgumentException("The digest of '%s' is no SHA-256: %s".formatted(name, digest));
            }
            sorted.put(name, digest);
        }
        if (withheld && !sorted.isEmpty()) {
            throw new IllegalArgumentException("A withheld baseline names no part: " + sorted.size());
        }
        parts = Collections.unmodifiableSortedMap(sorted);
    }

    /**
     * @param parts the recorded parts, by their names
     * @return a baseline of a project whose metadata could be read
     */
    public static GitMetadataBaseline of(SortedMap<String, String> parts) {
        return new GitMetadataBaseline(false, parts);
    }

    /** @return the fail-closed baseline of a project whose metadata could not be read when a baseline was due */
    public static GitMetadataBaseline withholding() {
        return new GitMetadataBaseline(true, new TreeMap<>());
    }
}
