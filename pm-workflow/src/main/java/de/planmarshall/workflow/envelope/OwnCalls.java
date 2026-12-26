/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.text.HiddenCharacters;
import de.planmarshall.workflow.task.TaskRefusal;

/**
 * Reads the parameter {@code own_calls:list<schema[own-call]>} of {@code submit:TASK-NNN} (PM-WF-11; Phase Workflows
 * § Own Calls of a Writer, <em>Submission</em>): the items of the named parameter schema {@value #SCHEMA}.
 * <p>
 * The parameter is required: a submit without it is refused, and an empty list states that the task settled nothing
 * the plan left open. A list of more than {@value OwnCall#MAX_ITEMS} items, an item that is no object, a member the
 * schema does not declare, a member of another type, an unknown {@code kind}, a member beyond its bounds and a
 * shortcut without its {@code site}, {@code limit} or {@code ends_when} are refused with
 * {@link TaskRefusal#INVALID_LINK_ARGS} and a detail that names the item, {@code own_calls[<index>]}, and its member.
 * So is a text with a hidden character of the one table ({@link HiddenCharacters}), with its class and position: the
 * section of the own calls refuses such a value, so a stored one could never be shown.
 * The bounds themselves are the one validation of {@link OwnCall}; this reader adds the shape of the parameter.
 * <p>
 * The reader judges the shape alone. Whether an item fits the plan's records and the task's changes is
 * {@link OwnCallChecks}.
 *
 * @since 0.1
 */
@UtilityClass
public class OwnCalls {

    /** The name of the named parameter schema of one item. */
    public static final String SCHEMA = "own-call";

    /** The name of the parameter of {@code submit:TASK-NNN}. */
    public static final String PARAMETER = "own_calls";

    private static final String MEMBER_CALL = "call";
    private static final String MEMBER_OPTIONS = "options";
    private static final String MEMBER_REASON = "reason";
    private static final String MEMBER_TOUCHES = "touches";
    private static final String MEMBER_KIND = "kind";
    private static final String MEMBER_SITE = "site";
    private static final String MEMBER_LIMIT = "limit";
    private static final String MEMBER_ENDS_WHEN = "ends_when";

    private static final Set<String> MEMBERS = Set.of(MEMBER_CALL, MEMBER_OPTIONS, MEMBER_REASON, MEMBER_TOUCHES,
            MEMBER_KIND, MEMBER_SITE, MEMBER_LIMIT, MEMBER_ENDS_WHEN);

    /**
     * What a read of the parameter found.
     *
     * @since 0.1
     */
    public sealed interface Read permits Calls, Refused {
    }

    /**
     * The parameter was read.
     *
     * @param calls the own calls, in their order; empty when the task settled nothing the plan left open
     * @since 0.1
     */
    public record Calls(List<OwnCall> calls) implements Read {

        /** @throws NullPointerException if the list or a call is {@code null} */
        public Calls {
            calls = List.copyOf(Objects.requireNonNull(calls, "calls"));
        }
    }

    /**
     * The parameter was refused with {@code invalid_link_args}.
     *
     * @param detail what the refusal says, naming the item where one is at fault
     * @since 0.1
     */
    public record Refused(String detail) implements Read {

        /** @throws NullPointerException if the detail is {@code null} */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }

        /** @return the closed refusal of the submit, {@code invalid_link_args} */
        public TaskRefusal refusal() {
            return TaskRefusal.INVALID_LINK_ARGS;
        }
    }

    /**
     * @param index the position of an item in the parameter, from 0
     * @return the name of the item in a refusal, {@code own_calls[<index>]}
     */
    public static String item(int index) {
        return "%s[%d]".formatted(PARAMETER, index);
    }

    /**
     * Reads the parameter as the link's arguments carry it: a list of objects of text and lists of text.
     *
     * @param argument the value of {@code own_calls}; {@code null} when the submit carries no such parameter
     * @return the own calls, or the refusal naming what is at fault
     */
    public static Read read(@Nullable List<?> argument) {
        if (argument == null) {
            return new Refused("the required parameter '%s' is missing".formatted(PARAMETER));
        }
        if (argument.size() > OwnCall.MAX_ITEMS) {
            return new Refused("'%s' holds at most %d items: %d".formatted(PARAMETER, OwnCall.MAX_ITEMS,
                    argument.size()));
        }
        var calls = new ArrayList<OwnCall>();
        for (var index = 0; index < argument.size(); index++) {
            if (!(argument.get(index) instanceof Map<?, ?> members)) {
                return new Refused("%s is no object of the schema %s".formatted(item(index), SCHEMA));
            }
            try {
                calls.add(readItem(members));
            } catch (IllegalArgumentException e) {
                return new Refused("%s: %s".formatted(item(index), e.getMessage()));
            }
        }
        return new Calls(calls);
    }

    private static OwnCall readItem(Map<?, ?> members) {
        for (var name : members.keySet()) {
            if (!(name instanceof String known) || !MEMBERS.contains(known)) {
                throw new IllegalArgumentException("'%s' is no member of the schema %s".formatted(name, SCHEMA));
            }
        }
        var kindName = text(members, MEMBER_KIND, true).orElseThrow();
        var kind = OwnCall.Kind.fromWireName(kindName).orElseThrow(
                () -> new IllegalArgumentException("'kind' is design or shortcut: " + kindName));
        var call = OwnCall.builder()
                .call(text(members, MEMBER_CALL, true).orElseThrow())
                .options(texts(members, MEMBER_OPTIONS))
                .reason(text(members, MEMBER_REASON, true).orElseThrow())
                .touches(texts(members, MEMBER_TOUCHES))
                .kind(kind)
                .site(text(members, MEMBER_SITE, false).orElse(null))
                .limit(text(members, MEMBER_LIMIT, false).orElse(null))
                .endsWhen(text(members, MEMBER_ENDS_WHEN, false).orElse(null))
                .build();
        refuseHidden(MEMBER_CALL, call.call());
        call.options().forEach(option -> refuseHidden(MEMBER_OPTIONS, option));
        refuseHidden(MEMBER_REASON, call.reason());
        refuseHidden(MEMBER_SITE, call.site());
        refuseHidden(MEMBER_LIMIT, call.limit());
        refuseHidden(MEMBER_ENDS_WHEN, call.endsWhen());
        return call;
    }

    /** Refuses a text no section could render: the writer can still correct it at the submit. */
    private static void refuseHidden(String member, @Nullable String text) {
        if (text == null) {
            return;
        }
        HiddenCharacters.first(text).ifPresent(hidden -> {
            throw new IllegalArgumentException("'%s' holds hidden_characters (%s) at position %d"
                    .formatted(member, hidden.kind().wireName(), hidden.position()));
        });
    }

    private static Optional<String> text(Map<?, ?> members, String member, boolean required) {
        var value = members.get(member);
        if (value == null) {
            if (required) {
                throw new IllegalArgumentException("'%s' is required".formatted(member));
            }
            return Optional.empty();
        }
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("'%s' is text".formatted(member));
        }
        return Optional.of(text);
    }

    private static List<String> texts(Map<?, ?> members, String member) {
        if (!(members.get(member) instanceof List<?> values)) {
            throw new IllegalArgumentException("'%s' is required and is a list of text".formatted(member));
        }
        var texts = new ArrayList<String>();
        for (var value : values) {
            if (!(value instanceof String text)) {
                throw new IllegalArgumentException("'%s' is a list of text".formatted(member));
            }
            texts.add(text);
        }
        return List.copyOf(texts);
    }
}
