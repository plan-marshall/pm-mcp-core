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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;

/**
 * The decomposition draft {@code epics/<epic_id>/decomposition.json} of the per-project machine store (Store Schemas
 * § Decomposition Draft): the epic intent, staged rows, staged plan sections and workstreams a decompose task and the
 * operator shape before anything reaches the ledger.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/decomposition-draft.schema.json} in
 * the file's order, with the file's bounds; {@code DecompositionDraftSchemaParityTest} holds the record and the file
 * together. The members {@code dropped} and {@code operator_dropped} record the committed staged rows a later run drops
 * and the plan ids the operator dropped in the review.
 *
 * @param formatVersion   the format version of the document; 1
 * @param revision        the draft's revision, raised by every write; 0 for a draft never written
 * @param run             which run wrote the draft: {@code first}, {@code again} or {@code recut}
 * @param instruction     the operator's instruction of a draft again or a recut; {@code null} otherwise
 * @param intent          the epic intent of the draft; {@code null} until one is submitted
 * @param rows            the staged rows, in their staging order
 * @param sections        the staged plan sections of {@code spec.md} by anchor
 * @param workstreams     the workstream definitions of the draft
 * @param dropped         the committed staged rows a later run drops
 * @param operatorDropped the plan ids the operator dropped in the review
 * @param updatedAt       the draft's last write
 * @since 0.1
 */
