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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.LockLevel;
import de.planmarshall.core.text.LedgerTextCheck;

/**
 * The semantics of an epic's findings and watches registers over {@link EpicRegisterStore} (Model Work § An Epic's
 * Findings and Watches): validates and applies the epic tasks' repeatable {@code submit:register_item}, the state moves
 * ({@code open}, {@code kept}, {@code dropped} with its reason, {@code promoted} with its row, and a move between the
 * two registers as a new record with the other register), the re-check of a watch whose trigger fired and the
 * watch-trigger check that answers whether the {@code watch_fired} outcome of {@code epic.next-work} holds.
 * <p>
 * Only the epic's tasks and the review write the registers; the store refuses a lock that is not the epic's, so a
 * register record written by a plan's scope is refused. The class also offers the epic's new open findings — the open
 * findings whose updating record is newer than the last committed disposition — through the {@link NeedsOperatorSource}
 * port for the kind {@code findings}.
 *
 * @since 0.1
 */
public final class EpicRegisters implements NeedsOperatorSource {

    /** The least length of a submitted statement. */
    public static final int STATEMENT_MIN_LENGTH = 10;

    /** The greatest length of a submitted statement; the register item's bound. */
    public static final int STATEMENT_MAX_LENGTH = EpicRegisterItem.STATEMENT_MAX_LENGTH;

    /** The greatest length of one rule; the register item's bound. */
    public static final int RULE_MAX_LENGTH = EpicRegisterItem.RULE_MAX_LENGTH;

    /** The refusal code of a submit or a transition with invalid arguments. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The detail code of a statement outside its bound. */
    public static final String STATEMENT_BOUND = "statement_bound";

    /** The detail code of a rule outside its bound. */
    public static final String RULE_BOUND = "rule_bound";

    /** The detail code of a watch submitted without a trigger. */
    public static final String TRIGGER_REQUIRED = "trigger_required";

    /** The detail code of a finding submitted with a trigger. */
    public static final String TRIGGER_FORBIDDEN = "trigger_forbidden";

    /** The detail code of a free text carrying a hidden character. */
    public static final String HIDDEN_CHARACTERS = "hidden_characters";

    /** The detail code of a transition naming no known item. */
    public static final String UNKNOWN_ITEM = "unknown_item";

    /** The detail code of a drop with no reason or one outside its bound. */
    public static final String REASON_BOUND = "drop_reason_bound";

    /** The detail code of a promotion naming no valid plan id. */
    public static final String PLAN_ID_INVALID = "invalid_plan_id";

    /** The detail code of a re-check of an item that is no watch. */
    public static final String NOT_A_WATCH = "not_a_watch";

    /** The detail code of a re-check of a closed or promoted watch. */
    public static final String WATCH_NOT_ACTIVE = "watch_not_active";

    private static final String ITEM_ID_ARGUMENT = "itemId";
    private static final String AT_ARGUMENT = "at";
    private static final String AUDIT_SINK_ARGUMENT = "auditSink";
    @SuppressWarnings("java:S1075") // the local API's epic route prefix is the specification contract
    private static final String EPIC_REGISTER_PATH = "/api/v1/epics/";

    private static final Kind OWNED_KIND = Kind.FINDINGS;

    /** The grammar of a plan id, the queue row's pattern. */
    private static final Pattern PLAN_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    private final EpicRegisterStore store;
    private final String epicId;
    private final LockManager lockManager;
    private final LockKey epicLock;
    private final @Nullable ChatOrigin dispositionOrigin;

    /**
     * @param store       the epic's register store
     * @param epicId      the epic, in the epic-id grammar
     * @param lockManager the lock manager of the runtime; every transition holds the epic lock across its read and
     *                    its append
     * @param epicLock    the epic's lock key
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the epic id is outside its grammar, the key is not an epic lock, or the
     *                                  key belongs to another epic
     */
    public EpicRegisters(EpicRegisterStore store, String epicId, LockManager lockManager, LockKey epicLock) {
        this(store, epicId, lockManager, epicLock, null);
    }

