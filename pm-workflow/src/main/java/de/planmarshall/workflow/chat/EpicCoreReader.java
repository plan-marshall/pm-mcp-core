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
import java.util.List;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraftCodec;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.ReviewDraftCodec;
import de.planmarshall.core.store.ReviewDraftStore;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.chat.ChatContextSummary.Knows;

/**
 * Reads the core of an epic, of its decomposition, of its review and of an ended epic from the epic's ledger and its
 * drafts (State Catalogue, the table of the pushed core: an epic, its decomposition, its review; ended work).
 * <p>
 * Every epic subject is given the epic's title, its intent, its rows one line each, its automatic mode (the header's
 * {@code auto_start}) and the counts of its open findings and of its watches that are open or kept. The decomposition
 * adds the draft's rows, a register its own items one line each with what the review draft proposes or decided, and a
 * register item the item in full. The summary counts the queue's rows, and for the decomposition the draft's.
 * <p>
 * The two drafts are read by their codecs at the path their stores name, because the stores are constructed with an
 * audit sink and a clock that a reading has no use for.
 * <p>
 * Left out, because no store holds it: the findings of the decomposition's checks, which are computed when the checks
 * run, and {@code since_last_turn}, which a turn's offer carries and not the core.
 *
 * @since 0.1
 */
final class EpicCoreReader {

    private static final String LEDGER = "/ledger";
    private static final String EPIC_URI = "pm://epic/%s";

    private final ChatCore.Stores stores;

    EpicCoreReader(ChatCore.Stores stores) {
        this.stores = stores;
    }

    /**
     * @param subject the subject: the epic, its decomposition draft or one of its two registers
     * @param epicId  the epic
     * @return the reading; one line if the ledger holds no header of the epic
     */
    ChatCoreReading epic(ChatRecord.Subject subject, String epicId) {
        var ledger = ledger(epicId);
        var header = ledger.flatMap(directory -> header(directory, epicId));
        if (ledger.isEmpty() || header.isEmpty()) {
            return missing(epicId);
        }
        var uri = EPIC_URI.formatted(epicId);
        var rows = new EpicQueueStore(ledger.get(), stores.epicLock(epicId), stores.locks()).list().rows();
        var items = register(ledger.get(), epicId).current().items();
        var draft = shared(header.get(), rows, items);
        switch (subject.kind()) {
            case DECOMPOSITION_DRAFT -> decomposition(epicId, uri, draft);
            case REGISTER -> {
                var own = items.stream().filter(item -> subject.id()
                        .equals(new ChatSubject.Register(epicId, item.register()).id())).toList();
                draft.knows(Knows.rows(rows.size()))
                        .list("Register items", uri + LEDGER, itemLines(epicId, own)).knows(Knows.items(own.size()));
            }
            default -> draft.knows(Knows.rows(rows.size()));
        }
        return footer(uri, draft).build();
    }

    /**
     * @param epicId the epic whose register holds the item; {@code null} if the chat's scope names none
     * @param itemId the register item
     * @return the reading of the epic with the item in full; one line if the ledger holds no header of the epic
     */
    ChatCoreReading item(@Nullable String epicId, String itemId) {
        var ledger = ledger(epicId);
        var header = ledger.flatMap(directory -> header(directory, epicId));
        if (epicId == null || ledger.isEmpty() || header.isEmpty()) {
            return missing(itemId);
        }
        var uri = EPIC_URI.formatted(epicId);
        var rows = new EpicQueueStore(ledger.get(), stores.epicLock(epicId), stores.locks()).list().rows();
        var items = register(ledger.get(), epicId).current().items();
        var draft = shared(header.get(), rows, items).knows(Knows.rows(rows.size()));
        var item = items.stream().filter(candidate -> candidate.itemId().equals(itemId)).findFirst();
        if (item.isPresent()) {
            draft.line(whole(item.get(), reviewOf(epicId, itemId).orElse(null))).knows(Knows.items(1));
        } else {
            draft.line("The register item %s is not in the register.".formatted(itemId));
        }
        return footer(uri, draft).build();
    }

