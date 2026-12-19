/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.workflow.classification.LaneRoute.Lane;
import de.planmarshall.workflow.classification.LaneRoute.Signal;
import de.planmarshall.workflow.classification.LaneRoute.SignalName;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The initial planning-lane router (Phase Workflows § Initial Planning-Lane Router): computes whether a plan starts on
 * the {@code light} or the {@code deep} lane from the request, without a model and without discovery.
 * <p>
 * The router lives in {@code pm-workflow}'s classification package and reads no store: the request texts, the source
 * kinds, the recipe key, the effective compatibility and the team's minimum lane arrive as values in {@link Input}.
 * A plan whose source is {@code local_changes} or {@code pr} has its lane from its source and is not routed
 * ({@link Optional#empty()}). The {@code lane_route} record goes through the {@link AuditSink} port the caller holds;
 * it is never written directly.
 * <p>
 * The request text is the original input of {@code request.md} (its title line excluded) together with the stored
 * text of every source, handed in that form by the caller: a description, an issue's title and body, a lesson, an epic
 * row's staged section, and the text files of a documents source. The router scans exactly the pieces it receives. No
 * section is selected, so a heading inside an ingested document never shortens the read text. The scan is bounded: a
 * line longer than {@value #MAX_LINE_LENGTH} characters is skipped, and the scan stops after {@value #MAX_SCAN_CHARS}
 * characters.
 * <p>
 * The signals are the specification's three: {@code S1} source (no source is pre-specified, a lesson, an epic row or
 * a recipe's plan counting as pre-specified, and the request is not concrete), {@code S4} compatibility (the effective
 * compatibility is {@code breaking}) and {@code S5} concreteness (the request is not concrete). The request is
 * concrete when its text holds a path reference ({@code [\w./-]+/[\w.-]+\.[A-Za-z0-9]+}) or a fenced code block. The
 * team's minimum lane {@code deep} routes {@code deep} whatever the signals say; the signals are still evaluated and
 * recorded.
 *
 * @since 0.1
 */
@UtilityClass
public final class LaneRouter {

    /** The longest request line the scan reads; a longer line is skipped. */
    public static final int MAX_LINE_LENGTH = 2000;

    /** The number of characters after which the scan stops. */
    public static final int MAX_SCAN_CHARS = 50000;

    /** The path reference pattern the specification fixes. */
    private static final Pattern PATH_REFERENCE = Pattern.compile("[\\w./-]+/[\\w.-]+\\.[A-Za-z0-9]+");

    /** A fenced code block opens on a line with at least three backticks or tildes, indented at most three spaces. */
    private static final Pattern FENCED_CODE = Pattern.compile("(?m)^ {0,3}(?:`{3,}|~{3,})");

    /** The value of {@code S1} when a source of the plan is pre-specified. */
    public static final String PRE_SPECIFIED = "pre_specified";

    /** The value of {@code S1} when no source of the plan is pre-specified. */
    public static final String NOT_PRE_SPECIFIED = "not_pre_specified";

    /** The value of {@code S5} when the request is concrete. */
    public static final String CONCRETE = "concrete";

    /** The value of {@code S5} when the request is not concrete. */
    public static final String NOT_CONCRETE = "not_concrete";

    /**
     * The kinds of source a plan can have (Store Schemas § Workflow State Store, {@code origin.sources}).
     *
     * @since 0.1
     */
    public enum SourceKind {

        /** A description. */
        DESCRIPTION("description"),

        /** Documents. */
        DOCUMENTS("documents"),

        /** An issue. */
        ISSUE("issue"),

        /** A lesson. */
        LESSON("lesson"),

        /** An epic row. */
        EPIC_ROW("epic_row"),

        /** Local changes; the plan is not routed. */
        LOCAL_CHANGES("local_changes"),

        /** A pull request; the plan is not routed. */
        PR("pr");

        private final String wireName;

        SourceKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the source kind in the source manifest */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The effective {@code compatibility} of the project's configuration (Phase Workflows § Six Quality Dimensions).
     *
     * @since 0.1
     */
    public enum Compatibility {

        /** The default: a breaking change. */
        BREAKING("breaking"),

        /** A deprecation is announced. */
        DEPRECATION("deprecation"),

        /** A smart-and-ask compatibility. */
        SMART_AND_ASK("smart_and_ask");

        private final String wireName;

        Compatibility(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the compatibility in the configuration */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The values the router reads.
     *
     * @param sources       the kinds of the plan's sources; empty for a recipe's plan without sources
     * @param recipeKey     the recipe key of a recipe's plan, which counts as a pre-specified source; {@code null}
     *                      for every other plan
     * @param texts         the request text pieces: the original input of {@code request.md} without its title line,
     *                      and the stored text of every source
     * @param compatibility the effective compatibility
     * @param sources       the kinds of the plan's sources; empty for a recipe's plan without sources
     * @param recipeKey     the recipe key of a recipe's plan, which counts as a pre-specified source; {@code null}
     *                      for every other plan
     * @param texts         the request text pieces the caller supplies in the specification's form: the original
     *                      input of {@code request.md} with its title line already excluded, and the stored text of
     *                      every source; the router scans exactly the pieces it receives
     * @param minimumLane   the team's minimum lane
     * @since 0.1
     */
    @Builder
    public record Input(List<SourceKind> sources, @Nullable String recipeKey, List<String> texts,
    Compatibility compatibility, Lane minimumLane) {

        /**
         * @throws NullPointerException if a required component, a source kind or a text is {@code null}
         * @throws IllegalArgumentException if a recipe key is blank
         */
        public Input {
            sources = List.copyOf(Objects.requireNonNull(sources, "sources"));
            if (recipeKey != null && recipeKey.isBlank()) {
                throw new IllegalArgumentException("'recipeKey' must not be blank");
            }
            texts = List.copyOf(Objects.requireNonNull(texts, "texts"));
            Objects.requireNonNull(compatibility, "compatibility");
            Objects.requireNonNull(minimumLane, "minimumLane");
        }
    }

    /**
     * Routes the plan from the values, without recording anything.
     *
     * @param input the values the router reads
     * @return the route, or empty for a plan of the sources {@code local_changes} or {@code pr}, which is not routed
     * @throws NullPointerException if the input is {@code null}
     */
    public static Optional<LaneRoute> route(Input input) {
        Objects.requireNonNull(input, "input");
        if (input.sources().contains(SourceKind.LOCAL_CHANGES) || input.sources().contains(SourceKind.PR)) {
            return Optional.empty();
        }
        var scanned = scanned(input.texts());
        var concrete = PATH_REFERENCE.matcher(scanned).find() || FENCED_CODE.matcher(scanned).find();
        var preSpecified = input.recipeKey() != null || input.sources().contains(SourceKind.LESSON)
                || input.sources().contains(SourceKind.EPIC_ROW);
        var source = new Signal(SignalName.S1_SOURCE, preSpecified ? PRE_SPECIFIED : NOT_PRE_SPECIFIED,
                !preSpecified && !concrete);
        var compatibility = new Signal(SignalName.S4_COMPATIBILITY, input.compatibility().wireName(),
                input.compatibility() == Compatibility.BREAKING);
        var concreteness = new Signal(SignalName.S5_CONCRETENESS, concrete ? CONCRETE : NOT_CONCRETE, !concrete);
        var fired = source.fired() || compatibility.fired() || concreteness.fired();
        var lane = input.minimumLane() == Lane.DEEP || fired ? Lane.DEEP : Lane.LIGHT;
        return Optional.of(new LaneRoute(List.of(source, compatibility, concreteness), input.minimumLane(), lane));
    }

    /**
     * Routes the plan from the values and records the {@code lane_route} record through the {@link AuditSink} port.
     *
     * @param input the values the router reads
     * @param audit the sink the {@code lane_route} record is appended to
     * @return the route, or empty for a plan of the sources {@code local_changes} or {@code pr}, which is not routed
     * @throws NullPointerException if the input or the sink is {@code null}
     */
    public static Optional<LaneRoute> route(Input input, AuditSink audit) {
        Objects.requireNonNull(audit, "audit");
        var route = route(input);
        route.ifPresent(value -> audit.append(value.auditEvent()));
        return route;
    }

    /**
     * Reads the request text under the specification's bounds: each text is read line by line, a line longer than
     * {@value #MAX_LINE_LENGTH} characters is skipped, and the scan stops after {@value #MAX_SCAN_CHARS} characters.
     * No heading shortens the text.
     *
     * @param texts the request text pieces
     * @return the scanned text
     */
    static String scanned(List<String> texts) {
        var read = new StringBuilder();
        for (var text : texts) {
            if (text.isEmpty()) {
                continue;
            }
            var start = 0;
            while (read.length() < MAX_SCAN_CHARS) {
                var newline = text.indexOf('\n', start);
                var end = newline < 0 ? text.length() : newline;
                var lineEnd = end > start && text.charAt(end - 1) == '\r' ? end - 1 : end;
                var line = text.substring(start, lineEnd);
                if (line.length() <= MAX_LINE_LENGTH) {
                    if (read.length() > 0) {
                        read.append('\n');
                        if (read.length() >= MAX_SCAN_CHARS) {
                            break;
                        }
                    }
                    var room = MAX_SCAN_CHARS - read.length();
                    read.append(line, 0, Math.min(line.length(), room));
                }
                if (newline < 0) {
                    break;
                }
                start = newline + 1;
            }
            if (read.length() >= MAX_SCAN_CHARS) {
                break;
            }
        }
        return read.toString();
    }
}
