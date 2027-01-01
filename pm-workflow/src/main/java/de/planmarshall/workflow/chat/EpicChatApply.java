/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.workflow.epic.DecompositionChecks;
import de.planmarshall.workflow.epic.DecompositionChecks.Finding;
import de.planmarshall.workflow.epic.ReviewCommit;
import de.planmarshall.workflow.epic.WorkspaceView;

/**
 * The apply path of a chat about an epic (state-catalogue.adoc § Chatting with the Planning Role, Apply paths;
 * PM-WF-24): an accepted change is applied as staged rows through the epic's checks, the surface disjointness and the
 * dependency cycle check of {@link DecompositionChecks#recutFindings}, and changes only staged rows, never the row of
 * a plan that runs.
 * <p>
 * A change names a staged row and the prerequisites and the declared surface it gets. Every changed row is checked
 * against the epic's whole population under the epic's lock, with the status the store holds then; a change that
 * names a row which is not staged, or no row of the epic, and a change that fails a check write nothing and are
 * {@link Refused} with the finding. An applied row records the chat and the turn of the accepted proposal as its
 * {@code origin}. A change that adds, drops or re-scopes a plan is no change of this path: it is the decomposition's,
 * which its caller carries ({@code chat.carried}).
 *
 * @since 0.1
 */
public final class EpicChatApply {

    /** The finding of a change that names a row which is not staged: a plan that runs, or one that ended. */
    public static final String NOT_STAGED = "not_staged";

    /** The finding of a change that names no row of the epic. */
    public static final String UNKNOWN_PLAN = "unknown_plan";

    /** The finding of a change that names one row twice, or no row at all. */
    public static final String INVALID_CHANGE = "invalid_change";

    private final EpicQueueStore queue;
    private final EpicHeaderStore headers;
    private final LockManager lockManager;
    private final LockKey epicLock;
    private final String epicId;
    private final Clock clock;

    /**
     * @param ledgerDirectory the epic's ledger directory
     * @param epicScope       the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager     the lock manager of the runtime
     * @param clock           the clock of the row writes
     */
    public EpicChatApply(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager, Clock clock) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.epicLock = epicScope.lockKey();
        this.queue = new EpicQueueStore(ledgerDirectory, epicLock, lockManager);
        this.headers = new EpicHeaderStore(ledgerDirectory, epicLock, lockManager);
        this.epicId = Objects.requireNonNull(epicLock.id(), "epicId");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * The change of one staged row.
     *
     * @param planId          the staged row
     * @param prerequisites   the plan ids the row waits for from now on
     * @param declaredSurface the row's expected surface from now on
     * @since 0.1
     */
    public record RowChange(String planId, List<String> prerequisites, DeclaredSurface declaredSurface) {

        /** @throws NullPointerException if a component is {@code null} */
        public RowChange {
            Objects.requireNonNull(planId, "planId");
            prerequisites = List.copyOf(Objects.requireNonNull(prerequisites, "prerequisites"));
            Objects.requireNonNull(declaredSurface, "declaredSurface");
        }
    }

    /**
     * What the path did with an accepted change.
     *
     * @since 0.1
     */
    public sealed interface Result permits Applied, Refused {
    }

    /**
     * The change passed the epic's checks and its rows are written.
     *
     * @param planIds the staged rows that were changed, in the order of the change
     * @since 0.1
     */
    public record Applied(List<String> planIds) implements Result {

        /** Copies the ids. */
        public Applied {
            planIds = List.copyOf(Objects.requireNonNull(planIds, "planIds"));
        }
    }

    /**
     * A check of the path failed and nothing was written.
     *
     * @param findings the failing checks, at least one
     * @since 0.1
     */
    public record Refused(List<Finding> findings) implements Result {

        /**
         * @throws NullPointerException     if the findings are {@code null}
         * @throws IllegalArgumentException if there is no finding
         */
        public Refused {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            if (findings.isEmpty()) {
                throw new IllegalArgumentException("A refused change carries its finding");
            }
        }

        /** @return the findings as the one text a refused proposal shows: {@code cause plan: detail}, one per line */
        public String finding() {
            var lines = new ArrayList<String>();
            for (var finding : findings) {
                lines.add(finding.planId() == null ? "%s: %s".formatted(finding.cause(), finding.detail())
                        : "%s %s: %s".formatted(finding.cause(), finding.planId(), finding.detail()));
            }
            return String.join("\n", lines);
        }
    }

