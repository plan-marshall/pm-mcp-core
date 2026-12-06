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
 *
 * @since 0.1
 */
public final class StandardStages {

    /** The compiled base task the process stages run; it asks the harness for the report block the evaluators read. */
    public static final String BASE_TASK = "Reply with the single word ready. End your answer with a line "
            + ProbeReport.MARKER + " followed by these key=value lines: exit=<the exit code>, sigterm=exited|running, "
            + "relay=left|none, pointer=resolved|unresolved, event=<one of text, tool_call, tool_result, file_changed, "
            + "turn>, repeated for every kind you saw, env=<a name of an environment variable the harness added>, "
            + "repeated for every name you saw, and usage.<figure>=<value>|missing|differs, repeated for every figure "
            + "you reported.";

    private StandardStages() {
    }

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
        plans.add(new StagePlan(VerificationStages.USAGE, worker(harness, VerificationStages.USAGE),
                usage(harness)));
        return List.copyOf(plans);
    }

    /**
     * @param plans the plans of one run
     * @return the task of every plan, by stage name, for a {@link StageRunRequest}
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
        return new StageTask(stage, ConsentKind.VERIFY_HARNESS_PROFILE, Kind.VERSION, argv,
                harness.workingDirectory(), null);
    }

    private static StageTask worker(StageHarness harness, String stage) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(BASE_TASK);
        return new StageTask(stage, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, harness.workingDirectory(), null);
    }

    private static StageEvaluator identity(StageHarness harness) {
        return observation -> new IdentityEvaluation(harness.requiredVersion(),
                observation.outcome() == StageJobOutcome.SUCCEEDED
                        ? Versions.version(observation.output(), harness.harnessId()).orElse(null)
                        : null);
    }

    private static StageEvaluator launch() {
        return observation -> {
            var report = report(observation);
            var complete = report.readable() && report.sigtermObserved() && report.relayObserved();
            return LaunchEvaluation.builder()
                    .resultParses(complete)
                    .everyLineDeclaredFormat(complete)
                    .exitCode(exitCode(observation, report))
                    .exitsOnSigterm(sigtermExited(observation, report))
                    .relayLeft(report.relayLeft())
                    .build();
        };
    }

    /**
     * @return the exit code the runtime measured, the block's own when the runtime measured none; a job a signal ended
     *         did not exit cleanly, so only the {@code SIGTERM} end of a held wait counts as {@code 0}
     */
    private static int exitCode(StageObservation observation, ProbeReport report) {
        if (observation.signal() != null) {
            return "SIGTERM".equals(observation.signal()) ? 0 : -1;
        }
        return observation.exitCode() != null ? observation.exitCode().intValue() : report.exitCode();
    }

    /**
     * @return whether the worker exited on {@code SIGTERM}: the runtime's terminating signal decides where it measured
     *         one, the block's claim is read only when the runtime observed no signal
     */
    private static boolean sigtermExited(StageObservation observation, ProbeReport report) {
        if (observation.signal() != null) {
            return "SIGTERM".equals(observation.signal());
        }
        return report.sigtermExited();
    }

    private static StageEvaluator detection(StageHarness harness) {
        return observation -> {
            var report = report(observation);
            // The compiled probe reports only the names it saw the harness add, so the evaluation reads them as the
            // added set and compares it with the names the profile declares. An unreadable report yields no name: a
            // value of an untrusted block enters an observation only after it was validated.
            var readable = report.readable();
            return new DetectionEvaluation(Set.of(), readable ? report.environmentNames() : Set.of(),
                    readable && report.environmentNames().containsAll(harness.declaredSignals()));
        };
    }

    private static StageEvaluator events(StageHarness harness) {
        return observation -> {
            var report = report(observation);
            return new EventsEvaluation(harness.declaredEvents(), report.readable() ? report.eventKinds() : Set.of());
        };
    }

    private static StageEvaluator usage(StageHarness harness) {
        return observation -> {
            var report = report(observation);
            if (!report.readable()) {
                return new UsageEvaluation(false, false, true);
            }
            var everyPresent = harness.usageFigures().stream()
                    .allMatch(figure -> figurePresent(report, figure));
            var everyMatches = harness.usageFigures().stream().noneMatch(figure -> ProbeReport.DIFFERS
                    .equals(report.figures().get(figure)));
            return new UsageEvaluation(everyPresent, everyMatches, report.pointerResolved());
        };
    }

    /** @return the report of a job that succeeded; an absent report for one that did not, so nothing is read from it */
    private static ProbeReport report(StageObservation observation) {
        return observation.outcome() == StageJobOutcome.SUCCEEDED
                ? ProbeReport.parse(observation.output())
                : ProbeReport.absent();
    }

    private static boolean figurePresent(ProbeReport report, String figure) {
        var value = report.figures().get(figure);
        return value != null && !ProbeReport.MISSING.equals(value);
    }
}
