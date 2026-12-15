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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.ReviewBotWaitSlices;
import de.planmarshall.core.store.ReviewBotWindows.AttemptKey;
import de.planmarshall.core.store.ReviewBotWindows.BotRules;
import de.planmarshall.core.store.ReviewBotWindows.Decision;
import de.planmarshall.core.store.ReviewBotWindows.Eta;
import de.planmarshall.core.store.ReviewBotWindows.Refused;
import de.planmarshall.core.store.ReviewBotWindows.ResetDecision;
import de.planmarshall.core.store.ReviewBotWindows.Window;
import de.planmarshall.core.store.ReviewBotWindows.WindowKey;

/**
 * The review-bot rate-window store {@code state/review-bot-windows.json} under {@code locks/review-bot.lock} (PM-IMPL-7,
 * Store Schemas § Machine Lease Stores): the windows keyed by {@code <org>/<bot_kind>} and the attempt counters inside
 * them keyed by {@code (repository, pr_number, bot_kind)}.
 * <p>
 * Every update is one short transaction on the machine-store lock: the document is read, the pure decision of
 * {@link ReviewBotWindows} is applied, and the document is written back only when it changed. A claim made while the
 * window is closed returns {@link Refused} with the reason, the holder and the seconds remaining, and records the
 * open wait's start once. At or after {@code reset_at} a trigger is allowed and counted; when an allowed trigger
 * closes a wait that an earlier refused trigger opened, the store hands one {@code review_bot_window} wait slice
 * ending at the persisted reset instant with a stable hand-over id (at least once, the adapter idempotent per id)
 * and clears the persisted wait, so a reopen resumes the wait, a retry hands the identical slice and a successful
 * write prevents a second hand-over; a wait still open hands none.
 * <p>
 * Re-reading a processed refusal (any trigger id the window has already answered) returns that refusal's original
 * reset decision and never restarts the window, even after a newer refusal replaced {@code answers_trigger_id} or the
 * window was waited out. A new refusal of another trigger updates the window's claim, reset, owner and answered
 * trigger id while keeping the attempt counters and every processed refusal identity.
 *
 * @since 0.1
 */
public final class ReviewBotWindowStore {

    /** The format version of the review-bot windows document. */
    public static final int FORMAT_VERSION = 1;

    /** The name of the document below the machine state directory. */
    public static final String FILE_NAME = "review-bot-windows.json";

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;
    private final ReviewBotWaitSlices waitSlices;

    /**
     * @param document the windows of the store, keyed by organisation and bot kind
     */
    public record Document(Map<WindowKey, Window> windows) {

        /**
         * @throws NullPointerException if the map is {@code null}
         */
        public Document {
            windows = Map.copyOf(Objects.requireNonNull(windows, "windows"));
        }

        /** @return the empty document */
        public static Document empty() {
            return new Document(Map.of());
        }
    }

