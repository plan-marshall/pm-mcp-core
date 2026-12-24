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
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One item of an epic's findings and watches registers {@code register.jsonl} (Store Schemas § Findings and Watches
 * Registers): a finding — a problem no plan owns yet — or a watch — an observation the epic checks again when its
 * trigger fires.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/register-item.schema.json} in that
 * file's order, with the bounds the file states; {@code EpicRegisterItemSchemaParityTest} holds the record and the file
 * together. {@code drop_reason} and {@code disposition_origin} are the optional members the schema declares; every
 * other member is required, and
 * {@code trigger} and {@code promoted_to} are required-but-nullable, so a document always states them.
 * <p>
 * The record holds the cross-member rules of the schema's descriptions: a watch has a {@code trigger} and a finding has
 * none; {@code promoted_to} is set exactly when the state is {@code promoted}; {@code drop_reason} is set exactly when
 * the state is {@code dropped}. A {@code trigger} names only the members its kind's description declares — a
 * {@code landing} trigger names a {@code plan_id} and no {@code paths}, a {@code base_advanced} trigger names
 * {@code paths} and no {@code plan_id} (ADR {@code doc/adr/core-store/103}).
 * <p>
 * The type carries no writer: {@link EpicRegisterStore} allocates the {@code item_id} and appends the record, and the
 * current record of an item is the last readable line with its {@code item_id}.
 *
 * @param formatVersion the format version of the document; 1
 * @param itemId        the store-assigned identity, {@code EI-} and digits; never reused
 * @param register      the register the item is kept in
 * @param statement     the item's statement, 1 to 2000 characters
 * @param rules         the rules the item bears on, each 1 to 512 characters
 * @param origin        what opened the item
 * @param state         the item's state
 * @param dropReason    why a dropped item was dropped; set exactly when the state is {@code dropped}
 * @param trigger       what makes the epic check a watch again; set exactly for a watch
 * @param promotedTo    the plan id of the row a promoted item became; set exactly when the state is {@code promoted}
 * @param dispositionOrigin the chat and the turn of the proposal behind the disposition that wrote this record
 *                          (PM-WF-24), carried from the review draft; {@code null} for a record no chat led to. It
 *                          never replaces {@code origin}, which says what opened the item
 * @param openedAt      when the item was opened
 * @param updatedAt     the item's last write
 * @since 0.1
 */
