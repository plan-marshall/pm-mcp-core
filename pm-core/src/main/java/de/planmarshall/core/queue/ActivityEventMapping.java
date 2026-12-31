/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonNode;

/**
 * The mapping of a line of a worker's output stream onto the closed activity kinds (Client Profiles § What a Worker
 * Does): the {@code headless.events} block of the harness profile, projected so that the runtime never reads
 * the profile document itself. A {@code null} mapping is a harness whose output gives no event stream, whose tasks show
 * only the server's own entries.
 * <p>
 * The profile admits an object per kind, each with the values of {@code kind_pointer} that select it ({@code match})
 * and the pointers of the fields that kind carries. The pointers are RFC 6901 JSON pointers into the line.
 * <p>
 * The projection is total for a profile the validator admitted: the loader has already checked the shape, so a missing
 * member means the profile was not loaded through {@link de.planmarshall.core.profile.ProfileValidator}. The projection
 * refuses such a document rather than inventing a mapping.
 *
 * @param kindPointer the pointer to the value that tells a line's kind
 * @param kinds       the mapping of each activity kind; a kind absent has no mapping
 * @param blocks      the optional pointer to an array of blocks in the line whose elements carry the kinds and fields,
 *                    or {@code null} for a profile that maps the line as a whole
 * @since 0.1
 */
