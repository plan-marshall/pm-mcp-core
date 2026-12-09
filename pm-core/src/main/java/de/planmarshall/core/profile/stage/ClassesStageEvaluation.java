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

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code classes} evaluated for every class it ran (PM-CLIENT-5, Harness Profiles § Profile Verification, row
 * {@code classes}): the stage's one status is the worst of its classes, and its code is the first failing class's code,
 * so a run that measured several classes passes only when every one of them passed.
 * <p>
 * The per-class evaluations stay readable through {@link #classes()}, because each of them settles its own class's
 * {@code headless.classes} value and its own tool set.
 *
 * @param classes the class evaluations, one per class the stage ran, in the order it ran them
 * @since 0.1
 */
public record ClassesStageEvaluation(List<ClassesEvaluation> classes) implements StageEvaluation {

    /**
     * @throws NullPointerException     if the list or an element is {@code null}
     * @throws IllegalArgumentException if no class was evaluated
     */
    public ClassesStageEvaluation {
        classes = List.copyOf(Objects.requireNonNull(classes, "classes"));
        if (classes.isEmpty()) {
            throw new IllegalArgumentException("The classes stage evaluates at least one class");
        }
    }

    @Override
    public String stage() {
        return VerificationStages.CLASSES;
    }

    @Override
    public StageStatus status() {
        if (classes.stream().anyMatch(evaluation -> evaluation.status() == StageStatus.FAILED)) {
            return StageStatus.FAILED;
        }
        return classes.stream().allMatch(ClassesEvaluation::passed) ? StageStatus.PASSED : StageStatus.NOT_RUN;
    }

    @Override
    public String code() {
        // A failed stage names the code of the first FAILED class, because that class is what decides the stage's
        // status; an earlier NOT_RUN class must not stand in for it. A stage that is not_run names the first class that
        // did not pass, and a passed stage names the first class.
        var failed = classes.stream().filter(evaluation -> evaluation.status() == StageStatus.FAILED).findFirst();
        if (failed.isPresent()) {
            return failed.get().code();
        }
        return classes.stream().filter(evaluation -> !evaluation.passed()).findFirst().orElse(classes.getFirst())
                .code();
    }
}
