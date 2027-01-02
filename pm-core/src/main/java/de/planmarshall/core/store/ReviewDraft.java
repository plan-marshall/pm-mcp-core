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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;

/**
 * The review draft {@code epics/<epic_id>/review.json} of the per-project machine store (Store Schemas § Review
 * Dispositions): the register under review, the planning role's proposal and the operator's disposition per item, and
 * the draft's last write.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/review-draft.schema.json} in the
 * file's order, with the file's bounds; {@code ReviewDraftSchemaParityTest} holds the record and the file together.
 * The disposition's {@code move_to_watches} carries the watch's {@code trigger}, because a watch cannot be written
 * without one, and its {@code promote} carries the drafted staged row with its section text. The rules bound of the
 * disposition's rewritten rules is {@link #RULES_MAX_LENGTH} (400), distinct from the register item's 512.
 * <p>
 * The draft is also the read-back guard: it holds the one proposed change that waits for the operator's answer
 * ({@link #proposedChange()}), with its item and the proposed disposition. {@link #propose(String, Disposition,
 * Instant)} stores it and raises the revision; {@link #accept(ProposedChange, String, ChatOrigin, Instant)} writes it
 * as the item's disposition, and {@link #discard(ProposedChange, Instant)} and {@link #instructAgain(ProposedChange,
 * Instant)} leave the item unchanged, each removing the proposed change and raising the revision.
 * {@link #acceptRemaining(List, Map, Instant)} accepts the {@code keep} and {@code drop} proposals of the remaining
 * undecided items in one act that must list exactly the undecided items with the proposal shown to the operator, and
 * names the items a {@code promote} or {@code move_to_watches} proposal leaves open.
 * <p>
 * Every decided item carries its own reviewed version, {@link Item#reviewedVersion()}: the version
 * ({@link EpicRegisterItemCodec#version(EpicRegisterItem)}) of the register record the disposition was taken against. A later disposition of another item never changes it, so the
 * commit compares each register item with the version its own disposition reviewed. A disposition the operator accepted
 * in a chat carries the chat and the turn as {@link Item#origin()} (PM-WF-24).
 *
 * @param formatVersion the format version of the document; 1
 * @param revision      the draft's revision, raised by every write; 0 for a draft never written
 * @param register      the register under review
 * @param items          the reviewed items, in their order
 * @param proposedChange the one proposed change waiting for the operator's answer, or {@code null} when none waits
 * @param updatedAt      the draft's last write
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReviewDraft(int formatVersion, long revision, Register register, List<Item> items,
@Nullable ProposedChange proposedChange, Instant updatedAt) {

    /**
     * A draft without a proposed change waiting for the operator.
     *
     * @param formatVersion the format version of the document; 1
     * @param revision      the draft's revision
     * @param register      the register under review
     * @param items         the reviewed items, in their order
     * @param updatedAt     the draft's last write
     */
    public ReviewDraft(int formatVersion, long revision, Register register, List<Item> items, Instant updatedAt) {
        this(formatVersion, revision, register, items, null, updatedAt);
    }

    /** The one format version of the review draft document. */
    public static final int FORMAT_VERSION = 1;

    private static final String MEMBER_ITEM_ID = "itemId";
    private static final String MEMBER_CHANGE = "change";
    private static final String MEMBER_REVIEWED_VERSION = "reviewedVersion";
    private static final String MEMBER_REASON = "reason";
    private static final String MEMBER_STATEMENT = "statement";
    private static final String MEMBER_RULES = "rules";
    private static final String MEMBER_ROW = "row";
    private static final String MEMBER_TRIGGER = "trigger";

    /** The least length of a proposal rationale. */
    public static final int RATIONALE_MIN_LENGTH = 1;

    /** The greatest length of a proposal rationale and of a disposition's reason or statement. */
    public static final int RATIONALE_MAX_LENGTH = 2000;

    /** The greatest length of a disposition's drop reason. */
    public static final int REASON_MAX_LENGTH = 2000;

    /** The greatest length of a disposition's rewritten statement. */
    public static final int STATEMENT_MAX_LENGTH = 2000;

    /** The least length of one rewritten rule. */
    public static final int RULES_MIN_LENGTH = 1;

    /** The greatest length of one rewritten rule; the review draft's 400, not the register item's 512. */
    public static final int RULES_MAX_LENGTH = 400;

    /** The least length of a drafted row's done-when. */
    public static final int DONE_WHEN_MIN_LENGTH = 10;

    /** The greatest length of a drafted row's done-when. */
    public static final int DONE_WHEN_MAX_LENGTH = 300;

    /** The greatest length of a drafted row's section text. */
    public static final int SECTION_MAX_LENGTH = 65536;

    /** The grammar of an item id, the register item's pattern. */
    static final Pattern ITEM_ID = EpicRegisterItem.ITEM_ID;
    private static final Pattern REVIEWED_VERSION = Pattern.compile("sha256:[0-9a-f]{64}");

    /** The grammar of a plan id, the queue row's pattern. */
    static final Pattern PLAN_ID = EpicQueueRow.PLAN_ID;

    /** The grammar of a workstream id, the epic header's pattern. */
    static final Pattern WORKSTREAM_ID = EpicHeader.WORKSTREAM_ID;

    /** The grammar of a section anchor, the epic specification's pattern. */
    static final Pattern SECTION_ANCHOR = EpicSpec.ANCHOR;

    /**
     * @throws IllegalArgumentException if a member is out of its bound or an item id appears twice
     * @throws NullPointerException     if a non-nullable value is {@code null}
     */
    public ReviewDraft {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        if (revision < 0) {
            throw new IllegalArgumentException("'revision' is negative: " + revision);
        }
        Objects.requireNonNull(register, "register");
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        var seen = new HashSet<String>();
        for (var item : items) {
            Objects.requireNonNull(item, "items[]");
            if (!seen.add(item.itemId())) {
                throw new IllegalArgumentException("items holds '%s' twice".formatted(item.itemId()));
            }
            if (register == Register.WATCHES && item.disposition() != null
                    && item.disposition().kind() == Disposition.Kind.MOVE_TO_WATCHES) {
                throw new IllegalArgumentException(
                        "A watches review cannot move an item to the watches: " + item.itemId());
            }
        }
        if (proposedChange != null) {
            var waiting = items.stream().filter(candidate -> candidate.itemId().equals(proposedChange.itemId()))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException(
                    "The proposed change names an item the draft does not hold: "
                            + proposedChange.itemId()));
            if (!Objects.equals(waiting.disposition(), proposedChange.previous())) {
                throw new IllegalArgumentException(
                        "The proposed change's previous disposition is not the item's: " + proposedChange.itemId());
            }
        }
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /**
     * @param itemId an item id
     * @return the item of the draft with this id, if it holds one
     */
    public Optional<Item> item(String itemId) {
        Objects.requireNonNull(itemId, MEMBER_ITEM_ID);
        return items.stream().filter(item -> item.itemId().equals(itemId)).findFirst();
    }

    /**
     * Records the planning role's proposal for one item without touching its disposition.
     *
     * @param itemId   the item
     * @param proposal the proposal
     * @param at       the instant of the write
     * @return the changed draft
     * @throws IllegalArgumentException if the draft holds no such item
     */
    public ReviewDraft withProposal(String itemId, Proposal proposal, Instant at) {
        Objects.requireNonNull(proposal, "proposal");
        return replace(itemId, at, current -> new Item(current.itemId(), proposal, current.disposition(),
                current.reviewedVersion(), current.origin()));
    }

    /**
     * Writes the operator's confirmed disposition for one item, keeping its proposal.
     *
     * @param itemId      the item
     * @param disposition the disposition
     * @param reviewedVersion the version of the register record the disposition was taken against
     * @param origin      the chat and the turn of the proposal the operator accepted, or {@code null} for a
     *                    disposition no chat led to
     * @param at          the instant of the write
     * @return the changed draft
     * @throws IllegalArgumentException if the draft holds no such item
     */
    public ReviewDraft withDisposition(String itemId, Disposition disposition, String reviewedVersion,
            @Nullable ChatOrigin origin, Instant at) {
        Objects.requireNonNull(disposition, "disposition");
        Objects.requireNonNull(reviewedVersion, MEMBER_REVIEWED_VERSION);
        return replace(itemId, at, current -> new Item(current.itemId(), current.proposal(), disposition, reviewedVersion,
                origin));
    }

    /**
     * Stores a model's proposed change waiting for the operator's answer and raises the revision. The proposed change
     * carries the item's current disposition as the old side of the read-back; the items stay unchanged.
     *
     * @param itemId   the item the change applies to
     * @param proposed the model's proposed disposition
     * @param at       the instant of the write
     * @return the changed draft with the proposed change stored
     * @throws IllegalArgumentException if the draft holds no such item
     */
    public ReviewDraft propose(String itemId, Disposition proposed, Instant at) {
        Objects.requireNonNull(proposed, "proposed");
        Objects.requireNonNull(at, "at");
        var current = requireItem(itemId);
        return new ReviewDraft(formatVersion, nextRevision(), register, items,
                new ProposedChange(current.itemId(), current.disposition(), proposed), at);
    }

    /**
     * The operator's accept of a model's proposed change: the item's disposition becomes the proposed one, the
     * proposed change is removed and the revision is raised.
     *
     * @param change     the pending change, which must be the draft's stored one
     * @param reviewedVersion the version of the register record the change was read back against
     * @param origin     the chat and the turn of the proposal, or {@code null} for a change no chat led to
     * @param at         the instant of the write
     * @return the changed draft without a waiting proposed change
     * @throws IllegalArgumentException if no such change waits, or the item is unknown or its disposition changed
     *                                  since the proposal
     */
    public ReviewDraft accept(ProposedChange change, String reviewedVersion, @Nullable ChatOrigin origin, Instant at) {
        Objects.requireNonNull(change, MEMBER_CHANGE);
        Objects.requireNonNull(reviewedVersion, MEMBER_REVIEWED_VERSION);
        Objects.requireNonNull(at, "at");
        requireWaiting(change);
        var current = requireItem(change.itemId());
        if (!Objects.equals(current.disposition(), change.previous())) {
            throw new IllegalArgumentException("The disposition changed since the proposal: " + change.itemId());
        }
        var changed = new ArrayList<Item>();
        for (var item : items) {
            changed.add(item.itemId().equals(current.itemId())
                    ? new Item(item.itemId(), item.proposal(), change.proposed(), reviewedVersion, origin)
                    : item);
        }
        return new ReviewDraft(formatVersion, nextRevision(), register, changed, null, at);
    }

    /**
     * The operator's discard of a model's proposed change: the item stays unchanged, the proposed change is removed
     * and the revision is raised.
     *
     * @param change the pending change, which must be the draft's stored one
     * @param at     the instant of the write
     * @return the changed draft without a waiting proposed change
     * @throws IllegalArgumentException if no such change waits
     */
    public ReviewDraft discard(ProposedChange change, Instant at) {
        Objects.requireNonNull(change, MEMBER_CHANGE);
        Objects.requireNonNull(at, "at");
        requireWaiting(change);
        return new ReviewDraft(formatVersion, nextRevision(), register, items, null, at);
    }

    /**
     * The operator's instruct-again answer to a model's proposal: the proposed change is removed, the item stays
     * unchanged and the revision is raised.
     *
     * @param change the pending change, which must be the draft's stored one
     * @param at     the instant of the write
     * @return the changed draft without a waiting proposed change
     * @throws IllegalArgumentException if no such change waits
     */
    public ReviewDraft instructAgain(ProposedChange change, Instant at) {
        Objects.requireNonNull(change, MEMBER_CHANGE);
        Objects.requireNonNull(at, "at");
        requireWaiting(change);
        return new ReviewDraft(formatVersion, nextRevision(), register, items, null, at);
    }

    private void requireWaiting(ProposedChange change) {
        if (proposedChange == null) {
            throw new IllegalArgumentException("The draft holds no proposed change: " + change.itemId());
        }
        if (!proposedChange.equals(change)) {
            throw new IllegalArgumentException("The proposed change is not the stored one: " + change.itemId());
        }
    }

    /**
     * Accepts the planning proposals of the remaining undecided items in one act that must list exactly those items
     * with the proposal shown to the operator: a {@code keep} proposal becomes a keep disposition and a {@code drop}
     * proposal a drop with its rationale as the reason. An item proposed as {@code promote} or
     * {@code move_to_watches} needs its drafted row or trigger: it stays undecided, and the answer names it. The
     * confirmation binds to the shown proposal content, so a proposal that changed since it was shown refuses the
     * whole act rather than being silently accepted. Where every listed item stays open nothing is decided: the answer
     * holds this draft unchanged and names them all.
     *
     * @param confirmed the items shown to the operator, with their proposals, exactly the undecided items that have a
     *                  proposal, whatever its kind
     * @param reviewed  per accepted item id, the version of the register record shown to the operator
     * @param at        the instant of the write
     * @return the draft with the keep and drop proposals accepted, and the items left open
     * @throws IllegalArgumentException if the list does not name exactly the remaining proposals, a shown proposal
     *                                  differs from the draft's, or an accepted item has no reviewed version
     */
    public Remaining acceptRemaining(List<Item> confirmed, Map<String, String> reviewed, Instant at) {
        Objects.requireNonNull(confirmed, "confirmed");
        Objects.requireNonNull(reviewed, "reviewed");
        Objects.requireNonNull(at, "at");
        var remaining = remainingUndecided();
        if (remaining.isEmpty()) {
            throw new IllegalArgumentException("There are no remaining proposals to accept");
        }
        requireConfirmedItems(confirmed, remaining);
        var changed = new ArrayList<Item>();
        var leftOpen = new ArrayList<String>();
        for (var item : items) {
            var proposal = item.proposal();
            var disposition = proposal == null || !remaining.containsKey(item.itemId()) ? Optional.<Disposition>empty()
                    : fromProposal(proposal);
            if (proposal != null && remaining.containsKey(item.itemId()) && disposition.isEmpty()) {
                leftOpen.add(item.itemId());
            }
            changed.add(disposition.isEmpty() ? item : accepted(item, disposition.get(), reviewed));
        }
        if (leftOpen.size() == remaining.size()) {
            return new Remaining(this, leftOpen);
        }
        return new Remaining(new ReviewDraft(formatVersion, nextRevision(), register, changed,
                proposedChangeAfter(changed), at), leftOpen);
    }

    private static Item accepted(Item item, Disposition disposition, Map<String, String> reviewed) {
        var reviewedVersion = reviewed.get(item.itemId());
        if (reviewedVersion == null) {
            throw new IllegalArgumentException("The confirmed item has no reviewed version: " + item.itemId());
        }
        return new Item(item.itemId(), item.proposal(), disposition, reviewedVersion, null);
    }

    private Map<String, Item> remainingUndecided() {
        var remaining = new LinkedHashMap<String, Item>();
        for (var item : items) {
            if (item.proposal() != null && item.disposition() == null) {
                remaining.put(item.itemId(), item);
            }
        }
        return remaining;
    }

    private static void requireConfirmedItems(List<Item> confirmed, Map<String, Item> remaining) {
        var listed = new HashSet<String>();
        for (var item : confirmed) {
            Objects.requireNonNull(item, "confirmed[]");
            if (!listed.add(item.itemId())) {
                throw new IllegalArgumentException("The list names '%s' twice".formatted(item.itemId()));
            }
            requireConfirmedItem(item, remaining.get(item.itemId()));
        }
        if (!remaining.keySet().equals(listed)) {
            throw new IllegalArgumentException(
                    "The list must name exactly the remaining proposals: " + remaining.keySet());
        }
    }

    private static void requireConfirmedItem(Item item, @Nullable Item current) {
        if (item.disposition() != null) {
            throw new IllegalArgumentException("The confirmed item is already decided: " + item.itemId());
        }
        var shown = item.proposal();
        if (shown == null) {
            throw new IllegalArgumentException("The confirmed item has no proposal: " + item.itemId());
        }
        if (current != null && !current.proposal().equals(shown)) {
            throw new IllegalArgumentException("The proposal changed since it was shown: " + item.itemId());
        }
    }

    private static Optional<Disposition> fromProposal(Proposal proposal) {
        return switch (proposal.kind()) {
            case KEEP -> Optional.of(Disposition.keep());
            case DROP -> Optional.of(Disposition.drop(proposal.rationale()));
            case PROMOTE, MOVE_TO_WATCHES -> Optional.empty();
        };
    }

    private Item requireItem(String itemId) {
        return item(itemId).orElseThrow(() -> new IllegalArgumentException("The draft holds no item: " + itemId));
    }

    private ReviewDraft replace(String itemId, Instant at, UnaryOperator<Item> change) {
        Objects.requireNonNull(itemId, MEMBER_ITEM_ID);
        Objects.requireNonNull(at, "at");
        var current = requireItem(itemId);
        var changed = new ArrayList<Item>();
        for (var item : items) {
            changed.add(item.itemId().equals(current.itemId()) ? change.apply(item) : item);
        }
        return new ReviewDraft(formatVersion, nextRevision(), register, changed,
                proposedChangeAfter(changed), at);
    }

    /** The waiting change survives a change to another item, and is cleared when its own item's disposition moves. */
    private @Nullable ProposedChange proposedChangeAfter(List<Item> changed) {
        if (proposedChange == null) {
            return null;
        }
        for (var item : changed) {
            if (item.itemId().equals(proposedChange.itemId())) {
                return Objects.equals(item.disposition(), proposedChange.previous()) ? proposedChange : null;
            }
        }
        return null;
    }

    private long nextRevision() {
        try {
            return Math.addExact(revision, 1L);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("'revision' cannot advance beyond " + revision, e);
        }
    }

    /**
     * The answer of {@link #acceptRemaining(List, Map, Instant)}: the draft after the act and the items it left open.
     *
     * @param draft    the draft with the keep and drop proposals accepted; the draft before the act, unchanged, where
     *                 every listed item stays open
     * @param leftOpen the ids of the items proposed as {@code promote} or {@code move_to_watches}, which stay
     *                 undecided, in the draft's order
     * @since 0.1
     */
    public record Remaining(ReviewDraft draft, List<String> leftOpen) {

        /** @throws NullPointerException if the draft, the list or an id is {@code null} */
        public Remaining {
            Objects.requireNonNull(draft, "draft");
            leftOpen = List.copyOf(Objects.requireNonNull(leftOpen, "leftOpen"));
        }
    }

    /**
     * A model's proposed change waiting for the operator's read-back: the item, the disposition before the proposal
     * (the old side) and the proposed disposition (the new side).
     *
     * @param itemId   the item
     * @param previous the item's disposition before the proposal, or {@code null} while undecided
     * @param proposed the model's proposed disposition
     * @since 0.1
     */
    public record ProposedChange(String itemId, @Nullable Disposition previous, Disposition proposed) {

        /**
         * @throws NullPointerException     if the item id or proposed disposition is {@code null}
         * @throws IllegalArgumentException if the item id is outside its grammar
         */
        public ProposedChange {
            Objects.requireNonNull(itemId, MEMBER_ITEM_ID);
            if (!ITEM_ID.matcher(itemId).matches()) {
                throw new IllegalArgumentException("'item_id' is not an item id: " + itemId);
            }
            Objects.requireNonNull(proposed, "proposed");
        }
    }

    /**
     * One reviewed item: its id, the planning role's proposal when made and the operator's disposition while decided,
     * with the version of the register item the disposition was taken against and, where the operator accepted it in a
     * chat, the chat and the turn.
     *
     * @param itemId      the register item's id
     * @param proposal    the planning role's proposal, or {@code null} until made
     * @param disposition the operator's disposition, or {@code null} while undecided
     * @param reviewedVersion the item's own reviewed version, the version of the register record the disposition
     *                    was taken against ({@code sha256:} and 64 hex digits); set exactly while the item is decided
     * @param origin      the chat and the turn of the proposal the operator accepted (PM-WF-24); {@code null} for a
     *                    disposition no chat led to and while undecided
     * @since 0.1
     */
    @Builder
    public record Item(String itemId, @Nullable Proposal proposal, @Nullable Disposition disposition,
    @Nullable String reviewedVersion, @Nullable ChatOrigin origin) {

        /**
         * @throws NullPointerException     if the item id is {@code null}
         * @throws IllegalArgumentException if the item id is outside its grammar, the reviewed version is not set
         *                                  exactly while the item is decided, or an undecided item carries an origin
         */
        public Item {
            Objects.requireNonNull(itemId, MEMBER_ITEM_ID);
            if (!ITEM_ID.matcher(itemId).matches()) {
                throw new IllegalArgumentException("'item_id' is not an item id: " + itemId);
            }
            if ((disposition != null) != (reviewedVersion != null)) {
                throw new IllegalArgumentException(
                        "'reviewed_version' is set exactly while the item has a disposition: " + itemId);
            }
            if (reviewedVersion != null && !REVIEWED_VERSION.matcher(reviewedVersion).matches()) {
                throw new IllegalArgumentException("'reviewed_version' is not a record version: " + itemId);
            }
            if (disposition == null && origin != null) {
                throw new IllegalArgumentException("an undecided item carries no 'origin': " + itemId);
            }
        }

        /**
         * @param itemId   the register item's id
         * @param proposal the planning role's proposal, or {@code null} until made
         * @return the item while the operator has not decided it
         */
        public static Item undecided(String itemId, @Nullable Proposal proposal) {
            return new Item(itemId, proposal, null, null, null);
        }
    }

    /**
     * The planning role's proposal for one item: its kind and its rationale.
     *
     * @param kind      the proposed disposition kind
     * @param rationale why the role proposes it, 1 to 2000 characters
     * @since 0.1
     */
    public record Proposal(Kind kind, String rationale) {

        /**
         * @throws NullPointerException     if the kind or rationale is {@code null}
         * @throws IllegalArgumentException if the rationale is outside its bound
         */
        public Proposal {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(rationale, "rationale");
            var length = rationale.codePointCount(0, rationale.length());
            if (length < RATIONALE_MIN_LENGTH || length > RATIONALE_MAX_LENGTH) {
                throw new IllegalArgumentException("a rationale is %d to %d characters: %d".formatted(
                        RATIONALE_MIN_LENGTH, RATIONALE_MAX_LENGTH, length));
            }
        }

        /**
         * The kinds of a planning role's proposal (Store Schemas § Review Dispositions, {@code proposal.kind}).
         *
         * @since 0.1
         */
        public enum Kind {
            /** Keep the item in its register. */
            KEEP("keep"),
            /** Drop the item. */
            DROP("drop"),
            /** Promote the item to a staged plan. */
            PROMOTE("promote"),
            /** Move a finding to the watches. */
            MOVE_TO_WATCHES("move_to_watches");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the schema file and the document */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName a value of the schema file
             * @return the kind; empty for an undeclared value
             */
            public static Optional<Kind> of(String wireName) {
                Objects.requireNonNull(wireName, "wireName");
                return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * The operator's disposition of one item (Store Schemas § Review Dispositions, {@code disposition}): its kind and
     * the members that kind carries; the members of the other kinds are absent.
     *
     * @param kind      the disposition kind
     * @param reason    the drop reason; set exactly for {@code drop}
     * @param statement the rewritten statement; set exactly for {@code edit}
     * @param rules     the rewritten rules; set exactly for {@code edit}
     * @param row       the drafted staged row; set exactly for {@code promote}
     * @param trigger   the watch's trigger; set exactly for {@code move_to_watches}
     * @since 0.1
     */
    @Builder
    public record Disposition(Kind kind, @Nullable String reason, @Nullable String statement,
    @Nullable List<String> rules, @Nullable DraftedRow row, @Nullable Trigger trigger) {

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if a member is out of its bound or set for the wrong kind
         */
        public Disposition {
            Objects.requireNonNull(kind, "kind");
            if (reason != null) {
                requireLength(reason, REASON_MAX_LENGTH, MEMBER_REASON);
            }
            if (statement != null) {
                requireLength(statement, STATEMENT_MAX_LENGTH, MEMBER_STATEMENT);
            }
            if (rules != null) {
                rules = List.copyOf(rules);
                for (var rule : rules) {
                    requireLength(rule, RULES_MAX_LENGTH, "rules[]");
                }
            }
            switch (kind) {
                case KEEP -> requireAbsent(reason, MEMBER_REASON, statement, MEMBER_STATEMENT, rules, MEMBER_RULES, row, MEMBER_ROW,
                        trigger, MEMBER_TRIGGER);
                case DROP -> {
                    if (reason == null) {
                        throw new IllegalArgumentException("A drop disposition carries a reason");
                    }
                    requireAbsent(statement, MEMBER_STATEMENT, rules, MEMBER_RULES, row, MEMBER_ROW, trigger, MEMBER_TRIGGER);
                }
                case EDIT -> {
                    if (statement == null || rules == null) {
                        throw new IllegalArgumentException("An edit disposition carries statement and rules");
                    }
                    requireAbsent(reason, MEMBER_REASON, row, MEMBER_ROW, trigger, MEMBER_TRIGGER);
                }
                case PROMOTE -> {
                    if (row == null) {
                        throw new IllegalArgumentException("A promote disposition carries its drafted row");
                    }
                    requireAbsent(reason, MEMBER_REASON, statement, MEMBER_STATEMENT, rules, MEMBER_RULES, trigger, MEMBER_TRIGGER);
                }
                case MOVE_TO_WATCHES -> {
                    if (trigger == null) {
                        throw new IllegalArgumentException("A move_to_watches disposition carries its trigger");
                    }
                    requireAbsent(reason, MEMBER_REASON, statement, MEMBER_STATEMENT, rules, MEMBER_RULES, row, MEMBER_ROW);
                }
            }
        }

        /** @return a disposition that keeps the item in its register */
        public static Disposition keep() {
            return builder().kind(Kind.KEEP).build();
        }

        /**
         * @param reason why the item is dropped
         * @return a disposition that drops the item with its reason
         */
        public static Disposition drop(String reason) {
            return builder().kind(Kind.DROP).reason(reason).build();
        }

        /**
         * @param row the drafted staged row
         * @return a disposition that promotes the item to the staged row
         */
        public static Disposition promote(DraftedRow row) {
            return builder().kind(Kind.PROMOTE).row(row).build();
        }

        /**
         * @param statement the rewritten statement
         * @param rules     the rewritten rules
         * @return a disposition that rewrites the item's statement and rules
         */
        public static Disposition edit(String statement, List<String> rules) {
            return builder().kind(Kind.EDIT).statement(statement).rules(rules).build();
        }

        /**
         * @param trigger the watch's trigger
         * @return a disposition that moves the item to the watches
         */
        public static Disposition moveToWatches(Trigger trigger) {
            return builder().kind(Kind.MOVE_TO_WATCHES).trigger(trigger).build();
        }

        private static void requireLength(String value, int max, String name) {
            var length = value.codePointCount(0, value.length());
            if (length < 1 || length > max) {
                throw new IllegalArgumentException("a %s is 1 to %d characters: %d".formatted(name, max, length));
            }
        }

        private static void requireAbsent(@Nullable Object firstValue, String first, @Nullable Object secondValue,
                String second, @Nullable Object thirdValue, String third, @Nullable Object fourthValue,
                String fourth, @Nullable Object fifthValue, String fifth) {
            requireAbsent(List.of(new Presence(firstValue, first), new Presence(secondValue, second),
                    new Presence(thirdValue, third), new Presence(fourthValue, fourth),
                    new Presence(fifthValue, fifth)));
        }

        private static void requireAbsent(@Nullable Object firstValue, String first, @Nullable Object secondValue,
                String second, @Nullable Object thirdValue, String third, @Nullable Object fourthValue,
                String fourth) {
            requireAbsent(List.of(new Presence(firstValue, first), new Presence(secondValue, second),
                    new Presence(thirdValue, third), new Presence(fourthValue, fourth)));
        }

        private static void requireAbsent(@Nullable Object firstValue, String first, @Nullable Object secondValue,
                String second, @Nullable Object thirdValue, String third) {
            requireAbsent(List.of(new Presence(firstValue, first), new Presence(secondValue, second),
                    new Presence(thirdValue, third)));
        }

        private static void requireAbsent(List<Presence> presences) {
            for (var presence : presences) {
                if (presence.value() != null) {
                    throw new IllegalArgumentException("The member '%s' is set for the wrong kind".formatted(
                            presence.name()));
                }
            }
        }

        private record Presence(@Nullable Object value, String name) {
        }

        /**
         * The kinds of an operator's disposition (Store Schemas § Review Dispositions, {@code disposition.kind}).
         *
         * @since 0.1
         */
        public enum Kind {
            /** Keep the item in its register. */
            KEEP("keep"),
            /** Drop the item with its reason. */
            DROP("drop"),
            /** Promote the item to its drafted staged row. */
            PROMOTE("promote"),
            /** Rewrite the item's statement and rules. */
            EDIT("edit"),
            /** Move a finding to the watches. */
            MOVE_TO_WATCHES("move_to_watches");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the schema file and the document */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName a value of the schema file
             * @return the kind; empty for an undeclared value
             */
            public static Optional<Kind> of(String wireName) {
                Objects.requireNonNull(wireName, "wireName");
                return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * The staged row drafted for a promoted item: of the shape of a decomposition draft row, with its section text.
     *
     * @param planId          the row's identity and the name of its queue file
     * @param workstreamId    the workstream the row belongs to; {@code null} while none
     * @param prerequisites   the plan ids the row waits for, unique
     * @param declaredSurface the row's expected surface
     * @param specSection     the anchor of the row's section in {@code spec.md}
     * @param doneWhen        the row's observable completion criterion, 10 to 300 characters
     * @param sectionText     the text of the row's section, 1 to 65536 characters
     * @since 0.1
     */
    @Builder
    public record DraftedRow(String planId, @Nullable String workstreamId, List<String> prerequisites,
    DeclaredSurface declaredSurface, String specSection, String doneWhen, String sectionText) {

        /**
         * @throws IllegalArgumentException if a member is out of its bound
         * @throws NullPointerException     if a non-nullable value is {@code null}
         */
        public DraftedRow {
            Objects.requireNonNull(planId, "planId");
            if (!PLAN_ID.matcher(planId).matches()) {
                throw new IllegalArgumentException("'plan_id' is not a plan id: " + planId);
            }
            if (workstreamId != null && !WORKSTREAM_ID.matcher(workstreamId).matches()) {
                throw new IllegalArgumentException("'workstream_id' is not a workstream id: " + workstreamId);
            }
            prerequisites = List.copyOf(Objects.requireNonNull(prerequisites, "prerequisites"));
            var seen = new HashSet<String>();
            for (var prerequisite : prerequisites) {
                Objects.requireNonNull(prerequisite, "prerequisites[]");
                if (!PLAN_ID.matcher(prerequisite).matches()) {
                    throw new IllegalArgumentException("'%s' is not a plan id".formatted(prerequisite));
                }
                if (!seen.add(prerequisite)) {
                    throw new IllegalArgumentException("prerequisites holds '%s' twice".formatted(prerequisite));
                }
            }
            Objects.requireNonNull(declaredSurface, "declaredSurface");
            Objects.requireNonNull(specSection, "specSection");
            if (!SECTION_ANCHOR.matcher(specSection).matches()) {
                throw new IllegalArgumentException("'spec_section' is not an anchor: " + specSection);
            }
            requireLength(Objects.requireNonNull(doneWhen, "doneWhen"), DONE_WHEN_MIN_LENGTH,
                    DONE_WHEN_MAX_LENGTH, "done_when");
            requireLength(Objects.requireNonNull(sectionText, "sectionText"), 1, SECTION_MAX_LENGTH, "section_text");
        }

        private static void requireLength(String value, int min, int max, String name) {
            var length = value.codePointCount(0, value.length());
            if (length < min || length > max) {
                throw new IllegalArgumentException("a %s is %d to %d characters: %d".formatted(name, min, max, length));
            }
        }
    }
}
