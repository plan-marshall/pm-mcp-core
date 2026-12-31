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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterStore;

/**
 * {@code epic.check-through} (Model Work § An Epic's Actions): the archive check the operator's archive runs after
 * {@link EpicActGuard} accepted the act.
 * <p>
 * The check holds when no plan of the epic is running, pausing or paused; every row is shipped or ended; no finding is
 * {@code open}; the ledger is landed; and the completion review is done since the rows last changed. A missing
 * completion review — one absent, or one that did not run since the rows last changed — answers
 * {@link CompletionReviewPending} before {@code not_through}, carrying what else is open with it. Any other failing
 * condition is answered {@code not_through} with one open item per failing plan, row, open finding, the ledger or the
 * completion review (a running row can appear under both plan-running and row-not-terminal), and the kept findings and
 * watches the archive carries are listed either way. The open-finding filter is
 * {@link EpicRegisterStore#openFindings()}, the register read of {@code PLAN-CL-06}.
 *
 * @since 0.1
 */
public final class EpicArchiveCheck {

    /** The open-item condition of a plan running, pausing or paused. */
    public static final String PLAN_RUNNING = "plan_running";

    /** The open-item condition of a row not shipped or ended. */
    public static final String ROW_NOT_TERMINAL = "row_not_terminal";

    /** The open-item condition of an open finding. */
    public static final String OPEN_FINDING = "open_finding";

    /** The open-item condition of the unlanded ledger. */
    public static final String LEDGER_UNLANDED = "ledger_unlanded";

    /** The open-item condition of the missing completion review. */
    public static final String COMPLETION_REVIEW_PENDING = "completion_review_pending";

    /** The open-item condition of a register log holding unreadable lines. */
    public static final String UNREADABLE_REGISTER = "register_unreadable";

    private static final String REGISTER_DETAIL = "register.jsonl";
    private static final String LEDGER_DETAIL = "ledger";
    private static final String REVIEW_DETAIL = "completion_review";
    private static final String KEPT_FINDINGS = "keptFindings";
    private static final String WATCHES = "watches";

    /**
     * The inputs of one archive check.
     *
     * @param header                the epic header
     * @param machineTerminalReason the machine scope's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @param rows                  the epic's queue rows
     * @param register              the epic's findings and watches register, read through its store
     * @param ledgerLanded          whether the epic ledger is landed on the default branch
     */
    @Builder
    public record Request(EpicHeader header, @Nullable String machineTerminalReason, boolean projectReleased,
    List<EpicQueueRow> rows, EpicRegisterStore register, boolean ledgerLanded) {

        /** Validates the non-null components and copies the rows. */
        public Request {
            Objects.requireNonNull(header, "header");
            rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
            Objects.requireNonNull(register, "register");
        }
    }

    /**
     * One thing that holds the archive.
     *
     * @param condition the failing condition's code
     * @param detail    the plan id, finding id or nil detail naming what leads to it
     */
    public record OpenItem(String condition, String detail) {

