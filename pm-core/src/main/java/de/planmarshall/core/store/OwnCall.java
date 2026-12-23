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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One own call of a writer (PM-WF-11; Phase Workflows § Own Calls of a Writer): a choice the intent record, the outline
 * and the plan task left open, as the item of the named parameter schema {@code own-call} states it on
 * {@code submit:TASK-NNN}.
 * <p>
 * The record is the one validated shape of an item. Its bounds are the schema's: {@code call} and {@code reason} of
 * {@value #TEXT_MIN} to {@value #TEXT_MAX} characters, one to {@value #OPTIONS_MAX} {@code options} of 1 to
 * {@value #OPTION_MAX} characters, {@code touches} naming items of the intent record ({@code AC-<n>}, {@code CN-<n>},
 * {@code NG-<n>}, {@code DC-<n>}) or a deliverable ({@code D<n>}), each once, and the {@code kind}. A
 * {@link Kind#SHORTCUT} carries its {@code site} (a path of the task's changed paths with a line,
 * {@code <path>:<line>}), its {@code limit} and its {@code ends_when}, each of 1 to {@value #TEXT_MAX} characters; a
 * {@link Kind#DESIGN} call carries none of the three. Lengths are counted in code points.
 * <p>
 * A violation is an {@link IllegalArgumentException} whose message names the member, so the reader of a submit can
 * refuse the item by its member, and the codec of the task record refuse a stored item the same way.
 *
 * @param call     what was chosen
 * @param options  the alternatives weighed
 * @param reason   why, naming the evidence
 * @param touches  the identifiers of the intent record and the outline the call concerns; may be empty
 * @param kind     whether the call is a design choice or a shortcut
 * @param site     the site of a shortcut, {@code <path>:<line>}; {@code null} for a design call
 * @param limit    what the shortcut accepts; {@code null} for a design call
 * @param endsWhen the condition that ends the shortcut; {@code null} for a design call
 * @since 0.1
 */
@Builder
public record OwnCall(String call, List<String> options, String reason, List<String> touches, Kind kind,
@Nullable String site, @Nullable String limit, @Nullable String endsWhen) {

    /** The fewest characters of {@code call} and {@code reason}. */
    public static final int TEXT_MIN = 10;

    /** The most characters of {@code call}, {@code reason}, {@code limit} and {@code ends_when}. */
    public static final int TEXT_MAX = 500;

    /** The most alternatives of {@code options}. */
    public static final int OPTIONS_MAX = 4;

    /** The most characters of one alternative. */
    public static final int OPTION_MAX = 200;

    /** The most own calls of one submit. */
    public static final int MAX_ITEMS = 10;

    /** The form of a {@code touches} identifier. */
    public static final Pattern TOUCHES_ID = Pattern.compile("(AC|CN|NG|DC)-\\d{1,4}|D\\d+");

    /** The form of a {@code touches} identifier that names a decision of the intent record. */
    public static final Pattern DECISION_ID = Pattern.compile("DC-\\d{1,4}");

    private static final Pattern DELIVERABLE_ID = Pattern.compile("D(\\d+)");
    private static final Pattern SITE_FORM = Pattern.compile("(.+):([1-9]\\d{0,8})");

    private static final String MEMBER_SITE = "site";

    /** The kind of an own call. */
    public enum Kind {
        /** A choice between alternatives of the design. */
        DESIGN("design"),
        /** A deliberate shortcut, with its site, its limit and the condition that ends it. */
        SHORTCUT("shortcut");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a record and in a submit */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a record or a submit
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Kind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * An own call the accepting transaction recorded: the call with the identifier of its decision-log record at the
     * decision point {@code execute.own-call}, which is the name of the own call.
     *
     * @param decisionId the identifier of the decision-log record, {@code D-<n>}
     * @param call       the own call as it was submitted
     * @since 0.1
     */
    public record Recorded(String decisionId, OwnCall call) {

        private static final Pattern RECORD_ID = Pattern.compile("D-\\d{4,7}");

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the identifier is no decision id
         */
        public Recorded {
            Objects.requireNonNull(decisionId, "decisionId");
            Objects.requireNonNull(call, "call");
            if (!RECORD_ID.matcher(decisionId).matches()) {
                throw new IllegalArgumentException("'decision_id' is no decision id: " + decisionId);
            }
        }
    }

    /**
     * Validates the item against the bounds of the schema {@code own-call} and copies its lists.
     *
     * @throws NullPointerException     if a required component or an element is {@code null}
     * @throws IllegalArgumentException if a member lies outside its bounds, {@code touches} names an identifier of
     *                                  another form or one twice, a shortcut lacks one of its three members or a design
     *                                  call carries one; the message names the member
     */
    public OwnCall {
        Objects.requireNonNull(call, "call");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(kind, "kind");
        options = List.copyOf(Objects.requireNonNull(options, "options"));
        touches = List.copyOf(Objects.requireNonNull(touches, "touches"));
        bounded(call, "call", TEXT_MIN, TEXT_MAX);
        bounded(reason, "reason", TEXT_MIN, TEXT_MAX);
        if (options.isEmpty() || options.size() > OPTIONS_MAX) {
            throw new IllegalArgumentException(
                    "'options' holds 1 to %d alternatives: %d".formatted(OPTIONS_MAX, options.size()));
        }
        options.forEach(option -> bounded(option, "options[]", 1, OPTION_MAX));
        for (var touched : touches) {
            if (!TOUCHES_ID.matcher(touched).matches()) {
                throw new IllegalArgumentException("'touches' names no AC-, CN-, NG-, DC- or D identifier: " + touched);
            }
        }
        if (new HashSet<>(touches).size() != touches.size()) {
            throw new IllegalArgumentException("'touches' names each identifier once");
        }
        if (kind == Kind.SHORTCUT) {
            var siteOfShortcut = requireShortcutMember(site, MEMBER_SITE);
            requireShortcutMember(limit, "limit");
            requireShortcutMember(endsWhen, "ends_when");
            if (!SITE_FORM.matcher(siteOfShortcut).matches()) {
                throw new IllegalArgumentException("'site' is no path with a line, <path>:<line>: " + site);
            }
        } else {
            requireDesignLacks(site, MEMBER_SITE);
            requireDesignLacks(limit, "limit");
            requireDesignLacks(endsWhen, "ends_when");
        }
    }

    private static void bounded(String value, String member, int min, int max) {
        var length = value.codePointCount(0, value.length());
        if (length < min || length > max || value.isBlank()) {
            throw new IllegalArgumentException(
                    "'%s' holds %d to %d characters: %d".formatted(member, min, max, length));
        }
    }

    private static String requireShortcutMember(@Nullable String value, String member) {
        if (value == null) {
            throw new IllegalArgumentException("'%s' is required of a shortcut".formatted(member));
        }
        bounded(value, member, 1, TEXT_MAX);
        return value;
    }

    private static void requireDesignLacks(@Nullable String value, String member) {
        if (value != null) {
            throw new IllegalArgumentException("'%s' is a member of a shortcut only".formatted(member));
        }
    }

    /** @return the path of a shortcut's site, without its line; empty for a design call */
    public Optional<String> sitePath() {
        if (site == null) {
            return Optional.empty();
        }
        var matcher = SITE_FORM.matcher(site);
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    /** @return the identifiers of {@code touches} that name a decision of the intent record, {@code DC-<n>} */
    public List<String> touchedDecisions() {
        return touches.stream().filter(touched -> DECISION_ID.matcher(touched).matches()).toList();
    }

    /**
     * @param touched an identifier of {@code touches}
     * @return the number of the deliverable the identifier names; empty when it names an item of the intent record
     */
    public static Optional<Integer> deliverableNumber(String touched) {
        var matcher = DELIVERABLE_ID.matcher(Objects.requireNonNull(touched, "touched"));
        if (!matcher.matches() || matcher.group(1).length() > 9) {
            return Optional.empty();
        }
        return Optional.of(Integer.parseInt(matcher.group(1)));
    }
}