    private EpicRegisters(EpicRegisterStore store, String epicId, LockManager lockManager, LockKey epicLock,
            @Nullable ChatOrigin dispositionOrigin) {
        this.dispositionOrigin = dispositionOrigin;
        this.store = Objects.requireNonNull(store, "store");
        this.epicId = Objects.requireNonNull(epicId, "epicId");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.epicLock = Objects.requireNonNull(epicLock, "epicLock");
        if (!EpicPopulation.EPIC_ID.matcher(epicId).matches()) {
            throw new IllegalArgumentException("'epic_id' is not an identifier: " + epicId);
        }
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException("The registers are guarded by the epic lock: " + epicLock.lockFile());
        }
        if (!epicLock.id().equals(epicId)) {
            throw new IllegalArgumentException("The epic lock belongs to another epic: " + epicLock.id());
        }
    }

    /**
     * The registers as a disposition from a chat writes them (PM-WF-24): every record a transition of the returned
     * view writes carries the origin as its {@code disposition_origin}. A transition of the registers themselves writes
     * none, so a later disposition no chat led to never keeps an earlier one's origin.
     *
     * @param origin the chat and the turn of the proposal the operator accepted, or {@code null} for none
     * @return the view whose transitions record the origin
     */
    public EpicRegisters dispositionsFrom(@Nullable ChatOrigin origin) {
        return new EpicRegisters(store, epicId, lockManager, epicLock, origin);
    }

    /**
     * The inputs of the repeatable {@code submit:register_item}.
     *
     * @param register  the register the item is kept in
     * @param statement the item's statement, 10 to 2000 characters
     * @param rules     the rules the item bears on, each 1 to 512 characters
     * @param origin    what opened the item
     * @param trigger   the watch's trigger; {@code null} for a finding and set for a watch
     * @since 0.1
     */
    @Builder
    public record Submit(Register register, String statement, List<String> rules, Origin origin,
    @Nullable Trigger trigger) {

        /**
         * @throws NullPointerException if a non-nullable value is {@code null}
         */
        public Submit {
            Objects.requireNonNull(register, "register");
            Objects.requireNonNull(statement, "statement");
            rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
            Objects.requireNonNull(origin, "origin");
        }
    }

    /**
     * The outcome of a submit or a state move.
     *
     * @since 0.1
     */
    public sealed interface Result permits Accepted, Refused {
    }

    /**
     * The write was applied.
     *
     * @param item the item as it was written
     * @since 0.1
     */
    public record Accepted(EpicRegisterItem item) implements Result {

        /** @throws NullPointerException if the item is {@code null} */
        public Accepted {
            Objects.requireNonNull(item, "item");
        }
    }

    /**
     * The submitted value or the move was refused, and nothing was written.
     *
     * @param code           the refusal code
     * @param reason         the detail code or the joined detail
     * @param characterClass the hidden-character class, or {@code null} for other refusals
     * @since 0.1
     */
    public record Refused(String code, String reason, @Nullable String characterClass) implements Result {

        /** @throws NullPointerException if the code or reason is {@code null} */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Validates and applies {@code submit:register_item}: the statement is 10 to 2000 characters, every rule 1 to 512,
     * a watch has its trigger and a finding has none; the store allocates the item id and opens the item in the state
     * {@code open}.
     *
     * @param submit    the submit inputs
     * @param at        when the item was opened
     * @param auditSink where the record of a tail repair is handed over
     * @return the opened item or the refusal
     */
    @SuppressWarnings("java:S3776") // the submit validates its fields and trigger rule in specification order
    public Result submit(Submit submit, Instant at, AuditSink auditSink) {
        Objects.requireNonNull(submit, "submit");
        Objects.requireNonNull(at, AT_ARGUMENT);
        Objects.requireNonNull(auditSink, AUDIT_SINK_ARGUMENT);
        var statementLength = submit.statement().codePointCount(0, submit.statement().length());
        if (statementLength < STATEMENT_MIN_LENGTH || statementLength > STATEMENT_MAX_LENGTH) {
            return refused(STATEMENT_BOUND);
        }
        for (var rule : submit.rules()) {
            var ruleLength = rule.codePointCount(0, rule.length());
            if (ruleLength < 1 || ruleLength > RULE_MAX_LENGTH) {
                return refused(RULE_BOUND);
            }
        }
        if (submit.register() == Register.WATCHES && submit.trigger() == null) {
            return refused(TRIGGER_REQUIRED);
        }
        if (submit.register() == Register.FINDINGS && submit.trigger() != null) {
            return refused(TRIGGER_FORBIDDEN);
        }
        var hidden = hiddenRefusal(submit.statement());
        if (hidden.isPresent()) {
            return hidden.get();
        }
        for (var rule : submit.rules()) {
            hidden = hiddenRefusal(rule);
            if (hidden.isPresent()) {
                return hidden.get();
            }
        }
        if (submit.trigger() != null) {
            for (var path : submit.trigger().paths()) {
                hidden = hiddenRefusal(path);
                if (hidden.isPresent()) {
                    return hidden.get();
                }
            }
        }
        var item = store.open(submit.register(), submit.statement(), submit.rules(), submit.origin(),
                submit.trigger(), at, auditSink);
        return new Accepted(item);
    }

    /**
     * Keeps an item in its current register (a finding as a finding, a watch as a watch) in the state {@code kept}.
     *
     * @param itemId    the item
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written item or the refusal
     */
    public Result keep(String itemId, Instant at, AuditSink auditSink) {
        return change(itemId, at, auditSink, current -> copyOf(current).state(State.KEPT).dropReason(null)
                .promotedTo(null).updatedAt(at).build());
    }

    /**
     * Moves an item to the watches as a new record of the other register in the state {@code kept}; the trigger is
     * required because a watch carries one.
     *
     * @param itemId    the item
     * @param trigger   the watch's trigger
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written item or the refusal
     */
    public Result moveToWatches(String itemId, Trigger trigger, Instant at, AuditSink auditSink) {
        Objects.requireNonNull(trigger, "trigger");
        for (var path : trigger.paths()) {
            var hidden = hiddenRefusal(path);
            if (hidden.isPresent()) {
                return hidden.get();
            }
        }
        return change(itemId, at, auditSink, current -> copyOf(current).register(Register.WATCHES)
                .trigger(trigger).state(State.KEPT).dropReason(null).promotedTo(null).updatedAt(at).build());
    }

    /**
     * Moves a watch to the findings as a new record of the other register in the state {@code kept}; a finding carries
     * no trigger.
     *
     * @param itemId    the item
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written item or the refusal
     */
    public Result moveToFindings(String itemId, Instant at, AuditSink auditSink) {
        return change(itemId, at, auditSink, current -> copyOf(current).register(Register.FINDINGS)
                .trigger(null).state(State.KEPT).dropReason(null).promotedTo(null).updatedAt(at).build());
    }

    /**
     * Drops an item with its reason: the state is {@code dropped} and the reason is kept on the record. A watch keeps
     * its trigger, because a watch is a watch in every state.
     *
     * @param itemId    the item
     * @param reason    the reason, 1 to 2000 characters
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written item or the refusal
     */
    public Result drop(String itemId, @Nullable String reason, Instant at, AuditSink auditSink) {
        if (reason == null) {
            return refused(REASON_BOUND);
        }
        var length = reason.codePointCount(0, reason.length());
        if (length < 1 || length > EpicRegisterItem.DROP_REASON_MAX_LENGTH) {
            return refused(REASON_BOUND);
        }
        var hidden = hiddenRefusal(reason);
        if (hidden.isPresent()) {
            return hidden.get();
        }
        return change(itemId, at, auditSink, current -> copyOf(current).state(State.DROPPED)
                .dropReason(reason).promotedTo(null).updatedAt(at).build());
    }

    /**
     * Promotes an item with the plan id of the row it became: the state is {@code promoted} and the row is named in
     * {@code promoted_to}.
     *
     * @param itemId    the item
     * @param planId    the plan id of the staged row
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written item or the refusal
     */
    public Result promote(String itemId, String planId, Instant at, AuditSink auditSink) {
        Objects.requireNonNull(planId, "planId");
        if (!PLAN_ID.matcher(planId).matches()) {
            return refused(PLAN_ID_INVALID);
        }
        return change(itemId, at, auditSink, current -> copyOf(current).state(State.PROMOTED)
                .promotedTo(planId).dropReason(null).updatedAt(at).build());
    }

    /**
     * Applies an {@code edit} disposition: the item's statement and rules are rewritten and the item is kept in its
     * register.
     *
     * @param itemId    the item
     * @param statement the rewritten statement, 1 to 2000 characters
     * @param rules     the rewritten rules, each 1 to 512 characters
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written item or the refusal
     */
    public Result edit(String itemId, String statement, List<String> rules, Instant at, AuditSink auditSink) {
        Objects.requireNonNull(statement, "statement");
        Objects.requireNonNull(rules, "rules");
        var statementLength = statement.codePointCount(0, statement.length());
        if (statementLength < 1 || statementLength > STATEMENT_MAX_LENGTH) {
            return refused(STATEMENT_BOUND);
        }
        for (var rule : rules) {
            if (rule == null) {
                return refused(RULE_BOUND);
            }
            var ruleLength = rule.codePointCount(0, rule.length());
            if (ruleLength < 1 || ruleLength > RULE_MAX_LENGTH) {
                return refused(RULE_BOUND);
            }
        }
        var hidden = hiddenRefusal(statement);
        if (hidden.isPresent()) {
            return hidden.get();
        }
        for (var rule : rules) {
            hidden = hiddenRefusal(rule);
            if (hidden.isPresent()) {
                return hidden.get();
            }
        }
        var copiedRules = List.copyOf(rules);
        return change(itemId, at, auditSink, current -> copyOf(current).statement(statement).rules(copiedRules)
                .state(State.KEPT).dropReason(null).promotedTo(null).updatedAt(at).build());
    }

    /**
     * The re-check of a watch that becomes a finding: a new record in the findings register, in the state {@code open},
     * without a trigger; the item keeps its identity and its opening.
     *
     * @param itemId    the watch
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written finding or the refusal
     */
    public Result recheckToFinding(String itemId, Instant at, AuditSink auditSink) {
        return locked(() -> {
            var refusal = activeWatchRefusal(itemId, at, auditSink);
            if (refusal.isPresent()) {
                return refusal.get();
            }
            return change(itemId, at, auditSink, current -> copyOf(current).register(Register.FINDINGS)
                    .trigger(null).state(State.OPEN).dropReason(null).promotedTo(null).updatedAt(at).build());
        });
    }

    /**
     * The re-check of a watch that closes it with its rationale: the state is {@code dropped} and the rationale is its
     * drop reason; the watch keeps its trigger.
     *
     * @param itemId    the watch
     * @param rationale why the watch was closed, 1 to 2000 characters
     * @param at        the instant of the write
     * @param auditSink where the record of a tail repair is handed over
     * @return the written watch or the refusal
     */
    public Result recheckClose(String itemId, @Nullable String rationale, Instant at, AuditSink auditSink) {
        if (rationale == null) {
            return refused(REASON_BOUND);
        }
        var length = rationale.codePointCount(0, rationale.length());
        if (length < 1 || length > EpicRegisterItem.DROP_REASON_MAX_LENGTH) {
            return refused(REASON_BOUND);
        }
        var hidden = hiddenRefusal(rationale);
        if (hidden.isPresent()) {
            return hidden.get();
        }
        return locked(() -> {
            var refusal = activeWatchRefusal(itemId, at, auditSink);
            if (refusal.isPresent()) {
                return refusal.get();
            }
            return change(itemId, at, auditSink, current -> copyOf(current).state(State.DROPPED)
                    .dropReason(rationale).promotedTo(null).updatedAt(at).build());
        });
    }

    /**
     * @return the current open findings the operator has not reviewed yet: the open findings whose updating record is
     *         newer than the last committed disposition (the greatest {@code updated_at} of a record in a state other
     *         than {@code open}); every open finding while no disposition exists
     */
    public List<EpicRegisterItem> newFindings() {
        var lastDisposition = lastCommittedDisposition();
        var findings = new ArrayList<EpicRegisterItem>();
        for (var item : store.current().openFindings()) {
            if (lastDisposition.isEmpty() || item.updatedAt().isAfter(lastDisposition.get())) {
                findings.add(item);
            }
        }
        return List.copyOf(findings);
    }

    /**
     * The last committed disposition is the greatest {@code updated_at} of any record in a state other than
     * {@code open} over the append-only register log, not only the current records: a kept item later turned into an
     * open finding keeps its earlier disposition in the history. The complete lines are split and decoded by the
     * store substrate ({@link JsonlStoreFile#snapshot()}, so a torn tail without its newline is no record) with the
     * register item codec, the same decoding {@link EpicRegisterStore#current()} applies.
     */
    private Optional<Instant> lastCommittedDisposition() {
        var file = store.store();
        var content = new JsonlStoreFile(file, epicLock).snapshot();
        return content.decode(EpicRegisterItem.FORMAT_VERSION, bytes -> EpicRegisterItemCodec.read(file, bytes))
                .stream()
                .filter(entry -> entry instanceof JsonlStoreFile.Accepted<EpicRegisterItem>)
                .map(entry -> ((JsonlStoreFile.Accepted<EpicRegisterItem>) entry).value())
                .filter(item -> item.state() != State.OPEN)
                .map(EpicRegisterItem::updatedAt)
                .max(Comparator.naturalOrder());
    }

    /** @return the number of {@link #newFindings()} */
    public long newFindingsCount() {
        return newFindings().size();
    }

    @Override
    public List<Kind> ownedKinds() {
        return List.of(OWNED_KIND);
    }

    /**
     * Offers the epic's new findings as the kind {@code findings} while their count is above zero and nothing at zero;
     * the address of the entry is the local-API address of the first new finding's item. A finding waits since its last
     * write, because an open one is written only when it is submitted and when a watch turns into it.
     *
     * @return one entry for the kind {@code findings}, or an empty list
     */
    @Override
    public List<Entry> contributions() {
        var findings = newFindings();
        if (findings.isEmpty()) {
            return List.of();
        }
        var address = EPIC_REGISTER_PATH + epicId + "/registers/findings/items/" + findings.getFirst().itemId();
        var since = NeedsOperatorSource.oldest(findings.stream().map(EpicRegisterItem::updatedAt).toList());
        return List.of(Entry.builder().kind(OWNED_KIND).count(findings.size()).address(address)
                .since(since.orElse(null)).build());
    }

    /**
     * What happened for a watch trigger to fire.
     *
     * @since 0.1
     */
    public sealed interface TriggerEvent permits Landing, BaseAdvanced {
    }

    /**
     * A landing of the epic, or of the named plan.
     *
     * @param planId the plan that landed; {@code null} for the epic's next landing
     * @since 0.1
     */
    public record Landing(@Nullable String planId) implements TriggerEvent {

        /**
         * @throws IllegalArgumentException if the plan id is set and outside its grammar
         */
        public Landing {
            if (planId != null && !PLAN_ID.matcher(planId).matches()) {
                throw new IllegalArgumentException("'plan_id' is not a plan id: " + planId);
            }
        }
    }

    /**
     * An advance of the default branch, touching the changed paths.
     *
     * @param paths the paths the advance changed
     * @since 0.1
     */
    public record BaseAdvanced(Set<String> paths) implements TriggerEvent {

        /**
         * @throws NullPointerException     if the set or an entry is {@code null}
         * @throws IllegalArgumentException if an entry is empty
         */
        public BaseAdvanced {
            paths = Set.copyOf(Objects.requireNonNull(paths, "paths"));
            for (var path : paths) {
                Objects.requireNonNull(path, "paths[]");
                if (path.isEmpty()) {
                    throw new IllegalArgumentException("a changed path is at least 1 character");
                }
            }
        }
    }

    /**
     * @param event the trigger event of the current run
     * @return the predicate value {@code epic.next-work} takes for the outcome {@code watch_fired}; it reads the
     *         registers on each call
     */
    public BooleanSupplier watchFired(TriggerEvent event) {
        Objects.requireNonNull(event, "event");
        return () -> anyWatchTriggerFired(store.current().items(), event);
    }

    /**
     * @param items the current register records
     * @param event the trigger event
     * @return whether any active watch (in the state {@code open} or {@code kept}) has a trigger the event fires
     */
    public static boolean anyWatchTriggerFired(List<EpicRegisterItem> items, TriggerEvent event) {
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(event, "event");
        for (var item : items) {
            if (item.register() == Register.WATCHES && item.trigger() != null
                    && (item.state() == State.OPEN || item.state() == State.KEPT)
                    && fires(item.trigger(), event)) {
                return true;
            }
        }
        return false;
    }

    private static boolean fires(Trigger trigger, TriggerEvent event) {
        return switch (event) {
            case Landing(var landingPlanId) -> trigger.kind() == TriggerKind.LANDING
                    && (trigger.planId() == null || trigger.planId().equals(landingPlanId));
            case BaseAdvanced(var basePaths) -> trigger.kind() == TriggerKind.BASE_ADVANCED
                    && (trigger.paths().isEmpty() || trigger.paths().stream()
                    .anyMatch(triggerPath -> basePaths.stream()
                            .anyMatch(changed -> touches(triggerPath, changed))));
        };
    }

    private static boolean touches(String triggerPath, String changedPath) {
        var path = triggerPath.endsWith("/") ? triggerPath.substring(0, triggerPath.length() - 1) : triggerPath;
        return changedPath.equals(path) || changedPath.startsWith(path + "/");
    }

    private Optional<Refused> activeWatchRefusal(String itemId, Instant at, AuditSink auditSink) {
        Objects.requireNonNull(itemId, ITEM_ID_ARGUMENT);
        Objects.requireNonNull(at, AT_ARGUMENT);
        Objects.requireNonNull(auditSink, AUDIT_SINK_ARGUMENT);
        var current = store.item(itemId);
        if (current.isEmpty()) {
            return Optional.of(refused(UNKNOWN_ITEM));
        }
        var item = current.get();
        if (item.register() != Register.WATCHES) {
            return Optional.of(refused(NOT_A_WATCH));
        }
        if (item.state() != State.OPEN && item.state() != State.KEPT) {
            return Optional.of(refused(WATCH_NOT_ACTIVE));
        }
        return Optional.empty();
    }

    private Result change(String itemId, Instant at, AuditSink auditSink,
            UnaryOperator<EpicRegisterItem> update) {
        Objects.requireNonNull(itemId, ITEM_ID_ARGUMENT);
        Objects.requireNonNull(at, AT_ARGUMENT);
        Objects.requireNonNull(auditSink, AUDIT_SINK_ARGUMENT);
        return locked(() -> {
            var current = store.item(itemId);
            if (current.isEmpty()) {
                return refused(UNKNOWN_ITEM);
            }
            var updated = update.apply(current.get());
            store.change(updated, auditSink);
            return new Accepted(updated);
        });
    }

    private Result locked(Supplier<Result> action) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            return action.get();
        }
    }

    private EpicRegisterItem.EpicRegisterItemBuilder copyOf(EpicRegisterItem current) {
        return EpicRegisterItem.builder()
                .formatVersion(current.formatVersion())
                .itemId(current.itemId())
                .register(current.register())
                .statement(current.statement())
                .rules(current.rules())
                .origin(current.origin())
                .state(current.state())
                .dropReason(current.dropReason())
                .trigger(current.trigger())
                .promotedTo(current.promotedTo())
                .dispositionOrigin(dispositionOrigin)
                .openedAt(current.openedAt())
                .updatedAt(current.updatedAt());
    }

    private static Optional<Refused> hiddenRefusal(@Nullable String value) {
        if (value == null) {
            return Optional.empty();
        }
        return LedgerTextCheck.check("text", value)
                .map(refusal -> refused(HIDDEN_CHARACTERS, refusal.characterClass()));
    }

    private static Refused refused(String reason) {
        return refused(reason, null);
    }

    private static Refused refused(String reason, @Nullable String characterClass) {
        return new Refused(INVALID_LINK_ARGS, reason, characterClass);
    }
}