        /** @throws NullPointerException if a component is {@code null} */
        public OpenItem {
            Objects.requireNonNull(condition, "condition");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /** The archive check's answer. */
    public sealed interface Result permits Refused, Through, CompletionReviewPending, NotThrough {
    }

    /**
     * The act is refused.
     *
     * @param refusal the refusal code
     */
    public record Refused(String refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * The archive check passed.
     *
     * @param keptFindings the kept findings the archive carries
     * @param watches      the watches the archive carries
     */
    public record Through(List<EpicRegisterItem> keptFindings, List<EpicRegisterItem> watches) implements Result {

        /** Validates the non-null components and copies the collections. */
        public Through {
            keptFindings = List.copyOf(Objects.requireNonNull(keptFindings, KEPT_FINDINGS));
            watches = List.copyOf(Objects.requireNonNull(watches, WATCHES));
        }
    }

    /**
     * The archive check needs the completion review first; what else is open goes along with it.
     *
     * @param open         what holds the archive, one item per failing condition and offending plan, row, finding,
     *                     the ledger or the completion review, the completion review pending among them
     * @param keptFindings the kept findings the archive carries
     * @param watches      the watches the archive carries
     */
    public record CompletionReviewPending(List<OpenItem> open, List<EpicRegisterItem> keptFindings,
    List<EpicRegisterItem> watches) implements Result {

        /** Validates the non-null components and copies the collections. */
        public CompletionReviewPending {
            open = List.copyOf(Objects.requireNonNull(open, "open"));
            keptFindings = List.copyOf(Objects.requireNonNull(keptFindings, KEPT_FINDINGS));
            watches = List.copyOf(Objects.requireNonNull(watches, WATCHES));
        }
    }

    /**
     * The archive check failed with what is open.
     *
     * @param open         what holds the archive, one item per failing condition and offending plan, row, finding,
     *                     the ledger or the review; a running row appears under both plan-running and row-not-terminal
     * @param keptFindings the kept findings the archive carries
     * @param watches      the watches the archive carries
     */
    public record NotThrough(List<OpenItem> open, List<EpicRegisterItem> keptFindings,
    List<EpicRegisterItem> watches) implements Result {

        /** Validates the non-null components and copies the collections. */
        public NotThrough {
            open = List.copyOf(Objects.requireNonNull(open, "open"));
            keptFindings = List.copyOf(Objects.requireNonNull(keptFindings, KEPT_FINDINGS));
            watches = List.copyOf(Objects.requireNonNull(watches, WATCHES));
        }
    }

    /**
     * Runs the archive check.
     *
     * @param request the check's inputs
     * @return {@code through}, {@code completion_review_pending} before {@code not_through} with what else is open, or
     *         the refusal of an ended epic
     */
    public Result check(Request request) {
        Objects.requireNonNull(request, "request");
        var refusal = EpicActGuard.refusal(request.header(), request.machineTerminalReason(),
                request.projectReleased(), EpicAct.ARCHIVE);
        if (refusal.isPresent()) {
            return new Refused(refusal.get().wireName());
        }
        var open = new ArrayList<OpenItem>();
        collectRowOpen(request.rows(), open);
        var registers = request.register().current();
        if (!registers.refused().isEmpty()) {
            open.add(new OpenItem(UNREADABLE_REGISTER, REGISTER_DETAIL));
        }
        collectRegisterOpen(registers, open);
        if (!request.ledgerLanded()) {
            open.add(new OpenItem(LEDGER_UNLANDED, LEDGER_DETAIL));
        }
        if (!EpicThrough.completionDoneSinceThrough(request.header(), request.rows())) {
            open.add(new OpenItem(COMPLETION_REVIEW_PENDING, REVIEW_DETAIL));
        }
        var keptFindings = new ArrayList<EpicRegisterItem>();
        var watches = new ArrayList<EpicRegisterItem>();
        collectCarried(registers, keptFindings, watches);
        if (open.stream().anyMatch(item -> COMPLETION_REVIEW_PENDING.equals(item.condition()))) {
            return new CompletionReviewPending(open, keptFindings, watches);
        }
        return open.isEmpty()
                ? new Through(keptFindings, watches)
                : new NotThrough(open, keptFindings, watches);
    }

    private static void collectRowOpen(List<EpicQueueRow> rows, List<OpenItem> open) {
        for (var row : rows) {
            if (row.status().countsTowardParallelizationScope()) {
                open.add(new OpenItem(PLAN_RUNNING, row.planId()));
            }
            if (row.status().partition() == EpicQueueRow.Partition.LIVE) {
                open.add(new OpenItem(ROW_NOT_TERMINAL, row.planId()));
            }
        }
    }

    private static void collectRegisterOpen(EpicRegisterStore.Listing registers, List<OpenItem> open) {
        for (var finding : registers.openFindings()) {
            open.add(new OpenItem(OPEN_FINDING, finding.itemId()));
        }
    }

    private static void collectCarried(EpicRegisterStore.Listing registers, List<EpicRegisterItem> keptFindings,
            List<EpicRegisterItem> watches) {
        for (var item : registers.items()) {
            if (item.register() == EpicRegisterItem.Register.WATCHES) {
                watches.add(item);
            } else if (item.register() == EpicRegisterItem.Register.FINDINGS
                    && item.state() == EpicRegisterItem.State.KEPT) {
                keptFindings.add(item);
            }
        }
    }
}
