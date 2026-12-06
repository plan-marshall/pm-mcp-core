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
 * The stage table's prose is one line per task, so the list compiles those lines: the version probe starts the
 * executable with the profile's version arguments, and the four stages that need a process run the same compiled base
 * task through a headless worker. The observable the list fixes is the {@link ProbeReport} block: a task is written to
 * end its answer with the block, and every evaluator reads only that block, never the harness's own text.
 *
 * @since 0.1
 */
public final class StandardStages {

    /** The compiled base task the process stages run. */
    public static final String BASE_TASK = "Reply with the single word ready.";

    private StandardStages() {
    }

    /**
     * @param harness the harness the stages are built for
     * @return the five plans in the order of the stage table, each with its task and evaluator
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
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES, Kind.VERSION, argv, harness.workingDirectory(), null);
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
                ProbeReport.parse(observation.output()).version());
    }

    private static StageEvaluator launch() {
        return observation -> {
            var report = ProbeReport.parse(observation.output());
            return LaunchEvaluation.builder()
                    .resultParses(report.present())
                    .everyLineDeclaredFormat(report.wellFormed())
                    .exitCode(report.exitCode())
                    .exitsOnSigterm(report.sigtermExited())
                    .relayLeft(report.relayLeft())
                    .build();
        };
    }

    private static StageEvaluator detection(StageHarness harness) {
        return observation -> {
            var report = ProbeReport.parse(observation.output());
            // The compiled probe reports only the names it saw the harness add, so the evaluation reads them as the
            // added set and compares it with the names the profile declares.
            return new DetectionEvaluation(Set.of(), report.environmentNames(),
                    report.environmentNames().containsAll(harness.declaredSignals()));
        };
    }

    private static StageEvaluator events(StageHarness harness) {
        return observation -> new EventsEvaluation(harness.declaredEvents(),
                ProbeReport.parse(observation.output()).eventKinds());
    }

    private static StageEvaluator usage(StageHarness harness) {
        return observation -> {
            var report = ProbeReport.parse(observation.output());
            var everyPresent = harness.usageFigures().stream()
                    .allMatch(figure -> figurePresent(report, figure));
            var everyMatches = harness.usageFigures().stream().noneMatch(figure -> ProbeReport.DIFFERS
                    .equals(report.figures().get(figure)));
            return new UsageEvaluation(everyPresent, everyMatches, report.pointerResolved());
        };
    }

    private static boolean figurePresent(ProbeReport report, String figure) {
        var value = report.figures().get(figure);
        return value != null && !ProbeReport.MISSING.equals(value);
    }
}
