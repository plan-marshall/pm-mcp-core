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

import java.io.ByteArrayOutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.ReviewParticipationCodec;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * What the review bots did, {@code plans/<plan_id>/review-participation.jsonl} of one plan (PM-WF-13, PM-IMPL-2). The
 * log is versioned: every change appends the full record again, and the current record of a pull request, a round and a
 * bot is the last readable line with that key.
 * <p>
 * Only a plan has a log. An append adds one line to the {@link ScopeTransaction} of the caller, which holds the lock of
 * the plan; a read takes no lock and repairs nothing.
 *
 * @since 0.1
 */
public final class ReviewParticipationLog {

    /** The file name of the review participation of a plan. */
    public static final String FILE_NAME = "review-participation.jsonl";

    private final JournalScope scope;

    /** What names a record. */
    private record Key(int prNumber, int round, String botKind) {
    }

    /** What a read of the log found. */
    public enum ReadState {
        /** There is no log file to read. */
        ABSENT("absent"),
        /** The log file exists and holds no line. */
        EMPTY("empty"),
        /** Every line of the log was read. */
        PRESENT_COMPLETE("present_complete"),
        /** A line was refused or a torn tail begins the last line, so a later record of a key can be missing. */
        PRESENT_PARTIAL("present_partial");

        private final String wireName;

        ReadState(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What a read of the log found.
     *
     * @param entries        one entry per complete line, in the order of the log
     * @param tornTailOffset the byte offset where a last line without a newline begins; {@code null} if there is none
     * @param state          whether the log was absent, empty, read whole or read in part
     * @since 0.1
     */
    public record Lines(List<Entry<ReviewParticipationRecord>> entries, @Nullable Long tornTailOffset, ReadState state) {

        /**
         * @throws NullPointerException     if the entries or the state are {@code null}
         * @throws IllegalArgumentException if the state contradicts the entries and the torn tail
         */
        public Lines {
            entries = List.copyOf(entries);
            Objects.requireNonNull(state, "state");
            var hasRefused = entries.stream().anyMatch(entry -> entry instanceof Refused<ReviewParticipationRecord>);
            if ((state == ReadState.ABSENT || state == ReadState.EMPTY)
                    && (!entries.isEmpty() || tornTailOffset != null)) {
                throw new IllegalArgumentException("an absent or empty log holds no line and no tail");
            }
            if (state == ReadState.PRESENT_COMPLETE && (tornTailOffset != null || hasRefused)) {
                throw new IllegalArgumentException("a complete log holds no refused line and no tail");
            }
            if (state == ReadState.PRESENT_PARTIAL && tornTailOffset == null && !hasRefused) {
                throw new IllegalArgumentException("a log read in part holds a refused line or a tail");
            }
        }

        /** @return the current record of each key, in the order the keys were first written */
        public List<ReviewParticipationRecord> current() {
            var records = new LinkedHashMap<Key, ReviewParticipationRecord>();
            for (var entry : entries) {
                if (entry instanceof Accepted<ReviewParticipationRecord>(_, var line)) {
                    records.put(new Key(line.prNumber(), line.round(), line.botKind()), line);
                }
            }
            return List.copyOf(records.values());
        }

        /**
         * @return whether every line of an existing log was read; an absent or a part-read log is not complete
         */
        public boolean complete() {
            return state == ReadState.EMPTY || state == ReadState.PRESENT_COMPLETE;
        }
    }

    /**
     * @param scope the plan scope whose log this is
     * @throws IllegalArgumentException if the scope is not a plan
     */
    public ReviewParticipationLog(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        if (scope.type() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("Only a plan has review participation, not a "
                    + scope.type().wireName());
        }
    }

    /** @return the log file, absolute and normalized */
    public Path store() {
        return scope.resolve(FILE_NAME);
    }

    /**
     * Reads the log without a lock; nothing is repaired.
     *
     * @return what the log holds; an absent log is told apart from an empty one
     * @throws UncheckedIOException if the log exists and cannot be read
     */
    public Lines read() {
        var file = store();
        var bytes = StoreSnapshot.read(file).content();
        if (bytes.isEmpty()) {
            return new Lines(List.of(), null, ReadState.ABSENT);
        }
        var content = new JsonlStoreFile(file, scope.lockKey()).parse(bytes.get());
        var entries = content.decode(ReviewParticipationRecord.FORMAT_VERSION, line -> {
            try {
                return ReviewParticipationCodec.read(line);
            } catch (IllegalArgumentException e) {
                throw StoreRefusal.unreadable(file, ReviewParticipationRecord.FORMAT_VERSION,
                        Objects.requireNonNullElse(e.getMessage(), "the line breaks a rule"), e);
            }
        });
        var isComplete = content.tornTailOffset() == null
                && entries.stream().allMatch(entry -> entry instanceof Accepted<ReviewParticipationRecord>);
        ReadState state;
        if (entries.isEmpty() && content.tornTailOffset() == null) {
            state = ReadState.EMPTY;
        } else {
            state = isComplete ? ReadState.PRESENT_COMPLETE : ReadState.PRESENT_PARTIAL;
        }
        return new Lines(entries, content.tornTailOffset(), state);
    }

    /**
     * Adds one line to a transaction of the plan; it is written when the caller commits the transaction.
     *
     * @param transaction   an open transaction of this log's plan
     * @param participation the line
     * @throws IllegalArgumentException if the transaction belongs to another scope, or the log is a target of the
     *                                  transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void append(ScopeTransaction transaction, ReviewParticipationRecord participation) {
        appendAll(transaction, List.of(Objects.requireNonNull(participation, "participation")));
    }

    /**
     * Adds several lines to a transaction of the plan, in their order. A transaction takes the log as a target once, so
     * the reviewers one observation tells of are appended in one call.
     *
     * @param transaction    an open transaction of this log's plan
     * @param participations the lines, at least one
     * @throws IllegalArgumentException if no line is given, the transaction belongs to another scope, or the log is a
     *                                  target of the transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void appendAll(ScopeTransaction transaction, List<ReviewParticipationRecord> participations) {
        Objects.requireNonNull(transaction, "transaction");
        if (participations.isEmpty()) {
            throw new IllegalArgumentException("An append to the review participation log carries at least one line");
        }
        WaiverLog.requireOwnScope(transaction, scope, "review participation log");
        var block = new ByteArrayOutputStream();
        participations.forEach(each -> block.writeBytes(WaiverLog.line(ReviewParticipationCodec.write(each))));
        transaction.append(FILE_NAME, block.toByteArray());
    }
}
