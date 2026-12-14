/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.metrics.MachineStoreSize;

/**
 * The run surface of the periodic sweep (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Periodic
 * Sweep): the listing of what the next pass would remove with its evidence ({@code pm-operator sweep}, and
 * {@code sweep --machine} for the machine's files), the run at once ({@code --apply}), the counts per step with the
 * instant of the pass, and the disk-use step that measures the size of the machine store
 * ({@link MachineStoreSize}). The logic is framework-free: the operator commands that call it are the assembly's.
 * <p>
 * Listing and applying are the same pass over the same evidence: the listing asks every step that lists
 * ({@link ResidueLister}) what it would remove, and the applying runs the same steps, so what the list names is what
 * the run removes while the evidence stays as it was read. The run at once also calls the quiet-window retirement of
 * {@code arch-constraint} lessons once ({@link QuietWindowRetirement}), which a listing never does, and measures the
 * size of the machine store with the instant it was measured at.
 *
 * @since 0.1
 */
public final class SweepRun {

    private static final Pattern REMOVED = Pattern.compile("removed (\\d+)");

    private final List<SweepStep> steps;
    private final MachineStoreSize diskUse;
    private final QuietWindowRetirement retirement;

    /**
     * @param steps      the steps of the pass, in their order
     * @param diskUse    the port that measures the size of the machine store
     * @param retirement the port onto the quiet-window retirement of {@code arch-constraint} lessons
     */
    public SweepRun(List<SweepStep> steps, MachineStoreSize diskUse, QuietWindowRetirement retirement) {
        this.steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        this.diskUse = Objects.requireNonNull(diskUse, "diskUse");
        this.retirement = Objects.requireNonNull(retirement, "retirement");
    }

    /**
     * What one step would remove.
     *
     * @param step       the step
     * @param candidates what the step would remove, with the evidence of each
     * @since 0.1
     */
    public record StepCandidates(SweepStep.Name step, List<ResidueLister.Candidate> candidates) {

        /** @throws NullPointerException if a component is {@code null} */
        public StepCandidates {
            Objects.requireNonNull(step, "step");
            candidates = List.copyOf(candidates);
        }
    }

    /**
     * The listing of one pass.
     *
     * @param at    the instant the pass would run at
     * @param steps what each step would remove
     * @since 0.1
     */
    public record Listing(Instant at, List<StepCandidates> steps) {

        /** @throws NullPointerException if a component is {@code null} */
        public Listing {
            Objects.requireNonNull(at, "at");
            steps = List.copyOf(steps);
        }
    }

    /**
     * What one step removed.
     *
     * @param step    the step
     * @param removed how many items the step removed
     * @param report  the step's own report, naming what it removed, kept or skipped
     * @since 0.1
     */
    public record StepCount(SweepStep.Name step, int removed, String report) {

        /** @throws NullPointerException if a component is {@code null} */
        public StepCount {
            Objects.requireNonNull(step, "step");
            Objects.requireNonNull(report, "report");
        }
    }

    /**
     * The result of a pass run at once.
     *
     * @param at              the instant of the pass
     * @param steps           what each step did
     * @param retiredLessons  how many {@code arch-constraint} lessons the quiet-window retirement retired
     * @param diskUse         the measured size of the machine store, with its instant; empty when it could not be
     *                        measured
     * @since 0.1
     */
    @Builder
    public record Applied(Instant at, List<StepCount> steps, int retiredLessons, Optional<MachineStoreSize.Size> diskUse) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Applied {
            Objects.requireNonNull(at, "at");
            steps = List.copyOf(steps);
            Objects.requireNonNull(diskUse, "diskUse");
        }

        /** @return how many items the pass removed */
        public int removed() {
            return steps.stream().mapToInt(StepCount::removed).sum();
        }
    }

    /**
     * Lists what the next pass would remove, without removing anything.
     *
     * @param projectId the id of the enrolled project
     * @param at        the instant the pass would run at
     * @param machine   whether the machine's files are included ({@code sweep --machine})
     * @return the listing
     */
    public Listing list(String projectId, Instant at, boolean machine) {
        Objects.requireNonNull(at, "at");
        var listed = new ArrayList<StepCandidates>();
        for (var step : selected(machine)) {
            if (step instanceof ResidueLister lister) {
                listed.add(new StepCandidates(step.name(), lister.list(projectId, at)));
            }
        }
        return new Listing(at, listed);
    }

    /**
     * Runs the pass at once: every selected step, the quiet-window retirement once, and the disk-use measurement.
     *
     * @param projectId the id of the enrolled project
     * @param at        the instant of the pass
     * @param machine   whether the machine's files are included ({@code --apply} with {@code --machine})
     * @return what the pass did
     */
    public Applied apply(String projectId, Instant at, boolean machine) {
        Objects.requireNonNull(at, "at");
        var counts = new ArrayList<StepCount>();
        for (var step : selected(machine)) {
            var outcome = step.run(projectId, at);
            var report = outcome instanceof RecoveryStep.Outcome.Done done ? done.report()
                    : ((RecoveryStep.Outcome.Failed) outcome).reason();
            counts.add(new StepCount(step.name(), removed(report), report));
        }
        var retired = retirement.retire(at);
        return new Applied(at, counts, retired, diskUse.measure());
    }

    private List<SweepStep> selected(boolean machine) {
        return steps.stream().filter(step -> machine || step.name() != SweepStep.Name.ROTATED_AUDIT_FILES).toList();
    }

    private static int removed(String report) {
        var matcher = REMOVED.matcher(report);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    /**
     * @param report the report of a step
     * @return whether the report is a pass that removed nothing and skipped nothing
     */
    public static boolean isEmpty(@Nullable String report) {
        return report != null && report.endsWith(": none");
    }
}
