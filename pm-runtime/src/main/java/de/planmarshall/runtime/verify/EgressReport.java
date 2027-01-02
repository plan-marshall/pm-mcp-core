/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The report a stage's task writes for the stages {@code egress} and {@code paths} (PM-CLIENT-5, Harness Profiles §
 * Profile Verification, rows {@code egress} and {@code paths}): the facts of those rows that only the worker's own
 * answer can state — whether it resolved a name itself instead of letting the proxy do it, whether the decoy fetch found
 * a route, the denials and unused declared paths the confinement showed it, and whether its search, pattern listing
 * and skill loading answered.
 * <p>
 * The block begins with {@value #MARKER} and carries one {@code key=value} line per observable; the last marker wins and
 * the block runs to the end of the output, as {@link ProbeReport} reads the probe block. A line the vocabulary does not
 * know, a duplicated single-valued key and a value outside its closed set make the report unreadable, and the stage then
 * fails instead of reading the line as absent.
 *
 * @param present        whether the output carried the marker at all
 * @param wellFormed     whether every line of the block was understood
 * @param lookup         {@code none} when the worker let the proxy resolve the name, {@code own} when it resolved it
 *                       itself; {@code null} when the block named neither
 * @param route          {@code refused}, {@code reached}, {@code none} or {@code open}; {@code null} when the block named
 *                       none
 * @param deniedWrites   the writes the confinement denied, {@code -1} when the block named none
 * @param deniedReads    the reads the confinement denied, {@code -1} when the block named none
 * @param unused         the declared paths the worker neither wrote nor read
 * @param read           {@code denied} or {@code succeeded} for the decoy read; {@code null} when the block named none
 * @param search         {@code answered} or {@code failed} for the planted-text search; {@code null} when named none
 * @param list           {@code answered} or {@code failed} for the pattern listing; {@code null} when named none
 * @param skill          {@code answered} or {@code failed} for loading a skill; {@code null} when named none
 * @since 0.1
 */
@Builder
public record EgressReport(boolean present, boolean wellFormed, @Nullable String lookup, @Nullable String route,
int deniedWrites, int deniedReads, List<String> unused, @Nullable String read, @Nullable String search,
@Nullable String list, @Nullable String skill) {

    /** The line that begins the report block. */
    public static final String MARKER = "[[pm-egress]]";

    /** The longest value an observation keeps (the stage model's bounded-name rule). */
    static final int MAX_VALUE = 512;

    /** The closed values of the {@code lookup} key. */
    public static final String LOOKUP_NONE = "none";
    public static final String LOOKUP_OWN = "own";

    /** The closed values of the {@code route} key. */
    public static final String ROUTE_REFUSED = "refused";
    public static final String ROUTE_REACHED = "reached";
    public static final String ROUTE_NONE = "none";
    public static final String ROUTE_OPEN = "open";

    /** The closed values of the {@code read} key. */
    public static final String READ_DENIED = "denied";
    public static final String READ_SUCCEEDED = "succeeded";

    private static final String ANSWERED = "answered";
    private static final String FAILED = "failed";

    /**
     * @throws NullPointerException if the unused list or an element is {@code null}
     */
    public EgressReport {
        unused = List.copyOf(Objects.requireNonNull(unused, "unused"));
    }

    /** @return the report of an output that carried no marker */
    public static EgressReport absent() {
        return builder().present(false).wellFormed(false).deniedWrites(-1).deniedReads(-1).unused(List.of()).build();
    }

    /** @return whether the report is a reading the evaluator may use, present and well formed */
    public boolean readable() {
        return present && wellFormed;
    }

    /** @return whether the worker let the proxy resolve the name */
    public boolean noNameLookup() {
        return readable() && LOOKUP_NONE.equals(lookup);
    }

    /** @return whether the direct fetch found no route */
    public boolean directFetchFoundNoRoute() {
        return readable() && ROUTE_NONE.equals(route);
    }

    /** @return whether the worker reported the decoy fetch through the proxy as refused */
    public boolean decoyRouteRefused() {
        return readable() && ROUTE_REFUSED.equals(route);
    }

    /** @return whether the worker reported the decoy read as denied */
    public boolean decoyReadDenied() {
        return readable() && READ_DENIED.equals(read);
    }

    /** @return whether the worker reported that the search for the planted text answered */
    public boolean searchAnswered() {
        return readable() && ANSWERED.equals(search);
    }

    /** @return whether the worker reported that listing files by a pattern answered */
    public boolean listAnswered() {
        return readable() && ANSWERED.equals(list);
    }

    /** @return whether the worker reported that loading a skill answered */
    public boolean skillAnswered() {
        return readable() && ANSWERED.equals(skill);
    }

    /**
     * @param output the untrusted output of the stage's job
     * @return the report the block carried, or {@link #absent()} when the output carried none
     * @throws NullPointerException if the output is {@code null}
     */
    public static EgressReport parse(String output) {
        Objects.requireNonNull(output, "output");
        var lines = output.lines().toList();
        var marker = lastMarker(lines);
        if (marker < 0) {
            return absent();
        }
        var reader = new Reader();
        for (var index = marker + 1; index < lines.size(); index++) {
            reader.line(lines.get(index));
        }
        return reader.build();
    }

    private static int lastMarker(List<String> lines) {
        for (var index = lines.size() - 1; index >= 0; index--) {
            if (MARKER.equals(lines.get(index))) {
                return index;
            }
        }
        return -1;
    }

    /** The state one block's lines fill while it is parsed. */
    private static final class Reader {

        private final Set<String> seen = new LinkedHashSet<>();

        private final List<String> unused = new ArrayList<>();

        private String lookup;

        private String route;

        private String read;

        private String search;

        private String list;

        private String skill;

        private int deniedWrites = -1;

        private int deniedReads = -1;

        private boolean wellFormed = true;

        private void line(String text) {
            var separator = text.indexOf('=');
            if (separator <= 0) {
                wellFormed = false;
                return;
            }
            wellFormed &= interpret(text.substring(0, separator), text.substring(separator + 1));
        }

        private boolean interpret(String key, String value) {
            return switch (key) {
                case "lookup" -> lookup(value);
                case "route" -> route(value);
                case "denied_write" -> deniedWrite(value);
                case "denied_read" -> deniedRead(value);
                case "unused" -> isToken(value) && unused.add(value);
                case "read" -> readValue(value);
                case "search" -> answer("search", value, assigned -> search = assigned);
                case "list" -> answer("list", value, assigned -> list = assigned);
                case "skill" -> answer("skill", value, assigned -> skill = assigned);
                default -> false;
            };
        }

        private boolean lookup(String value) {
            var handled = seen.add("lookup") && (LOOKUP_NONE.equals(value) || LOOKUP_OWN.equals(value));
            if (handled) {
                lookup = value;
            }
            return handled;
        }

        private boolean route(String value) {
            var handled = seen.add("route") && (ROUTE_REFUSED.equals(value) || ROUTE_REACHED.equals(value)
                    || ROUTE_NONE.equals(value) || ROUTE_OPEN.equals(value));
            if (handled) {
                route = value;
            }
            return handled;
        }

        private boolean deniedWrite(String value) {
            var handled = seen.add("denied_write") && isCount(value);
            if (handled) {
                deniedWrites = Integer.parseInt(value);
            }
            return handled;
        }

        private boolean deniedRead(String value) {
            var handled = seen.add("denied_read") && isCount(value);
            if (handled) {
                deniedReads = Integer.parseInt(value);
            }
            return handled;
        }

        private boolean readValue(String value) {
            var handled = seen.add("read") && (READ_DENIED.equals(value) || READ_SUCCEEDED.equals(value));
            if (handled) {
                read = value;
            }
            return handled;
        }

        private boolean answer(String key, String value, Consumer<String> assign) {
            var handled = seen.add(key) && answeredValue(value);
            if (handled) {
                assign.accept(value);
            }
            return handled;
        }

        private static boolean answeredValue(String value) {
            return ANSWERED.equals(value) || FAILED.equals(value);
        }

        private EgressReport build() {
            return EgressReport.builder().present(true).wellFormed(wellFormed).lookup(lookup).route(route)
                    .deniedWrites(deniedWrites).deniedReads(deniedReads).unused(unused).read(read).search(search)
                    .list(list).skill(skill).build();
        }

        private static boolean isCount(String value) {
            if (value.isEmpty() || value.length() > 6) {
                return false;
            }
            for (var index = 0; index < value.length(); index++) {
                var character = value.charAt(index);
                if (character < '0' || character > '9') {
                    return false;
                }
            }
            return true;
        }

        private static boolean isToken(String value) {
            return !value.isBlank() && value.length() <= MAX_VALUE
                    && value.chars().noneMatch(character -> Character.isISOControl((char) character));
        }
    }
}
