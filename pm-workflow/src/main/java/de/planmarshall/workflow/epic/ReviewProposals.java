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
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.ReviewDraft.Item;
import de.planmarshall.core.store.ReviewDraft.Proposal;
import de.planmarshall.core.store.ReviewDraftStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.text.LedgerTextCheck;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * The planning role's proposals that open the review of a register (Model Work § The Review; PM-WF-15): the guard of
 * {@code review.open}, which tells whether an {@code open} item of the register has no proposal in the review's draft,
 * and the submit of the role {@code decompose}, which writes one proposal per item into the draft.
 * <p>
 * A submit writes proposals and never a disposition: a disposition stays the operator's, taken through the read-back
 * guard of {@link ReviewDraft}. The whole submit is checked before the draft is written, under the epic lock and in one
 * scope transaction of {@link ReviewDraftStore}; a refusal names its item and writes nothing. An item the role sent no
 * proposal for, and every item after an {@code infeasible} or {@code lost} job, stays without one: the review goes on,
 * {@link #withoutProposal} names those items, and the operator decides them as before.
 *
 * @since 0.1
 */
public final class ReviewProposals {

    /** The refusal of a proposal for an item the register does not hold. */
    public static final String UNKNOWN_ITEM = "unknown_item";

    /** The refusal of a proposal for an item of the other register. */
    public static final String ITEM_NOT_IN_REGISTER = "item_not_in_register";

    /** The refusal of a proposal for an item that is not {@code open}. */
    public static final String ITEM_NOT_OPEN = "item_not_open";

    /** The refusal of a second proposal for one item, in the submit or beside the one the draft holds. */
    public static final String DUPLICATE_PROPOSAL = "duplicate_proposal";

    /** The refusal of a kind the reviewed register does not allow: {@code move_to_watches} in a watches review. */
    public static final String DISPOSITION_NOT_ALLOWED = "disposition_not_allowed";

    /** The refusal of a kind that is none of {@code keep}, {@code drop}, {@code promote}, {@code move_to_watches}. */
    public static final String INVALID_KIND = "invalid_kind";

    /** The refusal of a rationale outside its bound of 1 to 2000 characters. */
    public static final String INVALID_RATIONALE = "invalid_rationale";

    /** The refusal of a submit while the draft reviews the other register. */
    public static final String OTHER_REGISTER_UNDER_REVIEW = "other_register_under_review";

    private static final String FIELD_RATIONALE = "proposals.rationale";

    private final LockKey epicLock;
    private final LockManager lockManager;
    private final Clock clock;
    private final @Nullable String machineTerminalReason;
    private final boolean projectReleased;
    private final EpicHeaderStore headers;
    private final EpicRegisterStore registerStore;
    private final ReviewDraftStore drafts;

    /**
     * @param ledgerDirectory       the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicScope             the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager           the lock manager of the runtime
     * @param auditSink             where the audit records of the draft's write are handed over
     * @param clock                 the clock of the draft's write
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @throws IllegalArgumentException if the scope is not an epic scope
     */
    public ReviewProposals(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager, AuditSink auditSink,
            Clock clock, @Nullable String machineTerminalReason, boolean projectReleased) {
        var ledger = Objects.requireNonNull(ledgerDirectory, "ledgerDirectory").toAbsolutePath().normalize();
        Objects.requireNonNull(epicScope, "epicScope");
        if (epicScope.type() != JournalScopeType.EPIC) {
            throw new IllegalArgumentException(
                    "The review proposals are guarded by an epic scope: " + epicScope.pathBase());
        }
        this.epicLock = epicScope.lockKey();
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.machineTerminalReason = machineTerminalReason;
        this.projectReleased = projectReleased;
        this.headers = new EpicHeaderStore(ledger, epicLock, lockManager);
        this.registerStore = new EpicRegisterStore(ledger, epicLock, lockManager);
        this.drafts = new ReviewDraftStore(epicScope, lockManager, Objects.requireNonNull(auditSink, "auditSink"),
                clock);
    }

    /**
     * The {@code open} items of the reviewed register that have no proposal in the review's draft, in the register's
     * order. An item the draft does not hold has none.
     *
     * @param items    the current records of the epic's registers
     * @param register the register under review
     * @param draft    the review's draft, or {@code null} while none is stored
     * @return the ids of the open items without a proposal
     */
    public static List<String> withoutProposal(List<EpicRegisterItem> items, Register register,
            @Nullable ReviewDraft draft) {
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(register, "register");
        var missing = new ArrayList<String>();
        for (var item : items) {
            if (item.register() == register && item.state() == State.OPEN && !proposed(draft, item.itemId())) {
                missing.add(item.itemId());
            }
        }
        return List.copyOf(missing);
    }

    /**
     * The guard of {@code review.open}: whether the planning role is asked for proposals before the operator's turn.
     *
     * @param items    the current records of the epic's registers
     * @param register the register under review
     * @param draft    the review's draft, or {@code null} while none is stored
     * @return whether an {@code open} item of the register has no proposal in the draft
     */
    public static boolean proposalMissing(List<EpicRegisterItem> items, Register register,
            @Nullable ReviewDraft draft) {
        return !withoutProposal(items, register, draft).isEmpty();
    }

    private static boolean proposed(@Nullable ReviewDraft draft, String itemId) {
        return draft != null
                && draft.item(itemId).map(item -> item.proposal() != null).orElse(false);
    }

    /**
     * Takes the submit of the role {@code decompose}: per item one of {@code keep}, {@code drop}, {@code promote} and
     * {@code move_to_watches} with its rationale. The proposals are written into the draft in one transaction under
     * the epic lock; a draft that does not exist yet is created with every open item of the register, and an open item
     * the stored draft does not hold yet is added to it. No disposition is written or changed.
     *
     * @param register  the register under review
     * @param proposals the role's proposals, one per item
     * @return the written draft, or the refusal naming the item; a refused submit writes nothing
     * @throws StoreRefusal if the epic header or the stored draft cannot be read
     */
    public Result submit(Register register, List<Submitted> proposals) {
        Objects.requireNonNull(register, "register");
        var submitted = List.copyOf(Objects.requireNonNull(proposals, "proposals"));
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            drafts.recover(transaction);
            var header = headers.read().orElseThrow(() -> StoreRefusal.absent(headers.store(),
                    EpicHeader.FORMAT_VERSION));
            var refusal = ReviewCommit.reviewRefusal(header, machineTerminalReason, projectReleased);
            if (refusal.isPresent()) {
                var detail = PlanActRefusal.PROJECT_RELEASED.wireName().equals(refusal.get())
                        ? "the project is released" : "the epic has ended";
                return new Refused(refusal.get(), null, detail);
            }
            var stored = drafts.read().orElse(null);
            if (stored != null && stored.register() != register) {
                return new Refused(OTHER_REGISTER_UNDER_REVIEW, null,
                        "the draft reviews the " + stored.register().wireName());
            }
            var items = registerStore.current().items();
            var checked = check(register, submitted, items, stored);
            var rejected = checked.refusal();
            if (rejected != null) {
                return rejected;
            }
            if (checked.accepted().isEmpty()) {
                return new Accepted(stored);
            }
            var draft = write(register, items, stored, checked.accepted());
            var written = drafts.write(draft, stored == null ? drafts.currentRevision() : stored.revision());
            return new Accepted(written);
        }
    }

    private static Checked check(Register register, List<Submitted> submitted, List<EpicRegisterItem> items,
            @Nullable ReviewDraft stored) {
        var accepted = new LinkedHashMap<String, Proposal>();
        var seen = new HashSet<String>();
        for (var proposal : submitted) {
            var itemId = proposal.itemId();
            if (!seen.add(itemId)) {
                return Checked.refused(DUPLICATE_PROPOSAL, itemId, "the submit names the item twice");
            }
            var refusal = itemRefusal(register, proposal, items, stored);
            if (refusal.isPresent()) {
                return new Checked(accepted, refusal.get());
            }
            var kind = Proposal.Kind.of(proposal.kind());
            if (kind.isEmpty()) {
                return Checked.refused(INVALID_KIND, itemId, proposal.kind());
            }
            if (kind.get() == Proposal.Kind.MOVE_TO_WATCHES && register == Register.WATCHES) {
                return Checked.refused(DISPOSITION_NOT_ALLOWED, itemId,
                        "a watches review cannot move an item to the watches");
            }
            var length = proposal.rationale().codePointCount(0, proposal.rationale().length());
            if (length < ReviewDraft.RATIONALE_MIN_LENGTH || length > ReviewDraft.RATIONALE_MAX_LENGTH) {
                return Checked.refused(INVALID_RATIONALE, itemId, "a rationale is %d to %d characters: %d".formatted(
                        ReviewDraft.RATIONALE_MIN_LENGTH, ReviewDraft.RATIONALE_MAX_LENGTH, length));
            }
            var hidden = LedgerTextCheck.check(FIELD_RATIONALE, proposal.rationale());
            if (hidden.isPresent()) {
                return Checked.refused(hidden.get().code(), itemId, hidden.get().detail());
            }
            accepted.put(itemId, new Proposal(kind.get(), proposal.rationale()));
        }
        return new Checked(accepted, null);
    }

    private static Optional<Refused> itemRefusal(Register register, Submitted proposal, List<EpicRegisterItem> items,
            @Nullable ReviewDraft stored) {
        var itemId = proposal.itemId();
        var current = items.stream().filter(item -> item.itemId().equals(itemId)).findFirst();
        if (current.isEmpty()) {
            return Optional.of(new Refused(UNKNOWN_ITEM, itemId, "the register holds no such item"));
        }
        if (current.get().register() != register) {
            return Optional.of(new Refused(ITEM_NOT_IN_REGISTER, itemId,
                    "the item is in the " + current.get().register().wireName()));
        }
        if (current.get().state() != State.OPEN) {
            return Optional.of(new Refused(ITEM_NOT_OPEN, itemId,
                    "the item is " + current.get().state().wireName()));
        }
        if (proposed(stored, itemId)) {
            return Optional.of(new Refused(DUPLICATE_PROPOSAL, itemId, "the draft holds a proposal for the item"));
        }
        return Optional.empty();
    }

    private ReviewDraft write(Register register, List<EpicRegisterItem> items, @Nullable ReviewDraft stored,
            LinkedHashMap<String, Proposal> accepted) {
        var now = clock.instant();
        var draftItems = new ArrayList<Item>();
        var held = new HashSet<String>();
        if (stored != null) {
            for (var item : stored.items()) {
                held.add(item.itemId());
                var proposal = accepted.get(item.itemId());
                draftItems.add(proposal == null ? item
                        : new Item(item.itemId(), proposal, item.disposition(), item.reviewedVersion(),
                        item.origin()));
            }
        }
        for (var item : items) {
            if (item.register() == register && item.state() == State.OPEN && held.add(item.itemId())) {
                draftItems.add(Item.undecided(item.itemId(), accepted.get(item.itemId())));
            }
        }
        return new ReviewDraft(ReviewDraft.FORMAT_VERSION, stored == null ? 1L : stored.revision() + 1L, register,
                draftItems, stored == null ? null : stored.proposedChange(), now);
    }

    private record Checked(LinkedHashMap<String, Proposal> accepted, @Nullable Refused refusal) {

        static Checked refused(String code, String itemId, String reason) {
            return new Checked(new LinkedHashMap<>(), new Refused(code, itemId, reason));
        }
    }

    /**
     * One proposal of the submit, as the role sent it.
     *
     * @param itemId    the register item
     * @param kind      the proposed kind in its wire name: {@code keep}, {@code drop}, {@code promote} or
     *                  {@code move_to_watches}
     * @param rationale why the role proposes it, 1 to 2000 characters
     * @since 0.1
     */
    public record Submitted(String itemId, String kind, String rationale) {

        /** @throws NullPointerException if a value is {@code null} */
        public Submitted {
            Objects.requireNonNull(itemId, "itemId");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(rationale, "rationale");
        }
    }

    /**
     * The outcome of a submit.
     *
     * @since 0.1
     */
    public sealed interface Result permits Accepted, Refused {
    }

    /**
     * The submit was accepted.
     *
     * @param draft the draft as it is stored after the submit; {@code null} where an empty submit met no stored draft
     * @since 0.1
     */
    public record Accepted(@Nullable ReviewDraft draft) implements Result {
    }

    /**
     * The submit was refused, and nothing was written.
     *
     * @param code   the refusal code
     * @param itemId the item the refusal names; {@code null} for a refusal of the whole review
     * @param reason the detail of the refusal
     * @since 0.1
     */
    public record Refused(String code, @Nullable String itemId, String reason) implements Result {

        /** @throws NullPointerException if the code or the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(reason, "reason");
        }
    }
}
