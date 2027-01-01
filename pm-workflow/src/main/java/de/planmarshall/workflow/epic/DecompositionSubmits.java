/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.text.LedgerTextCheck;

/**
 * Validates the submits of the decompose entity and returns the changed decomposition draft — or, in a re-cut, the
 * changed proposal — never the ledger (Model Work § Epic Tasks, § The Decomposition Is Reviewed). Each submit is a
 * pure function: it receives no store, no lock and no path, so it cannot write the ledger or the draft store; the
 * caller persists the returned draft through the stores under the epic lock.
 * <p>
 * The submits are {@code intent}, {@code workstream}, {@code spec_section}, {@code stage} and, in a re-cut,
 * {@code drop} and {@code reorder}. Every submit checks its bounds and its hidden characters; {@code stage} checks the
 * plan id's grammar and uniqueness, that its spec section exists, the done-when bound, the prerequisites against the
 * rows of the same epic, and the declared surface through {@link EpicStagingCheck}; {@code spec_section} parses the
 * claim section through {@link EpicSpec} and refuses {@code claim_section_unreadable} or {@code section_too_large}.
 * A submit that changes an operator-edited row is refused {@code operator_edited}, and one that stages a plan id the
 * operator dropped is refused {@code operator_dropped}, unless the operator's instruction names that row or plan.
 *
 * @since 0.1
 */
@UtilityClass
public class DecompositionSubmits {

    /** The refusal code of a field outside its bound, a hidden character, or an invalid submit input. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The detail code of a text holding a hidden character. */
    public static final String HIDDEN_CHARACTERS = "hidden_characters";

    /** The detail code of a claim section that does not parse. */
    public static final String CLAIM_SECTION_UNREADABLE = "claim_section_unreadable";

    /** The detail code of a section with more than six deliverables. */
    public static final String SECTION_TOO_LARGE = "section_too_large";

    /** The detail code of a section whose text breaks the section boundary. */
    public static final String SECTION_BOUNDARY_INVALID = "section_boundary_invalid";

    /** The detail code of a stage submit with a plan id outside its grammar. */
    public static final String INVALID_PLAN_ID = "invalid_plan_id";

    /** The detail code of a stage submit whose plan id is already staged. */
    public static final String DUPLICATE_PLAN_ID = "duplicate_plan_id";

    /** The detail code of a stage submit whose spec section does not exist. */
    public static final String SPEC_SECTION_MISSING = "spec_section_missing";

    /** The detail code of a stage submit with a done-when outside its bound. */
    public static final String INVALID_DONE_WHEN = "invalid_done_when";

    /** The detail code of a stage submit with an unknown prerequisite. */
    public static final String INVALID_PREREQUISITE = "invalid_prerequisite";

    /** The detail code of a stage submit naming a workstream outside its grammar. */
    public static final String INVALID_WORKSTREAM = "invalid_workstream";

    /** The detail code of a stage submit whose declared surface is malformed. */
    public static final String INVALID_SURFACE = "invalid_surface";

    /** The detail code of a stage submit whose section anchor another row already uses. */
    public static final String SPEC_SECTION_IN_USE = "spec_section_in_use";

    /** The refusal of a staged row whose surface overlaps another row. */
    public static final String SURFACE_OVERLAP = EpicStagingCheck.SURFACE_OVERLAP;

    /** The refusal of a staged row whose surface cannot be declared. */
    public static final String SURFACE_UNDECLARED = de.planmarshall.workflow.epic.DeclaredSurface.SURFACE_UNDECLARED;

    /** The refusal of a population holding a row of another epic. */
    public static final String FOREIGN_POPULATION_ROW = EpicStagingCheck.FOREIGN_POPULATION_ROW;

    /** The refusal of a submit that changes an operator-edited row without an instruction naming it. */
    public static final String OPERATOR_EDITED = "operator_edited";

