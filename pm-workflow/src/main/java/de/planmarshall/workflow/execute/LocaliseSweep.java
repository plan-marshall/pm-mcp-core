/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.Builder;
import lombok.Singular;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;

/**
 * The localising bisection of {@code execute.localise-sweep}: it brackets the commit of the plan at which the
 * failure fingerprints of the failing step of a {@code red_interaction} sweep appear.
 * <p>
 * The bisection keeps no state of its own. {@link #next} reads the plan's commits after the merge base, oldest first,
 * the probes judged so far and the probes that still run, and answers the one next step: a {@link Build}, or the
 * fact {@code sweep_culprit} ({@link Settled}). The caller records a started build and hands it back in until it has
 * ended, and then hands in its end.
 * <p>
 * A probe is red only when it failed with at least one of the sweep's fingerprints. A probe that failed with other
 * failures alone cannot be judged, because the other failure may hide the one searched for. The commit named as
 * {@link Fact#FOUND} is red and the commit before it, or the merge base, is green; a bisection assumes that the
 * failure, once it has appeared, stays, and it does not probe the commits before a green one.
 * <p>
 * The head is probed first: a head that is green when the step is run again is {@link Fact#NOT_REPRODUCED}. A red
 * head is bisected between the merge base, taken as green, and the head, which costs at most
 * {@code ceil(log2 n)} further builds for {@code n} commits. The compiled cap of {@value #BUILD_CAP} builds bounds
 * every run; a run that needs more ends {@link Fact#INDETERMINATE} with {@value #CAP_SPENT}. A probe that ended
 * without a verdict, a commit the worktree could not reach and a build the runtime refused end the run
 * {@link Fact#INDETERMINATE} and name the commit as skipped; a skipped step is never taken as a pass.
 * <p>
 * Every probe builds in a job-private detached worktree ({@link #worktreeName}) that the worktree port puts at the
 * probed commit; the plan's own worktree is never read or written. The build is started through the job starter,
 * with the detached worktree, the revision and the step as the arguments of the request. The worktree is removed on
 * every exit that settles the fact.
 *
 * @since 0.1
 */
@UtilityClass
public class LocaliseSweep {

    /** The state the builds are started for. */
    public static final String STATE_ID = "execute.localise-sweep";

    /** The primitive of a probe build, which the assembly's mapping resolves. */
    public static final String PRIMITIVE_ID = "build.localise-sweep";

    /** The request argument that names the job-private detached worktree. */
    public static final String ARGUMENT_WORKTREE = "worktree";

    /** The request argument that names the probed commit. */
    public static final String ARGUMENT_REVISION = "revision";

    /** The request argument that names the failing step of the sweep. */
    public static final String ARGUMENT_STEP = "step";

    /** The compiled cap of the builds of one localisation. */
    public static final int BUILD_CAP = 8;

    /** The reason of a run the cap ended. */
    public static final String CAP_SPENT = "cap_spent";

    /** The reason of a probe that ended without a verdict. */
    public static final String PROBE_UNJUDGED = "probe_unjudged";

    /** The reason of a probe that failed without any of the sweep's failure fingerprints. */
    public static final String PROBE_OTHER_FAILURE = "probe_other_failure";

    /** The reason of a commit the detached worktree could not be put at. */
    public static final String REVISION_UNREACHABLE = "revision_unreachable";

    /** The reason of a build the runtime refused to start, or whose request cannot be expressed. */
    public static final String BUILD_REFUSED = "build_refused";

    /** The reason of a localisation skipped because the plan has fewer than two commits. */
    public static final String TOO_FEW_COMMITS = "fewer_than_two_commits";

