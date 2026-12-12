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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * The location of a plan by its id (Filesystem Layout § Plan &amp; Worktree Resolution, Deterministic Location): a plan
 * has exactly one directory, so the answer is one of {@code live}, {@code archived}, {@code deleted} or
 * {@code absent}, decided in that order, and a presence under both the live and the archived directory is a fault that
 * is reported, never arbitrated.
 * <ul>
 * <li>{@code live}: {@code plans/<plan_id>/mcp/status.json} exists and is readable; the plan's directory is the one it
 * lives in.</li>
 * <li>{@code archived}: {@code archive/<plan_id>/} holds the archived status, and the status is readable; the plan
 * ended, and the archive is read only for its callers.</li>
 * <li>{@code deleted}: {@code archive/<plan_id>/} holds the tombstone {@code deleted.json} the cleanup left; the id
 * stays taken. The tombstone's date is the tombstone's own until its schema is fixed, so the caller reads it.</li>
 * <li>{@code absent}: neither directory exists — the error code {@link #SCOPE_NOT_FOUND}.</li>
 * </ul>
 * An absent path is never an unreadable one (Missing Is Not Empty): a status that exists and cannot be read — the live
 * one and the archived one alike — is {@code unreadable} with its refusal, and so is a live directory that holds no
 * status and an archive entry that holds neither its status nor a tombstone; none of them is ever {@code absent} and an
 * empty archive is never {@code archived}.
 * <p>
 * A plan present under both directories is a fault, and the answer is that fault whether the live directory holds its
 * status or not: the fault is the two directories, which the resolver never arbitrates.
 * <p>
 * The resolver only reads. It writes nothing and rejects nothing itself: the refusal of a mutating call on an ended plan
 * belongs to that call's caller. An id outside the plan identifier grammar is refused before any path is read.
 *
 * @since 0.1
 */
public final class PlanLocation {

    /** The error code of an absent plan (MCP Tools Specification, closed error codes). */
    public static final String SCOPE_NOT_FOUND = "scope_not_found";

    private static final String STATUS = "mcp/status.json";
    private static final String TOMBSTONE = "deleted.json";

    private final ProjectStore store;

    /**
     * @param store the project store the plans are looked up in
     */
    public PlanLocation(ProjectStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    /**
     * Locates a plan by its id.
     *
     * @param planId the plan
     * @return which of the four locations the plan has, a fault of a double presence, or the refusal of an unreadable
     *         status
     * @throws IllegalArgumentException if the plan id is not an identifier, or is the entry form; no path is read then
     * @throws java.io.UncheckedIOException if a status exists and cannot be read from the filesystem
     */
    public Answer locate(String planId) {
        var scope = store.planScope(planId);
        var liveDirectory = scope.pathBase();
        var archiveDirectory = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
        // The archive is probed first: a move that lands between the two probes then reads as archived, not as a fault
        // the plan never had.
        var archived = Files.exists(archiveDirectory);
        var live = Files.exists(liveDirectory);
        if (live && archived) {
            return new Fault(liveDirectory, archiveDirectory);
        }
        return statusAnswer(scope, archiveDirectory);
    }

    /**
     * The status decides, read through the snapshot so that a status that is a link with a missing target is a
     * failure and never a missing status: a plan whose status reads is live; for one whose status is absent the archive
     * is probed afresh — a move may have landed since the caller's first probe — and answers archived or deleted; when
     * the archive has none either, a live directory that is still there is unreadable (Missing Is Not Empty), and only
     * two missing directories are {@code absent}.
     */
    private static Answer statusAnswer(JournalScope scope, Path archiveDirectory) {
        try {
            if (new WorkflowStatusStore(scope).read().isPresent()) {
                return new Live(scope.pathBase());
            }
        } catch (StoreRefusal e) {
            return new Unreadable(e);
        }
        if (Files.exists(archiveDirectory)) {
            return archivedAnswer(archiveDirectory);
        }
        if (Files.exists(scope.pathBase())) {
            return new Unreadable(StoreRefusal.unreadable(scope.pathBase(), WorkflowStatusCodec.FORMAT_VERSION,
                    "the plan directory holds no " + STATUS, null));
        }
        return new Absent();
    }

    private static Answer archivedAnswer(Path archiveDirectory) {
        var statusFile = archiveDirectory.resolve(STATUS);
        if (Files.exists(statusFile)) {
            try {
                var content = StoreSnapshot.read(statusFile).content();
                if (content.isPresent()) {
                    WorkflowStatusCodec.read(statusFile, content.get());
                    return new Archived(archiveDirectory);
                }
            } catch (StoreRefusal e) {
                return new Unreadable(e);
            }
        }
        if (Files.exists(archiveDirectory.resolve(TOMBSTONE))) {
            return new Deleted(archiveDirectory.resolve(TOMBSTONE));
        }
        return new Unreadable(StoreRefusal.unreadable(archiveDirectory, WorkflowStatusCodec.FORMAT_VERSION,
                "the archive entry holds neither " + STATUS + " nor " + TOMBSTONE, null));
    }

    /**
     * Which of the locations a plan has, or why the question could not be answered.
     *
     * @since 0.1
     */
    public sealed interface Answer permits Live, Archived, Deleted, Absent, Unreadable, Fault {
    }

    /**
     * The plan is live; its directory lies under {@code plans/}.
     *
     * @param directory the plan's directory {@code plans/<plan_id>/}, absolute and normalized
     * @since 0.1
     */
    public record Live(Path directory) implements Answer {

        /** @throws NullPointerException if the directory is {@code null} */
        public Live {
            Objects.requireNonNull(directory, "directory");
        }
    }

    /**
     * The plan ended and is archived; its directory lies under {@code archive/} and is read only.
     *
     * @param directory the archived directory {@code archive/<plan_id>/}, absolute and normalized
     * @since 0.1
     */
    public record Archived(Path directory) implements Answer {

        /** @throws NullPointerException if the directory is {@code null} */
        public Archived {
            Objects.requireNonNull(directory, "directory");
        }
    }

    /**
     * The plan was deleted by the cleanup; only its tombstone remains.
     *
     * @param tombstone the tombstone {@code archive/<plan_id>/deleted.json}, whose date the caller reads
     * @since 0.1
     */
    public record Deleted(Path tombstone) implements Answer {

        /** @throws NullPointerException if the tombstone is {@code null} */
        public Deleted {
            Objects.requireNonNull(tombstone, "tombstone");
        }
    }

    /**
     * The plan does not exist: {@link PlanLocation#SCOPE_NOT_FOUND}.
     *
     * @since 0.1
     */
    public record Absent() implements Answer {
    }

    /**
     * The status of a live plan exists and cannot be read.
     *
     * @param refusal the refusal, naming the file and why
     * @since 0.1
     */
    public record Unreadable(StoreRefusal refusal) implements Answer {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Unreadable {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * The plan is present under both {@code plans/} and {@code archive/}: a fault naming the id in both paths, never
     * arbitrated and never resolved to one of the two.
     *
     * @param liveDirectory    the directory under {@code plans/}
     * @param archiveDirectory the directory under {@code archive/}
     * @since 0.1
     */
    public record Fault(Path liveDirectory, Path archiveDirectory) implements Answer {

        /**
         * @throws NullPointerException if a directory is {@code null}
         * @throws IllegalArgumentException if the two directories name one path
         */
        public Fault {
            Objects.requireNonNull(liveDirectory, "liveDirectory");
            Objects.requireNonNull(archiveDirectory, "archiveDirectory");
            if (liveDirectory.equals(archiveDirectory)) {
                throw new IllegalArgumentException("A double presence names two directories: " + liveDirectory);
            }
        }
    }
}
