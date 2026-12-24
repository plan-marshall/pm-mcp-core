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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicSpec;

/**
 * The server's checks over a decomposition draft and its ready condition (Model Work § The Decomposition Is Reviewed,
 * *Checks*; § Server-Derived Landing Facts, item 2).
 * <p>
 * The checked draft is checked as the ledger would check it: the surface disjointness of every staged row against every
 * other non-terminal row through {@link EpicStagingCheck}, prerequisites without a cycle and naming rows of the same
 * epic, a workstream for every plan, every staged section parsing to {@code parsed} with at most six deliverables, and
 * every source claim of the intent placed in a row the draft holds, in one of the non-goals, or in {@code dropped}
 * with a reason. A failing check is a {@link Finding} naming its row and cause; the checks never change or discard the
 * draft.
 * <p>
 * {@link #ready(DecompositionDraft, EpicHeader)} is {@code epic.decomposition-ready}: the draft or the committed epic
 * holds an intent, at least one row is staged and every staged row's section parses. The closing submit is refused
 * {@code decomposition_not_ready} before it, and <i>agree</i> is offered only while every check passes.
 *
 * @since 0.1
 */
@UtilityClass
public class DecompositionChecks {

    /** The finding of an unordered surface overlap. */
    public static final String SURFACE_OVERLAP = EpicStagingCheck.SURFACE_OVERLAP;

    /** The finding of an undeclarable surface. */
    public static final String SURFACE_UNDECLARED = DeclaredSurface.SURFACE_UNDECLARED;

    /** The finding of a prerequisite cycle. */
    public static final String PREREQUISITE_CYCLE = "prerequisite_cycle";

    /** The finding of a prerequisite naming no row of the epic. */
    public static final String UNKNOWN_PREREQUISITE = "unknown_prerequisite";

    /** The finding of a plan without a declared workstream. */
    public static final String MISSING_WORKSTREAM = "missing_workstream";

    /** The finding of a staged row whose section is absent. */
    public static final String SECTION_ABSENT = "section_absent";

    /** The finding of a staged row whose claim section is empty. */
    public static final String SECTION_EMPTY = "section_empty";

    /** The finding of a staged row whose claim section is unreadable. */
    public static final String CLAIM_SECTION_UNREADABLE = "claim_section_unreadable";

    /** The finding of a staged row with more than six deliverables. */
    public static final String SECTION_TOO_LARGE = "section_too_large";

    /** The finding of a staged row whose text breaks the section boundary. */
    public static final String SECTION_BOUNDARY_INVALID = "section_boundary_invalid";

    /** The finding of an intent source claim placed in no row, no non-goal and not dropped with a reason. */
    public static final String UNPLACED_SOURCE_CLAIM = "unplaced_source_claim";

    private static final String DRAFT = "draft";

    /**
     * The inputs of the checks.
     *
     * @param epicId        the epic being drafted
     * @param header        the committed epic header, or {@code null}
     * @param committedRows the rows committed to the epic's ledger
     * @param view          the workspace the declared surfaces resolve against
     * @since 0.1
     */
    @Builder
    public record Context(String epicId, @Nullable EpicHeader header, List<EpicQueueRow> committedRows,
    WorkspaceView view) {

        /** Validates the non-null components and copies the rows. */
        public Context {
            Objects.requireNonNull(epicId, "epicId");
            committedRows = List.copyOf(Objects.requireNonNull(committedRows, "committedRows"));
            Objects.requireNonNull(view, "view");
        }
    }

    /**
     * One failing check.
     *
     * @param planId the row the finding names; {@code null} when the finding names no row
     * @param cause  the finding's cause code
     * @param detail what the finding describes
     * @since 0.1
     */
    public record Finding(@Nullable String planId, String cause, String detail) {

