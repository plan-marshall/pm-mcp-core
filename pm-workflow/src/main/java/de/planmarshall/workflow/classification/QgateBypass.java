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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.OutlineRecord;

/**
 * The surgical bypass predicate of the Phase 3 Q-Gate (Phase Workflows § Remediation Budget, {@code fix_unchanged}
 * &amp; Surgical Bypass).
 * <p>
 * The Q-Gate of the outline is bypassed if and only if all three conditions hold on the accepted outline: it has
 * exactly one deliverable, the distinct paths of that deliverable's affected files number at least one and at most
 * {@value #MAX_AFFECTED_FILES}, and the plan's derived {@code change_type} ({@link ChangeTypeDerivation}) is
 * {@code bug_fix}, {@code tech_debt} or {@code verification}. An affected file written as a glob or as a directory
 * names an unknown number of files: it counts as {@value #UNEXPANDED_FORM_FILES}, more than the limit, unless the
 * caller hands in its expansion, whose paths are then counted. A directory written without a trailing slash looks like
 * one file; it is recognised by the expansion the caller hands in for it, with or without the slash. A deliverable that names no affected file is no
 * surgical change and does not bypass. A bypass is recorded as the
 * {@value #AUDIT_EVENT} record of {@code audit.jsonl}, through the {@link AuditSink} port the caller holds. The
 * predicate reads no store: the outline and the derived type arrive as values.
 *
 * @since 0.1
 */
@UtilityClass
public class QgateBypass {

    /** The name of the bypass record in {@code audit.jsonl}. */
    public static final String AUDIT_EVENT = "phase-3-outline:qgate-bypass";

    /** The largest number of affected files a bypassed outline names. */
    public static final int MAX_AFFECTED_FILES = 3;

    /** What a glob or a directory form counts as while its expansion is not handed in: more than the limit. */
    public static final int UNEXPANDED_FORM_FILES = MAX_AFFECTED_FILES + 1;

    private static final String GLOB_CHARACTERS = "*?[{";

    /** The detail of the audit record that holds the number of deliverables. */
    public static final String DETAIL_DELIVERABLE_COUNT = "deliverable_count";

    /** The detail of the audit record that holds the number of distinct affected files. */
    public static final String DETAIL_AFFECTED_FILES = "affected_files";

    /** The detail of the audit record that holds the plan's derived change type. */
    public static final String DETAIL_CHANGE_TYPE = "change_type";

    private static final Set<ChangeType> BYPASSING_TYPES = Set.of(ChangeType.BUG_FIX, ChangeType.TECH_DEBT,
            ChangeType.VERIFICATION);

    /**
     * The decision of the predicate with the three values it rests on.
     *
     * @param bypassed         whether the Q-Gate of the outline is bypassed
     * @param deliverableCount the number of deliverables of the accepted outline
     * @param affectedFiles    the number of distinct paths the outline's deliverables name as affected files, a glob
     *                         or directory form counted by its handed-in expansion or as
     *                         {@value QgateBypass#UNEXPANDED_FORM_FILES}
     * @param changeType       the plan's derived change type
     * @since 0.1
     */
    @Builder
    public record Decision(boolean bypassed, int deliverableCount, int affectedFiles, ChangeType changeType) {

        /**
         * @throws NullPointerException if the change type is {@code null}
         */
        public Decision {
            Objects.requireNonNull(changeType, "changeType");
        }

        /**
         * The {@value QgateBypass#AUDIT_EVENT} record of a bypass: a transition record with outcome
         * {@code succeeded} and the three values of the predicate.
         *
         * @return the audit record of a bypass; empty when the gate is not bypassed, which records nothing
         */
        public Optional<AuditEvent> auditEvent() {
            if (!bypassed) {
                return Optional.empty();
            }
            var details = new LinkedHashMap<String, Object>();
            details.put(DETAIL_DELIVERABLE_COUNT, deliverableCount);
            details.put(DETAIL_AFFECTED_FILES, affectedFiles);
            details.put(DETAIL_CHANGE_TYPE, changeType.wireName());
            return Optional.of(new AuditEvent(AUDIT_EVENT, AuditEvent.CATEGORY_TRANSITION,
                    AuditEvent.OUTCOME_SUCCEEDED, details));
        }
    }