    /** The refusal of a submit that stages an operator-dropped plan id without an instruction naming it. */
    public static final String OPERATOR_DROPPED = "operator_dropped";

    /** The detail code of the closing submit before the ready condition holds. */
    public static final String DECOMPOSITION_NOT_READY = "decomposition_not_ready";

    private static final Pattern PLAN_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");
    private static final Pattern WORKSTREAM_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{0,62}[a-z0-9]$");
    private static final Pattern SECTION_ANCHOR = Pattern.compile(EpicSpec.ANCHOR_PATTERN);
    private static final String DRAFT = "draft";
    private static final String CONTEXT = "context";
    private static final String SOURCE_CLAIMS = "source_claims";
    private static final int MIN_DONE_WHEN = 10;
    private static final int MAX_DONE_WHEN = 300;
    private static final int MIN_DROP_REASON = 10;
    private static final int MAX_DROP_REASON = 500;

    /**
     * The context of a submit: the epic, the rows already committed to its ledger, the workspace to resolve surfaces
     * against, and the operator's instruction of the run.
     *
     * @param epicId       the epic
     * @param instruction  the operator's instruction, or {@code null}
     * @param committedRows the rows committed to the epic's ledger
     * @param view         the workspace the declared surfaces resolve against
     * @since 0.1
     */
    @Builder
    public record Context(String epicId, @Nullable String instruction, List<EpicQueueRow> committedRows,
    WorkspaceView view) {

        /** Validates the non-null components and copies the rows. */
        public Context {
            Objects.requireNonNull(epicId, "epicId");
            committedRows = List.copyOf(Objects.requireNonNull(committedRows, "committedRows"));
            Objects.requireNonNull(view, "view");
        }
    }

    /**
     * The inputs of the {@code stage} submit.
     *
     * @param planId         the row's plan id, from {@code plan_slug}
     * @param specSection    the anchor of the row's section
     * @param surfacePaths   the declared paths
     * @param surfaceModules the declared modules
     * @param prerequisites  the plan ids the row waits for
     * @param workstreamId   the workstream the row belongs to, or {@code null}
     * @param doneWhen       the row's observable completion criterion, 10 to 300 characters
     * @since 0.1
     */
    @Builder
    public record Stage(String planId, String specSection, List<String> surfacePaths, List<String> surfaceModules,
    List<String> prerequisites, @Nullable String workstreamId, String doneWhen) {

        /** Validates the required fields and copies the lists. */
        public Stage {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(specSection, "specSection");
            surfacePaths = List.copyOf(Objects.requireNonNull(surfacePaths, "surfacePaths"));
            surfaceModules = List.copyOf(Objects.requireNonNull(surfaceModules, "surfaceModules"));
            prerequisites = List.copyOf(Objects.requireNonNull(prerequisites, "prerequisites"));
            Objects.requireNonNull(doneWhen, "doneWhen");
        }
    }

    /**
     * The outcome of one submit.
     *
     * @since 0.1
     */
    public sealed interface Result permits Accepted, Refused {
    }

    /**
     * The submit was accepted and the draft holds the change.
     *
     * @param draft the changed draft
     * @since 0.1
     */
    public record Accepted(DecompositionDraft draft) implements Result {

        /** @throws NullPointerException if the draft is {@code null} */
        public Accepted {
            Objects.requireNonNull(draft, DRAFT);
        }
    }

    /**
     * The submit was refused, and nothing changed.
     *
     * @param code     the refusal code, {@code invalid_link_args} or a surface check refusal
     * @param reason   the detail code or the joined surface-check detail
     * @param field          the field the refusal names, or {@code null}
     * @param position       the position of the hidden character, or {@code null}
     * @param characterClass the hidden-character class, or {@code null} for other refusals
     * @since 0.1
     */
    @Builder
    public record Refused(String code, String reason, @Nullable String field, @Nullable Integer position,
    @Nullable String characterClass) implements Result {

        /** @throws NullPointerException if the code or reason is {@code null} */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Applies the {@code intent} submit.
     *
     * @param draft the draft
     * @param intent the intent, or {@code null} to clear it
     * @param at    the instant of the write
     * @return the accepted draft or a refusal
     */
    public static Result intent(DecompositionDraft draft, @Nullable EpicIntent intent, Instant at) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(at, "at");
        if (intent != null) {
            var refusal = hidden(intent);
            if (refusal.isPresent()) {
                return refusal.get();
            }
        }
        return new Accepted(copyOf(draft).intent(intent).updatedAt(at).build());
    }