    /**
     * @param base        the base directory of the runtime
     * @param lockManager the lock manager of the runtime
     * @param waitSlices  the port onto the plan's wait-slice writer
     */
    public ReviewBotWindowStore(Path base, LockManager lockManager, ReviewBotWaitSlices waitSlices) {
        Objects.requireNonNull(base, "base");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.waitSlices = Objects.requireNonNull(waitSlices, "waitSlices");
        var root = base.toAbsolutePath().normalize();
        this.storeFile = new AtomicStoreFile(root.resolve("state").resolve(FILE_NAME),
                LockKey.reviewBotWindows(root));
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Records a rate-limit refusal and opens or updates the bot's window under the machine-store lock.
     *
     * @param key       the window key {@code <org>/<bot_kind>}
     * @param owner     the owner of the claim
     * @param triggerId the trigger id the refusal answered, recorded as {@code answers_trigger_id}
     * @param rules     the bot's registry values
     * @param eta       the published ETA state
     * @param now       the instant the refusal is recorded
     * @return the derived reset instant and the {@code eta_unparsed} marker when an unparsed ETA fell back
     * @throws StoreRefusal           if the document is in another format version or unreadable
     * @throws UncheckedIOException   if the store cannot be read or written
     * @throws InternalFaultException if the lock must not be acquired by the transaction
     */
    public ResetDecision recordRefusal(WindowKey key, String owner, String triggerId, BotRules rules, Eta eta,
            Instant now) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(triggerId, "triggerId");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(eta, "eta");
        Objects.requireNonNull(now, "now");
        if (triggerId.isBlank()) {
            throw new IllegalArgumentException("triggerId must not be blank");
        }
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var before = read(transaction);
            var existing = before.windows().get(key);
            if (existing != null) {
                var prior = existing.processedRefusals().get(triggerId);
                if (prior != null) {
                    return prior;
                }
            }
            var decision = ReviewBotWindows.resetAt(now, rules, eta);
            var processed = new LinkedHashMap<String, ResetDecision>(
                    existing == null ? Map.of() : existing.processedRefusals());
            processed.put(triggerId, decision);
            var window = Window.builder()
                    .owner(owner)
                    .claimedAt(now)
                    .resetAt(decision.resetAt())
                    .attempts(existing == null ? Map.of() : existing.attempts())
                    .answersTriggerId(triggerId)
                    .waitStartedAt(existing == null ? null : existing.waitStartedAt())
                    .processedRefusals(processed)
                    .build();
            var windows = new LinkedHashMap<>(before.windows());
            windows.put(key, window);
            storeFile.write(transaction, ReviewBotWindowCodec.write(new Document(windows)));
            return decision;
        }
    }

    /**
     * Requests a trigger for one {@code (repository, pr_number, bot_kind)} under the machine-store lock.
     *
     * @param key        the window key {@code <org>/<bot_kind>}
     * @param attemptKey the attempt key {@code (repository, pr_number, bot_kind)}
     * @param owner      the owner of an attempts-only window created by the allowed trigger
     * @param rules      the bot's registry values
     * @param now        the instant of the request
     * @return the decision; an allowed trigger is counted and closes an open wait, a refused trigger records only the
     *         open wait's start once, an unproven or auto_on_push bot gets no trigger
     * @throws StoreRefusal           if the document is in another format version or unreadable
     * @throws UncheckedIOException   if the store cannot be read or written
     * @throws InternalFaultException if the lock must not be acquired by the transaction
     */
    public Decision requestTrigger(WindowKey key, AttemptKey attemptKey, String owner, BotRules rules, Instant now) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(attemptKey, "attemptKey");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(now, "now");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var before = read(transaction);
            var window = before.windows().get(key);
            var decision = ReviewBotWindows.decideTrigger(window, attemptKey, rules, now);
            if (decision instanceof Refused) {
                recordWaitStart(transaction, before, key, window, now);
                return decision;
            }
            if (decision instanceof ReviewBotWindows.Allowed(int attempt)) {
                handWait(key, window);
                write(transaction, before, key, allowedWindow(attemptKey, owner, window, attempt, now));
                return decision;
            }
            return decision;
        }
    }

    private void recordWaitStart(LockTransaction transaction, Document before, WindowKey key, @Nullable Window window,
            Instant now) {
        if (window != null && window.waitStartedAt() == null) {
            var waiting = new Window(window.owner(), window.claimedAt(), window.resetAt(), window.attempts(),
                    window.answersTriggerId(), now, window.processedRefusals());
            write(transaction, before, key, waiting);
        }
    }

    private void handWait(WindowKey key, @Nullable Window window) {
        if (window == null || window.waitStartedAt() == null) {
            return;
        }
        var waitedFrom = window.waitStartedAt();
        var sliceEnd = window.resetAt().isBefore(waitedFrom) ? waitedFrom : window.resetAt();
        var handoverId = key.wireName() + "@" + waitedFrom.toEpochMilli();
        waitSlices.hand(handoverId, ReviewBotWindows.waitSlice(waitedFrom, sliceEnd));
    }

    private static Window allowedWindow(AttemptKey attemptKey, String owner, @Nullable Window window, int attempt,
            Instant now) {
        var attempts = new LinkedHashMap<>(window == null ? Map.<AttemptKey, Integer>of() : window.attempts());
        attempts.put(attemptKey, attempt);
        return window == null
                ? new Window(owner, now, now, attempts, null, null, Map.of())
                : new Window(window.owner(), window.claimedAt(), window.resetAt(), attempts,
                window.answersTriggerId(), null, window.processedRefusals());
    }

    private void write(LockTransaction transaction, Document before, WindowKey key, Window window) {
        var windows = new LinkedHashMap<>(before.windows());
        windows.put(key, window);
        storeFile.write(transaction, ReviewBotWindowCodec.write(new Document(windows)));
    }

    /**
     * Reads the document without a lock, as it is at the moment of the read.
     *
     * @return the document; the empty document if the store does not exist
     * @throws StoreRefusal         if the store is in another format version or unreadable
     * @throws UncheckedIOException if the store exists and cannot be read
     */
    public Document snapshot() {
        return StoreSnapshot.read(storeFile.store()).content().map(this::decode).orElseGet(Document::empty);
    }

    private Document read(LockTransaction transaction) {
        return storeFile.read(transaction).map(this::decode).orElseGet(Document::empty);
    }

    private Document decode(byte[] document) {
        return ReviewBotWindowCodec.read(storeFile.store(), document);
    }
}
