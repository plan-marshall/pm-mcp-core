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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.service.LockTransaction;

/**
 * The archive of a plan (PM-WF-13, PM-ARCH-10; Filesystem Layout § Plan &amp; Epic Archives): it moves an ended plan's
 * directory from {@code plans/<plan_id>/} to {@code archive/<plan_id>/} of the project's machine store, one rename
 * within the same store directory, with everything the directory holds — its records, {@code mcp/history.jsonl}, its
 * sources, decisions and re-planning records, its chat transcripts and its tasks' activity journals.
 * <p>
 * The move is not a transaction target: a transaction stages stores and never directories, and no journal entry kind
 * moves a directory. It is therefore one atomic rename under the plan lock, and its crash window is the rename itself:
 * before it the plan is still live and {@link PlanArchiveRecovery} finishes the move at the next start; after it the
 * archive is complete and a second archive of the same id is refused. The path carries no date.
 * <p>
 * Only an ended plan is archived: its status has the phase {@code completed} or {@code aborted} and an {@code outcome}
 * that is set. The writer reads the status here and refuses a plan that is not ended, a plan that is not live, a second
 * archive of the same id, an archive target that exists (a tombstone left by the cleanup among them), and a plan whose
 * transaction journal is still open — the records a roll-forward could not hand over stay in a journal that must remain
 * under {@code plans/} for the next recovery. It never arbitrates a presence under both directories, which the
 * per-project recovery of the runtime reports as a fault.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanArchive {

    /**
     * What the archive of one plan did.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Archived, Refused {
    }

    /**
     * The plan directory was moved; the archive holds it whole.
     *
     * @param directory the archived plan directory {@code archive/<plan_id>/}, absolute and normalized
     * @since 0.1
     */
    public record Archived(Path directory) implements Outcome {

        /** @throws NullPointerException if the directory is {@code null} */
        public Archived {
            Objects.requireNonNull(directory, "directory");
        }
    }

    /**
     * The plan was not archived.
     *
     * @param reason why the plan was not archived
     * @since 0.1
     */
    public record Refused(Refusal reason) implements Outcome {

        /** @throws NullPointerException if the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Why a plan was not archived.
     *
     * @since 0.1
     */
    public enum Refusal {
        /** No plan directory exists under {@code plans/}, or it holds no status: there is nothing to archive. */
        NOT_LIVE("not_live"),
        /** The plan is live, but its status is not ended: no terminal phase, or no outcome. */
        NOT_ENDED("not_ended"),
        /** The plan is archived already: a second archive of the same id is refused. */
        ALREADY_ARCHIVED("already_archived"),
        /** The archive target exists while the plan is still live: a tombstone, or a fault of its own. */
        TARGET_EXISTS("target_exists"),
        /**
         * The plan's transaction journal is still in place: a roll-forward it could not hand over left the records it
         * owes in the journal, and the journal stays under {@code plans/} until the next recovery delivers them.
         */
        JOURNAL_OPEN("journal_open");

        private final String wireName;

        Refusal(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in a report */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Moves an ended plan's directory into the archive. It is called after the plan's ended status has been committed,
     * in a transaction that holds the plan lock and keeps holding it through the rename: the status is read from disk,
     * so a call inside the transaction that writes that status sees the status it is about to replace and refuses
     * {@code not_ended}. The lock is what keeps a concurrent writer of the plan from coming between the ended check and
     * the rename (PM-IMPL-7).
     *
     * @param transaction the transaction that holds the plan lock and removes the plan from {@code plans/}
     * @param store       the project store the plan lies in
     * @param planId      the plan
     * @return the archived directory, or the refusal and its reason
     * @throws IllegalArgumentException if the plan id is not an identifier, or is the entry form
     * @throws StoreRefusal             if the plan's status is unreadable or of another format version; nothing was
     *                                  moved then
     * @throws UncheckedIOException     if the rename or the forcing of a directory fails
     */
    public static Outcome archive(LockTransaction transaction, ProjectStore store, String planId) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(store, "store");
        var scope = store.planScope(planId);
        var planDirectory = scope.pathBase();
        var archiveDirectory = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
        StoreLockGuard.requireHeld(transaction, planDirectory, scope.lockKey());
        var live = Files.isDirectory(planDirectory);
        if (Files.exists(archiveDirectory)) {
            return new Refused(live ? Refusal.TARGET_EXISTS : Refusal.ALREADY_ARCHIVED);
        }
        if (!live) {
            return new Refused(Refusal.NOT_LIVE);
        }
        var status = new WorkflowStatusStore(scope).read();
        if (status.isEmpty()) {
            return new Refused(Refusal.NOT_LIVE);
        }
        if (!isEnded(status.get())) {
            return new Refused(Refusal.NOT_ENDED);
        }
        if (Files.exists(scope.journalFile())) {
            return new Refused(Refusal.JOURNAL_OPEN);
        }
        move(planDirectory, archiveDirectory);
        return new Archived(archiveDirectory);
    }

    /**
     * Whether a plan's status is the status of an ended plan: the phase {@code completed} or {@code aborted}, and an
     * {@code outcome} that is set. The outcome is a retained member of the status schema, so it is read as the raw JSON
     * text it was read with, and its shape is the schema's: a JSON string with content. A number, {@code true}, an
     * empty string and the literal {@code null} are no outcome; the closed list of outcomes belongs to the engine and
     * is not restated here.
     *
     * @param status the status of a plan
     * @return whether the plan ended
     */
    static boolean isEnded(WorkflowStatus status) {
        Objects.requireNonNull(status, "status");
        if (!"completed".equals(status.phase()) && !"aborted".equals(status.phase())) {
            return false;
        }
        var outcome = status.retained().get("outcome");
        return outcome != null && outcome.length() > 2 && outcome.startsWith("\"") && outcome.endsWith("\"")
                && !outcome.substring(1, outcome.length() - 1).isBlank();
    }

    /**
     * One atomic rename inside the store, and both directory entries forced to disk: the new name in the archive and
     * the removal of the old name in {@code plans/}.
     */
    private static void move(Path planDirectory, Path archiveDirectory) {
        try {
            var archiveRoot = archiveDirectory.getParent();
            Files.createDirectories(archiveRoot);
            Files.move(planDirectory, archiveDirectory, StandardCopyOption.ATOMIC_MOVE);
            SyncedFiles.forceDirectory(archiveRoot);
            SyncedFiles.forceDirectory(planDirectory.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Plan directory cannot be archived: " + planDirectory, e);
        }
    }
}
