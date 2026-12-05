/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.ActivityEntry.LinkRelation;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.store.ChangeLedgerRecord;

/**
 * Computes the activity-derived off-track signals of a worker from its task's activity journal and the task's records,
 * never from a model (Model Work § A Worker Off Track):
 * <ul>
 * <li>{@code repeating}: the same tool call with the same target, {@code N} times in a row, where a write of the target
 * or a failed call between two calls breaks the run;</li>
 * <li>{@code no_progress}: {@code N} completed turns without a link of the task in between;</li>
 * <li>{@code edit_churn}: {@code N} changes of one path of the current plan task without a {@code pm_build} call between
 * the first and the last of them;</li>
 * <li>{@code failing_again}: {@code N} terminal failed builds of the current plan task with one failure signature,
 * each at another working-tree digest than the build before it.</li>
 * </ul>
 * <p>
 * The detector reads the compiled threshold of each signal and the role artifact's setting, which may only lower it.
 * A signal already raised on the attempt is not raised twice. A signal that cannot be measured is not evaluated, never
 * reported as holding.
 *
 * @since 0.1
 */
public final class OffTrackDetector {

    private static final String PM_BUILD = "pm_build";

    /** The ledger's wire value of a working-tree digest a failed git invocation left unmeasured. */
    private static final String UNAVAILABLE = "unavailable";

    /**
     * @param attempt       the attempt of the task
     * @param entries       the task's activity journal
     * @param role          the role of the task, with its off-track settings
     * @param alreadyRaised the signals already raised on this attempt
     * @param builds        the build rows of the current plan task, oldest first
     * @return the signals that hold and were not raised yet, in the order of the closed signal list
     */
    public List<ActivitySignal> detect(int attempt, List<ActivityEntry> entries, RoleArtifact role,
            Set<RoleArtifact.OffTrackSignal> alreadyRaised, List<ChangeLedgerRecord> builds) {
        var ofAttempt = entries.stream().filter(entry -> entry.attempt() == attempt).toList();
        var found = new ArrayList<ActivitySignal>();
        evaluate(RoleArtifact.OffTrackSignal.REPEATING, ofAttempt, role, alreadyRaised, found);
        evaluate(RoleArtifact.OffTrackSignal.NO_PROGRESS, ofAttempt, role, alreadyRaised, found);
        evaluate(RoleArtifact.OffTrackSignal.FAILING_AGAIN, role, alreadyRaised, found, failingAgain(builds));
        // edit_churn is counted on the current plan task, which one queue task keeps across attempts; the yield and
        // the last pm_build call are its boundaries, not the attempt.
        evaluate(RoleArtifact.OffTrackSignal.EDIT_CHURN, entries, role, alreadyRaised, found);
        return List.copyOf(found);
    }

    private void evaluate(RoleArtifact.OffTrackSignal signal, List<ActivityEntry> entries, RoleArtifact role,
            Set<RoleArtifact.OffTrackSignal> alreadyRaised, List<ActivitySignal> found) {
        evaluate(signal, role, alreadyRaised, found, measurement(signal, entries));
    }

    private void evaluate(RoleArtifact.OffTrackSignal signal, RoleArtifact role,
            Set<RoleArtifact.OffTrackSignal> alreadyRaised, List<ActivitySignal> found, double measurement) {
        if (alreadyRaised.contains(signal) || measurement < 0) {
            return;
        }
        var setting = role.offTrack(signal);
        var threshold = setting.map(value -> value.effectiveThreshold(signal))
                .orElse(signal.compiledThreshold());
        if (measurement < threshold) {
            return;
        }
        var action = setting.map(RoleArtifact.OffTrackSetting::action).orElse(RoleArtifact.OffTrackAction.SHOW);
        found.add(new ActivitySignal(signal, action, measurement, threshold));
    }

    /**
     * @return the measured value of a signal, or a negative value when the journal cannot measure it
     */
    static double measurement(RoleArtifact.OffTrackSignal signal, List<ActivityEntry> entries) {
        return switch (signal) {
            case REPEATING -> repeats(entries);
            case NO_PROGRESS -> turnsSinceLink(entries);
            case EDIT_CHURN -> editChurn(entries);
            case FAILING_AGAIN -> -1;
        };
    }

    /**
     * Counts the longest run of a tool call repeated with the same target. A write of the target between two calls and
     * a failed tool result end the run; a different call starts a new one. A runtime-observed {@code file_changed} of
     * the target breaks the run as a harness one does, so one write is a cause whichever source recorded it.
     */
    static double repeats(List<ActivityEntry> entries) {
        var longest = 0;
        var current = 0;
        @Nullable String lastTool = null;
        @Nullable String lastTarget = null;
        for (var entry : entries) {
            if (entry.kind() == ActivityEntry.Kind.TOOL_CALL) {
                var tool = entry.tool().name();
                var target = entry.tool().target();
                if (tool.equals(lastTool) && Objects.equals(target, lastTarget)) {
                    current++;
                } else {
                    lastTool = tool;
                    lastTarget = target;
                    current = 1;
                }
                longest = Math.max(longest, current);
            } else if (entry.kind() == ActivityEntry.Kind.FILE_CHANGED
                    && lastTarget != null && lastTarget.equals(entry.path())) {
                current = 0;
            } else if (entry.kind() == ActivityEntry.Kind.TOOL_RESULT && entry.result().failed()) {
                current = 0;
            }
        }
        return longest;
    }