@Builder(toBuilder = true)
public record DecompositionDraft(int formatVersion, long revision, Run run, @Nullable String instruction,
@Nullable EpicIntent intent, List<Row> rows, Map<String, String> sections, List<Workstream> workstreams,
List<String> dropped, List<String> operatorDropped, Instant updatedAt) {

    /** The one format version of the draft document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of a section anchor, the identifier registry's pattern. */
    static final Pattern SECTION_ANCHOR = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,127}$");

    /** The greatest length of an operator instruction. */
    public static final int INSTRUCTION_MAX_LENGTH = 4000;

    /** The greatest length of one staged plan section. */
    public static final int SECTION_MAX_LENGTH = 65536;

    /**
     * @throws IllegalArgumentException if a member is out of its bound or an invariant is broken
     * @throws NullPointerException     if a non-nullable value is {@code null}
     */
    public DecompositionDraft {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        if (revision < 0) {
            throw new IllegalArgumentException("'revision' is negative: " + revision);
        }
        Objects.requireNonNull(run, "run");
        if (instruction != null && instruction.codePointCount(0, instruction.length()) > INSTRUCTION_MAX_LENGTH) {
            throw new IllegalArgumentException("'instruction' is at most %d characters".formatted(INSTRUCTION_MAX_LENGTH));
        }
        rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
        var seenPlanIds = new HashSet<String>();
        for (var row : rows) {
            Objects.requireNonNull(row, "rows[]");
            if (!seenPlanIds.add(row.planId())) {
                throw new IllegalArgumentException("rows holds '%s' twice".formatted(row.planId()));
            }
        }
        Objects.requireNonNull(sections, "sections");
        var copiedSections = new LinkedHashMap<String, String>();
        for (var entry : sections.entrySet()) {
            var anchor = Objects.requireNonNull(entry.getKey(), "sections");
            var text = Objects.requireNonNull(entry.getValue(), "sections[]");
            requireAnchor(anchor, "sections[]");
            var length = text.codePointCount(0, text.length());
            if (length < 1 || length > SECTION_MAX_LENGTH) {
                throw new IllegalArgumentException("a section is 1 to %d characters: %d".formatted(
                        SECTION_MAX_LENGTH, length));
            }
            copiedSections.put(anchor, text);
        }
        sections = Collections.unmodifiableMap(copiedSections);
        workstreams = List.copyOf(Objects.requireNonNull(workstreams, "workstreams"));
        dropped = planIds(dropped, "dropped");
        operatorDropped = planIds(operatorDropped, "operator_dropped");
        for (var row : rows) {
            if (dropped.contains(row.planId()) || operatorDropped.contains(row.planId())) {
                throw new IllegalArgumentException("rows holds a dropped plan id: " + row.planId());
            }
        }
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /**
     * @return the corner facts of the operator's work handed to a new decompose task: the edited rows and the dropped
     *         plan ids
     */
    public OperatorFacts operatorFacts() {
        var edited = rows.stream().filter(Row::editedByOperator).map(Row::planId).toList();
        return new OperatorFacts(edited, operatorDropped);
    }

    /**
     * @param planId a plan id
     * @return the row of the draft with this plan id, if it holds one
     */
    public Optional<Row> row(String planId) {
        Objects.requireNonNull(planId, "planId");
        return rows.stream().filter(row -> row.planId().equals(planId)).findFirst();
    }

    private static List<String> planIds(List<String> values, String member) {
        Objects.requireNonNull(values, member);
        var seen = new HashSet<String>();
        for (var planId : values) {
            requirePlanId(planId, member + "[]");
            if (!seen.add(planId)) {
                throw new IllegalArgumentException("'%s' holds '%s' twice".formatted(member, planId));
            }
        }
        return List.copyOf(values);
    }

    private static void requirePlanId(String planId, String member) {
        Objects.requireNonNull(planId, member);
        if (!EpicQueueRow.PLAN_ID.matcher(planId).matches()) {
            throw new IllegalArgumentException("%s is not a plan id: %s".formatted(member, planId));
        }
    }

    private static void requireAnchor(String anchor, String member) {
        if (!SECTION_ANCHOR.matcher(anchor).matches()) {
            throw new IllegalArgumentException("%s is not an anchor: %s".formatted(member, anchor));
        }
    }

    /**
     * The facts a new decompose task receives over an operator-shaped draft.
     *
     * @param editedRows    the plan ids of the rows the operator edited
     * @param droppedPlanIds the plan ids the operator dropped in the review
     * @since 0.1
     */
    public record OperatorFacts(List<String> editedRows, List<String> droppedPlanIds) {

        /** Copies the collections. */
        public OperatorFacts {
            editedRows = List.copyOf(Objects.requireNonNull(editedRows, "editedRows"));
            droppedPlanIds = List.copyOf(Objects.requireNonNull(droppedPlanIds, "droppedPlanIds"));
        }
    }

    /**
     * Which run wrote the draft (Store Schemas § Decomposition Draft, {@code run}).
     *
     * @since 0.1
     */
    public enum Run {
        /** The epic's first decomposition. */
        FIRST("first"),
        /** The operator's decompose again. */
        AGAIN("again"),
        /** A re-cut with its proposal as input. */
        RECUT("recut");

        private final String wireName;

        Run(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the run; empty for an undeclared value
         */
        public static Optional<Run> of(String wireName) {
            Objects.requireNonNull(wireName, "wireName");
            return Arrays.stream(values()).filter(run -> run.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One staged row of the draft (Store Schemas § Decomposition Draft, {@code rows[]}).
     *
     * @param planId           the row's identity and the name of its queue file
     * @param replaces         a later run: the committed staged row this row changes; {@code null} for a new row
     * @param workstreamId     the workstream the row belongs to; {@code null} while none
     * @param prerequisites    the plan ids the row waits for, unique
     * @param declaredSurface  the row's expected surface
     * @param specSection      the anchor of the row's section in {@code spec.md}
     * @param doneWhen         the row's observable completion criterion, 10 to 300 characters
     * @param editedByOperator whether the operator edited the row in the review
     * @param origin           the chat and the turn of the proposal the operator accepted the row from (PM-WF-24);
     *                         {@code null} for a row no chat led to
     * @since 0.1
     */
    @Builder
    public record Row(String planId, @Nullable String replaces, @Nullable String workstreamId,
    List<String> prerequisites, DeclaredSurface declaredSurface, String specSection, String doneWhen,
    boolean editedByOperator, @Nullable ChatOrigin origin) {

        /**
         * @throws IllegalArgumentException if a member is out of its bound
         * @throws NullPointerException     if a non-nullable value is {@code null}
         */
        public Row {
            requirePlanId(planId, "rows[].plan_id");
            if (replaces != null) {
                requirePlanId(replaces, "rows[].replaces");
            }
            if (workstreamId != null && !EpicHeader.WORKSTREAM_ID.matcher(workstreamId).matches()) {
                throw new IllegalArgumentException("rows[].workstream_id is not a workstream id: " + workstreamId);
            }
            prerequisites = List.copyOf(Objects.requireNonNull(prerequisites, "prerequisites"));
            var seen = new HashSet<String>();
            for (var prerequisite : prerequisites) {
                requirePlanId(prerequisite, "rows[].prerequisites[]");
                if (!seen.add(prerequisite)) {
                    throw new IllegalArgumentException("prerequisites holds '%s' twice".formatted(prerequisite));
                }
            }
            Objects.requireNonNull(declaredSurface, "declaredSurface");
            requireAnchor(Objects.requireNonNull(specSection, "specSection"), "rows[].spec_section");
            Objects.requireNonNull(doneWhen, "doneWhen");
            var doneWhenLength = doneWhen.codePointCount(0, doneWhen.length());
            if (doneWhenLength < 10 || doneWhenLength > 300) {
                throw new IllegalArgumentException(
                        "a done_when is 10 to 300 characters: " + doneWhenLength);
            }
        }
    }
}
