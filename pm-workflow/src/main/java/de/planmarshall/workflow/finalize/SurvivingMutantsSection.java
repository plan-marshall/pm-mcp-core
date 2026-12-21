/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.Optional;


import lombok.experimental.UtilityClass;

/**
 * The pure renderer of the {@code ## Surviving Mutants} section of the pull-request body (Phase Workflows §
 * Pull-Request Body Sections): every surviving mutant with its class, line and mutator and the changed code no mutant
 * judged ({@code not_mutated}, by kind), including a timed-out mutant, an excluded changed class or method naming its
 * setting, and {@code not_mutated: not_derived} with its reason where the members could not be derived. The section is
 * omitted when there is nothing to state; a failed or indeterminate run always renders its status line, never as the
 * empty section of a completed run.
 *
 * @since 0.1
 */
@UtilityClass
public final class SurvivingMutantsSection {

    /** The heading of the section. */
    public static final String HEADING = "## Surviving Mutants";

    /**
     * @param result the result of the mutation step
     * @return the rendered section, or empty only for a completed run that lists neither a surviving mutant nor a
     *         not-mutated entry and nothing failed to derive; a failed or indeterminate run is always rendered with
     *         its status
     */
    public static Optional<String> render(MutationStep.Result result) {
        var failed = result.status() != MutationStep.RunStatus.COMPLETED;
        if (!failed && result.survivingMutants().isEmpty() && result.notMutated().isEmpty()
                && result.notDerivedReason() == null) {
            return Optional.empty();
        }
        var lines = new ArrayList<String>();
        lines.add(HEADING);
        if (failed) {
            lines.add("- status: " + result.status().wireName());
        }
        for (var mutant : result.survivingMutants()) {
            lines.add("- surviving: `" + mutant.className() + ":" + mutant.line() + "` `" + mutant.mutator() + "`");
        }
        for (var entry : result.notMutated()) {
            lines.add(switch (entry.kind()) {
                case NO_MUTANT, NO_VIABLE_MUTANT -> "- not_mutated: " + entry.kind().wireName() + ": `"
                        + entry.methodTarget() + (entry.line() == null ? "" : ":" + entry.line()) + "`";
                case TIMED_OUT -> "- not_mutated: timed_out: `" + entry.className() + ":" + entry.line()
                        + "` `" + entry.mutator() + "`";
                case EXCLUDED -> "- not_mutated: excluded: `" + entry.className()
                        + (entry.methodName() == null ? "" : "#" + entry.methodName())
                        + "` (setting `" + entry.setting() + "`)";
                case NOT_DERIVED -> "- not_mutated: not_derived: " + entry.reason();
            });
        }
        if (result.notDerivedReason() != null && result.notMutated().stream()
                .noneMatch(entry -> entry.kind() == MutationStep.NotMutatedKind.NOT_DERIVED)) {
            lines.add("- not_mutated: not_derived: " + result.notDerivedReason());
        }
        return Optional.of(String.join("\n", lines));
    }
}