@Builder
public record EpicRegisterItem(int formatVersion, String itemId, Register register, String statement,
List<String> rules, Origin origin, State state, @Nullable String dropReason, @Nullable Trigger trigger,
@Nullable String promotedTo, @Nullable ChatOrigin dispositionOrigin, Instant openedAt, Instant updatedAt) {

    /** The one format version of the register-item document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of an item id, the schema file's pattern. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern ITEM_ID = Pattern.compile("^EI-[0-9]+$");

    /** The grammar of a plan id, the schema file's pattern. */
    static final Pattern PLAN_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /** The greatest length of a statement. */
    public static final int STATEMENT_MAX_LENGTH = 2000;

    /** The length bound of one rule, the specification's submit bound. */
    public static final int RULE_MAX_LENGTH = 512;

    /** The greatest length of a drop reason. */
    public static final int DROP_REASON_MAX_LENGTH = 2000;

    /**
     * @throws IllegalArgumentException if a member is out of its bound or a cross-member rule is broken
     * @throws NullPointerException     if a non-nullable value is {@code null}
     */
    @SuppressWarnings("java:S3776") // one check per member and cross-member rule of the schema, by design
    public EpicRegisterItem {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(itemId, "itemId");
        if (!ITEM_ID.matcher(itemId).matches()) {
            throw new IllegalArgumentException("'item_id' is not an item id: " + itemId);
        }
        Objects.requireNonNull(register, "register");
        Objects.requireNonNull(statement, "statement");
        var statementLength = statement.codePointCount(0, statement.length());
        if (statementLength < 1 || statementLength > STATEMENT_MAX_LENGTH) {
            throw new IllegalArgumentException("a statement is 1 to %d characters: %d".formatted(
                    STATEMENT_MAX_LENGTH, statementLength));
        }
        rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
        for (var rule : rules) {
            Objects.requireNonNull(rule, "rule");
            var ruleLength = rule.codePointCount(0, rule.length());
            if (ruleLength < 1 || ruleLength > RULE_MAX_LENGTH) {
                throw new IllegalArgumentException("a rule is 1 to %d characters: %d".formatted(RULE_MAX_LENGTH,
                        ruleLength));
            }
        }
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(openedAt, "openedAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        var watch = register == Register.WATCHES;
        if (watch != (trigger != null)) {
            throw new IllegalArgumentException("a trigger is set exactly for a watch: " + register.wireName());
        }
        if ((state == State.PROMOTED) != (promotedTo != null)) {
            throw new IllegalArgumentException("'promoted_to' is set exactly when the state is promoted");
        }
        if (promotedTo != null && !PLAN_ID.matcher(promotedTo).matches()) {
            throw new IllegalArgumentException("'promoted_to' is not a plan id: " + promotedTo);
        }
        if ((state == State.DROPPED) != (dropReason != null)) {
            throw new IllegalArgumentException("'drop_reason' is set exactly when the state is dropped");
        }
        if (dropReason != null) {
            var reasonLength = dropReason.codePointCount(0, dropReason.length());
            if (reasonLength < 1 || reasonLength > DROP_REASON_MAX_LENGTH) {
                throw new IllegalArgumentException("a drop_reason is 1 to %d characters: %d".formatted(
                        DROP_REASON_MAX_LENGTH, reasonLength));
            }
        }
    }

    /**
     * The two registers of the epic (Store Schemas § Findings and Watches Registers, {@code register}).
     *
     * @since 0.1
     */
    public enum Register {
        /** A problem no plan owns yet, to be fixed. */
        FINDINGS("findings"),
        /** An observation to check again when its trigger fires. */
        WATCHES("watches");

        private final String wireName;

        Register(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the register; empty for an undeclared value
         */
        public static Optional<Register> of(String wireName) {
            return Arrays.stream(values()).filter(register -> register.wireName.equals(wireName))
                    .findFirst();
        }
    }

    /**
     * The state of an item (Store Schemas § Findings and Watches Registers, {@code state}).
     *
     * @since 0.1
     */
    public enum State {
        /** Not decided yet. */
        OPEN("open"),
        /** Kept as a finding, or moved to the watches. */
        KEPT("kept"),
        /** Dropped, with the reason in {@code drop_reason}. */
        DROPPED("dropped"),
        /** Became a staged row, whose plan id is {@code promoted_to}. */
        PROMOTED("promoted");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the state; empty for an undeclared value
         */
        public static Optional<State> of(String wireName) {
            return Arrays.stream(values()).filter(state -> state.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * What opened an item (Store Schemas § Findings and Watches Registers, {@code origin}).
     *
     * @param kind what kind of surface opened it
     * @param ref  the plan id of the landing or the message id of the plan's message; {@code null} for an observation
     * @since 0.1
     */
    public record Origin(OriginKind kind, @Nullable String ref) {

        /** @throws NullPointerException if the kind is {@code null} */
        public Origin {
            Objects.requireNonNull(kind, "kind");
        }
    }

    /**
     * What kind of surface opened an item (Store Schemas § Findings and Watches Registers, {@code origin.kind}).
     *
     * @since 0.1
     */
    public enum OriginKind {
        /** A landing of the epic. */
        LANDING("landing"),
        /** A plan's message. */
        MESSAGE("message"),
        /** An observation of an epic task. */
        OBSERVATION("observation");

        private final String wireName;

        OriginKind(String wireName) {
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
        public static Optional<OriginKind> of(String wireName) {
            return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * What makes the epic check a watch again (Store Schemas § Findings and Watches Registers, {@code trigger}).
     *
     * @param kind   the trigger kind
     * @param planId the landing's plan id for a {@code landing} trigger; {@code null} for the epic's next landing
     * @param paths  the paths for a {@code base_advanced} trigger; empty for any advance
     * @since 0.1
     */
    public record Trigger(TriggerKind kind, @Nullable String planId, List<String> paths) {

        /**
         * @throws IllegalArgumentException if a member belongs to the other trigger kind or is out of its bound
         * @throws NullPointerException     if a non-nullable value is {@code null}
         */
        public Trigger {
            Objects.requireNonNull(kind, "kind");
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
            for (var path : paths) {
                Objects.requireNonNull(path, "path");
                if (path.isEmpty()) {
                    throw new IllegalArgumentException("a trigger path is at least 1 character");
                }
            }
            if (planId != null && !PLAN_ID.matcher(planId).matches()) {
                throw new IllegalArgumentException("a trigger's plan_id is not a plan id: " + planId);
            }
            if (kind == TriggerKind.LANDING && !paths.isEmpty()) {
                throw new IllegalArgumentException("a landing trigger names no paths");
            }
            if (kind == TriggerKind.BASE_ADVANCED && planId != null) {
                throw new IllegalArgumentException("a base_advanced trigger names no plan_id");
            }
        }
    }

    /**
     * The kind of a watch's trigger (Store Schemas § Findings and Watches Registers, {@code trigger.kind}).
     *
     * @since 0.1
     */
    public enum TriggerKind {
        /** The next landing of the epic, or the landing of the named row. */
        LANDING("landing"),
        /** The next advance of the default branch, optionally touching one of the named paths. */
        BASE_ADVANCED("base_advanced");

        private final String wireName;

        TriggerKind(String wireName) {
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
        public static Optional<TriggerKind> of(String wireName) {
            return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
        }
    }
}