    /** The value of the fact {@code sweep_culprit}. */
    public enum Fact {
        /** The first red commit is named. */
        FOUND("found"),
        /** The step is green at the head when run again. */
        NOT_REPRODUCED("not_reproduced"),
        /** No commit could be named; the reason says why. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Fact(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value as the fact spells it */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What a step of the bisection reads.
     *
     * @param scopeId the plan scope the builds are started for; may be {@code null}
     * @param planId  the plan id, which names the job-private worktree
     * @param step    the failing step of the sweep
     * @param commits the plan's commits after the merge base, oldest first, each once
     * @param fingerprints the failure fingerprints of the failing step in the sweep, at least one
     * @param judged  the end of every probe build finished so far, by its commit
     * @param running the job of every probe build that was started and has not ended, by its commit; a step for
     *                such a commit answers that build again and starts none
     * @since 0.1
     */
    @Builder
    public record Input(@Nullable String scopeId, String planId, String step, List<String> commits,
    List<String> fingerprints, Map<String, Probe> judged, @Singular("running") Map<String, String> running) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if no failure fingerprint is given
         */
        public Input {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(step, "step");
            commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
            fingerprints = List.copyOf(Objects.requireNonNull(fingerprints, "fingerprints"));
            if (fingerprints.isEmpty()) {
                throw new IllegalArgumentException("A localisation searches for at least one failure fingerprint");
            }
            judged = Map.copyOf(Objects.requireNonNull(judged, "judged"));
            running = Map.copyOf(Objects.requireNonNull(running, "running"));
        }
    }

    /**
     * The end of a probe build.
     *
     * @param outcome      the end state of the build
     * @param fingerprints the failure fingerprints of the build; empty for a build that did not fail with a verdict
     * @since 0.1
     */
    public record Probe(Outcome outcome, List<String> fingerprints) {

        /** @throws NullPointerException if a component is {@code null} */
        public Probe {
            Objects.requireNonNull(outcome, "outcome");
            fingerprints = List.copyOf(Objects.requireNonNull(fingerprints, "fingerprints"));
        }
    }

    /** How a judged probe counts in the bisection. */
    private enum Mark {
        GREEN, RED, OTHER_FAILURE, UNJUDGED
    }

    /** The next step of the bisection. */
    public sealed interface Step permits Build, Settled {
    }

    /**
     * A probe build runs; its end is handed in with the next call. The caller records the commit and the job in the
     * transaction that takes the step and hands them back as {@link Input#running()} until the build has ended.
     *
     * @param revision the probed commit
     * @param worktree the job-private detached worktree the build runs in; {@code null} for a build that was running
     *                 already and is answered again
     * @param jobId    the id of the build job
     * @param request  the request the build was started with; {@code null} for a build that was running already
     * @since 0.1
     */
    @Builder
    public record Build(String revision, @Nullable String worktree, String jobId,
    @Nullable StartRequest request) implements Step {
    }

    /**
     * The bisection ended.
     *
     * @param culprit the fact {@code sweep_culprit}
     * @since 0.1
     */
    public record Settled(Culprit culprit) implements Step {
    }

    /**
     * The fact {@code sweep_culprit} of the remediation decision.
     *
     * @param fact            the value of the fact
     * @param commit          the commit at which the fingerprints appear: it is red and the commit before it, or the
     *                        merge base, is green; set exactly for {@link Fact#FOUND}
     * @param fingerprints    the fingerprints of the sweep that appeared at the commit; empty unless found
     * @param reason          why no commit is named; set exactly for {@link Fact#INDETERMINATE}
     * @param skipped         the commits whose probe gave no verdict, named and never taken as a pass
     * @param builds          the probe builds that were judged
     * @param worktreeRemoved whether the job-private worktree is gone
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Culprit(Fact fact, @Nullable String commit, List<String> fingerprints, @Nullable String reason,
    List<String> skipped,
    int builds, boolean worktreeRemoved) {
    }

    /**
     * The name holds a dot, which no plan id does, so it is never the name of a plan's own worktree.
     *
     * @param planId the plan id
     * @return the name of the plan's job-private detached worktree below the worktree directory
     * @throws NullPointerException if the plan id is {@code null}
     */
    public static String worktreeName(String planId) {
        return "localise." + Objects.requireNonNull(planId, "planId");
    }

