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
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The one appender of an intent amendment to the status document of a scope: every writer of an intent amendment (the
 * operator's answer, the quorum and {@code replan.apply}) appends through this type; none has its own writer.
 * <p>
 * An append reads the status document under the caller's lock, takes the next {@code A-<n>} of the scope's
 * {@code amendment_id} counter through the allocator, refuses a {@code supersedes} the status does not hold, and adds
 * the status with the new amendment as a replace target of the caller's {@link ScopeTransaction}. A status that is
 * already a target of the transaction is composed: its staged content is read and replaced with the updated status. A
 * rolled-back transaction therefore leaves both the amendment and its counter unchanged.
 *
 * @since 0.1
 */
@UtilityClass
public final class AmendmentAppender {

    /**
     * Appends one amendment to the status document of the transaction's scope.
     *
     * @param transaction an open transaction of the scope whose status document is written
     * @param draft       the amendment without its identifier
     * @return the amendment as it was added to the status
     * @throws IllegalArgumentException if the source lies outside the amendment subset, a field lies outside its
     *                                  grammar, or the status holds no amendment the draft supersedes
     * @throws IllegalStateException    if the scope has no status document or the transaction was committed
     */
    public static Amendment append(ScopeTransaction transaction, Draft draft) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(draft, "draft");
        var store = new WorkflowStatusStore(transaction.scope());
        var status = store.read(transaction).orElseThrow(() -> new IllegalStateException(
                "The scope %s has no status document to append an amendment to"
                        .formatted(transaction.scope().pathBase())));
        var next = status.counters().next(IdentifierCounters.Kind.AMENDMENT_ID);
        var amendmentId = "A-" + next;
        if (status.amendments().stream().anyMatch(existing -> existing.amendmentId().equals(amendmentId))) {
            throw new IllegalStateException(
                    "The status holds the amendment '%s' already and its counter lies behind it".formatted(amendmentId));
        }
        var amendment = Amendment.builder().amendmentId(amendmentId).at(draft.at()).phase(draft.phase())
                .source(draft.source()).questionId(draft.questionId()).text(draft.text())
                .supersedes(draft.supersedes()).changes(draft.changes()).build();
        if (amendment.supersedes() != null && status.amendments().stream()
                .noneMatch(existing -> existing.amendmentId().equals(amendment.supersedes()))) {
            throw new IllegalArgumentException(
                    "The status holds no amendment '%s' to supersede".formatted(amendment.supersedes()));
        }
        store.update(transaction, current -> {
            var amendments = new ArrayList<>(current.amendments());
            amendments.add(amendment);
            return current.withCounters(current.counters()
                    .with(IdentifierCounters.Kind.AMENDMENT_ID, next))
                    .withAmendments(List.copyOf(amendments));
        });
        return amendment;
    }

    /**
     * One amendment to append, without its identifier: the fields of {@link Amendment} except
     * {@code amendment_id}, which the appender allocates.
     *
     * @param at         when the amendment is recorded
     * @param phase      the phase of the scope at creation
     * @param source     the decider kind of the amendment
     * @param questionId the question record the answer belongs to; {@code null} for an amendment without a question
     * @param text       the amendment text, at least one character
     * @param supersedes the amendment this one supersedes; {@code null} when it supersedes none
     * @param changes    the intent-record item identifiers the amendment changes, each once; {@code null} when unknown
     * @since 0.1
     */
    @Builder
    public record Draft(Instant at, String phase, DeciderKind source, @Nullable String questionId, String text,
    @Nullable String supersedes, @Nullable List<String> changes) {
    }
}
