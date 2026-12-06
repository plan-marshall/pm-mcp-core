/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code events} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code events}): every
 * activity kind the profile declares under {@code headless.events} against the kinds the worker's own output reported.
 * <p>
 * Both sets are subsets of {@link VerificationStages#EVENT_KINDS}; a declaration outside that closed vocabulary is a
 * profile the stage model refuses, not an observation the stage reads. The stage passes when the output reported every
 * declared kind, and a declaration with no kind at all settles nothing and fails.
 *
 * @param declaredKinds the activity kinds the profile declares; not empty
 * @param reportedKinds the activity kinds the worker's output reported
 * @since 0.1
 */
public record EventsEvaluation(Set<String> declaredKinds, Set<String> reportedKinds) implements StageEvaluation {

    /**
     * @throws NullPointerException     if a set or one kind is {@code null}
     * @throws IllegalArgumentException if the declaration is empty or a kind is outside the closed vocabulary
     */
    public EventsEvaluation {
        declaredKinds = kinds(declaredKinds, "declaredKinds");
        reportedKinds = kinds(reportedKinds, "reportedKinds");
        if (declaredKinds.isEmpty()) {
            throw new IllegalArgumentException("A declaration names at least one activity kind");
        }
    }

    private static Set<String> kinds(Set<String> kinds, String name) {
        var copy = new LinkedHashSet<String>();
        for (var kind : Objects.requireNonNull(kinds, name)) {
            if (!VerificationStages.EVENT_KINDS.contains(kind)) {
                throw new IllegalArgumentException("Not an activity kind: " + kind);
            }
            copy.add(kind);
        }
        return Set.copyOf(copy);
    }

    @Override
    public String stage() {
        return VerificationStages.EVENTS;
    }

    /** @return whether the output reported every declared kind */
    public boolean allReported() {
        return reportedKinds.containsAll(declaredKinds);
    }

    @Override
    public StageStatus status() {
        return allReported() ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        return allReported() ? "activity_reported" : "activity_missing";
    }
}
