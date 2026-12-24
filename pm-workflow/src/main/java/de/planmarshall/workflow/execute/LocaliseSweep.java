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
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;

/**
 * The localising bisection of {@code execute.localise-sweep}: it finds the first of the plan's commits at which the
 * failing step of a {@code red_interaction} sweep is red.
 * <p>
 * The bisection keeps no state of its own. {@link #next} reads the plan's commits after the merge base, oldest first,
 * and the fates of the probes judged so far, and answers the one next step: a {@link Build} it has started, or the
 * fact {@code sweep_culprit} ({@link Settled}). The caller hands the fate of a finished build back in with the next
 * call, so a stop between two builds loses nothing.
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
     * @param judged  the end of every probe build finished so far, by its commit
     * @since 0.1
     */
    @Builder
    public record Input(@Nullable String scopeId, String planId, String step, List<String> commits,
    Map<String, Outcome> judged) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Input {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(step, "step");
            commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
            judged = Map.copyOf(Objects.requireNonNull(judged, "judged"));
        }
    }

    /** The next step of the bisection. */
    public sealed interface Step permits Build, Settled {
    }

    /**
     * A probe build was started; its end is handed in with the next call.
     *
     * @param revision the probed commit
     * @param worktree the job-private detached worktree the build runs in
     * @param jobId    the id of the started build job
     * @param request  the request the build was started with
     * @since 0.1
     */
    @Builder
    public record Build(String revision, String worktree, String jobId, StartRequest request) implements Step {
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
     * @param commit          the first red commit; set exactly for {@link Fact#FOUND}
     * @param reason          why no commit is named; set exactly for {@link Fact#INDETERMINATE}
     * @param skipped         the commits whose probe gave no verdict, named and never taken as a pass
     * @param builds          the probe builds that were judged
     * @param worktreeRemoved whether the job-private worktree is gone
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Culprit(Fact fact, @Nullable String commit, @Nullable String reason, List<String> skipped,
    int builds, boolean worktreeRemoved) {
    }

    /**
     * @param planId the plan id
     * @return the name of the plan's job-private detached worktree below the worktree directory
     * @throws NullPointerException if the plan id is {@code null}
     */
    public static String worktreeName(String planId) {
        return "localise-" + Objects.requireNonNull(planId, "planId");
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
            return new Settled(Culprit.builder().fact(Fact.INDETERMINATE).reason(TOO_FEW_COMMITS)
                    .skipped(List.of()).worktreeRemoved(true).build());
        }
        var builds = 0;
        var good = -1;
        var bad = commits.size();
        var probe = commits.size() - 1;
        while (bad - good > 1) {
            var revision = commits.get(probe);
            var outcome = input.judged().get(revision);
            if (builds == BUILD_CAP) {
                return settled(worktrees, input, indeterminate(CAP_SPENT, List.of(), builds));
            }
            if (outcome == null) {
                return started(input, worktrees, starter, revision, builds);
            }
            builds++;
            if (outcome == Outcome.SUCCEEDED) {
                if (bad == commits.size()) {
                    return settled(worktrees, input, Culprit.builder().fact(Fact.NOT_REPRODUCED)
                            .skipped(List.of()).builds(builds).build());
                }
                good = probe;
            } else if (outcome == Outcome.FAILED) {
                bad = probe;
            } else {
                return settled(worktrees, input, indeterminate(PROBE_UNJUDGED, List.of(revision), builds));
            }
            probe = (good + bad) / 2;
        }
        return settled(worktrees, input, Culprit.builder().fact(Fact.FOUND).commit(commits.get(bad))
                .skipped(List.of()).builds(builds).build());
    }

    private static Step started(Input input, PlanWorktrees worktrees, JobStarter starter, String revision,
            int builds) {
        var name = worktreeName(input.planId());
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

    private static Culprit indeterminate(String reason, List<String> skipped, int builds) {
        return Culprit.builder().fact(Fact.INDETERMINATE).reason(reason).skipped(skipped).builds(builds).build();
    }

    /** Removes the job-private worktree and settles the fact with whether the removal succeeded. */
    private static Settled settled(PlanWorktrees worktrees, Input input, Culprit culprit) {
        var removed = worktrees.removeDetached(worktreeName(input.planId())) instanceof PlanWorktrees.Outcome.Done;
        return new Settled(culprit.toBuilder().worktreeRemoved(removed).build());
    }
}
