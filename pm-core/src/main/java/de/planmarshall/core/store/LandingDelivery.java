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

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;

/**
 * The delivery rules of a landing (Phase Workflows Specification, Delivery Verification): the read-back that classifies
 * an appended record, the keep-or-retry decision against the retry budget the caller passes in, the keep rule of the
 * epic linkage, and the reconciliation of a kept envelope.
 * <p>
 * A read-back is {@code verified} only for a record the strict codec ({@link LandingRecordCodec}) accepts: a record
 * truncated by a torn tail is {@code incomplete}, a line the codec refuses is {@code failed}, and the store holding no
 * record of the plan is {@code failed} as well — an unvalidated record is never {@code verified}. The decision keeps a
 * verified read-back, retries an unverified one while the budget allows, and answers {@code pending} when the budget is
 * spent; the kept envelope then holds the landing until the epic's reconciliation delivers it.
 * <p>
 * The retry budget is the compiled server-rule retry budget of the specification, passed in by the caller and read
 * nowhere here.
 *
 * @since 0.1
 */
public final class LandingDelivery {

    private LandingDelivery() {
    }

    /**
     * What a read-back of an appended record found.
     *
     * @since 0.1
     */
    public enum State {
        /** The store holds a record of the plan that the strict codec accepts. */
        VERIFIED,
        /** A record is truncated: the store ends in a torn tail. */
        INCOMPLETE,
        /** A record is refused by the strict codec, or the store holds none. */
        FAILED
    }

    /**
     * What the delivery does with a read-back.
     *
     * @since 0.1
     */
    public enum Decision {
        /** The read-back verified the record; the envelope is delivered. */
        KEEP,
        /** The read-back did not verify the record and the budget allows another attempt. */
        RETRY,
        /** The budget is spent; the envelope is kept in the plan directory. */
        PENDING
    }

    /**
     * The epic linkage as the landing stores read it (Store Schemas § Origin and Epic Linkage).
     *
     * @since 0.1
     */
    public enum Linkage {
        /** The plan names no epic. */
        NOT_ORCHESTRATED("not_orchestrated", false),
        /** The plan names an epic that ended; its ledger lives in the archived root. */
        DETACHED("detached", false),
        /** The plan names an epic whose header is readable in neither root. */
        INDETERMINATE("indeterminate", true),
        /** The plan names an epic of the active root. */
        ORCHESTRATED("orchestrated", true);

        private final String wireName;
        private final boolean keepsEnvelope;

        Linkage(String wireName, boolean keepsEnvelope) {
            this.wireName = wireName;
            this.keepsEnvelope = keepsEnvelope;
        }

        /** @return the name of the value in the specification and the documents */
        public String wireName() {
            return wireName;
        }

        /** @return whether a plan of this linkage keeps an undelivered envelope */
        public boolean keepsEnvelope() {
            return keepsEnvelope;
        }

