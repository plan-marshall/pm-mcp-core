/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The context summary of a chat, {@code context: {knows: [{key, args}], as_of}} (State Catalogue, What a Chat Knows:
 * The context summary): what the role was last given, as message keys {@code chat.knows.*}, and the instant it was
 * read from the store.
 * <p>
 * {@link ChatCore} derives it from the same reading of the subject it renders the pushed core from, so the summary of
 * {@code chat.open} and the one of a turn's core differ only by what the subject changed between them.
 *
 * @param knows what the role is given, in the order of the core
 * @param asOf  the instant the subject was read from the store
 * @since 0.1
 */
public record ChatContextSummary(List<Knows> knows, Instant asOf) {

    /** The message key of a description the core holds. */
    public static final String KEY_DESCRIPTION = "chat.knows.description";

    /** The message key of the tasks, with the argument {@code count}. */
    public static final String KEY_TASKS = "chat.knows.tasks";

    /** The message key of the phase, with the argument {@code phase}. */
    public static final String KEY_PHASE = "chat.knows.phase";

    /** The message key of the instance version, with the argument {@code version}. */
    public static final String KEY_VERSION = "chat.knows.version";

    /** The message key of the sources, with the argument {@code count}. */
    public static final String KEY_SOURCES = "chat.knows.sources";

    /** The message key of the rows, with the argument {@code count}. */
    public static final String KEY_ROWS = "chat.knows.rows";

    /** The message key of the register items, with the argument {@code count}. */
    public static final String KEY_ITEMS = "chat.knows.items";

    /** The message key of the decision, with the argument {@code id}. */
    public static final String KEY_DECISION = "chat.knows.decision";

    /** The message key of the record of ended work, with the argument {@code outcome}. */
    public static final String KEY_RECORD = "chat.knows.record";

    /** The member that lists what is known. */
    public static final String MEMBER_KNOWS = "knows";

    /** The member that carries the instant of the reading. */
    public static final String MEMBER_AS_OF = "as_of";

    /** The member of an entry that carries its message key. */
    public static final String MEMBER_KEY = "key";

    /** The member of an entry that carries its arguments. */
    public static final String MEMBER_ARGS = "args";

    private static final String ARG_COUNT = "count";

    private static final Set<String> KEYS = Set.of(KEY_DESCRIPTION, KEY_TASKS, KEY_PHASE, KEY_VERSION, KEY_SOURCES,
            KEY_ROWS, KEY_ITEMS, KEY_DECISION, KEY_RECORD);

    /** @throws NullPointerException if a component or an entry is {@code null} */
    public ChatContextSummary {
        knows = List.copyOf(Objects.requireNonNull(knows, MEMBER_KNOWS));
        Objects.requireNonNull(asOf, "asOf");
    }

    /**
     * The summary as a primitive's fact.
     *
     * @return the map {@code {knows: [{key, args}], as_of}}, {@code as_of} as an ISO-8601 instant
     */
    public Map<String, Object> toFacts() {
        var facts = new LinkedHashMap<String, Object>();
        facts.put(MEMBER_KNOWS, knows.stream().map(Knows::toFacts).toList());
        facts.put(MEMBER_AS_OF, asOf.toString());
        return Map.copyOf(facts);
    }

    /**
     * One thing the role is given: a message key of {@code chat.knows.*} with its arguments.
     *
     * @param key  the message key
     * @param args the arguments of the key, by name
     * @since 0.1
     */
    public record Knows(String key, Map<String, String> args) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the key is none of the specification's {@code chat.knows.*} keys
         */
        public Knows {
            Objects.requireNonNull(key, MEMBER_KEY);
            if (!KEYS.contains(key)) {
                throw new IllegalArgumentException("Not a message key of the context summary: " + key);
            }
            args = Map.copyOf(Objects.requireNonNull(args, MEMBER_ARGS));
        }

        /** @return the entry of a description the core holds, whole or as its start */
        public static Knows description() {
            return new Knows(KEY_DESCRIPTION, Map.of());
        }

        /**
         * @param count the number of tasks
         * @return the entry of the tasks
         */
        public static Knows tasks(int count) {
            return counted(KEY_TASKS, count);
        }

        /**
         * @param phase the phase of the subject
         * @return the entry of the phase
         */
        public static Knows phase(String phase) {
            return new Knows(KEY_PHASE, Map.of("phase", phase));
        }

        /**
         * @param version the instance version in force
         * @return the entry of the version
         */
        public static Knows version(int version) {
            return new Knows(KEY_VERSION, Map.of("version", Integer.toString(version)));
        }

        /**
         * @param count the number of sources
         * @return the entry of the sources
         */
        public static Knows sources(int count) {
            return counted(KEY_SOURCES, count);
        }

        /**
         * @param count the number of rows
         * @return the entry of the rows
         */
        public static Knows rows(int count) {
            return counted(KEY_ROWS, count);
        }

        /**
         * @param count the number of register items
         * @return the entry of the items
         */
        public static Knows items(int count) {
            return counted(KEY_ITEMS, count);
        }

        /**
         * @param id the id of the decision
         * @return the entry of the decision
         */
        public static Knows decision(String id) {
            return new Knows(KEY_DECISION, Map.of("id", id));
        }

        /**
         * @param outcome the outcome of the ended work
         * @return the entry of the archived record
         */
        public static Knows archived(String outcome) {
            return new Knows(KEY_RECORD, Map.of("outcome", outcome));
        }

        /** @return the entry as the map {@code {key, args}} */
        public Map<String, Object> toFacts() {
            return Map.of(MEMBER_KEY, key, MEMBER_ARGS, args);
        }

        private static Knows counted(String key, int count) {
            return new Knows(key, Map.of(ARG_COUNT, Integer.toString(count)));
        }
    }
}
