/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The verdict of the Worktree Freshness Gate (Phase Workflows § Worktree Freshness Gate).
 * <p>
 * The status is the closed enumeration {@link Status}: {@link Status#FRESH}, {@link Status#EXEMPT},
 * {@link Status#STALE}, or {@link Status#UNDECIDABLE}. A fresh verdict names its {@link Basis}
 * ({@link Basis#WORKTREE_SHA_MATCH} or {@link Basis#BUILD_NEUTRAL_SINCE_BUILD}); a stale or undecidable verdict names
 * its {@link Reason}; {@link Reason#TREE_MODIFIED_SINCE_BUILD} always names the non-build-neutral paths that invalidated
 * the latest succeeded build row.
 *
 * @param status         the closed freshness status
 * @param basis          how freshness was established when {@link Status#FRESH}, or {@code null} otherwise
 * @param reason         why freshness failed or could not be decided when {@link Status#STALE} or
 *                       {@link Status#UNDECIDABLE}, or {@code null} otherwise
 * @param modifyingPaths the non-build-neutral changed paths when {@link Reason#TREE_MODIFIED_SINCE_BUILD}; empty
 *                       otherwise
 * @param missingJob     the job of the build system and the modules without a row when
 *                       {@link Reason#MISSING_MODULE_BUILD}, or {@code null} otherwise
 * @since 0.1
 */
@Builder
public record FreshnessVerdict(
Status status,
@Nullable Basis basis,
@Nullable Reason reason,
List<String> modifyingPaths,
GateJobs.@Nullable Job missingJob) {

    /**
     * Validates the verdict invariants and freezes the modifying path list.
     *
     * @throws NullPointerException     if {@code status} or {@code modifyingPaths} is {@code null}
     * @throws IllegalArgumentException if {@code basis}, {@code reason}, or {@code modifyingPaths} contradicts
     *                                  {@code status}
     */
    public FreshnessVerdict {
        Objects.requireNonNull(status, "status");
        modifyingPaths = List.copyOf(Objects.requireNonNull(modifyingPaths, "modifyingPaths"));
        for (String path : modifyingPaths) {
            if (path == null || path.isEmpty()) {
                throw new IllegalArgumentException("a modifying path must not be blank");
            }
        }
        if (missingJob != null && !(status == Status.STALE && reason == Reason.MISSING_MODULE_BUILD)) {
            throw new IllegalArgumentException("only a missing_module_build stale verdict names a missing job");
        }
        validateState(status, basis, reason, modifyingPaths);
    }

    private static void validateState(Status status, @Nullable Basis basis, @Nullable Reason reason,
            List<String> modifyingPaths) {
        @Nullable String error = switch (status) {
            case FRESH -> basis == null || reason != null || !modifyingPaths.isEmpty()
                    ? "fresh verdict requires a basis and no reason or modifying paths"
                    : null;
            case EXEMPT -> basis != null || reason != null || !modifyingPaths.isEmpty()
                    ? "exempt verdict carries no basis, reason or modifying paths"
                    : null;
            case STALE -> {
                @Nullable String pathError = (reason == Reason.TREE_MODIFIED_SINCE_BUILD) == modifyingPaths.isEmpty()
                        ? "tree_modified_since_build names modifying paths; other stale reasons name none"
                        : null;
                yield basis != null || reason == null || reason == Reason.WORKTREE_SHA_UNAVAILABLE
                        ? "stale verdict requires a stale reason and no basis"
                        : pathError;
            }
            case UNDECIDABLE -> basis != null || reason != Reason.WORKTREE_SHA_UNAVAILABLE || !modifyingPaths.isEmpty()
                    ? "undecidable verdict carries worktree_sha_unavailable and no basis or paths"
                    : null;
        };
        if (error != null) {
            throw new IllegalArgumentException(error);
        }
    }

    /**
     * @param basis how freshness was established
     * @return a fresh verdict
     */
    public static FreshnessVerdict fresh(Basis basis) {
        return new FreshnessVerdict(Status.FRESH, Objects.requireNonNull(basis, "basis"), null, List.of(), null);
    }

    /** @return an exempt verdict */
    public static FreshnessVerdict exempt() {
        return new FreshnessVerdict(Status.EXEMPT, null, null, List.of(), null);
    }

    /**
     * @param reason the stale reason (other than {@link Reason#TREE_MODIFIED_SINCE_BUILD} and
     *               {@link Reason#WORKTREE_SHA_UNAVAILABLE})
     * @return a stale verdict
     */
    public static FreshnessVerdict stale(Reason reason) {
        return new FreshnessVerdict(Status.STALE, null, Objects.requireNonNull(reason, "reason"), List.of(), null);
    }

    /**
     * @param job the build system and modules without a row
     * @return a stale verdict with {@link Reason#MISSING_MODULE_BUILD} naming the job
     */
    public static FreshnessVerdict staleMissingModuleBuild(GateJobs.Job job) {
        return new FreshnessVerdict(Status.STALE, null, Reason.MISSING_MODULE_BUILD, List.of(),
                Objects.requireNonNull(job, "job"));
    }

    /**
     * @param paths the non-build-neutral paths that modified the tree since the latest succeeded build
     * @return a stale verdict with {@link Reason#TREE_MODIFIED_SINCE_BUILD}
     */
    public static FreshnessVerdict treeModified(List<String> paths) {
        return new FreshnessVerdict(Status.STALE, null, Reason.TREE_MODIFIED_SINCE_BUILD, paths, null);
    }

    /** @return an undecidable verdict with {@link Reason#WORKTREE_SHA_UNAVAILABLE} */
    public static FreshnessVerdict undecidable() {
        return new FreshnessVerdict(Status.UNDECIDABLE, null, Reason.WORKTREE_SHA_UNAVAILABLE, List.of(), null);
    }

    /** The closed freshness status enumeration. */
    public enum Status {
        /** Every required build notation is covered at the current tree or through build-neutral changes only. */
        FRESH("fresh"),
        /** Every realized path is routed build-neutral, so no build is necessary. */
        EXEMPT("exempt"),
        /** At least one required build notation is not fresh. */
        STALE("stale"),
        /** The live or recorded {@code worktree_sha} is unavailable. */
        UNDECIDABLE("undecidable");

        private final String wireName;

        Status(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the status */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the wire name
         * @return the matching status, or empty if unknown
         */
        public static Optional<Status> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The assurance verdict of a fresh gate: an ordinary passing build or a build-neutral derivation is a full pass,
     * while a {@code baseline_red} row accepted for the same tree completes the gate step as degraded.
     *
     * @since 0.1
     */
    public enum AssuranceVerdict {
        /** The gate passed through an ordinary build row. */
        FULL("full"),
        /** The gate passed through a baseline-red row for the same tree. */
        DEGRADED("degraded");

        private final String wireName;

        AssuranceVerdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the assurance verdict */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @return the assurance verdict of this fresh gate: {@link AssuranceVerdict#DEGRADED} only when a baseline-red row
     *         was accepted, {@link AssuranceVerdict#FULL} otherwise
     */
    public AssuranceVerdict assuranceVerdict() {
        return basis == Basis.BASELINE_RED ? AssuranceVerdict.DEGRADED : AssuranceVerdict.FULL;
    }

    /** How a {@link Status#FRESH} verdict was established. */
    public enum Basis {
        /** A passing build row matches the live {@code worktree_sha} and hash version. */
        WORKTREE_SHA_MATCH("worktree_sha_match"),
        /** Only build-neutral paths changed since the latest succeeded build row. */
        BUILD_NEUTRAL_SINCE_BUILD("build_neutral_since_build"),
        /** A {@code baseline_red} row of the same {@code worktree_sha} and hash version proves the gate. */
        BASELINE_RED("baseline_red");

        private final String wireName;

        Basis(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the basis */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed stale and undecidable reason enumeration. */
    public enum Reason {
        /** At least one non-build-neutral path changed since the latest succeeded build row. */
        TREE_MODIFIED_SINCE_BUILD("tree_modified_since_build"),
        /** The latest build row for a required notation did not succeed. */
        LAST_BUILD_FAILED("last_build_failed"),
        /** No successful build row exists in the ledger. */
        NO_SUCCESSFUL_BUILD("no_successful_build"),
        /** Another build succeeded, but no build row exists for a required notation. */
        MISSING_MODULE_BUILD("missing_module_build"),
        /** At least one build row in the ledger names a notation outside the project's registered set. */
        UNRECOGNIZED_BUILD_NOTATION("unrecognized_build_notation"),
        /** The change ledger could not be read. */
        LEDGER_UNREADABLE("ledger_unreadable"),
        /** The live or recorded {@code worktree_sha} is unavailable. */
        WORKTREE_SHA_UNAVAILABLE("worktree_sha_unavailable");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the reason */
        public String wireName() {
            return wireName;
        }
    }
}