    /**
     * Decides the predicate from the values alone and records nothing.
     *
     * @param outline        the accepted outline record
     * @param planChangeType the plan's derived change type
     * @return the decision
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Decision decide(OutlineRecord outline, ChangeType planChangeType) {
        return decide(outline, planChangeType, Map.of());
    }

    /**
     * Decides the predicate with the expansions of the glob and directory forms the caller could expand, and records
     * nothing.
     *
     * @param outline        the accepted outline record
     * @param planChangeType the plan's derived change type
     * @param expansions     per glob or directory form of the outline's affected files the paths it expands to; a
     *                       form without an entry counts as {@value #UNEXPANDED_FORM_FILES}. A path without a
     *                       glob character and without a trailing slash that has a non-empty entry, under itself or
     *                       with a trailing slash, is a directory and counts by it; without one it is one file
     * @return the decision
     * @throws NullPointerException if an argument, an expansion or a path is {@code null}
     */
    public static Decision decide(OutlineRecord outline, ChangeType planChangeType,
            Map<String, ? extends Collection<String>> expansions) {
        Objects.requireNonNull(outline, "outline");
        Objects.requireNonNull(planChangeType, "planChangeType");
        Objects.requireNonNull(expansions, "expansions");
        var paths = new LinkedHashSet<String>();
        var unexpanded = new LinkedHashSet<String>();
        for (var deliverable : outline.deliverables()) {
            for (var file : deliverable.affectedFiles()) {
                var path = file.path();
                var form = isForm(path);
                var expansion = expansion(expansions, path, form);
                if (expansion.isPresent()) {
                    expansion.get().forEach(expanded -> paths.add(Objects.requireNonNull(expanded, "path")));
                } else {
                    (form ? unexpanded : paths).add(path);
                }
            }
        }
        var affected = paths.size() + unexpanded.size() * UNEXPANDED_FORM_FILES;
        var deliverables = outline.deliverables().size();
        var bypassed = deliverables == 1 && affected >= 1 && affected <= MAX_AFFECTED_FILES
                && BYPASSING_TYPES.contains(planChangeType);
        return new Decision(bypassed, deliverables, affected, planChangeType);
    }

    /**
     * The handed-in expansion of a form, also an empty one; for a path that is no form the non-empty expansion that
     * shows it to be a directory, keyed as the path is written or with the trailing slash it lacks.
     */
    private static Optional<Collection<String>> expansion(Map<String, ? extends Collection<String>> expansions,
            String path, boolean form) {
        Optional<Collection<String>> written = Optional.ofNullable(expansions.get(path));
        if (form) {
            return written;
        }
        Optional<Collection<String>> slashed = Optional.ofNullable(expansions.get(path + "/"));
        return written.filter(paths -> !paths.isEmpty()).or(() -> slashed.filter(paths -> !paths.isEmpty()));
    }

    /** A glob metacharacter or a trailing slash: the path names a set of files, not one file. */
    private static boolean isForm(String path) {
        return path.endsWith("/") || path.chars().anyMatch(character -> GLOB_CHARACTERS.indexOf(character) >= 0);
    }

    /**
     * Decides the predicate and records a bypass through the {@link AuditSink} port.
     *
     * @param outline        the accepted outline record
     * @param planChangeType the plan's derived change type
     * @param audit          the sink the {@value #AUDIT_EVENT} record is appended to
     * @return the decision; a bypass has been recorded, a gate that runs records nothing
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Decision decide(OutlineRecord outline, ChangeType planChangeType, AuditSink audit) {
        return decide(outline, planChangeType, Map.of(), audit);
    }

    /**
     * Decides the predicate with the handed-in expansions and records a bypass through the {@link AuditSink} port.
     *
     * @param outline        the accepted outline record
     * @param planChangeType the plan's derived change type
     * @param expansions     per glob or directory form the paths it expands to
     * @param audit          the sink the {@value #AUDIT_EVENT} record is appended to
     * @return the decision; a bypass has been recorded, a gate that runs records nothing
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Decision decide(OutlineRecord outline, ChangeType planChangeType,
            Map<String, ? extends Collection<String>> expansions, AuditSink audit) {
        Objects.requireNonNull(audit, "audit");
        var decision = decide(outline, planChangeType, expansions);
        decision.auditEvent().ifPresent(audit::append);
        return decision;
    }
}
