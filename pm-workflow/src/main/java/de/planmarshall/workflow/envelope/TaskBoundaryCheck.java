/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.ProtectedPaths;
import de.planmarshall.workflow.task.TaskRefusal;

/**
 * The non-empty-diff and boundary check of a {@code submit:TASK-NNN} (PM-WF-11, PM-IMPL-7): the task-level
 * counterpart of the commit's footprint check, a pure judge of the observations it is handed.
 * <p>
 * A boundary breach raises {@code footprint_violation} with the breaching paths: a path outside the plan worktree, a
 * path of the main checkout where the platform confines no job, a pinned build file, or a protected path whose current
 * diff the operator has not accepted. The protected paths are decided by the one matcher {@link ProtectedPaths} and the
 * one acceptance comparison {@link ProtectedDiffAcceptance#unacceptedDiffs}, the same the commit check reads. A path
 * beyond the deliverable's declared intents is no breach; it is recorded as an unplanned change
 * ({@link UnplannedChanges}).
 * <p>
 * A task that changed nothing is refused with {@link TaskRefusal#INVALID_LINK_ARGS} and the detail
 * {@value #EMPTY_DIFF_DETAIL}, unless its profile is read-only ({@link PlanTaskRecord.Profile#readOnly()}).
 * <p>
 * Where the task's changed paths are unknown but its own end snapshot was taken, because only a snapshot before it is
 * unavailable, the protected paths are judged over every path of the task's own snapshot, so an unaccepted protected
 * change is never completed unseen; the empty diff cannot be judged then and is not refused. Where the task's own end
 * snapshot could not be taken, nothing of the task can be judged: the breaches the site observed are still refused,
 * and otherwise the verdict is {@link SnapshotUnavailable}, an indeterminate submit that is never a pass.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskBoundaryCheck {

    /** The condition a boundary breach raises. */
    public static final String CONDITION = "footprint_violation";

    /** The detail of the refusal of a submit that changed nothing. */
    public static final String EMPTY_DIFF_DETAIL = "empty_diff";

    /** The kind of a breach, with the wire names of the commit's footprint check. */
    public enum Kind {
        /** A path outside the worktree, of the main checkout, or a pinned file. */
        BOUNDARY("boundary"),
        /** A protected path whose current diff the operator has not accepted. */
        PROTECTED_PATH("protected_path");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the breach kind */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What the check judges: the task's profile and changed paths and the observations of the site.
     *
     * @param profile                the profile of the submitted task
     * @param changedPaths           the paths the task changed; {@code null} when they are unknown because a
     *                               snapshot could not be taken
     * @param snapshotPaths          every path of the task's own end snapshot; {@code null} when that snapshot could
     *                               not be taken
     * @param outsideWorktree        the paths the worker dirtied outside the plan worktree
     * @param mainCheckoutBreaches   the paths of the main checkout changed where the platform confines no job
     * @param pinnedFilesChanged     the pinned build files that changed inside the worktree
     * @param changedPathDiffs       the digest of each changed path's diff, by path
     * @param acceptedProtectedDiffs the operator's accepted protected diffs
     * @param matchInputs            the effective hooks directory and the admitted server-written files
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Inputs(PlanTaskRecord.Profile profile, @Nullable List<String> changedPaths,
    @Nullable List<String> snapshotPaths, List<String> outsideWorktree, List<String> mainCheckoutBreaches,
    List<String> pinnedFilesChanged,
    Map<String, String> changedPathDiffs, List<ProtectedDiffAcceptance> acceptedProtectedDiffs,
    ProtectedPaths.MatchInputs matchInputs) {

        /**
         * Copies the collections; a collection the builder was not given is empty and absent match inputs are
         * {@link ProtectedPaths.MatchInputs#none()}.
         *
         * @throws NullPointerException if the profile is {@code null}
         */
        public Inputs {
            Objects.requireNonNull(profile, "profile");
            changedPaths = changedPaths == null ? null : List.copyOf(changedPaths);
            snapshotPaths = snapshotPaths == null ? null : List.copyOf(snapshotPaths);
            outsideWorktree = outsideWorktree == null ? List.of() : List.copyOf(outsideWorktree);
            mainCheckoutBreaches = mainCheckoutBreaches == null ? List.of() : List.copyOf(mainCheckoutBreaches);
            pinnedFilesChanged = pinnedFilesChanged == null ? List.of() : List.copyOf(pinnedFilesChanged);
            changedPathDiffs = changedPathDiffs == null ? Map.of() : Map.copyOf(changedPathDiffs);
            acceptedProtectedDiffs = acceptedProtectedDiffs == null ? List.of()
                    : List.copyOf(acceptedProtectedDiffs);
            matchInputs = matchInputs == null ? ProtectedPaths.MatchInputs.none() : matchInputs;
        }
    }

    /**
     * The verdict of the check.
     *
     * @since 0.1
     */
    public sealed interface Verdict permits Within, EmptyDiff, FootprintViolation, SnapshotUnavailable {
    }

    /**
     * The task's own end snapshot could not be taken and the site observed no breach: nothing of the task can be
     * judged, the submit is indeterminate and the task stays in progress.
     *
     * @since 0.1
     */
    public record SnapshotUnavailable() implements Verdict {

        /** The reason of the indeterminate submit. */
        public static final String REASON = "snapshot_unavailable";
    }

    /**
     * Nothing breaks the boundary and the diff is not refused.
     *
     * @since 0.1
     */
    public record Within() implements Verdict {
    }

    /**
     * A task that must change something changed nothing; the submit is refused.
     *
     * @since 0.1
     */
    public record EmptyDiff() implements Verdict {

        /** @return the closed refusal of the submit, {@code invalid_link_args} */
        public TaskRefusal refusal() {
            return TaskRefusal.INVALID_LINK_ARGS;
        }

        /** @return the detail of the refusal, {@value TaskBoundaryCheck#EMPTY_DIFF_DETAIL} */
        public String detail() {
            return EMPTY_DIFF_DETAIL;
        }
    }

    /**
     * The boundary is broken; the submit raises {@value TaskBoundaryCheck#CONDITION}.
     *
     * @param kind               the kind of the breach; {@link Kind#PROTECTED_PATH} as soon as one protected path
     *                           breaches
     * @param breachingPaths     every breaching path, sorted, each once
     * @param protectedPathDiffs the diff digest of each breaching protected path, sorted by path; an empty digest
     *                           where none was observed
     * @since 0.1
     */
    public record FootprintViolation(Kind kind, List<String> breachingPaths,
    SortedMap<String, String> protectedPathDiffs) implements Verdict {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if no path breaches, a boundary breach names a diff, or a diff names a
         *                                  path that does not breach
         */
        public FootprintViolation {
            Objects.requireNonNull(kind, "kind");
            breachingPaths = List.copyOf(Objects.requireNonNull(breachingPaths, "breachingPaths"));
            protectedPathDiffs = Collections.unmodifiableSortedMap(
                    new TreeMap<>(Objects.requireNonNull(protectedPathDiffs, "protectedPathDiffs")));
            if (breachingPaths.isEmpty()) {
                throw new IllegalArgumentException("A footprint violation names its breaching paths");
            }
            if ((kind == Kind.PROTECTED_PATH) == protectedPathDiffs.isEmpty()) {
                throw new IllegalArgumentException(
                        "Exactly a protected-path breach names the diffs of its protected paths");
            }
            if (!breachingPaths.containsAll(protectedPathDiffs.keySet())) {
                throw new IllegalArgumentException("A protected path diff names a breaching path");
            }
        }

        /** @return the condition the breach raises, {@value TaskBoundaryCheck#CONDITION} */
        public String condition() {
            return CONDITION;
        }
    }

    /**
     * Judges the submit of one task.
     *
     * @param inputs the task's profile and changed paths and the observations of the site
     * @return {@link FootprintViolation} for a boundary breach, else {@link SnapshotUnavailable} when the task's own
     *         snapshot could not be taken, else {@link EmptyDiff} for a task that must change something and changed
     *         nothing, else {@link Within}
     * @throws NullPointerException if the inputs are {@code null}
     */
    public static Verdict check(Inputs inputs) {
        Objects.requireNonNull(inputs, "inputs");
        var breaching = new TreeSet<String>(inputs.outsideWorktree());
        breaching.addAll(inputs.mainCheckoutBreaches());
        breaching.addAll(inputs.pinnedFilesChanged());
        var changedPaths = inputs.changedPaths();
        var judgedPaths = changedPaths == null ? inputs.snapshotPaths() : changedPaths;
        SortedMap<String, String> protectedBreaches = judgedPaths == null ? new TreeMap<>()
                : ProtectedDiffAcceptance.unacceptedDiffs(judgedPaths, inputs.changedPathDiffs(),
                inputs.acceptedProtectedDiffs(), inputs.matchInputs());
        breaching.addAll(protectedBreaches.keySet());
        if (!breaching.isEmpty()) {
            return new FootprintViolation(protectedBreaches.isEmpty() ? Kind.BOUNDARY : Kind.PROTECTED_PATH,
                    List.copyOf(breaching), protectedBreaches);
        }
        if (judgedPaths == null) {
            return new SnapshotUnavailable();
        }
        if (changedPaths != null && changedPaths.isEmpty() && !inputs.profile().readOnly()) {
            return new EmptyDiff();
        }
        return new Within();
    }
}
