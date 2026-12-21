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

import java.util.Comparator;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.Deliverable;

/**
 * The server-derived {@code change_type} of a plan (Phase Workflows Specification, Server-Derived {@code change_type});
 * no model classifies the plan and no heuristic reads the request text.
 * <p>
 * The plan's type is the first mutating type of its deliverables in the compiled priority order ({@code feature},
 * {@code enhancement}, {@code bug_fix}, {@code tech_debt}); only when every deliverable is read-only is it
 * {@code analysis} if one deliverable is an analysis, else {@code verification}. The derivation runs when an outline is
 * accepted and again whenever an accepted revision changes the deliverables (an outline rework, a re-planning); it is a
 * pure function of the outline record, and the acceptance appends its content as the {@code outline.change-type}
 * decision record through the port {@link OutlineChangeTypeRecorder}.
 *
 * @since 0.1
 */
@UtilityClass
public final class ChangeTypeDerivation {

    /** The mutating types in the compiled priority order; a read-only type is not among them. */
    private static final List<ChangeType> MUTATING = List.of(ChangeType.FEATURE, ChangeType.ENHANCEMENT,
            ChangeType.BUG_FIX, ChangeType.TECH_DEBT);

    /**
     * Derives the plan's {@code change_type} from the deliverables of an accepted outline.
     *
     * @param outline the accepted outline record
     * @return the {@code outline.change-type} record's content: the plan's type and the deliverables' types in the
     *         compiled priority order
     * @throws NullPointerException if the outline is {@code null}
     */
    public static OutlineChangeTypeDecision derive(OutlineRecord outline) {
        Objects.requireNonNull(outline, "outline");
        var declared = outline.deliverables().stream().map(ChangeTypeDerivation::typeOf).toList();
        var changeType = MUTATING.stream().filter(declared::contains).findFirst()
                .orElseGet(() -> declared.contains(ChangeType.ANALYSIS) ? ChangeType.ANALYSIS
                        : ChangeType.VERIFICATION);
        var evidence = declared.stream().sorted(Comparator.comparingInt(ChangeType::priorityOrder)).toList();
        return new OutlineChangeTypeDecision(changeType, evidence);
    }

    /**
     * Derives the content and appends it through the port, in the transaction that accepts the outline.
     *
     * @param outline  the accepted outline record
     * @param recorder the port the decision log's writer implements
     * @throws NullPointerException if an argument is {@code null}
     */
    public static void append(OutlineRecord outline, OutlineChangeTypeRecorder recorder) {
        Objects.requireNonNull(recorder, "recorder");
        recorder.append(derive(outline));
    }

    /**
     * @param deliverable a deliverable of the outline
     * @return its declared type, as the compiled type of the same wire name
     */
    private static ChangeType typeOf(Deliverable deliverable) {
        return ChangeType.fromWireName(deliverable.changeType().wireName())
                .orElseThrow(() -> new IllegalStateException("the outline declared the unknown change type '%s'"
                        .formatted(deliverable.changeType().wireName())));
    }
}