    /**
     * The record of an ended epic. The outcome and the end instant come from the header where it has them; an epic the
     * release of its project ended, or an integrity abort, has neither there, because its ledger is not touched, so
     * both are read from the epic's machine status.
     *
     * @param epicId the ended epic
     * @return the reading of the epic's record; one line if no ledger, archived or active, holds its header
     */
    ChatCoreReading ended(String epicId) {
        if (!ChatCore.Stores.isScopeId(epicId)) {
            return missing(epicId);
        }
        var ledger = stores.ledgers().existingArchivedDirectory(epicId)
                .orElseGet(() -> stores.ledgers().ledgerDirectory(epicId));
        var header = header(ledger, epicId);
        if (header.isEmpty()) {
            return missing(epicId);
        }
        var uri = EPIC_URI.formatted(epicId) + "/record";
        // An archived epic is told by its header alone, as before; the machine status is read only where it is needed
        var told = header.get().terminalReason() != null && header.get().archivedAt() != null;
        var machine = told ? null : new WorkflowStatusStore(stores.epicScope(epicId)).read().orElse(null);
        var machineReason = machine == null ? null : machine.terminalReason();
        var outcome = outcome(header.get(), machineReason);
        var draft = ChatCoreReading.draft().line("Ended epic " + epicId).member("Title", header.get().title())
                .member("Outcome", outcome).member("Created", header.get().createdAt())
                .member("Archived", header.get().archivedAt());
        if (header.get().archivedAt() == null && machine != null && machineReason != null) {
            draft.member("Ended", machine.phaseEnteredAt());
        }
        var review = header.get().completionReview();
        if (review != null) {
            draft.line("Completion review: %s at %s".formatted(review.verdict().wireName(), review.at()));
        }
        return draft.list("Decisions", uri, new DecisionLog(stores.epicScope(epicId)).read().records().stream()
                .map(DecisionRecord::decisionId).distinct().toList())
                .line("Read by URI: the archived record " + uri).knows(Knows.archived(outcome)).build();
    }

    /** The header's terminal reason, else the machine status's, else the lifecycle of an epic that did not end. */
    private static String outcome(EpicHeader header, @Nullable String machineReason) {
        var reason = header.terminalReason();
        if (reason != null) {
            return reason.wireName();
        }
        return machineReason != null ? machineReason : header.lifecycle().wireName();
    }

    private ChatCoreReading.Draft shared(EpicHeader header, List<EpicQueueRow> rows, List<EpicRegisterItem> items) {
        var uri = EPIC_URI.formatted(header.epicId());
        var draft = ChatCoreReading.draft().line("Epic " + header.epicId()).member("Title", header.title())
                .member("Lifecycle", header.lifecycle().wireName());
        var intent = header.intent();
        if (intent != null) {
            draft.text("Intent", intent(intent), uri + "/state").knows(Knows.description());
        }
        var openFindings = items.stream().filter(item -> item.register() == EpicRegisterItem.Register.FINDINGS
                && item.state() == EpicRegisterItem.State.OPEN).count();
        var watches = items.stream().filter(item -> item.register() == EpicRegisterItem.Register.WATCHES
                && (item.state() == EpicRegisterItem.State.OPEN || item.state() == EpicRegisterItem.State.KEPT))
                .count();
        return draft.list("Rows", uri + LEDGER, rows.stream().map(EpicCoreReader::line).toList())
                .member("Automatic mode", header.autoStart() ? "on" : "off")
                .line("Open findings: %d; watches: %d".formatted(openFindings, watches));
    }

    private void decomposition(String epicId, String uri, ChatCoreReading.Draft draft) {
        var file = stores.epicScope(epicId).pathBase().resolve(DecompositionDraftStore.FILE_NAME);
        var rows = StoreSnapshot.read(file).content().map(document -> DecompositionDraftCodec.read(file, document))
                .map(DecompositionDraft::rows);
        if (rows.isEmpty()) {
            draft.line("The decomposition draft: none in the store.");
        }
        var lines = rows.orElse(List.of()).stream().map(row -> "%s%s — %s".formatted(row.planId(),
                row.replaces() == null ? "" : " (replaces %s)".formatted(row.replaces()),
                ChatCoreReading.oneLine(row.doneWhen()))).toList();
        draft.list("Draft rows", uri + LEDGER, lines).knows(Knows.rows(lines.size()));
    }

    private List<String> itemLines(String epicId, List<EpicRegisterItem> items) {
        var review = review(epicId);
        return items.stream().map(item -> "%s [%s, %s] %s%s".formatted(item.itemId(), item.register().wireName(),
                item.state().wireName(), ChatCoreReading.oneLine(item.statement()),
                review.flatMap(draft -> draft.item(item.itemId())).map(EpicCoreReader::reviewed).orElse("")))
                .toList();
    }