    /**
     * Applies the {@code workstream} submit.
     *
     * @param draft        the draft
     * @param workstreamId the workstream id
     * @param title        the title, 3 to 200 characters
     * @param order        the order, 1 to 999
     * @param at           the instant of the write
     * @return the accepted draft or a refusal
     */
    public static Result workstream(DecompositionDraft draft, @Nullable String workstreamId, String title, int order,
            Instant at) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(at, "at");
        if (workstreamId == null || !WORKSTREAM_ID.matcher(workstreamId).matches()) {
            return refused(INVALID_LINK_ARGS, INVALID_WORKSTREAM);
        }
        var hiddenTitle = hidden("title", title);
        if (hiddenTitle.isPresent()) {
            return hiddenTitle.get();
        }
        Workstream workstream;
        try {
            workstream = new Workstream(workstreamId, title, order);
        } catch (IllegalArgumentException | NullPointerException _) {
            return refused(INVALID_LINK_ARGS, INVALID_WORKSTREAM);
        }
        var workstreams = new ArrayList<Workstream>();
        var replaced = false;
        for (var existing : draft.workstreams()) {
            if (existing.workstreamId().equals(workstreamId)) {
                workstreams.add(workstream);
                replaced = true;
            } else {
                workstreams.add(existing);
            }
        }
        if (!replaced) {
            workstreams.add(workstream);
        }
        return new Accepted(copyOf(draft).workstreams(workstreams).updatedAt(at).build());
    }

    /**
     * Applies the {@code spec_section} submit.
     *
     * @param draft  the draft
     * @param anchor the section anchor
     * @param text   the section text, 1 to 65536 characters
     * @param at     the instant of the write
     * @return the accepted draft or a refusal
     */
    public static Result specSection(DecompositionDraft draft, @Nullable String anchor, @Nullable String text,
            Instant at) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(at, "at");
        if (anchor == null || !SECTION_ANCHOR.matcher(anchor).matches()) {
            return refused(INVALID_LINK_ARGS, "invalid_section_anchor");
        }
        if (text == null || text.codePointCount(0, text.length()) < 1
                || text.codePointCount(0, text.length()) > EpicSpec.MAX_SECTION_LENGTH) {
            return refused(INVALID_LINK_ARGS, "section_size_invalid");
        }
        var hiddenText = hidden("text", text);
        if (hiddenText.isPresent()) {
            return hiddenText.get();
        }
        if (!EpicSpec.hasValidBoundary(text)) {
            return refused(INVALID_LINK_ARGS, SECTION_BOUNDARY_INVALID);
        }
        if (EpicSpec.claimSectionState(text) == EpicSpec.ClaimSectionState.UNREADABLE) {
            return refused(INVALID_LINK_ARGS, CLAIM_SECTION_UNREADABLE);
        }
        if (EpicSpec.deliverableCount(text) > EpicSpec.MAX_DELIVERABLES) {
            return refused(INVALID_LINK_ARGS, SECTION_TOO_LARGE);
        }
        for (var row : draft.rows()) {
            if (row.editedByOperator() && row.specSection().equals(anchor)
                    && !Objects.equals(draft.sections().get(anchor), text)
                    && !named(draft.instruction(), row.planId())) {
                return new Refused(OPERATOR_EDITED, OPERATOR_EDITED, null, null, null);
            }
        }
        var sections = new LinkedHashMap<>(draft.sections());
        sections.put(anchor, text);
        return new Accepted(copyOf(draft).sections(sections).updatedAt(at).build());
    }

    /**
     * Applies the {@code stage} submit.
     *
     * @param draft   the draft
     * @param stage   the stage inputs
     * @param context the epic's committed rows and workspace
     * @param at      the instant of the write
     * @return the accepted draft or a refusal
     */
    @SuppressWarnings("java:S3776") // the submit validation runs in the specification's fixed order
    public static Result stage(DecompositionDraft draft, Stage stage, Context context, Instant at) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(context, CONTEXT);
        Objects.requireNonNull(at, "at");
        for (var refusal : List.of(hidden("plan_slug", stage.planId()),
                hidden("spec_section", stage.specSection()),
                hidden("done_when", stage.doneWhen()),
                hidden("workstream_id", stage.workstreamId()),
                hiddenAll("surface_paths", stage.surfacePaths()),
                hiddenAll("surface_modules", stage.surfaceModules()),
                hiddenAll("prerequisites", stage.prerequisites()))) {
            if (refusal.isPresent()) {
                return refusal.get();
            }
        }
        if (!PLAN_ID.matcher(stage.planId()).matches()) {
            return refused(INVALID_LINK_ARGS, INVALID_PLAN_ID);
        }
        var doneWhenLength = stage.doneWhen().codePointCount(0, stage.doneWhen().length());
        if (doneWhenLength < MIN_DONE_WHEN || doneWhenLength > MAX_DONE_WHEN) {
            return refused(INVALID_LINK_ARGS, INVALID_DONE_WHEN);
        }
        if (stage.workstreamId() != null && !WORKSTREAM_ID.matcher(stage.workstreamId()).matches()) {
            return refused(INVALID_LINK_ARGS, INVALID_WORKSTREAM);
        }
        if (!draft.sections().containsKey(stage.specSection())) {
            return refused(INVALID_LINK_ARGS, SPEC_SECTION_MISSING);
        }
        for (var existingRow : draft.rows()) {
            if (!existingRow.planId().equals(stage.planId())
                    && existingRow.specSection().equals(stage.specSection())) {
                return refused(INVALID_LINK_ARGS, SPEC_SECTION_IN_USE);
            }
        }
        var replacedIds = new HashSet<String>();
        for (var draftRow : draft.rows()) {
            replacedIds.add(draftRow.planId());
            if (draftRow.replaces() != null) {
                replacedIds.add(draftRow.replaces());
            }
        }
        for (var committedRow : context.committedRows()) {
            if (!committedRow.planId().equals(stage.planId())
                    && !replacedIds.contains(committedRow.planId())
                    && !draft.dropped().contains(committedRow.planId())
                    && committedRow.specSection().equals(stage.specSection())) {
                return refused(INVALID_LINK_ARGS, SPEC_SECTION_IN_USE);
            }
        }
        for (var path : stage.surfacePaths()) {
            if (path == null || path.isEmpty() || path.codePointCount(0, path.length()) > 512) {
                return refused(INVALID_LINK_ARGS, INVALID_SURFACE);
            }
        }
        for (var module : stage.surfaceModules()) {
            if (module == null || module.isEmpty() || module.codePointCount(0, module.length()) > 128) {
                return refused(INVALID_LINK_ARGS, INVALID_SURFACE);
            }
        }
        var operatorDropRefusal = operatorDropRefusal(draft, stage.planId());
        if (operatorDropRefusal.isPresent()) {
            return operatorDropRefusal.get();
        }
        var existingIndex = indexOfRow(draft, stage.planId());
        var existingRow = existingIndex < 0 ? null : draft.rows().get(existingIndex);
        if (existingRow != null) {
            if (existingRow.editedByOperator() && changed(existingRow, stage)
                    && !named(draft.instruction(), stage.planId())) {
                return new Refused(OPERATOR_EDITED, OPERATOR_EDITED, null, null, null);
            }
            if (!existingRow.editedByOperator() && !stage.planId().equals(
                    existingRow.replaces())) {
                return refused(INVALID_LINK_ARGS, DUPLICATE_PLAN_ID);
            }
        }
        var committedRow = committedRow(context, stage.planId()).orElse(null);
        if (committedRow != null && committedRow.status() != EpicQueueRow.Status.STAGED) {
            return refused(INVALID_LINK_ARGS, "plan_not_staged");
        }
        var known = new HashSet<String>();
        known.addAll(draft.rows().stream().map(Row::planId).toList());
        known.addAll(context.committedRows().stream().map(EpicQueueRow::planId).toList());
        var seenPrerequisites = new HashSet<String>();
        for (var prerequisite : stage.prerequisites()) {
            if (!PLAN_ID.matcher(prerequisite).matches() || prerequisite.equals(stage.planId())
                    || !known.contains(prerequisite) || !seenPrerequisites.add(prerequisite)) {
                return refused(INVALID_LINK_ARGS, INVALID_PREREQUISITE);
            }
        }
        final DeclaredSurface declaredSurface;
        try {
            declaredSurface = new DeclaredSurface(stage.surfacePaths(), stage.surfaceModules());
        } catch (IllegalArgumentException | NullPointerException _) {
            return refused(INVALID_LINK_ARGS, INVALID_SURFACE);
        }
        var replaces = replacesFor(existingRow, committedRow).orElse(null);
        var row = Row.builder()
                .planId(stage.planId())
                .replaces(replaces)
                .workstreamId(stage.workstreamId())
                .prerequisites(stage.prerequisites())
                .declaredSurface(declaredSurface)
                .specSection(stage.specSection())
                .doneWhen(stage.doneWhen())
                .editedByOperator(existingRow != null && existingRow.editedByOperator())
                .build();
        var candidate = toQueueRow(row, at);
        var populationRows = population(draft, context);
        var check = EpicStagingCheck.check(candidate, EpicPopulation.of(context.epicId(), populationRows),
                context.view());
        switch (check) {
            case EpicStagingCheck.Outcome.Refused(var refusal, var plans, var paths) -> {
                return new Refused(refusal, "plans=" + plans + " paths=" + paths, null, null, null);
            }
            case EpicStagingCheck.Outcome.Admitted _ -> {
                // admitted: the row is persisted into the draft
            }
        }
        var rows = new ArrayList<>(draft.rows());
        if (existingIndex >= 0) {
            rows.set(existingIndex, row);
        } else {
            rows.add(row);
        }
        var operatorDropped = new ArrayList<>(draft.operatorDropped());
        operatorDropped.remove(stage.planId());
        var dropped = new ArrayList<>(draft.dropped());
        dropped.remove(stage.planId());
        return new Accepted(copyOf(draft).rows(rows).operatorDropped(operatorDropped).dropped(dropped)
                .updatedAt(at).build());
    }

    /**
     * Applies the {@code drop} submit of a re-cut.
     *
     * @param draft   the proposal
     * @param planId  the staged row to drop
     * @param reason  the reason, 10 to 500 characters
     * @param context the epic's committed rows and workspace
     * @param at      the instant of the write
     * @return the accepted proposal or a refusal
     */
    public static Result drop(DecompositionDraft draft, @Nullable String planId, @Nullable String reason,
            Context context, Instant at) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(context, CONTEXT);
        Objects.requireNonNull(at, "at");
        if (draft.run() != Run.RECUT) {
            return refused(INVALID_LINK_ARGS, "not_a_recut");
        }
        if (planId == null || !PLAN_ID.matcher(planId).matches()) {
            return refused(INVALID_LINK_ARGS, INVALID_PLAN_ID);
        }
        if (reason == null) {
            return refused(INVALID_LINK_ARGS, "invalid_drop_reason");
        }
        var hiddenReason = hidden("reason", reason);
        if (hiddenReason.isPresent()) {
            return hiddenReason.get();
        }
        var reasonLength = reason.codePointCount(0, reason.length());
        if (reasonLength < MIN_DROP_REASON || reasonLength > MAX_DROP_REASON) {
            return refused(INVALID_LINK_ARGS, "invalid_drop_reason");
        }
        var committed = committedRow(context, planId).orElse(null);
        if (committed != null && committed.status() != EpicQueueRow.Status.STAGED) {
            return refused(INVALID_LINK_ARGS, "plan_not_staged");
        }
        if (committed == null && indexOfRow(draft, planId) < 0) {
            return refused(INVALID_LINK_ARGS, "unknown_plan");
        }
        var dropped = new ArrayList<>(draft.dropped());
        if (committed != null && !dropped.contains(planId)) {
            dropped.add(planId);
        }
        var rows = new ArrayList<>(draft.rows());
        rows.removeIf(row -> row.planId().equals(planId));
        return new Accepted(copyOf(draft).dropped(dropped).rows(rows).updatedAt(at).build());
    }

    /**
     * Applies the {@code reorder} submit of a re-cut: the row is moved after {@code after}, or to the first place when
     * {@code after} is {@code null}.
     *
     * @param draft   the proposal
     * @param planId  the staged row to move
     * @param after   the staged row it follows, or {@code null} for the first place
     * @param context the epic's committed rows and workspace
     * @param at      the instant of the write
     * @return the accepted proposal or a refusal
     */
    @SuppressWarnings("java:S3776") // the submit validation runs in the specification's fixed order
    public static Result reorder(DecompositionDraft draft, @Nullable String planId, @Nullable String after,
            Context context, Instant at) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(context, CONTEXT);
        Objects.requireNonNull(at, "at");
        if (draft.run() != Run.RECUT) {
            return refused(INVALID_LINK_ARGS, "not_a_recut");
        }
        if (planId == null || !PLAN_ID.matcher(planId).matches()) {
            return refused(INVALID_LINK_ARGS, INVALID_PLAN_ID);
        }
        if (after != null && (!PLAN_ID.matcher(after).matches() || after.equals(planId))) {
            return refused(INVALID_LINK_ARGS, "invalid_after");
        }
        var planDropRefusal = operatorDropRefusal(draft, planId);
        if (planDropRefusal.isPresent()) {
            return planDropRefusal.get();
        }
        if (after != null) {
            var afterDropRefusal = operatorDropRefusal(draft, after);
            if (afterDropRefusal.isPresent()) {
                return afterDropRefusal.get();
            }
        }
        var rows = effectiveOrder(draft, context);
        var moving = rowFor(draft, context, planId);
        if (moving.isEmpty()) {
            return refused(INVALID_LINK_ARGS, "unknown_plan");
        }
        if (after != null && rowFor(draft, context, after).isEmpty()) {
            return refused(INVALID_LINK_ARGS, "invalid_after");
        }
        removeIfPresent(rows, planId);
        int insertion = 0;
        if (after != null) {
            if (indexOfRow(rows, after) < 0) {
                rows.add(rowFor(draft, context, after).orElseThrow());
            }
            insertion = indexOfRow(rows, after) + 1;
        }
        rows.add(insertion, moving.get());
        var rowIds = new HashSet<String>();
        for (var row : rows) {
            rowIds.add(row.planId());
        }
        var dropped = new ArrayList<>(draft.dropped());
        dropped.removeIf(rowIds::contains);
        var operatorDropped = new ArrayList<>(draft.operatorDropped());
        operatorDropped.removeIf(rowIds::contains);
        return new Accepted(copyOf(draft).rows(rows).dropped(dropped).operatorDropped(operatorDropped)
                .updatedAt(at).build());
    }

    private static Optional<Refused> operatorDropRefusal(DecompositionDraft draft, String planId) {
        if (draft.operatorDropped().contains(planId) && !named(draft.instruction(), planId)) {
            return Optional.of(new Refused(OPERATOR_DROPPED, OPERATOR_DROPPED, null, null, null));
        }
        return Optional.empty();
    }

    private static List<Row> effectiveOrder(DecompositionDraft draft, Context context) {
        var rows = new ArrayList<>(draft.rows());
        var present = new HashSet<String>();
        for (var row : rows) {
            present.add(row.planId());
        }
        var committedInPositionOrder = context.committedRows().stream()
                .filter(committed -> committed.status() == EpicQueueRow.Status.STAGED
                        && !draft.dropped().contains(committed.planId())
                        && !draft.operatorDropped().contains(committed.planId()))
                .sorted(Comparator.comparingInt(EpicQueueRow::position))
                .toList();
        for (var committed : committedInPositionOrder) {
            if (present.add(committed.planId())) {
                rows.add(rowOf(committed));
            }
        }
        return rows;
    }

    /**
     * Applies the closing {@code decompose} submit: accepted while {@link DecompositionChecks#ready} holds, refused
     * {@code decomposition_not_ready} before it.
     *
     * @param draft  the draft
     * @param header the committed epic header, or {@code null}
     * @param at     the instant of the write
     * @return the accepted draft or a refusal
     */
    public static Result decompose(DecompositionDraft draft, @Nullable EpicHeader header, Instant at) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(at, "at");
        if (!DecompositionChecks.ready(draft, header)) {
            return refused(INVALID_LINK_ARGS, DECOMPOSITION_NOT_READY);
        }
        return new Accepted(copyOf(draft).updatedAt(at).build());
    }

    private static Optional<Row> rowFor(DecompositionDraft draft, Context context, String planId) {
        var index = indexOfRow(draft, planId);
        if (index >= 0) {
            var existing = draft.rows().get(index);
            return Optional.of(existing.replaces() == null && committedRow(context, planId).isPresent()
                    ? copyRow(existing).replaces(planId).build() : existing);
        }
        return committedRow(context, planId)
                .filter(committed -> committed.status() == EpicQueueRow.Status.STAGED)
                .map(DecompositionSubmits::rowOf);
    }

    private static Row rowOf(EpicQueueRow committed) {
        return Row.builder()
                .planId(committed.planId())
                .replaces(committed.planId())
                .workstreamId(committed.workstreamId())
                .prerequisites(committed.prerequisites())
                .declaredSurface(committed.declaredSurface())
                .specSection(committed.specSection())
                .doneWhen(committed.doneWhen())
                .editedByOperator(false)
                .build();
    }

    private static Row.RowBuilder copyRow(Row row) {
        return Row.builder().planId(row.planId()).replaces(row.replaces()).workstreamId(row.workstreamId())
                .prerequisites(row.prerequisites()).declaredSurface(row.declaredSurface())
                .specSection(row.specSection()).doneWhen(row.doneWhen())
                .editedByOperator(row.editedByOperator()).origin(row.origin());
    }

    private static void removeIfPresent(List<Row> rows, String planId) {
        rows.removeIf(row -> row.planId().equals(planId));
    }

    private static int indexOfRow(DecompositionDraft draft, String planId) {
        return indexOfRow(draft.rows(), planId);
    }

    private static int indexOfRow(List<Row> rows, String planId) {
        for (var index = 0; index < rows.size(); index++) {
            if (rows.get(index).planId().equals(planId)) {
                return index;
            }
        }
        return -1;
    }

    private static Optional<String> replacesFor(@Nullable Row existingRow, @Nullable EpicQueueRow committedRow) {
        if (existingRow != null) {
            return Optional.ofNullable(existingRow.replaces());
        }
        return committedRow == null ? Optional.empty() : Optional.of(committedRow.planId());
    }

    private static boolean changed(Row existing, Stage stage) {
        return !existing.specSection().equals(stage.specSection())
                || !existing.doneWhen().equals(stage.doneWhen())
                || !Objects.equals(existing.workstreamId(), stage.workstreamId())
                || !existing.prerequisites().equals(stage.prerequisites())
                || !existing.declaredSurface().equals(new DeclaredSurface(stage.surfacePaths(),
                stage.surfaceModules()));
    }

    private static boolean named(@Nullable String instruction, String planId) {
        if (instruction == null) {
            return false;
        }
        return Pattern.compile("(?<![a-z0-9-])" + Pattern.quote(planId) + "(?![a-z0-9-])")
                .matcher(instruction).find();
    }

    private static Optional<EpicQueueRow> committedRow(Context context, String planId) {
        for (var row : context.committedRows()) {
            if (row.planId().equals(planId)) {
                return Optional.of(row);
            }
        }
        return Optional.empty();
    }

    private static List<EpicQueueRow> population(DecompositionDraft draft, Context context) {
        var rows = new ArrayList<EpicQueueRow>();
        var replaced = new HashSet<String>();
        for (var row : draft.rows()) {
            if (row.replaces() != null) {
                replaced.add(row.replaces());
            }
            rows.add(toQueueRow(row, draft.updatedAt()));
        }
        for (var row : context.committedRows()) {
            if (!replaced.contains(row.planId()) && !draft.dropped().contains(row.planId())) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static EpicQueueRow toQueueRow(Row row, Instant at) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(row.planId())
                .ordinal("PLAN-" + row.planId())
                .position(0)
                .workstreamId(row.workstreamId())
                .status(EpicQueueRow.Status.STAGED)
                .prerequisites(row.prerequisites())
                .declaredSurface(row.declaredSurface())
                .specSection(row.specSection())
                .doneWhen(row.doneWhen())
                .origin(row.origin())
                .stagedAt(at)
                .updatedAt(at)
                .build();
    }

    private static DecompositionDraft.DecompositionDraftBuilder copyOf(DecompositionDraft draft) {
        return DecompositionDraft.builder()
                .formatVersion(draft.formatVersion())
                .revision(draft.revision() + 1L)
                .run(draft.run())
                .instruction(draft.instruction())
                .intent(draft.intent())
                .rows(draft.rows())
                .sections(draft.sections())
                .workstreams(draft.workstreams())
                .dropped(draft.dropped())
                .operatorDropped(draft.operatorDropped())
                .updatedAt(draft.updatedAt());
    }

    private static Refused refused(String code, String reason) {
        return new Refused(code, reason, null, null, null);
    }

    @SuppressWarnings("java:S3776") // the intent's free texts are checked field by field in schema order
    private static Optional<Refused> hidden(EpicIntent intent) {
        var refusal = hidden("destination", intent.destination());
        if (refusal.isPresent()) {
            return refusal;
        }
        for (var value : intent.doneWhen()) {
            refusal = hidden("done_when", value);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        for (var value : intent.nonGoals()) {
            refusal = hidden("non_goals", value);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        for (var value : intent.notYetSpecified()) {
            refusal = hidden("not_yet_specified", value);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        for (var claim : intent.sourceClaims()) {
            refusal = hidden(SOURCE_CLAIMS, claim.claim());
            if (refusal.isEmpty()) {
                refusal = hidden(SOURCE_CLAIMS, claim.landedIn());
            }
            if (refusal.isEmpty()) {
                refusal = hidden(SOURCE_CLAIMS, claim.reason());
            }
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        return Optional.empty();
    }

    private static Optional<Refused> hiddenAll(String field, List<String> values) {
        for (var value : values) {
            var refusal = hidden(field, value);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        return Optional.empty();
    }

    private static Optional<Refused> hidden(String field, @Nullable String value) {
        if (value == null) {
            return Optional.empty();
        }
        return LedgerTextCheck.check(field, value)
                .map(refusal -> new Refused(refusal.code(), refusal.detail(), refusal.field(), refusal.position(),
                        refusal.characterClass()));
    }
}
