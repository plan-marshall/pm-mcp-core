/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.DetectionEvaluation;
import de.planmarshall.core.profile.stage.EventsEvaluation;
import de.planmarshall.core.profile.stage.IdentityEvaluation;
import de.planmarshall.core.profile.stage.LaunchEvaluation;
import de.planmarshall.core.profile.stage.UsageEvaluation;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;

/**
 * The compiled list of the five process stages — {@code identity}, {@code launch}, {@code detection}, {@code events} and
 * {@code usage} — each with its task and its evaluator (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/031).
 * <p>
 * The list is the stage table's order with {@code detection}'s prerequisite ahead of it: {@code identity}, {@code launch},
 * {@code detection}, {@code events}, {@code usage}. The stage table's prose is one line per task, so the list compiles
 * those lines: the version probe starts the executable with the profile's version arguments and its version is read from
 * the probe's own text, and the four stages that need a process run the compiled base task through a headless worker and
 * read the {@link ProbeReport} block the task is asked to end its answer with. A job that did not succeed, and a report
 * that is absent or malformed, fails its stage: an observation the task did not produce is never read as a measurement.
 * <p>
 * Since PLAN-V2-269 the block only gates {@code readable()} and carries no value a verdict reads; every value is the
 * runtime's measure in {@link StageFacts}. The block's value members are kept because the block is the compiled
 * vocabulary of ADR runtime-worker/031 and the tests pin it; the compiled base task therefore no longer asks the model
 * to print values nothing reads.
 *
 * @since 0.1
 */
@UtilityClass
public final class StandardStages {

    /**
     * The compiled base task the process stages run: it ends after its answer, and the block's marker is the only line
     * it asks the model for. The {@code detection}, {@code events} and {@code usage} stages run this task, because the
     * runtime never stops their worker.
     */
    public static final String BASE_TASK = "Reply with the single word ready. End your answer with a line "
            + ProbeReport.MARKER + " and print nothing after it.";

    /**
     * The compiled task of the {@code launch} row: it holds the worker past the runtime's held wait, which the runtime
     * ends with a {@code SIGTERM}; a worker that finished before the wait measured no end. Only the launch stage runs it.
     */
    public static final String HELD_TASK = "Reply with the single word ready, then keep running until you are stopped. "
            + "End your answer with a line " + ProbeReport.MARKER + " and print nothing after it.";

    /**
     * @param harness the harness the stages are built for
     * @return the five plans, each with its task and evaluator
     */
    public static List<StagePlan> plans(StageHarness harness) {
        var plans = new ArrayList<StagePlan>(5);
        plans.add(new StagePlan(VerificationStages.IDENTITY, probe(harness, VerificationStages.IDENTITY),
                identity(harness)));
        plans.add(new StagePlan(VerificationStages.LAUNCH, worker(harness, VerificationStages.LAUNCH),
                launch()));
        plans.add(new StagePlan(VerificationStages.DETECTION, worker(harness, VerificationStages.DETECTION),
                detection(harness)));
        plans.add(new StagePlan(VerificationStages.EVENTS, worker(harness, VerificationStages.EVENTS),
                events(harness)));
        // A profile that declares no usage figure settles nothing: its usage stage is not run, never a vacuous pass.
        if (!harness.usageFigures().isEmpty()) {
            plans.add(new StagePlan(VerificationStages.USAGE, worker(harness, VerificationStages.USAGE),
                    usage(harness)));
        }
        return List.copyOf(plans);
    }

    /**
     * @param plans the plans of one run
     * @return the task of every plan, by stage name, for a {@link StageRunRequest}
     * @throws IllegalStateException if a plan declares more than one job, which travels in its group
     */
    public static Map<String, StageTask> tasks(List<StagePlan> plans) {
        var tasks = new LinkedHashMap<String, StageTask>();
        for (var plan : plans) {
            tasks.put(plan.stage(), plan.task());
        }
        return tasks;
    }

    /**
     * @param plans the plans of one run
     * @return the jobs of every plan, by stage name, for a {@link StageRunRequest}: the single-job form and the
     *         several-job form alike
     */
    public static Map<String, StageJobGroup> jobGroups(List<StagePlan> plans) {
        var groups = new LinkedHashMap<String, StageJobGroup>();
        for (var plan : plans) {
            groups.put(plan.stage(), plan.jobs());
        }
        return groups;
    }

    /**
     * @param plans the plans of one run
     * @return the evaluator of every plan, by stage name, for a {@link StageRunRequest}
     */
    public static Map<String, StageEvaluator> evaluators(List<StagePlan> plans) {
        var evaluators = new LinkedHashMap<String, StageEvaluator>();
        for (var plan : plans) {
            evaluators.put(plan.stage(), plan.evaluator());
        }
        return evaluators;
    }