    private Optional<ReviewDraft.Item> reviewOf(String epicId, String itemId) {
        return review(epicId).flatMap(draft -> draft.item(itemId));
    }

    private Optional<ReviewDraft> review(String epicId) {
        var file = stores.epicScope(epicId).pathBase().resolve(ReviewDraftStore.FILE_NAME);
        return StoreSnapshot.read(file).content().map(document -> ReviewDraftCodec.read(file, document));
    }

    private static String reviewed(ReviewDraft.Item item) {
        var disposition = item.disposition();
        var proposal = item.proposal();
        if (disposition != null) {
            return " (review: decided %s)".formatted(disposition.kind().wireName());
        }
        return proposal == null ? "" : " (review: proposed %s)".formatted(proposal.kind().wireName());
    }

    private static String whole(EpicRegisterItem item, ReviewDraft.@Nullable Item review) {
        var out = new StringBuilder("Register item %s [%s, %s]".formatted(item.itemId(),
                item.register().wireName(), item.state().wireName()));
        out.append("\nStatement: ").append(item.statement());
        item.rules().forEach(rule -> out.append("\n- rule: ").append(rule));
        out.append("\nOrigin: ").append(item.origin().kind().wireName());
        append(out, " ", item.origin().ref());
        append(out, "\nDrop reason: ", item.dropReason());
        append(out, "\nPromoted to: ", item.promotedTo());
        var trigger = item.trigger();
        if (trigger != null) {
            out.append("\nTrigger: ").append(trigger.kind().wireName());
            append(out, " of plan ", trigger.planId());
            out.append(trigger.paths().isEmpty() ? "" : " on " + trigger.paths());
        }
        out.append("\nOpened: ").append(item.openedAt()).append("; updated: ").append(item.updatedAt());
        var proposal = review == null ? null : review.proposal();
        if (proposal != null) {
            out.append("\nReview proposes: ").append(proposal.kind().wireName()).append(" — ")
                    .append(proposal.rationale());
        }
        var disposition = review == null ? null : review.disposition();
        if (disposition != null) {
            out.append("\nReview decided: ").append(disposition.kind().wireName());
        }
        return out.toString();
    }

    private static void append(StringBuilder out, String label, @Nullable Object value) {
        if (value != null) {
            out.append(label).append(value);
        }
    }

    private static String intent(EpicIntent intent) {
        var out = new StringBuilder(intent.destination());
        section(out, "Done when", intent.doneWhen());
        section(out, "Non-goals", intent.nonGoals());
        section(out, "Not yet specified", intent.notYetSpecified());
        return out.toString();
    }

    private static void section(StringBuilder out, String label, List<String> entries) {
        if (!entries.isEmpty()) {
            out.append('\n').append(label).append(':');
            entries.forEach(entry -> out.append("\n- ").append(entry));
        }
    }

    private static String line(EpicQueueRow row) {
        var held = row.held();
        return "%s [%s, %s%s] %s — %s".formatted(row.planId(), row.status().partition().wireName(),
                row.status().wireName(), held == null ? "" : ", held: " + held.reason(), row.ordinal(),
                ChatCoreReading.oneLine(row.doneWhen()));
    }

    private static ChatCoreReading.Draft footer(String uri, ChatCoreReading.Draft draft) {
        return draft.line("Read by URI: a row's spec %s/spec/{section}, the narrative %s/history".formatted(uri, uri));
    }

    private Optional<Path> ledger(@Nullable String epicId) {
        return ChatCore.Stores.isScopeId(epicId) ? Optional.of(stores.ledgers().ledgerDirectory(epicId))
                : Optional.empty();
    }

    private Optional<EpicHeader> header(Path ledger, @Nullable String epicId) {
        return epicId == null ? Optional.empty()
                : new EpicHeaderStore(ledger, stores.epicLock(epicId), stores.locks()).read();
    }

    private EpicRegisterStore register(Path ledger, String epicId) {
        return new EpicRegisterStore(ledger, stores.epicLock(epicId), stores.locks());
    }

    private static ChatCoreReading missing(String id) {
        return ChatCoreReading.missing("The epic of %s has no header in its ledger.".formatted(id));
    }
}