        /** @throws NullPointerException if the cause or detail is {@code null} */
        public Finding {
            Objects.requireNonNull(cause, "cause");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * The outcome of the checks.
     *
     * @param findings the failing checks, empty when every check passes
     * @param ready    whether {@code epic.decomposition-ready} holds
     * @since 0.1
     */
    public record Checks(List<Finding> findings, boolean ready) {

        /** Copies the findings. */
        public Checks {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }

        /** @return whether every check passes */
        public boolean passes() {
            return findings.isEmpty();
        }

        /** @return whether <i>agree</i> is offered: every check passes and the draft is ready */
        public boolean agreeOffered() {
            return passes() && ready;
        }
    }

    /**
     * Runs every check over the draft.
     *
     * @param draft   the decomposition draft
     * @param context the committed rows, header and workspace
     * @return the findings and the ready condition
     */
    public static Checks check(DecompositionDraft draft, Context context) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(context, "context");
        var findings = new ArrayList<Finding>();
        checkWorkstreams(draft, context, findings);
        checkSections(draft, findings);
        checkPrerequisites(draft, context, findings);
        checkSurfaces(draft, context, findings);
        checkSourceClaims(draft, context, findings);
        return new Checks(findings, ready(draft, context.header()));
    }

    /**
     * Runs the two checks a re-cut is applied on: the prerequisite cycle and the surface disjointness.
     *
     * @param draft   the merged proposal
     * @param context the committed rows, header and workspace
     * @return the failing checks, empty when the proposal may be applied
     */
    public static List<Finding> recutFindings(DecompositionDraft draft, Context context) {
        Objects.requireNonNull(draft, DRAFT);
        Objects.requireNonNull(context, "context");
        var findings = new ArrayList<Finding>();
        checkPrerequisites(draft, context, findings);
        checkSurfaces(draft, context, findings);
        return List.copyOf(findings);
    }

    /**
     * Answers {@code epic.decomposition-ready}.
     *
     * @param draft  the decomposition draft
     * @param header the committed epic header, or {@code null}
     * @return whether the draft or the committed epic holds an intent, at least one row is staged and every staged
     *         row's section parses
     */
    public static boolean ready(DecompositionDraft draft, @Nullable EpicHeader header) {
        Objects.requireNonNull(draft, DRAFT);
        var hasIntent = draft.intent() != null || (header != null && header.intent() != null);
        if (!hasIntent || draft.rows().isEmpty()) {
            return false;
        }
        for (var row : draft.rows()) {
            var section = draft.sections().get(row.specSection());
            if (section == null || !EpicSpec.hasValidBoundary(section)
                    || EpicSpec.claimSectionState(section) != EpicSpec.ClaimSectionState.PARSED
                    || EpicSpec.deliverableCount(section) > EpicSpec.MAX_DELIVERABLES) {
                return false;
            }
        }
        return true;
    }

    private static void checkWorkstreams(DecompositionDraft draft, Context context, List<Finding> findings) {
        var known = new HashSet<String>();
        if (context.header() != null) {
            for (var workstream : context.header().workstreams()) {
                known.add(workstream.workstreamId());
            }
        }
        for (var workstream : draft.workstreams()) {
            known.add(workstream.workstreamId());
        }
        for (var row : draft.rows()) {
            if (row.workstreamId() == null || !known.contains(row.workstreamId())) {
                findings.add(new Finding(row.planId(), MISSING_WORKSTREAM,
                        "workstream_id=" + row.workstreamId()));
            }
        }
    }

    @SuppressWarnings("java:S6916") // the deliverable bound is a second condition on the parsed arm
    private static void checkSections(DecompositionDraft draft, List<Finding> findings) {
        for (var row : draft.rows()) {
            var section = draft.sections().get(row.specSection());
            if (section == null) {
                findings.add(new Finding(row.planId(), SECTION_ABSENT, row.specSection()));
            } else if (!EpicSpec.hasValidBoundary(section)) {
                findings.add(new Finding(row.planId(), SECTION_BOUNDARY_INVALID, row.specSection()));
            } else {
                switch (EpicSpec.claimSectionState(section)) {
                    case ABSENT -> findings.add(new Finding(row.planId(), SECTION_ABSENT, row.specSection()));
                    case EMPTY -> findings.add(new Finding(row.planId(), SECTION_EMPTY, row.specSection()));
                    case UNREADABLE -> findings.add(new Finding(row.planId(), CLAIM_SECTION_UNREADABLE,
                            row.specSection()));
                    case PARSED -> {
                        if (EpicSpec.deliverableCount(section) > EpicSpec.MAX_DELIVERABLES) {
                            findings.add(new Finding(row.planId(), SECTION_TOO_LARGE, row.specSection()));
                        }
                    }
                }
            }
        }
    }

