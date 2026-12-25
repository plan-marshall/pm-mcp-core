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
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.RoleName;

/**
 * The chat record kept with its subject (Store Schemas § Chat Records): the chat's id, its subject (kind and id), the
 * routed role, its scope and its state. The store names its file {@code chat-<subject_kind>-<subject_id>.json} in the
 * subject's chat directory.
 * <p>
 * A subject has one open chat at a time. The record is replaced as a whole by the store when the chat is opened or its
 * state changes, so one subject holds one record at the subject's stated location.
 *
 * @param chatId  the chat id, minted at {@code chat.open}
 * @param subject the subject the chat is about
 * @param role    the routed planning role
 * @param scope   the subject's scope, which locates the record
 * @param state   whether the chat is open, ended or carried
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ChatRecord(ChatId chatId, Subject subject, String role, Scope scope, State state) {

    /** The format version of a chat record that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the role is not a role name
     */
    public ChatRecord {
        Objects.requireNonNull(chatId, "chatId");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(role, "role");
        if (!RoleName.matches(role)) {
            throw new IllegalArgumentException("Not a role name: " + role);
        }
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(state, "state");
    }

    /** @return whether the chat is open */
    public boolean isOpen() {
        return state == State.OPEN;
    }

    /**
     * The kind of a chat subject.
     *
     * @since 0.1
     */
    public enum SubjectKind {
        /** A live plan. */
        PLAN("plan"),
        /** A live epic. */
        EPIC("epic"),
        /** An epic's decomposition draft. */
        DECOMPOSITION_DRAFT("decomposition_draft"),
        /** An epic's register. */
        REGISTER("register"),
        /** One item of an epic's register. */
        REGISTER_ITEM("register_item"),
        /** A decision. */
        DECISION("decision"),
        /** A start's entry of a plan. */
        START_PLAN("start_plan"),
        /** A start's entry of an epic. */
        START_EPIC("start_epic"),
        /** An ended plan. */
        ENDED_PLAN("ended_plan"),
        /** An ended epic. */
        ENDED_EPIC("ended_epic");

        private final String wireName;

        SubjectKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a kind in a record
         * @return the kind of that name; empty if no kind has it
         */
        public static Optional<SubjectKind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The subject of a chat: its kind and its id.
     *
     * @param kind the kind of subject
     * @param id   the subject's identifier
     * @since 0.1
     */
    public record Subject(SubjectKind kind, String id) {

        /** The grammar of a subject id: no path separator, 1 to 128 characters, safe as a file name segment. */
        public static final Pattern ID_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$");

        /**
         * @throws NullPointerException     if the kind or the id is {@code null}
         * @throws IllegalArgumentException if the id breaks {@link #ID_PATTERN}
         */
        public Subject {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            if (!ID_PATTERN.matcher(id).matches()) {
                throw new IllegalArgumentException("Not a chat subject id: " + id);
            }
        }
    }

    /**
     * The type of a chat's scope.
     *
     * @since 0.1
     */
    public enum ScopeType {
        /** A plan scope, named by its plan id. */
        PLAN("plan", true),
        /** An epic scope, named by its epic id. */
        EPIC("epic", true),
        /** The pending entry of a start, named by its entry id; the scope of a decision asked in the entry. */
        ENTRY("entry", true),
        /** The project's workspace scope, which has no id. */
        WORKSPACE("workspace", false);

        private final String wireName;
        private final boolean named;

        ScopeType(String wireName, boolean named) {
            this.wireName = wireName;
            this.named = named;
        }

        /** @return the name of the scope type in a record */
        public String wireName() {
            return wireName;
        }

        /** @return whether a scope of this type carries an id */
        public boolean isNamed() {
            return named;
        }

        /**
         * @param wireName the name of a scope type in a record
         * @return the type of that name; empty if no type has it
         */
        public static Optional<ScopeType> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(type -> type.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The scope of a chat.
     *
     * @param type the type of the scope
     * @param id   the plan, epic or entry id; {@code null} for the workspace scope
     * @since 0.1
     */
    public record Scope(ScopeType type, @Nullable String id) {

        /** The grammar of a named scope's id, matching the schema's {@code scope.id} pattern. */
        public static final Pattern ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

        /**
         * @throws NullPointerException     if the type is {@code null}
         * @throws IllegalArgumentException if a named scope has no id, the workspace scope has one, or the id breaks the
         *                                  identifier grammar
         */
        public Scope {
            Objects.requireNonNull(type, "type");
            if (type.isNamed() != (id != null)) {
                throw new IllegalArgumentException("A scope of type '%s' %s an id".formatted(type.wireName(),
                        type.isNamed() ? "requires" : "carries no"));
            }
            if (id != null && !ID_PATTERN.matcher(id).matches()) {
                throw new IllegalArgumentException("'scope.id' is not an identifier: " + id);
            }
        }

        /**
         * @param expected the scope type the location needs
         * @param relative the location the scope is part of
         * @return the location when the scope has the expected type
         * @throws IllegalArgumentException if the scope has another type
         */
        String requireType(ScopeType expected, String relative) {
            if (type != expected) {
                throw new IllegalArgumentException(
                        "The location needs a scope of type '%s', not '%s'".formatted(expected.wireName(),
                                type.wireName()));
            }
            return relative;
        }
    }

    /**
     * The state of a chat record.
     *
     * @since 0.1
     */
    public enum State {
        /** The chat is open. */
        OPEN("open"),
        /** The chat ended. */
        ENDED("ended"),
        /** A called chat carried its accepted proposal to the caller and closed. */
        PROPOSED("proposed");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a state in a record
         * @return the state of that name; empty if no state has it
         */
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(state -> state.wireName.equals(wireName)).findFirst();
        }
    }
}