    private static StageTask probe(StageHarness harness, String stage) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.versionArguments());
        // A probe runs in the probe adapter's job-private directory; the task names none.
        return new StageTask(stage, ConsentKind.VERIFY_HARNESS_PROFILE, Kind.VERSION, argv, null, null);
    }

    private static StageTask worker(StageHarness harness, String stage) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        // Only the launch row is ended by the runtime; every other worker stage must finish on its own.
        argv.add(VerificationStages.LAUNCH.equals(stage) ? HELD_TASK : BASE_TASK);
        return new StageTask(stage, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null, null);
    }

    private static StageEvaluator identity(StageHarness harness) {
        return observation -> new IdentityEvaluation(harness.requiredVersion(),
                observation.outcome() == StageJobOutcome.SUCCEEDED
                        ? Versions.version(observation.output(), harness.harnessId()).orElse(null)
                        : null);
    }

    private static StageEvaluator launch() {
        return observation -> {
            var facts = observation.facts();
            // Every launch fact is the runtime's measure: a job whose exit, held-wait SIGTERM, relay end or structured
            // result the runtime did not measure did not produce a launch the stage may pass, whatever its block says.
            // The block can only lower the verdict: a report the harness did not print in the asked shape fails it.
            var measured = facts.resultParsed() && Boolean.TRUE.equals(facts.everyLineDeclaredFormat())
                    && facts.sigtermExitedInHeldWait() != null && facts.relayLeft() != null;
            var parses = measured && report(observation).readable();
            return LaunchEvaluation.builder()
                    .resultParses(parses)
                    .everyLineDeclaredFormat(measured)
                    .exitCode(exitCode(observation))
                    .exitsOnSigterm(Boolean.TRUE.equals(facts.sigtermExitedInHeldWait()))
                    .relayLeft(Boolean.TRUE.equals(facts.relayLeft()))
                    .build();
        };
    }

    /**
     * @return the exit code the runtime measured; a job a signal ended did not exit cleanly, so only the {@code SIGTERM}
     *         end of a held wait counts as {@code 0}
     */
    private static int exitCode(StageObservation observation) {
        if (observation.signal() != null) {
            return "SIGTERM".equals(observation.signal()) ? 0 : -1;
        }
        return observation.exitCode() != null ? observation.exitCode().intValue() : observation.facts().measuredExitCode();
    }

    private static StageEvaluator detection(StageHarness harness) {
        return observation -> {
            // The runtime compares the environment it composed with the child's: the names it measured the harness add
            // are the candidate signals, and an unmeasured comparison adds none. A report the harness did not print in
            // the asked shape lowers the verdict beside the measure, so it is read before any name is handed over.
            var facts = observation.facts();
            var readable = report(observation).readable();
            Set<String> observed = readable ? facts.measuredEnvironmentNames() : Set.of();
            return new DetectionEvaluation(Set.of(), observed,
                    readable && facts.environmentMeasured() && observed.containsAll(harness.declaredSignals()));
        };
    }

    private static StageEvaluator events(StageHarness harness) {
        return observation -> new EventsEvaluation(harness.declaredEvents(),
                report(observation).readable() ? observation.facts().measuredEventKinds() : Set.of());
    }

    private static StageEvaluator usage(StageHarness harness) {
        return observation -> {
            var facts = observation.facts();
            if (!report(observation).readable() || !facts.usageMeasured()) {
                return new UsageEvaluation(false, false, false);
            }
            var figures = facts.measuredUsageFigures();
            var everyPresent = harness.usageFigures().stream().allMatch(figure -> figurePresent(figures, figure));
            var everyMatches = harness.usageFigures().stream()
                    .noneMatch(figure -> ProbeReport.DIFFERS.equals(figures.get(figure)));
            return new UsageEvaluation(everyPresent, everyMatches, Boolean.TRUE.equals(facts.pointerResolved()));
        };
    }

    /**
     * @return the report of a job that ended on its own or at the runtime's held wait; an absent report for one that
     *         did not, so nothing is read from it
     */
    private static ProbeReport report(StageObservation observation) {
        var outcome = observation.outcome();
        return outcome == StageJobOutcome.SUCCEEDED || outcome == StageJobOutcome.ENDED_AT_HELD_WAIT
                ? ProbeReport.parse(observation.output())
                : ProbeReport.absent();
    }

    private static boolean figurePresent(Map<String, String> figures, String figure) {
        var value = figures.get(figure);
        return value != null && !ProbeReport.MISSING.equals(value);
    }
}
