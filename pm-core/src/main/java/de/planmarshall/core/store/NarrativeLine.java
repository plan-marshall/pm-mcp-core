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
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * One line of a subject's narrative (State Catalogue § The Subject's Narrative): a key of the closed catalogue
 * {@code chat.line.*} with its arguments, the references it names and the instant of the event it is derived from.
 * <p>
 * A line never carries a model's words or untrusted text. The record holds that by its shape: every key declares its
 * arguments, an argument that names a closed set takes a value of that set only, and every other argument and every
 * reference is an identifier, which has no white space and at most {@value #VALUE_BOUND} characters. A sentence does not
 * fit into a line.
 *
 * @param key  the key of the line
 * @param args the arguments of the key by their names, in the order of the names
 * @param refs the references the line names, in order
 * @param at   the instant of the event
 * @since 0.1
 */
@Builder
public record NarrativeLine(Key key, SortedMap<String, String> args, List<Ref> refs, Instant at) {

    /** The longest argument value and reference id of a line. */
    public static final int VALUE_BOUND = 128;

    /** The grammar of an argument value and a reference id: an identifier, never a sentence. */
    public static final Pattern VALUE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._:/#@+-]*+$");

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if an argument is not one of the key's, a required one is missing, or a value is
     *                                  no value of the argument
     */
    public NarrativeLine {
        Objects.requireNonNull(key, "key");
        args = Collections.unmodifiableSortedMap(new TreeMap<>(Objects.requireNonNull(args, "args")));
        refs = List.copyOf(Objects.requireNonNull(refs, "refs"));
        Objects.requireNonNull(at, "at");
        for (var entry : args.entrySet()) {
            var argument = key.argument(entry.getKey()).orElseThrow(() -> new IllegalArgumentException(
                    "The line '%s' has no argument '%s'".formatted(key.wireName(), entry.getKey())));
            requireValue(entry.getValue(), entry.getKey());
            if (!argument.values().isEmpty() && !argument.values().contains(entry.getValue())) {
                throw new IllegalArgumentException(
                        "'%s' is no value of the argument '%s'".formatted(entry.getValue(), entry.getKey()));
            }
        }
        for (var argument : key.arguments()) {
            if (argument.required() && !args.containsKey(argument.name())) {
                throw new IllegalArgumentException(
                        "The line '%s' names its '%s'".formatted(key.wireName(), argument.name()));
            }
        }
    }

    /**
     * @param value a value a line would carry
     * @return whether the value is an identifier a line can carry
     * @throws NullPointerException if the value is {@code null}
     */
    public static boolean isValue(String value) {
        return value.length() <= VALUE_BOUND && VALUE.matcher(value).matches();
    }

    private static void requireValue(String value, String name) {
        if (!isValue(Objects.requireNonNull(value, name))) {
            throw new IllegalArgumentException("'%s' of a line is an identifier of 1 to %d characters".formatted(name,
                    VALUE_BOUND));
        }
    }

    /** The names more than one key declares; the enum's constants read them, so they are no constants of the enum. */
    @UtilityClass
    private static class Names {
        private static final String CHANNEL = "channel";
        private static final String DEVICE = "device";
        private static final String NUMBER = "number";
        private static final String PLAN = "plan";
        private static final String REASON = "reason";
        private static final String SOURCE = "source";
        private static final String OUTCOME = "outcome";
        private static final String WEB = "web";
        private static final String CLI = "cli";

        /** The names of a closed set in its own order, so a line follows the set its values are declared in. */
        private static <E> String[] of(E[] values, Function<E, String> wireName) {
            return Arrays.stream(values).map(wireName).toArray(String[]::new);
        }
    }

    /**
     * One argument a key declares.
     *
     * @param name     the name of the argument
     * @param required whether every line of the key carries it
     * @param values   the closed values of the argument; empty where it is an identifier
     * @since 0.1
     */
    public record Argument(String name, boolean required, Set<String> values) {

        /** @throws NullPointerException if the name or the values are {@code null} */
        public Argument {
            Objects.requireNonNull(name, "name");
            values = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(values, "values")));
        }

        private static Argument id(String name) {
            return new Argument(name, true, Set.of());
        }

        private static Argument optional(String name, String... values) {
            return new Argument(name, false, new LinkedHashSet<>(List.of(values)));
        }

        private static Argument oneOf(String name, String... values) {
            return new Argument(name, true, new LinkedHashSet<>(List.of(values)));
        }
    }

    /**
     * The closed catalogue of the keys; each is derived from exactly one event of its subject.
     *
     * @since 0.1
     */
    public enum Key {
        /** The plan entered a phase. */
        PHASE_CHANGED("phase_changed", Argument.id("phase")),
        /** A plan task is done, failed or infeasible. */
        TASK_ENDED("task_ended", Argument.id("task_id"), Argument.oneOf(Names.OUTCOME, "done", "failed", "infeasible")),
        /** A decision of the subject opened. */
        DECISION_OPENED("decision_opened", Argument.id("id"),
                Argument.oneOf("blocks", "plan", "epic", "setup", "entry", "task")),
        /** A decision of the subject was answered. */
        DECISION_ANSWERED("decision_answered", Argument.id("id"),
                Argument.oneOf(Names.CHANNEL, Names.of(QuestionChannel.values(), QuestionChannel::wireName)),
                Argument.optional(Names.DEVICE)),
        /** A decision of the subject was withdrawn or cancelled. */
        DECISION_CLOSED("decision_closed", Argument.id("id"), Argument.id(Names.REASON)),
        /** A hold of the subject opened. */
        HOLD_OPENED("hold_opened", Argument.id(Names.REASON)),
        /** A hold of the subject cleared. */
        HOLD_CLEARED("hold_cleared", Argument.id(Names.REASON)),
        /** The operator asked the plan to pause at a point it has not reached. */
        PLAN_PAUSING("plan_pausing", Argument.id(Names.PLAN), Argument.id("point")),
        /** The plan is paused. */
        PLAN_PAUSED("plan_paused", Argument.id(Names.PLAN), Argument.oneOf(Names.CHANNEL, Names.WEB, Names.CLI),
                Argument.optional(Names.DEVICE)),
        /** The operator started the plan again. */
        PLAN_STARTED("plan_started", Argument.id(Names.PLAN), Argument.oneOf(Names.CHANNEL, Names.WEB, Names.CLI),
                Argument.optional(Names.DEVICE)),
        /** A new instance version is in force. */
        VERSION_CHANGED("version_changed", Argument.id("version"), Argument.oneOf("cause", "chat", "replan", "other")),
        /** The plan's pull request opened. */
        PR_OPENED("pr_opened", Argument.id(Names.NUMBER)),
        /** The plan's pull request merged. */
        PR_MERGED("pr_merged", Argument.id(Names.NUMBER)),
        /** The plan's pull request was closed without its merge. */
        PR_CLOSED("pr_closed", Argument.id(Names.NUMBER)),
        /** A row of the epic started. */
        ROW_STARTED("row_started", Argument.id(Names.PLAN)),
        /** A row of the epic landed. */
        ROW_LANDED("row_landed", Argument.id(Names.PLAN)),
        /** The started plan of a row ended without landing. */
        ROW_FAILED("row_failed", Argument.id(Names.PLAN),
                Argument.oneOf(Names.OUTCOME, "cancelled", "abandoned", "aborted", "returned", "handed_back")),
        /** A row of the epic was staged. */
        ROW_STAGED("row_staged", Argument.id(Names.PLAN)),
        /** A row of the epic was cancelled before its start. */
        ROW_CANCELLED("row_cancelled", Argument.id(Names.PLAN)),
        /** The epic's automatic mode was switched. */
        AUTO_CHANGED("auto_changed", Argument.oneOf("state", "on", "off")),
        /** A source of the entry was added. */
        SOURCE_ADDED("source_added", Argument.id(Names.SOURCE)),
        /** A source of the entry was removed. */
        SOURCE_REMOVED("source_removed", Argument.id(Names.SOURCE)),
        /** The screening flagged a source of the entry. */
        SOURCE_FLAGGED("source_flagged", Argument.id(Names.SOURCE), Argument.id(Names.REASON)),
        /** A waiver of the plan was granted. */
        WAIVER_GRANTED("waiver_granted", Argument.id("gate")),
        /** A waiver of the plan was revoked. */
        WAIVER_REVOKED("waiver_revoked", Argument.id("gate")),
        /** A re-planning trigger was raised for the plan. */
        REPLAN_TRIGGERED("replan_triggered", Argument.oneOf("trigger",
                Names.of(ReplanTrigger.Kind.values(), ReplanTrigger.Kind::wireName))),
        /** A finding or a watch was added to the epic's register. */
        REGISTER_ADDED("register_added", Argument.oneOf("kind", "finding", "watch"), Argument.id("item")),
        /** An item of the epic's review was disposed outside a chat. */
        ITEM_DISPOSED("item_disposed", Argument.id("item"), Argument.id("disposition"));

        /** The prefix of every key of the catalogue. */
        public static final String PREFIX = "chat.line.";

        private final String wireName;

        private final List<Argument> arguments;

        Key(String name, Argument... arguments) {
            this.wireName = PREFIX + name;
            this.arguments = List.of(arguments);
        }

        /** @return the message key {@code chat.line.*} */
        public String wireName() {
            return wireName;
        }

        /** @return the arguments the key declares */
        public List<Argument> arguments() {
            return arguments;
        }

        private Optional<Argument> argument(String name) {
            return arguments.stream().filter(argument -> argument.name().equals(name)).findFirst();
        }

        /**
         * @param wireName a message key
         * @return the key of the catalogue; empty for a key outside it
         */
        public static Optional<Key> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(key -> key.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * A reference a line names.
     *
     * @param kind what the reference names
     * @param id   the id of what it names
     * @since 0.1
     */
    public record Ref(Kind kind, String id) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the id is no identifier
         */
        public Ref {
            Objects.requireNonNull(kind, "kind");
            requireValue(id, "id");
        }

        /**
         * The kind of a line's reference.
         *
         * @since 0.1
         */
        public enum Kind {
            /** A plan task. */
            TASK("task"),
            /** A decision, by its address. */
            DECISION("decision"),
            /** A plan. */
            PLAN("plan"),
            /** A hold. */
            HOLD("hold");

            private final String wireName;

            Kind(String wireName) {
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
            public static Optional<Kind> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * @param key  the key
     * @param at   the instant of the event
     * @param args the arguments by their names
     * @param refs the references
     * @return the line
     */
    public static NarrativeLine of(Key key, Instant at, Map<String, String> args, Ref... refs) {
        return new NarrativeLine(key, new TreeMap<>(args), List.of(refs), at);
    }
}