    /** Counts the completed turns since the last link of the task, or since the attempt began. */
    static double turnsSinceLink(List<ActivityEntry> entries) {
        var turns = 0;
        for (var entry : entries) {
            if (entry.kind() == ActivityEntry.Kind.TURN) {
                turns++;
            } else if (entry.kind() == ActivityEntry.Kind.LINK) {
                turns = 0;
            }
        }
        return turns;
    }

    /**
     * Counts the most changes of one path of the current plan task since the plan task was yielded and since the last
     * {@code pm_build} call: a build starts the counting again for every path.
     */
    static double editChurn(List<ActivityEntry> entries) {
        var changes = new HashMap<String, Integer>();
        var most = 0;
        for (var entry : entries) {
            var boundary = entry.kind() == ActivityEntry.Kind.LINK && entry.link().rel() == LinkRelation.YIELD
                    || entry.kind() == ActivityEntry.Kind.TOOL_CALL && isPmBuild(entry.tool().name());
            if (boundary) {
                changes.clear();
                most = 0;
            } else if (entry.kind() == ActivityEntry.Kind.FILE_CHANGED && entry.path() != null) {
                var count = changes.merge(entry.path(), 1, Integer::sum);
                most = Math.max(most, count);
            }
        }
        return most;
    }

    private static boolean isPmBuild(String tool) {
        return PM_BUILD.equals(tool) || tool.endsWith("_" + PM_BUILD) || tool.endsWith("__" + PM_BUILD);
    }

    /**
     * Counts the terminal failed builds of one failure signature, from the latest backwards, each at another
     * working-tree digest than the build before it. A succeeded build, an {@code expect: red} run, a build without
     * located failures ({@code failed_unparsed}), another signature and a build at the previous build's digest all stop
     * the count (Model Work § A Worker Off Track).
     *
     * @param builds the build rows of the current plan task, oldest first
     * @return the number of failed builds with one signature at different digests
     */
    static double failingAgain(List<ChangeLedgerRecord> builds) {
        var count = 0;
        @Nullable Set<String> signature = null;
        @Nullable String previousSha = null;
        var index = builds.size() - 1;
        while (index >= 0 && continuesBuildRun(builds.get(index), signature, previousSha)) {
            var build = builds.get(index);
            signature = signature == null ? new TreeSet<>(build.failedTests()) : signature;
            previousSha = build.worktreeSha();
            count++;
            index--;
        }
        return count;
    }

    /**
     * Whether two build rows name one working-tree digest. A digest the ledger records as {@code unavailable} never
     * equals another — not a real digest and not another unavailable one — because it is no digest, only the record
     * that a git invocation failed ({@link ChangeLedgerRecord}).
     *
     * @param first  one row's digest
     * @param second the other row's digest
     * @return whether the two digests are the same measured digest
     */
    static boolean sameDigest(String first, String second) {
        if (UNAVAILABLE.equals(first) || UNAVAILABLE.equals(second)) {
            return false;
        }
        return first.equals(second);
    }

    /**
     * @return whether the build continues the run of one signature at different digests
     */
    private static boolean continuesBuildRun(ChangeLedgerRecord build, @Nullable Set<String> signature,
            @Nullable String previousSha) {
        if (build.kind() != ChangeLedgerRecord.Kind.BUILD
                || build.outcome() != ChangeLedgerRecord.Outcome.FAILED
                || build.expect() == ChangeLedgerRecord.Expect.RED
                || build.failedTests().isEmpty()) {
            return false;
        }
        if (signature != null && !signature.equals(new TreeSet<>(build.failedTests()))) {
            return false;
        }
        return previousSha == null || !sameDigest(previousSha, build.worktreeSha());
    }

    /**
     * @param raised the signals a task record already holds for the attempt
     * @return the set as the detector compares it
     */
    public static Set<RoleArtifact.OffTrackSignal> raisedOf(List<ActivityEntry> entries, int attempt) {
        var raised = EnumSet.noneOf(RoleArtifact.OffTrackSignal.class);
        for (var entry : entries) {
            if (entry.kind() == ActivityEntry.Kind.LINK && entry.link().rel() == LinkRelation.YIELD) {
                // A yield ends the plan task, so a signal of the previous plan task is not this one's.
                raised.clear();
            } else if (entry.kind() == ActivityEntry.Kind.SIGNAL && entry.signal() != null) {
                var signal = signalOf(entry.signal().signal());
                if (signal.isPresent() && (entry.attempt() == attempt || spansAttempts(signal.get()))) {
                    raised.add(signal.get());
                }
            }
        }
        return raised;
    }

    /**
     * A plan task keeps the queue task across attempts, so an {@code edit_churn} or {@code failing_again} raised on an
     * earlier attempt of the same plan task is still raised; a yield clears it in {@link #raisedOf}.
     */
    private static boolean spansAttempts(RoleArtifact.OffTrackSignal signal) {
        return signal == RoleArtifact.OffTrackSignal.EDIT_CHURN
                || signal == RoleArtifact.OffTrackSignal.FAILING_AGAIN;
    }

    private static Optional<RoleArtifact.OffTrackSignal> signalOf(
            QueueTaskRecord.SignalName signal) {
        return switch (signal) {
            case REPEATING -> Optional.of(RoleArtifact.OffTrackSignal.REPEATING);
            case NO_PROGRESS -> Optional.of(RoleArtifact.OffTrackSignal.NO_PROGRESS);
            case FAILING_AGAIN -> Optional.of(RoleArtifact.OffTrackSignal.FAILING_AGAIN);
            case EDIT_CHURN -> Optional.of(RoleArtifact.OffTrackSignal.EDIT_CHURN);
            case AGENT_STARTED -> Optional.empty();
        };
    }
}
