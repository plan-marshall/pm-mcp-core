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

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * The operator's acceptance of a protected path's diff, as the footprint check compares it: the repository-relative
 * path and the digest of exactly the diff the operator accepted (PM-WF-11, PM-SEC-1).
 * <p>
 * An acceptance covers exactly that path and that diff digest: a later different change of the same path carries
 * another digest and asks again. The value is pure data; where acceptance is kept and how the operator's act creates it
 * belong to the assembly and the operator route of {@code plan-marshall-mcp}. {@link #unacceptedDiffs} is the one
 * comparison the commit boundary check and the task boundary check share.
 *
 * @param path       the repository-relative path of the protected path
 * @param diffDigest the digest of the accepted diff
 * @since 0.1
 */
public record ProtectedDiffAcceptance(String path, String diffDigest) {

    /**
     * @param path       the repository-relative path
     * @param diffDigest the digest of the accepted diff
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a component is blank
     */
    public ProtectedDiffAcceptance {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(diffDigest, "diffDigest");
        if (path.isBlank() || diffDigest.isBlank()) {
            throw new IllegalArgumentException("path and diffDigest must not be blank");
        }
    }

    /**
     * @param changedPath a changed repository-relative path
     * @param currentDiffDigest the digest of that path's current diff
     * @return whether this acceptance names exactly that path and exactly that diff
     * @throws NullPointerException if an argument is {@code null}
     */
    public boolean covers(String changedPath, String currentDiffDigest) {
        return path.equals(Objects.requireNonNull(changedPath, "changedPath"))
                && diffDigest.equals(Objects.requireNonNull(currentDiffDigest, "currentDiffDigest"));
    }

    /**
     * Decides which of the changed paths are protected paths the operator has not accepted.
     * <p>
     * {@link ProtectedPaths} matches the paths; a matched path is covered only by an acceptance that names exactly that
     * path and exactly the digest of its current diff. An acceptance of another path with the same digest, or of the
     * same path with another digest, covers nothing. A protected path with no diff digest is covered by no acceptance
     * and is reported with an empty digest, so missing evidence fails closed.
     *
     * @param changedPaths the changed repository-relative paths
     * @param diffDigests  the digest of each changed path's diff, by path
     * @param accepted     the operator's accepted protected diffs
     * @param inputs       the effective hooks directory and the admitted server-written files of the matcher
     * @return the unaccepted protected paths with their diff digests, sorted by path; an empty digest where none is
     *         known
     * @throws NullPointerException if an argument or a path is {@code null}
     */
    public static SortedMap<String, String> unacceptedDiffs(Collection<String> changedPaths,
            Map<String, String> diffDigests, Collection<ProtectedDiffAcceptance> accepted,
            ProtectedPaths.MatchInputs inputs) {
        Objects.requireNonNull(changedPaths, "changedPaths");
        Objects.requireNonNull(diffDigests, "diffDigests");
        Objects.requireNonNull(accepted, "accepted");
        var breaches = new TreeMap<String, String>();
        for (var changedPath : ProtectedPaths.of(List.copyOf(changedPaths), inputs)) {
            var diffDigest = diffDigests.get(changedPath);
            var covered = diffDigest != null
                    && accepted.stream().anyMatch(acceptance -> acceptance.covers(changedPath, diffDigest));
            if (!covered) {
                breaches.put(changedPath, diffDigest == null ? "" : diffDigest);
            }
        }
        return Collections.unmodifiableSortedMap(breaches);
    }
}