    /**
     * Applies an accepted change.
     *
     * @param changes the changed staged rows, at least one, each row once
     * @param view    the workspace the changed surfaces resolve against
     * @param origin  the chat and the turn of the accepted proposal
     * @return the changed rows, or the findings of the refusal
     */
    public Result apply(List<RowChange> changes, WorkspaceView view, ChatOrigin origin) {
        Objects.requireNonNull(changes, "changes");
        Objects.requireNonNull(view, "view");
        Objects.requireNonNull(origin, "origin");
        var named = new HashSet<String>();
        for (var change : changes) {
            if (!named.add(change.planId())) {
                return refused(change.planId(), INVALID_CHANGE, "the change names the row twice");
            }
        }
        if (changes.isEmpty()) {
            return refused(null, INVALID_CHANGE, "the change names no row");
        }
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var listing = queue.list();
            if (!listing.unreadable().isEmpty()) {
                return new Refused(listing.unreadable().stream()
                        .map(file -> new Finding(null, ReviewCommit.UNREADABLE_QUEUE_ROW, file.toString())).toList());
            }
            var committedRows = listing.rows();
            var byId = new HashMap<String, EpicQueueRow>();
            for (var row : committedRows) {
                byId.put(row.planId(), row);
            }
            var refusal = changes.stream().map(change -> refusalOf(change, byId.get(change.planId()), origin))
                    .flatMap(Optional::stream).findFirst();
            if (refusal.isPresent()) {
                return refusal.get();
            }
            var rows = new ArrayList<Row>();
            for (var change : changes) {
                rows.add(rowOf(byId.get(change.planId()), change, origin));
            }
            // a prerequisite orders other rows too: the unchanged staged rows are checked with the changed ones
            committedRows.stream()
                    .filter(row -> row.status() == EpicQueueRow.Status.STAGED && !named.contains(row.planId()))
                    .map(EpicChatApply::unchanged).forEach(rows::add);
            var findings = DecompositionChecks.recutFindings(proposal(rows),
                    new DecompositionChecks.Context(epicId, headers.read().orElse(null), committedRows, view));
            if (!findings.isEmpty()) {
                return new Refused(findings);
            }
            return new Applied(write(changes, byId, origin));
        }
    }

    /** @return why the change cannot be checked at all; empty if it names a staged row and is well formed */
    private static Optional<Refused> refusalOf(RowChange change, @Nullable EpicQueueRow committed, ChatOrigin origin) {
        if (committed == null) {
            return Optional.of(refused(change.planId(), UNKNOWN_PLAN, "the epic holds no row of the plan"));
        }
        if (committed.status() != EpicQueueRow.Status.STAGED) {
            return Optional.of(refused(change.planId(), NOT_STAGED, "status=" + committed.status().wireName()));
        }
        try {
            rowOf(committed, change, origin);
            return Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.of(refused(change.planId(), INVALID_CHANGE, String.valueOf(e.getMessage())));
        }
    }

    private static Row unchanged(EpicQueueRow committed) {
        return rowOf(committed, new RowChange(committed.planId(), committed.prerequisites(),
                committed.declaredSurface()), committed.origin());
    }

    private List<String> write(List<RowChange> changes, Map<String, EpicQueueRow> byId, ChatOrigin origin) {
        var now = clock.instant();
        var written = new ArrayList<String>();
        for (var change : changes) {
            var committed = byId.get(change.planId());
            queue.replace(new EpicQueueRow(committed.formatVersion(), committed.planId(), committed.ordinal(),
                    committed.position(), committed.workstreamId(), committed.status(), committed.held(),
                    change.prerequisites(), change.declaredSurface(), committed.specSection(), committed.doneWhen(),
                    committed.intake(), committed.followUp(), committed.disposition(), origin,
                    committed.promotedFrom(), committed.stagedAt(), committed.startedAt(), now));
            written.add(change.planId());
        }
        return written;
    }

    private DecompositionDraft proposal(List<Row> rows) {
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .revision(0L)
                .run(Run.RECUT)
                .instruction(null)
                .intent(null)
                .rows(rows)
                .sections(Map.of())
                .workstreams(List.of())
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(clock.instant())
                .build();
    }

    private static Row rowOf(EpicQueueRow committed, RowChange change, @Nullable ChatOrigin origin) {
        return Row.builder().planId(committed.planId()).replaces(committed.planId())
                .workstreamId(committed.workstreamId()).prerequisites(change.prerequisites())
                .declaredSurface(change.declaredSurface()).specSection(committed.specSection())
                .doneWhen(committed.doneWhen()).editedByOperator(false).origin(origin).build();
    }

    private static Refused refused(@Nullable String planId, String cause, String detail) {
        return new Refused(List.of(new Finding(planId, cause, detail)));
    }
}