public record ActivityEventMapping(String kindPointer, Map<ActivityEntry.Kind, KindMapping> kinds,
@Nullable Blocks blocks) {

    /**
     * @param pointer     the pointer to the array of blocks in a line
     * @param kindPointer the pointer to a block's kind value, relative to the block
     * @since 0.1
     */
    public record Blocks(String pointer, String kindPointer) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a pointer is not a JSON pointer
         */
        public Blocks {
            Objects.requireNonNull(pointer, "pointer");
            Objects.requireNonNull(kindPointer, "kindPointer");
            if (!pointer.startsWith("/")) {
                throw new IllegalArgumentException("The blocks pointer is not a JSON pointer: " + pointer);
            }
            if (!kindPointer.startsWith("/")) {
                throw new IllegalArgumentException(
                        "The blocks kind pointer is not a JSON pointer: " + kindPointer);
            }
        }
    }

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the kind pointer is not a JSON pointer or a kind occurs twice
     */
    public ActivityEventMapping {
        Objects.requireNonNull(kindPointer, "kindPointer");
        if (!kindPointer.startsWith("/")) {
            throw new IllegalArgumentException("The kind pointer is not a JSON pointer: " + kindPointer);
        }
        kinds = Collections.unmodifiableMap(new EnumMap<>(Objects.requireNonNull(kinds, "kinds")));
    }

    /**
     * @param events the {@code headless.events} value of a profile
     * @return the mapping, or empty when the value is {@code null}
     * @throws IllegalArgumentException if the value is not the object {@code ProfileValidator} admitted
     */
    public static Optional<ActivityEventMapping> of(JsonNode events) {
        Objects.requireNonNull(events, "events");
        if (events.isNull()) {
            return Optional.empty();
        }
        var kindPointer = text(events, "kind_pointer");
        var kinds = events.member("kinds").orElseThrow(
                () -> new IllegalArgumentException("The events block has no kinds"));
        var mapped = new LinkedHashMap<ActivityEntry.Kind, KindMapping>();
        for (var kind : ActivityEntry.Kind.values()) {
            var declaration = kinds.member(kind.wireName()).orElse(null);
            if (kind.source() == ActivityEntry.Source.HARNESS && declaration != null && !declaration.isNull()) {
                mapped.put(kind, kindMapping(kind, declaration));
            }
        }
        var blocksNode = events.member("blocks").orElse(null);
        var blocks = blocksNode == null || blocksNode.isNull()
                ? null
                : new Blocks(text(blocksNode, "pointer"), text(blocksNode, "kind_pointer"));
        return Optional.of(new ActivityEventMapping(kindPointer, mapped, blocks));
    }

    private static KindMapping kindMapping(ActivityEntry.Kind kind, JsonNode declaration) {
        var match = new ArrayList<String>();
        for (var element : declaration.member("match").orElseThrow().elements()) {
            match.add(element.text().orElseThrow(
                    () -> new IllegalArgumentException("A match value is not a string")));
        }
        // Exempt from the builder rule of a record of four or more components: each arm is the one place a kind's
        // mapping is read from the profile, and it names exactly the fields that kind carries, the others null. A
        // builder would add a call per null and no check (developer guide core-queue.adoc).
        return switch (kind) {
            case TEXT -> new KindMapping(match, text(declaration, "text"), null, List.of(), null, null, null, null,
                    null);
            case TOOL_CALL -> new KindMapping(match, null, text(declaration, "tool"),
                    array(declaration, "target"), null, null, null, null,
                    optionalText(declaration, "call_id").orElse(null));
            case TOOL_RESULT -> new KindMapping(match, null, null, List.of(), text(declaration, "size"),
                    optionalText(declaration, "is_error").orElse(null), null, null,
                    optionalText(declaration, "call_id").orElse(null));
            case FILE_CHANGED -> new KindMapping(match, null, null, List.of(), null, null,
                    text(declaration, "path"), null, null);
            case TURN -> new KindMapping(match, null, null, List.of(), null, null, null,
                    optionalText(declaration, "stop_reason").orElse(null), null);
            default -> throw new IllegalArgumentException("Not a harness kind: " + kind);
        };
    }

    /**
     * The kinds a kind value selects: more than one kind may name the same value in its {@code match}, and the answer
     * gives them in the declaration order of {@link ActivityEntry.Kind}.
     *
     * @param value the value of the kind pointer of a line or a block
     * @return every kind that value selects, in the declaration order of {@link ActivityEntry.Kind}; empty when none
     *         does
     */
    public List<ActivityEntry.Kind> kindsOf(@Nullable String value) {
        if (value == null) {
            return List.of();
        }
        var selected = new ArrayList<ActivityEntry.Kind>();
        for (var kind : ActivityEntry.Kind.values()) {
            var mapping = kinds.get(kind);
            if (mapping != null && mapping.match().contains(value)) {
                selected.add(kind);
            }
        }
        return List.copyOf(selected);
    }

    private static String text(JsonNode node, String member) {
        return node.member(member).flatMap(JsonNode::text)
                .orElseThrow(() -> new IllegalArgumentException("The events block has no '" + member + "'"));
    }

    private static Optional<String> optionalText(JsonNode node, String member) {
        var value = node.member(member).orElse(null);
        if (value == null || value.isNull()) {
            return Optional.empty();
        }
        return value.text();
    }

    private static List<String> array(JsonNode node, String member) {
        var values = new ArrayList<String>();
        for (var element : node.member(member).orElseThrow().elements()) {
            values.add(element.text().orElseThrow(
                    () -> new IllegalArgumentException("A '" + member + "' value is not a string")));
        }
        return List.copyOf(values);
    }

    /**
     * The mapping of one activity kind.
     *
     * @param match             the values of the kind pointer that select this kind
     * @param textPointer       the pointer to the text; {@code text} only
     * @param toolPointer       the pointer to the tool's name; {@code tool_call} only
     * @param targetPointers    the pointers tried in order for the target; {@code tool_call} only
     * @param sizePointer       the pointer to the result's size; {@code tool_result} only
     * @param isErrorPointer    the pointer to whether the call failed; {@code tool_result} only, may be {@code null}
     * @param pathPointer       the pointer to the changed path; {@code file_changed} only
     * @param stopReasonPointer the pointer to the turn's stop reason; {@code turn} only, may be {@code null}
     * @param callIdPointer     the pointer to the harness's own id of the call; {@code tool_call} and
     *                          {@code tool_result} only, {@code null} for a profile that declares none
     * @since 0.1
     */
    @Builder
    public record KindMapping(List<String> match, @Nullable String textPointer, @Nullable String toolPointer,
    List<String> targetPointers, @Nullable String sizePointer, @Nullable String isErrorPointer,
    @Nullable String pathPointer, @Nullable String stopReasonPointer, @Nullable String callIdPointer) {

        /** Copies the lists. */
        public KindMapping {
            match = List.copyOf(Objects.requireNonNull(match, "match"));
            targetPointers = List.copyOf(Objects.requireNonNull(targetPointers, "targetPointers"));
        }
    }
}