    private static void checkPrerequisites(DecompositionDraft draft, Context context, List<Finding> findings) {
        var graph = new HashMap<String, List<String>>();
        for (var row : context.committedRows()) {
            graph.put(row.planId(), row.prerequisites());
        }
        for (var row : draft.rows()) {
            graph.put(row.planId(), row.prerequisites());
        }
        for (var row : draft.rows()) {
            for (var prerequisite : row.prerequisites()) {
                if (!graph.containsKey(prerequisite)) {
                    findings.add(new Finding(row.planId(), UNKNOWN_PREREQUISITE, prerequisite));
                }
            }
        }
        var visiting = new LinkedHashSet<String>();
        var visited = new HashSet<String>();
        for (var planId : new TreeSet<>(graph.keySet())) {
            var cycle = findCycle(planId, graph, visiting, visited);
            if (cycle.isPresent()) {
                findings.add(new Finding(cycle.get().getFirst(), PREREQUISITE_CYCLE,
                        String.join(" -> ", cycle.get())));
                return;
            }
        }
    }

    private static Optional<List<String>> findCycle(String planId, Map<String, List<String>> graph,
            LinkedHashSet<String> visiting, Set<String> visited) {
        if (visited.contains(planId)) {
            return Optional.empty();
        }
        if (!visiting.add(planId)) {
            var cycle = new ArrayList<String>();
            var started = false;
            for (var id : visiting) {
                if (id.equals(planId)) {
                    started = true;
                }
                if (started) {
                    cycle.add(id);
                }
            }
            cycle.add(planId);
            return Optional.of(cycle);
        }
        for (var prerequisite : graph.getOrDefault(planId, List.of())) {
            var cycle = findCycle(prerequisite, graph, visiting, visited);
            if (cycle.isPresent()) {
                return cycle;
            }
        }
        visiting.remove(planId);
        visited.add(planId);
        return Optional.empty();
    }

    private static void checkSurfaces(DecompositionDraft draft, Context context, List<Finding> findings) {
        var population = population(draft, context);
        for (var row : draft.rows()) {
            var candidate = toQueueRow(row, draft.updatedAt());
            var outcome = EpicStagingCheck.check(candidate, EpicPopulation.of(context.epicId(), population),
                    context.view());
            switch (outcome) {
                case EpicStagingCheck.Outcome.Refused(var refusal, var plans, var paths) ->
                    findings.add(new Finding(row.planId(), refusal, "plans=" + plans + " paths=" + paths));
                case EpicStagingCheck.Outcome.Admitted _ -> {
                    // admitted: no finding
                }
            }
        }
    }

    private static List<EpicQueueRow> population(DecompositionDraft draft, Context context) {
        var rows = new ArrayList<EpicQueueRow>();
        var overridden = new HashSet<String>();
        for (var row : draft.rows()) {
            if (row.replaces() != null) {
                overridden.add(row.replaces());
            }
            overridden.add(row.planId());
            rows.add(toQueueRow(row, draft.updatedAt()));
        }
        for (var row : context.committedRows()) {
            if (!overridden.contains(row.planId()) && !draft.dropped().contains(row.planId())) {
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

    private static void checkSourceClaims(DecompositionDraft draft, Context context, List<Finding> findings) {
        var intent = intentOf(draft, context.header());
        if (intent.isEmpty()) {
            return;
        }
        var rowIds = new HashSet<String>();
        for (var row : draft.rows()) {
            rowIds.add(row.planId());
        }
        for (var row : context.committedRows()) {
            if (!draft.dropped().contains(row.planId()) && !draft.operatorDropped().contains(row.planId())) {
                rowIds.add(row.planId());
            }
        }
        for (var claim : intent.get().sourceClaims()) {
            if (placed(claim, intent.get(), rowIds)) {
                continue;
            }
            findings.add(new Finding(claim.landedIn(), UNPLACED_SOURCE_CLAIM, claim.claim()));
        }
    }

    private static Optional<EpicIntent> intentOf(DecompositionDraft draft, @Nullable EpicHeader header) {
        if (draft.intent() != null) {
            return Optional.of(draft.intent());
        }
        return header == null ? Optional.empty() : Optional.ofNullable(header.intent());
    }

    private static boolean placed(EpicIntent.SourceClaim claim, EpicIntent intent, Set<String> rowIds) {
        var landedIn = claim.landedIn();
        if ("dropped".equals(landedIn)) {
            return claim.reason() != null && !claim.reason().isBlank();
        }
        return intent.nonGoals().contains(landedIn) || rowIds.contains(landedIn);
    }
}