    /**
     * Takes the next step of the bisection.
     *
     * @param input     the commits and the probes judged so far
     * @param worktrees the worktree port
     * @param starter   the build port
     * @return the started probe build, or the settled fact
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Step next(Input input, PlanWorktrees worktrees, JobStarter starter) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(worktrees, "worktrees");
        Objects.requireNonNull(starter, "starter");
        var commits = input.commits();
        if (commits.size() < VerifySweepVerdict.INTERACTION_COMMITS) {
            return settled(worktrees, input, indeterminate(TOO_FEW_COMMITS, List.of(), 0));
        }
        var builds = 0;
        var good = -1;
        var bad = commits.size();
        var probe = commits.size() - 1;
        while (bad - good > 1) {
            var revision = commits.get(probe);
            var probed = input.judged().get(revision);
            if (builds == BUILD_CAP) {
                return settled(worktrees, input, indeterminate(CAP_SPENT, List.of(), builds));
            }
            if (probed == null) {
                return started(input, worktrees, starter, revision, builds);
            }
            builds++;
            switch (mark(probed, input.fingerprints())) {
                case GREEN -> {
                    if (bad == commits.size()) {
                        return settled(worktrees, input, Culprit.builder().fact(Fact.NOT_REPRODUCED)
                                .fingerprints(List.of()).skipped(List.of()).builds(builds).build());
                    }
                    good = probe;
                }
                case RED -> bad = probe;
                case OTHER_FAILURE -> {
                    return settled(worktrees, input, indeterminate(PROBE_OTHER_FAILURE, List.of(revision), builds));
                }
                case UNJUDGED -> {
                    return settled(worktrees, input, indeterminate(PROBE_UNJUDGED, List.of(revision), builds));
                }
            }
            probe = (good + bad) / 2;
        }
        var culprit = commits.get(bad);
        return settled(worktrees, input, Culprit.builder().fact(Fact.FOUND).commit(culprit)
                .fingerprints(appeared(input.judged().get(culprit), input.fingerprints())).skipped(List.of())
                .builds(builds).build());
    }

    private static Step started(Input input, PlanWorktrees worktrees, JobStarter starter, String revision,
            int builds) {
        var name = worktreeName(input.planId());
        var running = input.running().get(revision);
        if (running != null) {
            return Build.builder().revision(revision).jobId(running).build();
        }
        if (!(worktrees.detachedAt(name, revision) instanceof PlanWorktrees.Outcome.Done<String>(var worktree))) {
            return settled(worktrees, input, indeterminate(REVISION_UNREACHABLE, List.of(revision), builds));
        }
        StartRequest request;
        try {
            request = StartRequest.builder().scopeId(input.scopeId()).stateId(STATE_ID).primitiveId(PRIMITIVE_ID)
                    .argument(ARGUMENT_WORKTREE, worktree).argument(ARGUMENT_REVISION, revision)
                    .argument(ARGUMENT_STEP, input.step()).build();
        } catch (IllegalArgumentException _) {
            return settled(worktrees, input, indeterminate(BUILD_REFUSED, List.of(revision), builds));
        }
        return switch (starter.start(request)) {
            case StartResult.Started(var jobId) -> Build.builder().revision(revision).worktree(worktree)
                    .jobId(jobId).request(request).build();
            case StartResult.Refused _ ->
                settled(worktrees, input, indeterminate(BUILD_REFUSED, List.of(revision), builds));
        };
    }

    /**
     * Removes the job-private worktree of a bisection that is given up before it settled: its plan was cancelled or
     * paused, the run looped back, or a probe build was lost. A worktree that does not exist is no failure.
     *
     * @param planId    the plan id, which names the job-private worktree
     * @param worktrees the worktree port
     * @return whether the port reports the removal as done
     * @throws NullPointerException if an argument is {@code null}
     */
    public static boolean abandon(String planId, PlanWorktrees worktrees) {
        Objects.requireNonNull(worktrees, "worktrees");
        return worktrees.removeDetached(worktreeName(planId)).done().isPresent();
    }

    private static Culprit indeterminate(String reason, List<String> skipped, int builds) {
        return Culprit.builder().fact(Fact.INDETERMINATE).fingerprints(List.of()).reason(reason).skipped(skipped)
                .builds(builds).build();
    }

    /** A probe is red only with a fingerprint of the sweep; a failure without one hides what it cannot show. */
    private static Mark mark(Probe probed, List<String> searched) {
        return switch (probed.outcome()) {
            case SUCCEEDED -> Mark.GREEN;
            case FAILED -> appeared(probed, searched).isEmpty() ? Mark.OTHER_FAILURE : Mark.RED;
            default -> Mark.UNJUDGED;
        };
    }

    /** The fingerprints of the sweep that a probe failed with, in the order of the sweep. */
    private static List<String> appeared(Probe probed, List<String> searched) {
        return searched.stream().filter(probed.fingerprints()::contains).toList();
    }

    /** Removes the job-private worktree and settles the fact with whether the removal succeeded. */
    private static Settled settled(PlanWorktrees worktrees, Input input, Culprit culprit) {
        return new Settled(culprit.toBuilder().worktreeRemoved(abandon(input.planId(), worktrees)).build());
    }
}
