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
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;
import de.planmarshall.core.store.JsonlStoreFile.Refused;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;

/**
 * The self-review rounds {@code plans/<plan_id>/self-review-rounds.jsonl} of one plan (PM-IMPL-2, PM-WF-29): one
 * {@link SelfReviewRoundRecord} per round, appended and never changed.
 * <p>
 * Only a plan has rounds. An append adds one line to the {@link ScopeTransaction} of the caller, which holds the lock
 * of the plan. A read without the lock reports the log as it is at that moment: an append in progress shows as a torn
 * tail and never as a line, and a refused line keeps its line number while the lines around it stay readable.
 *
 * @since 0.1
 */
public final class SelfReviewRoundLog {

    /** The file name of the self-review rounds of a plan. */
    public static final String FILE_NAME = "self-review-rounds.jsonl";

    private final JournalScope scope;

    /**
     * What a read of the log found.
     *
     * @param store          the log that was read
     * @param entries        one entry per complete line, in the order of the log
     * @param tornTailOffset the byte offset where a last line without a newline begins; {@code null} if there is none
     * @since 0.1
     */
    public record Lines(Path store, List<Entry<SelfReviewRoundRecord>> entries, @Nullable Long tornTailOffset) {

        /** @throws NullPointerException if the store or the entries are {@code null} */
        public Lines {
            Objects.requireNonNull(store, "store");
            entries = List.copyOf(entries);
        }

        /** @return the rounds that were read, in their order, without the refused lines */
        public List<SelfReviewRoundRecord> rounds() {
            return entries.stream().filter(entry -> entry instanceof Accepted<SelfReviewRoundRecord>)
                    .map(entry -> ((Accepted<SelfReviewRoundRecord>) entry).value()).toList();
        }

        /** @return the refused lines with their line numbers and refusals, in the order of the log */
        public List<Refused<SelfReviewRoundRecord>> refused() {
            return entries.stream().filter(entry -> entry instanceof Refused<SelfReviewRoundRecord>)
                    .map(entry -> (Refused<SelfReviewRoundRecord>) entry).toList();
        }

        /**
         * The member {@code self_review} of the landing facts: the outcome of the last round. A plan without a round
         * was not reviewed, and a last line that cannot be read never says that it was.
         *
         * @return the outcome the landing envelope carries
         */
        public Outcome selfReview() {
            if (entries.isEmpty() || tornTailOffset != null) {
                return Outcome.NOT_RUN;
            }
            return entries.getLast() instanceof Accepted<SelfReviewRoundRecord>(var _, var round) ? round.outcome()
                    : Outcome.NOT_RUN;
        }
    }

    /**
     * @param scope the plan scope whose log this is
     * @throws IllegalArgumentException if the scope is not a plan
     */
    public SelfReviewRoundLog(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        if (scope.type() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("Only a plan has self-review rounds, not a " + scope.type().wireName());
        }
    }

    /** @return the log file, absolute and normalized */
    public Path store() {
        return scope.resolve(FILE_NAME);
    }

    /** @return the path of the log relative to the path base of its plan, as its journal and sidecar name it */
    public String storePath() {
        return FILE_NAME;
    }

    /**
     * Reads the log without a lock; nothing is repaired.
     *
     * @return what the log holds; no entry if it does not exist
     * @throws UncheckedIOException if the log exists and cannot be read
     */
    public Lines read() {
        var file = store();
        var content = new JsonlStoreFile(file, scope.lockKey()).snapshot();
        return new Lines(file, content.decode(SelfReviewRoundRecord.FORMAT_VERSION,
                line -> SelfReviewRoundCodec.read(file, line)), content.tornTailOffset());
    }

    /**
     * Adds one line to a transaction of the plan; it is written when the caller commits the transaction.
     *
     * @param transaction an open transaction of this log's plan
     * @param round       the line
     * @throws IllegalArgumentException if the transaction belongs to another scope, or the log is a target of the
     *                                  transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void append(ScopeTransaction transaction, SelfReviewRoundRecord round) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(round, "round");
        WaiverLog.requireOwnScope(transaction, scope, "self-review round log");
        transaction.append(FILE_NAME, WaiverLog.line(SelfReviewRoundCodec.write(round)));
    }
}
