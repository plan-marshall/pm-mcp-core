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
import com.fasterxml.jackson.core.JsonGenerator;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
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
 * <p>
 * A condition only the operator clears is a hold, and a breach that replaces it ends it: the raise writes its
 * {@code condition_hold} row in the same transaction (ADR {@code core-store/178}).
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
        var recovered = JournalRecovery.recover(transaction, scope, auditSink);
        if (recovered instanceof JournalRecovery.InvariantViolation
                || Files.exists(scope.journalFile(), LinkOption.NOFOLLOW_LINKS)) {
            // the journal could not be closed (an invariant violation, or owed audit records were not delivered): no
            // hold transaction can open while it exists, and the next recovery hands the records over again
            return false;
        }
        var store = new WorkflowStatusStore(scope);
        var found = store.read();
        if (found.isEmpty()) {
            return false;
        }
        var raised = raised(found.get(), cause, at);
        if (raised.equals(found.get())) {
            return false;
        }
        // read before the transaction holds anything: metrics that cannot take the row must not stop the raise
        var rows = replacedHold(scope, found.get(), at);
        var write = ScopeTransaction.open(transaction, scope, auditSink, clock);
        store.write(write, raised);
        if (!rows.isEmpty()) {
            new MetricsStore(scope).append(write, rows);
        }
        write.commit();
        return true;
    }

    /** @return the rows of the condition hold the breach replaces, which ends with the raise; empty for none */
    private static List<WaitRow> replacedHold(JournalScope scope, WorkflowStatus status, Instant at) {
        return status.condition().filter(PendingCondition::awaitsOperator)
                .map(replaced -> HoldWaitRows.of(scope, WaitReason.CONDITION_HOLD, status.phase(), replaced.raisedAt(),
                        at, List.of()))
                .orElse(List.of());
    }

    /**
     * @param mismatch the stored store whose content differs from its recorded digest
     * @return the {@code store_tampered} cause of that mismatch, with the recorded and current sizes and digests
     */
    public static Integrity storeTampered(ScopeIntegrity.Mismatch mismatch) {
        Objects.requireNonNull(mismatch, "mismatch");
        return Integrity.builder()
                .kind(IntegrityKind.STORE_TAMPERED.wireName())
                .store(mismatch.store())
                .recordedSize(mismatch.recorded().size())
                .currentSize(mismatch.current() == null ? null : mismatch.current().size())
                .recordedDigest(mismatch.recorded().sha256())
                .currentDigest(mismatch.current() == null ? null : mismatch.current().sha256())
                .parts(List.of())
                .build();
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
                writeCause(json, cause);
            }
            json.writeEndArray();
            json.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("the facts of a breach cannot be written to a string", e);
        }
        return text.toString();
    }

    private static void writeCause(JsonGenerator json, Integrity cause)
            throws IOException {
        json.writeStartObject();
        json.writeStringField("kind", cause.kind());
        writeOptionalString(json, "store", cause.store());
        if (cause.recordedSize() != null) {
            json.writeNumberField("recorded_size", cause.recordedSize());
        }
        if (cause.currentSize() != null) {
            json.writeNumberField("current_size", cause.currentSize());
        }
        writeOptionalString(json, "recorded_digest", cause.recordedDigest());
        writeOptionalString(json, "current_digest", cause.currentDigest());
        if (!cause.parts().isEmpty()) {
            json.writeArrayFieldStart("parts");
            for (var part : cause.parts()) {
                writePart(json, part);
            }
            json.writeEndArray();
        }
        json.writeEndObject();
    }

    private static void writePart(JsonGenerator json, Integrity.GitPart part)
            throws IOException {
        json.writeStartObject();
        json.writeStringField("path", part.path());
        writeOptionalString(json, "recorded_digest", part.recordedDigest());
        writeOptionalString(json, "current_digest", part.currentDigest());
        writeOptionalString(json, "mode", part.mode());
        json.writeEndObject();
    }

    private static void writeOptionalString(JsonGenerator json, String field,
            @Nullable String value) throws IOException {
        if (value != null) {
            json.writeStringField(field, value);
        }
    }
}