        /**
         * @param wireName a value of the specification
         * @return the linkage; empty for an undeclared value
         */
        public static Optional<Linkage> of(String wireName) {
            return Arrays.stream(values()).filter(linkage -> linkage.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One read-back.
     *
     * @param state  what the read-back found
     * @param landing the verified record; {@code null} unless the state is {@link State#VERIFIED}
     * @param line   the line the refusal names; {@code null} when no line is refused
     * @param reason what the read-back found instead of a verified record; {@code null} when it verified one
     * @since 0.1
     */
    @Builder
    public record ReadBack(State state, @Nullable LandingRecord landing, @Nullable Long line,
    @Nullable String reason) {

        /**
         * @throws NullPointerException     if the state is {@code null}
         * @throws IllegalArgumentException if a verified read-back carries no record, or an unverified one carries one
         */
        public ReadBack {
            Objects.requireNonNull(state, "state");
            if ((state == State.VERIFIED) != (landing != null)) {
                throw new IllegalArgumentException(
                        "A verified read-back carries its record, and an unverified one carries none");
            }
        }
    }

    /**
     * Reads back the landing record of a plan from the store.
     *
     * @param store  the landing store
     * @param planId the plan
     * @return what the store holds for the plan
     */
    public static ReadBack readBack(LandingStore store, String planId) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(planId, "planId");
        var content = store.content();
        Long refusedLine = null;
        String refusal = null;
        for (var line : content.lines()) {
            try {
                var landing = LandingRecordCodec.read(store.store(), line.content());
                if (landing.planId().equals(planId)) {
                    return new ReadBack(State.VERIFIED, landing, null, null);
                }
            } catch (StoreRefusal e) {
                refusedLine = refusedLine == null ? Long.valueOf(line.number()) : refusedLine;
                refusal = refusal == null ? String.valueOf(e.getMessage()) : refusal;
            }
        }
        if (content.tornTailOffset() != null) {
            return new ReadBack(State.INCOMPLETE, null, null, "the store ends in a torn tail");
        }
        if (refusedLine != null) {
            return new ReadBack(State.FAILED, null, refusedLine, refusal);
        }
        return new ReadBack(State.FAILED, null, null, "the store holds no record of the plan: " + planId);
    }

    /**
     * Decides keep or retry against the retry budget the caller passes in.
     *
     * @param readBack    the read-back
     * @param attempts    the attempts spent so far, at least 0
     * @param retryBudget the budget, at least 0
     * @return {@link Decision#KEEP} for a verified read-back, otherwise {@link Decision#RETRY} while the budget allows
     *         another attempt and {@link Decision#PENDING} when it is spent
     * @throws IllegalArgumentException if an attempt count is negative
     */
    public static Decision decide(ReadBack readBack, int attempts, int retryBudget) {
        Objects.requireNonNull(readBack, "readBack");
        if (attempts < 0 || retryBudget < 0) {
            throw new IllegalArgumentException("An attempt count is not negative: " + attempts + ", " + retryBudget);
        }
        if (readBack.state() == State.VERIFIED) {
            return Decision.KEEP;
        }
        return attempts < retryBudget ? Decision.RETRY : Decision.PENDING;
    }

    /**
     * The keep rule: a plan whose linkage is {@code not_orchestrated} or {@code detached} keeps no envelope, because it
     * emits no landing to an inbox.
     *
     * @param planId   the plan
     * @param envelope the undelivered envelope
     * @param linkage  the plan's epic linkage
     * @return the record to keep; empty when the linkage keeps no envelope
     */
    public static Optional<LandingRecord> keepable(String planId, LandingEnvelope envelope, Linkage linkage) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(envelope, "envelope");
        Objects.requireNonNull(linkage, "linkage");
        LandingEnvelopeCodec.planId(envelope).filter(envelopePlanId -> !envelopePlanId.equals(planId))
                .ifPresent(envelopePlanId -> {
                    throw new IllegalArgumentException(
                            "The envelope's plan_id is the plan's: %s, not %s".formatted(planId, envelopePlanId));
                });
        if (!linkage.keepsEnvelope()) {
            return Optional.empty();
        }
        return Optional.of(new LandingRecord(LandingRecord.FORMAT_VERSION, planId, envelope));
    }

    /**
     * Delivers a kept envelope unchanged, and skips one whose {@code plan_id} the store already records.
     *
     * @param kept      the plan's kept envelope
     * @param store     the landing store
     * @param auditSink where the record of a tail repair is handed over
     * @return the record as it was appended; empty when the plan keeps no envelope or the store records the plan
     * @throws StoreRefusal         if the kept envelope is unreadable
     * @throws IllegalStateException if the store records the plan between the check and the append, or cannot
     *                               establish the plan's presence because an unreadable landing line makes it
     *                               indeterminate; the refusal names the plan and nothing is written then
     */
    public static Optional<LandingRecord> reconcile(KeptLandingEnvelope kept, LandingStore store, AuditSink auditSink) {
        Objects.requireNonNull(kept, "kept");
        Objects.requireNonNull(store, "store");
        if (store.find(kept.planId()).isPresent()) {
            return Optional.empty();
        }
        var envelope = kept.read();
        if (envelope.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(store.append(auditSink,
                new LandingRecord(LandingRecord.FORMAT_VERSION, kept.planId(), envelope.get())));
    }
}
