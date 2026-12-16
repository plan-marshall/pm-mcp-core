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

import com.fasterxml.jackson.core.JsonFactory;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.WorkflowStatus.Integrity;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;

/**
 * The one raise of the condition {@code integrity_breach} (State Catalogue § Conditions, {@code integrity_breach}):
 * it sets the condition on a scope without one, adds a cause to the list a breach already carries, and replaces any
 * other condition — in one transaction of the scope (R14). The engine does not raise this kind
 * ({@code EngineStep.raise} refuses it); the raisers of a tampered store, a tampered enrolment and changed git
 * metadata call here.
 * <p>
 * A cause already present (same kind and store) is not added twice, and raising no cause changes nothing, so the
 * matched control of the raisers — the evidence matches — writes nothing either.
 *
 * @since 0.1
 */
@UtilityClass
public class IntegrityBreachRaise {

    /** The condition kind every raise sets. */
    static final String KIND = WorkflowStatus.INTEGRITY_BREACH;

    /**
     * The status with the cause raised: the breach set on a scope without a condition, the cause added to the list
     * of a breach, a breach replacing any other condition. The instant of the first cause stays the condition's
     * {@code raised_at}; a scope whose breach already holds the cause, and a {@code null} cause, answer the status
     * unchanged.
     *
     * @param status the stored status of the scope
     * @param cause  the cause to raise; {@code null} where the evidence shows none
     * @param at     the instant of the raise, also the new {@code updated_at} where the status changes
     * @return the status with the cause held, or the status itself
     * @throws NullPointerException if the status or the instant is {@code null}
     */
    public static WorkflowStatus raised(WorkflowStatus status, @Nullable Integrity cause, Instant at) {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(at, "at");
        if (cause == null) {
            return status;
        }
        var condition = status.condition();
        if (condition.isPresent() && KIND.equals(condition.get().kind())) {
            var held = condition.get().integrities();
            var existing = -1;
            for (var index = 0; index < held.size(); index++) {
                var carried = held.get(index);
                if (carried.kind().equals(cause.kind()) && Objects.equals(carried.store(), cause.store())) {
                    existing = index;
                    break;
                }
            }
            if (existing >= 0 && held.get(existing).equals(cause)) {
                return status;
            }
            var causes = new ArrayList<>(held);
            if (existing >= 0) {
                // the same cause (kind and store) with fresh facts: refreshed in place, never added twice, so a
                // second raise of the same tamper cannot build a condition the schema refuses (PLAN-CL-17 review F1)
                causes.set(existing, cause);
            } else {
                causes.add(cause);
            }
            var grown = PendingCondition.builder()
                    .kind(KIND)
                    .remedyAttempts(condition.get().remedyAttempts())
                    .integrities(causes)
                    .facts(facts(causes))
                    .raisedAt(condition.get().raisedAt())
                    .build();
            return status.toBuilder().pendingCondition(grown).updatedAt(at).build();
        }
        var raised = PendingCondition.builder()
                .kind(KIND)
                .remedyAttempts(0)
                .integrities(List.of(cause))
                .facts(facts(List.of(cause)))
                .raisedAt(at)
                .build();
        return status.toBuilder().pendingCondition(raised).updatedAt(at).build();
    }

    /**
     * Raises the cause on the scope whose key the transaction holds, in one transaction of the scope: the journal
     * is rolled forward, the status is read, and the raised status is written unless nothing changed. A scope
     * without a status document holds nothing, so an absent document raises nothing.
     *
     * @param transaction a transaction that holds the key of the scope
     * @param scope       the scope
     * @param auditSink   where the records of the recovery and the transaction are handed over
     * @param clock       the clock of the transaction ids
     * @param cause       the cause to raise; {@code null} where the evidence shows none
     * @param at          the instant of the raise
     * @return whether the stored status changed
     * @throws StoreRefusal       if the journal, the sidecar or the status is unreadable or of another format
     * @throws UncheckedIOException if a file of the scope cannot be read or written
     */
    public static boolean raise(LockTransaction transaction, JournalScope scope, AuditSink auditSink, Clock clock,
            @Nullable Integrity cause, Instant at) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(auditSink, "auditSink");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(at, "at");
        if (cause == null) {
            return false;
        }
        JournalRecovery.recover(transaction, scope, auditSink);
        var store = new WorkflowStatusStore(scope);
        var found = store.read();
        if (found.isEmpty()) {
            return false;
        }
        var raised = raised(found.get(), cause, at);
        if (raised.equals(found.get())) {
            return false;
        }
        var write = ScopeTransaction.open(transaction, scope, auditSink, clock);
        store.write(write, raised);
        write.commit();
        return true;
    }

    /**
     * @param causes the causes the condition carries
     * @return the facts of the breach: every cause with its kind and the facts of that kind, as one JSON object
     */
    public static String facts(List<Integrity> causes) {
        var text = new StringWriter();
        try (var json = new JsonFactory().createGenerator(text)) {
            json.writeStartObject();
            json.writeArrayFieldStart("causes");
            for (var cause : causes) {
                json.writeStartObject();
                json.writeStringField("kind", cause.kind());
                if (cause.store() != null) {
                    json.writeStringField("store", cause.store());
                }
                if (cause.recordedSize() != null) {
                    json.writeNumberField("recorded_size", cause.recordedSize());
                }
                if (cause.currentSize() != null) {
                    json.writeNumberField("current_size", cause.currentSize());
                }
                if (cause.recordedDigest() != null) {
                    json.writeStringField("recorded_digest", cause.recordedDigest());
                }
                if (cause.currentDigest() != null) {
                    json.writeStringField("current_digest", cause.currentDigest());
                }
                if (!cause.parts().isEmpty()) {
                    json.writeArrayFieldStart("parts");
                    for (var part : cause.parts()) {
                        json.writeStartObject();
                        json.writeStringField("path", part.path());
                        if (part.recordedDigest() != null) {
                            json.writeStringField("recorded_digest", part.recordedDigest());
                        }
                        if (part.currentDigest() != null) {
                            json.writeStringField("current_digest", part.currentDigest());
                        }
                        if (part.mode() != null) {
                            json.writeStringField("mode", part.mode());
                        }
                        json.writeEndObject();
                    }
                    json.writeEndArray();
                }
                json.writeEndObject();
            }
            json.writeEndArray();
            json.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("the facts of a breach cannot be written to a string", e);
        }
        return text.toString();
    }
}
