/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.store.Firing;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The port through which the plan's timeline reads the firings of its finalize steps (Runtime &amp; Interaction Model
 * Specification § The Plan's Timeline): the step records of PLAN-CL-54 are wired behind it by the assembly. The port
 * is declared here so this module takes no edge to PLAN-CL-54 (edge policy G4).
 *
 * @since 0.1
 */
@FunctionalInterface
public interface StepFirings {

    /** An absent source: the plan holds no step firing. */
    StepFirings NONE = planId -> List.of();

    /**
     * @param planId the plan id
     * @return the step firings of the plan, in the order they fired
     */
    List<StepFiring> firings(String planId);

    /**
     * One firing of a finalize step.
     *
     * @param stepId            the finalize step id
     * @param firedAt           the instant the firing opened
     * @param outcome           the closed outcome of the firing, {@code running} while it is open
     * @param jobId             the job the firing holds; {@code null} when none
     * @param loopBackIteration the loop-back iteration the firing belongs to, at least 0
     * @param queueTaskIds      the queue tasks of the firing, in creation order
     * @since 0.1
     */
    @Builder
    public record StepFiring(String stepId, Instant firedAt, String outcome, @Nullable String jobId,
            long loopBackIteration, List<String> queueTaskIds) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a value is blank or the loop-back iteration is negative
         */
        public StepFiring {
            Objects.requireNonNull(stepId, "stepId");
            Objects.requireNonNull(firedAt, "firedAt");
            Objects.requireNonNull(outcome, "outcome");
            if (stepId.isBlank() || outcome.isBlank()) {
                throw new IllegalArgumentException("the step id and outcome must not be blank");
            }
            if (loopBackIteration < 0) {
                throw new IllegalArgumentException("the loop-back iteration is not negative: " + loopBackIteration);
            }
            if (jobId != null && jobId.isBlank()) {
                throw new IllegalArgumentException("the job id must not be blank when set");
            }
            queueTaskIds = List.copyOf(Objects.requireNonNull(queueTaskIds, "queueTaskIds"));
        }

        /**
         * @param stepId the finalize step id
         * @param firing the firing record of the plan's status
         * @return the firing entry for the timeline
         */
        public static StepFiring of(String stepId, Firing firing) {
            Objects.requireNonNull(firing, "firing");
            return new StepFiring(stepId, firing.firedAt(), firing.outcome().wireName(), firing.jobId(),
                    firing.loopBackIteration(), firing.queueTaskIds());
        }
    }
}
