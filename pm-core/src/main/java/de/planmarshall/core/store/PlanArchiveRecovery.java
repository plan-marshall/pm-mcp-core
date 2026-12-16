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
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.LockManager;

/**
 * The recovery of a plan archive a crash cut off (PM-WF-13; R14): it archives every ended plan still under
 * {@code plans/} and reports a plan present under both {@code plans/} and {@code archive/}, and an ended plan whose
 * transaction journal is still open, as a fault naming its id.
 * It sits beside {@link PlanArchive} as {@link JournalRecovery} sits beside the journal: the archive move is one rename
 * and not a transaction target, so nothing rolls it back and no journal records it — the state on disk is the record,
 * and this recovery reads it.
 * <p>
 * Candidates come from positive evidence only (the sweep rule of the per-project recovery): a directory of
 * {@code plans/} whose name is an identifier and not the pending entry's form. The status decides whether the plan is
 * ended; a directory without one is answered {@code not_live} and left, and is still reported as a double presence when
 * an archive entry of its id exists beside it. A {@code plans/} directory that cannot be listed is a fault of the pass,
 * never an empty plan list: the pass archives nothing and reports the fault naming the directory. Each candidate is
 * decided under the plan lock: a plan present under both directories and an ended plan whose journal is still open are
 * faults and are never arbitrated; an ended plan is moved; a plan that is not ended stays where it is.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanArchiveRecovery {

    /**
     * What one recovery pass found and did.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Done, Faulted {
    }

    /**
     * Every ended plan under {@code plans/} was archived; nothing was left in a state that needs a report.
     *
     * @param archived the ids of the plans moved to the archive, in the order of the plan directories
     * @since 0.1
     */
    public record Done(List<String> archived) implements Outcome {

        /** @throws NullPointerException if the list is {@code null} */
        public Done {
            archived = List.copyOf(archived);
        }
    }

    /**
     * The pass archived what it could and found at least one plan it must not decide: a plan present under both
     * directories, an ended plan whose transaction journal is still open, or a plan whose status or store could not be
     * read, or a {@code plans/} directory that could not be listed. Nothing was arbitrated.
     *
     * @param archived the ids of the plans moved to the archive
     * @param faults   one sentence per plan that was left as it is, naming its id and the reason, or one sentence for
     *                 an unsearchable {@code plans/} directory
     * @since 0.1
     */
    public record Faulted(List<String> archived, List<String> faults) implements Outcome {

        /**
         * @throws NullPointerException if a list is {@code null}
         * @throws IllegalArgumentException if no fault is named
         */
        public Faulted {
            archived = List.copyOf(archived);
            faults = List.copyOf(faults);
            if (faults.isEmpty()) {
                throw new IllegalArgumentException("A faulted recovery names at least one fault");
            }
        }
    }

    /**
     * Archives every ended plan still under {@code plans/} of the store and reports a double presence, a retained
     * journal and an unsearchable {@code plans/} directory as a fault.
     *
     * @param lockManager the lock manager the per-plan transactions are opened on
     * @param store       the project store
     * @return what the pass did
     */
    public static Outcome recover(LockManager lockManager, ProjectStore store) {
        Objects.requireNonNull(lockManager, "lockManager");
        Objects.requireNonNull(store, "store");
        var archived = new ArrayList<String>();
        var faults = new ArrayList<String>();
        for (var planId : livePlanIds(store, faults)) {
            try {
                switch (archiveOne(lockManager, store, planId)) {
                    case PlanArchive.Archived _ -> archived.add(planId);
                    case PlanArchive.Refused(var reason) -> classify(planId, reason, faults);
                }
            } catch (StoreRefusal e) {
                faults.add(planId + ": store refused (" + e.outcome() + ")");
            } catch (UncheckedIOException e) {
                faults.add(planId + ": " + e.getMessage());
            }
        }
        return faults.isEmpty() ? new Done(archived) : new Faulted(archived, faults);
    }

    /**
     * The directories of {@code plans/} that are plans by their layout: an identifier for a name that is not the
     * pending entry's form. A directory that does not exist holds no candidate; one that exists and cannot be listed
     * is a fault naming the directory, so the pass archives nothing rather than concluding that no plan is there.
     *
     * @param store  the project store
     * @param faults where the fault of an unsearchable {@code plans/} directory is recorded
     * @return the candidate ids, empty when none exists or the directory cannot be listed
     */
    private static List<String> livePlanIds(ProjectStore store, List<String> faults) {
        var plans = store.directory(ProjectStore.Directory.PLANS);
        var ids = new ArrayList<String>();
        try (var entries = Files.newDirectoryStream(plans)) {
            for (var entry : entries) {
                var name = planIdOf(entry);
                if (name != null) {
                    ids.add(name);
                }
            }
            ids.sort(Comparator.naturalOrder());
            return ids;
        } catch (NoSuchFileException e) {
            if (Files.exists(plans, LinkOption.NOFOLLOW_LINKS)) {
                faults.add("plans: the plan directories cannot be listed (%s)".formatted(e.getMessage()));
            }
            return List.of();
        } catch (IOException | UncheckedIOException | DirectoryIteratorException e) {
            faults.add("plans: the plan directories cannot be listed (%s)".formatted(e.getMessage()));
            return List.of();
        }
    }

    /**
     * Reads the attributes of a listed child and answers its plan id when it is a real plan directory whose name is an
     * identifier and not the pending entry form.
     *
     * @param entry the listed child of {@code plans/}
     * @return the plan id, or {@code null} when the child vanished, is no directory or is not a plan id
     * @throws IOException if the child's attributes cannot be read
     */
    private static @Nullable String planIdOf(Path entry) throws IOException {
        try {
            if (!Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isDirectory()) {
                return null;
            }
        } catch (NoSuchFileException _) {
            return null;
        }
        var name = entry.getFileName().toString();
        return LockKey.isIdentifier(name) && EntryId.parse(name).isEmpty() ? name : null;
    }

    /**
     * One plan under its lock: the writer decides the plan's state and the pass classifies its answer, so a plan that
     * moved between the listing and the lock is answered as archived already instead of reading as a fault.
     */
    private static PlanArchive.Outcome archiveOne(LockManager lockManager, ProjectStore store, String planId) {
        var scope = store.planScope(planId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            return PlanArchive.archive(transaction, store, planId);
        }
    }

    /**
     * A refusal of the writer is either a fault this pass reports or a plan that stays where it is: not-live and
     * not-ended describe a plan that is not an ended plan under {@code plans/}, an already archived one needs nothing,
     * and an open journal is a fault: an ended plan whose roll-forward could not hand over the records it owes stays
     * under {@code plans/} at every start, so the pass reports it every time until the journal is healed. Of the
     * writer's refusals, the double presence and the retained journal are the only faults.
     */
    private static void classify(String planId, PlanArchive.Refusal reason, List<String> faults) {
        switch (reason) {
            case TARGET_EXISTS -> faults.add(planId + ": present under plans/ and archive/");
            case JOURNAL_OPEN -> faults.add(planId + ": the transaction journal is still open, so the records it owes"
                    + " are not yet handed over");
            case NOT_LIVE, NOT_ENDED, ALREADY_ARCHIVED -> {
                // not an ended plan under plans/ that can move now: it stays, or it is archived already
            }
        }
    }
}
