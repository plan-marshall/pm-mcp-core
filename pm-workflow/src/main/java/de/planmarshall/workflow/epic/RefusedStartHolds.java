/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;

/**
 * The hold of a row whose start was refused (State Catalogue § Holds, kind {@code held}; Model Work § Server-Started
 * Plans): the report of the refusal writes {@code held {reason, at}} with the refusal's reason, every reconciliation
 * pass of {@code epic.next-work} that is given a start check asks whether the start is still refused for that reason
 * and lifts the hold when it is not, and the operator's act {@code retry} lifts it as well. A row that is held is not
 * admitted, so a refused start is not attempted again on every pass and never stalls without a recorded reason.
 * <p>
 * A refusal is one of {@link #REASONS}: the reasons of the start gate and of the row read. {@value #LIFECYCLE_CLOSED}
 * is not among them: a start refused because the project is being released is not held, since the release can still be
 * refused, and the row is offered again. A reason outside the list is no refusal this class knows; nothing is written
 * for it either. Every other hold of a row, {@value EpicEndedPlanReaction#PREREQUISITE_ENDED} included, is none of
 * this class's and is never touched by it.
 * <p>
 * Every write is made under the epic's lock.
 *
 * @since 0.1
 */
public final class RefusedStartHolds {

    /** The refusal of a start while the project is being released; it holds no row. */
    public static final String LIFECYCLE_CLOSED = "lifecycle_closed";

    /**
     * The refusals of a start a row is held with: the reasons of {@code start.open} and of the re-check, without
     * {@value #LIFECYCLE_CLOSED}, and the three of the row read.
     */
    public static final Set<String> REASONS = Set.of("machine_not_onboarded", "project_not_ready", "config_dirty",
            "config_invalid", "format_outdated", "format_newer", "plan_id_taken", "epic_pointer_mismatch",
            "source_missing", "source_unscreened", "source_suspicious", "lesson_unavailable", "head_not_writable",
            "no_local_changes", "landing_not_committing", EpicRowSourceRead.ROW_UNKNOWN,
            EpicRowSourceRead.ROW_NOT_LAUNCHABLE, EpicRowSourceRead.SPEC_UNREADABLE);

    private static final String PLAN_ID_ARGUMENT = "planId";

    private final LockKey epicLock;
    private final LockManager lockManager;
    private final EpicQueueStore queue;

    /**
     * Whether a start is still refused, asked for one held row. The caller answers it from the facts the gate reads:
     * the machine's onboarding, the project's readiness, the configuration, the plan's location, the row read.
     * <p>
     * The check is asked with the row as it would stand without its hold, because a held row is never launchable and
     * would answer its own hold in place of the reason behind it. It runs under the epic's lock, inside the pass, so it
     * reads and writes nothing of the ledger and starts nothing; an exception it throws ends the pass like a fault of
     * the ledger, and the holds lifted before it stay lifted.
     */
    @FunctionalInterface
    public interface StartCheck {

        /**
         * @param row a row held for a refused start, handed in without its hold
         * @return the reason the start of the row is refused with now; empty when it is not refused
         */
        Optional<String> refusal(EpicQueueRow row);
    }

    /**
     * @param ledgerDirectory the epic's ledger directory
     * @param epicScope       the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager     the lock manager of the runtime
     */
    public RefusedStartHolds(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.epicLock = epicScope.lockKey();
        this.queue = new EpicQueueStore(ledgerDirectory, epicLock, lockManager);
    }

    /**
     * @param row a row
     * @return whether the row is held for a refused start
     */
    public static boolean isHeldForARefusedStart(EpicQueueRow row) {
        Objects.requireNonNull(row, "row");
        var held = row.held();
        return held != null && REASONS.contains(held.reason());
    }

    /**
     * Holds the row whose start was refused, with the refusal's reason. A row that is held already keeps its hold, and
     * a row that is not {@code staged} any more is left as it is.
     *
     * @param planId the row whose start was refused
     * @param reason the reason of the refusal
     * @param at     the instant of the hold
     * @return the hold this call wrote; empty when it wrote none: for {@value #LIFECYCLE_CLOSED}, for a reason that is
     *         not one of {@link #REASONS}, for a row that does not exist, is held already or is not {@code staged}
     */
    public Optional<EpicQueueRow.Held> refused(String planId, String reason, Instant at) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(at, "at");
        if (!REASONS.contains(reason)) {
            return Optional.empty();
        }
        var hold = new EpicQueueRow.Held(reason, at);
        var written = new ArrayList<EpicQueueRow.Held>();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            queue.update(planId, stored -> {
                if (stored.held() != null || stored.status() != EpicQueueRow.Status.STAGED) {
                    return stored;
                }
                written.add(hold);
                return stored.withHeld(hold, at);
            });
        }
        return written.stream().findFirst();
    }

    /**
     * The operator's act {@code retry} on a row held for a refused start: the hold is lifted without a look at its
     * reason, and the next run of {@code epic.next-work} admits the row like any other.
     *
     * @param planId the row
     * @param at     the instant of the act
     * @return whether a hold was lifted; {@code false} for a row that does not exist or is not held for a refused
     *         start
     */
    public boolean retry(String planId, Instant at) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(at, "at");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            return !lift(queue, List.of(planId), _ -> Optional.empty(), at).isEmpty();
        }
    }

    /**
     * Lifts the hold of every row held for a refused start whose start is not refused for the held reason any more.
     * A row whose start is still refused for it is not written. The caller holds the epic's lock.
     *
     * @param queue the epic's queue
     * @param check answers whether the start of a row is still refused
     * @param at    the instant of the write
     * @return the plans of the rows whose hold was lifted, in row order
     */
    static List<String> lift(EpicQueueStore queue, StartCheck check, Instant at) {
        var held = queue.list().rows().stream().filter(RefusedStartHolds::isHeldForARefusedStart)
                .map(EpicQueueRow::planId).toList();
        return lift(queue, held, check, at);
    }

    private static List<String> lift(EpicQueueStore queue, List<String> planIds, StartCheck check, Instant at) {
        var lifted = new ArrayList<String>();
        for (var planId : planIds) {
            queue.update(planId, stored -> {
                if (!isHeldForARefusedStart(stored) || stands(stored, check)) {
                    return stored;
                }
                lifted.add(planId);
                return stored.withHeld(null, at);
            });
        }
        return List.copyOf(lifted);
    }

    private static boolean stands(EpicQueueRow row, StartCheck check) {
        var held = Objects.requireNonNull(row.held(), "held");
        return check.refusal(row.withHeld(null, row.updatedAt())).filter(held.reason()::equals).isPresent();
    }
}
