/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.TerminalOutcome;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.verify.EntityKind;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.InvariantFixtures;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;
import de.planmarshall.workflow.verify.WorkflowValidator;

/**
 * The order of an advance, pinned for every unit of {@code unit-fixtures/defaults/} (PM-IMPL-5; WFP-1 and WFP-3 of the
 * move to the shared core: every unit runs the same, and {@code status.json} stays byte for byte).
 * <p>
 * Each unit is run with a manual clock, seeded ids and the scripted primitives of {@link DefaultPlanPrimitives}, in a
 * plan scope whose status store and history are real. After every advance the run writes down the step the engine
 * answered, the settlements of the commands it ran, the bytes of {@code status.json} and the history lines the advance
 * appended. The record of a unit is compared with its golden file {@code engine/golden/<unit id>.txt}.
 * <p>
 * The plan unit runs its four lanes, the rework loop-back, the finalize re-entry and the hand-back, the fallback of a
 * spent condition budget and a pause at each of its three points. Every other unit is called, once through each of its
 * entries, by a host plan unit written here, or started where it declares a start state; a link state that rests a
 * third time is left through the step-out, and a run that still repeats is cut there.
 * <p>
 * What the files do not hold: the clock moves between two advances and not within one, so the order of the clock
 * reads of one advance is not pinned; the ports of the fixture wire no instance composition, no wait slices, no
 * binding context and no guard facts, so no {@code instance} line, no wait row, no configured input and no guard is in
 * a file; no run raises a condition, and no submission or act fills a slot. Those paths are held by the other tests of
 * this package.
 * <p>
 * A golden file changes only with the behaviour of the engine. It is written again by running this class with the
 * system property {@value #REGENERATE} set to {@code true}, and the rewritten files are committed with the change that
 * explains them.
 */
// Every datum of this class is a contract: the unit, state, entry and primitive ids and the outcome wire names of the
// corpus, the scope id, the start instant and the seed, all of which the golden files hold.
@EnableGeneratorController
@DisplayName("Advance order of the default units")
class DefaultUnitsAdvanceGoldenTest {

    /** The system property that rewrites the golden files instead of comparing them. */
    static final String REGENERATE = "planmarshall.engine.golden.regenerate";

    private static final String PLAN = "plan";

    private static final String PLAN_ID = "golden-plan";

    private static final String PROJECT = "pm-mcp-core";

    private static final String FALLBACK_STATE = "plan.return";

    private static final String NEXT_TASK = "test.next-task";

    private static final String DELIVERABLE_DONE = "deliverable_done";

    private static final String DELIVER = "test.deliver";

    private static final String DEEP = "deep";
    private static final String INIT = "init";
    private static final String LANE = "test.lane";

    private static final String MERGE_CONFLICT = "remediation.merge-conflict";

    /** The advances a run may take before it is taken to loop. */
    private static final int MAX_ADVANCES = 200;

    /** The rests at one state and stack depth after which a run of a called unit is stepped out of, then cut. */
    private static final int REPEATED = 3;

    /** The arguments a host binds at the call of a unit that declares required inputs, as the corpus binds them. */
    private static final Map<String, String> ARGUMENTS = Map.of(
            "git.commit_and_push", "(message_mode = auto_deliverable, push_mode = no_push)",
            "remediation.qgate-findings", "(retry_budget = 3, fix_budget = 3, actions = [fix])",
            "remediation.ci-failure", "(retry_budget = 3, fix_budget = 3, actions = [fix])",
            MERGE_CONFLICT, "(retry_budget = 3, fix_budget = 3, actions = [fix])");

    private static final Path CORPUS = Path.of("src", "test", "resources", "unit-fixtures", "defaults");

    private static final Map<String, WorkflowDefinition> UNITS = corpus();

    /** @return every unit file of the corpus by unit id, in the order of the file names */
    private static Map<String, WorkflowDefinition> corpus() {
        try (var files = Files.list(CORPUS)) {
            var units = new LinkedHashMap<String, WorkflowDefinition>();
            files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".pmwf")).sorted()
                    .map(name -> parse(name, InvariantFixtures.read(name)))
                    .forEach(unit -> units.put(unit.id(), unit));
            return units;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static WorkflowDefinition parse(String name, String source) {
        return switch (WorkflowParser.parse(name, source, UnitOrigin.DEFAULT)) {
            case ParseResult.Parsed(var definition) -> definition;
            case ParseResult.Refused refused -> fail("the unit '%s' follows the grammar: %s".formatted(name, refused));
        };
    }

    @TempDir
    Path base;

    static Stream<String> unitIds() {
        return UNITS.keySet().stream();
    }

    @Test
    @DisplayName("the corpus this class runs is the 18 units of unit-fixtures/defaults (contract: the file count)")
    void runsEveryDefaultUnit() throws Exception {
        try (var files = Files.list(CORPUS)) {
            var sources = files.filter(file -> file.getFileName().toString().endsWith(".pmwf")).count();

            assertEquals(18L, sources, "the corpus holds eighteen unit files");
            assertEquals(sources, (long) UNITS.size(), "every unit file is one unit of the runs");
        }
    }

    @ParameterizedTest(name = "unit {0}")
    @MethodSource("unitIds")
    @DisplayName("the status and the history of every advance of a default unit are those of its golden file")
    void advancesAsRecorded(String unitId) {
        var actual = new StringBuilder();

        for (var scenario : scenariosOf(unitId)) {
            actual.append(recorded(scenario));
        }

        assertFalse(actual.isEmpty(), "the unit is run by at least one scenario");
        assertGolden(unitId, actual.toString());
    }

    /** @return the runs of a unit: the scripted runs of the plan unit, or one call per entry of another unit */
    private static List<Scenario> scenariosOf(String unitId) {
        if (PLAN.equals(unitId)) {
            return planScenarios();
        }
        var unit = UNITS.get(unitId);
        if (unit.startState() != null) {
            return List.of(Scenario.of("start", unit));
        }
        return unit.entryBindings().keySet().stream().map(entry -> Scenario.of("entry " + entry, host(unit, entry)))
                .toList();
    }

    /** @return the lanes a plan can take: the outcomes the unit {@code init} routes for the lane primitive, in order */
    private static List<String> lanes() {
        var lanes = UNITS.get(INIT).states().values().stream().map(StateNode::behavior)
                .filter(StateBehavior.AutoStep.class::isInstance).map(StateBehavior.AutoStep.class::cast)
                .filter(auto -> LANE.equals(auto.primitiveId())).flatMap(auto -> auto.transitions().stream())
                .map(OutcomeTransition::outcomeName).toList();
        if (!lanes.contains(DEEP)) {
            throw new IllegalStateException("the unit 'init' routes no lane 'deep': " + lanes);
        }
        return lanes;
    }

    private static List<Scenario> planScenarios() {
        var plan = UNITS.get(PLAN);
        Consumer<DefaultPlanPrimitives> oneTask = primitives -> primitives.script(NEXT_TASK, DELIVERABLE_DONE);
        var scenarios = new ArrayList<Scenario>();
        for (var lane : lanes()) {
            scenarios.add(Scenario.of("lane " + lane, plan)
                    .scripted(oneTask.andThen(primitives -> primitives.script(LANE, lane))));
        }
        Consumer<DefaultPlanPrimitives> deep = primitives -> primitives.script(LANE, DEEP);
        scenarios.add(Scenario.of("rework loop-back", plan)
                .scripted(deep.andThen(primitives -> primitives
                        .script(NEXT_TASK, DELIVERABLE_DONE, DELIVERABLE_DONE)
                        .script("test.evaluate-decision", "fix", "loop_back")))
                .fated("execute.verify-sweep", "failed", "succeeded"));
        scenarios.add(Scenario.of("finalize re-entry", plan)
                .scripted(deep.andThen(primitives -> primitives
                        .script(NEXT_TASK, DELIVERABLE_DONE, DELIVERABLE_DONE)
                        .script(DELIVER, "reentry", "completed"))));
        scenarios.add(Scenario.of("hand-back", plan)
                .scripted(deep.andThen(oneTask).andThen(primitives -> primitives
                        .script(DELIVER, "reentry", "handed_back").script("test.capped", "exhausted"))));
        scenarios.add(Scenario.of("fallback in execute", plan).scripted(deep.andThen(oneTask))
                .intervening(Intervention.FALLBACK));
        scenarios.add(Scenario.of("pause after_task in execute", plan).scripted(deep.andThen(oneTask))
                .intervening(Intervention.PAUSE_AFTER_TASK));
        scenarios.add(Scenario.of("pause after_phase in execute", plan).scripted(deep.andThen(oneTask))
                .intervening(Intervention.PAUSE_AFTER_PHASE));
        scenarios.add(Scenario.of("pause now in execute", plan).scripted(deep.andThen(oneTask))
                .intervening(Intervention.PAUSE_NOW));
        return scenarios;
    }

    /**
     * A plan unit that calls one unit of the corpus through one entry and routes each of its exits to the terminal
     * {@code completed}, and the step-out to the fallback the verifier admits.
     */
    private static WorkflowDefinition host(WorkflowDefinition callee, String entry) {
        var routes = new StringBuilder();
        callee.states().values().stream().map(StateNode::terminalOutcome).filter(Objects::nonNull)
                .map(TerminalOutcome::id).filter(outcome -> !WorkflowEngine.STEPPED_OUT.equals(outcome)).distinct()
                .forEach(outcome -> routes.append("        %s -> completed%n".formatted(outcome)));
        // A unit without an exit of its own is left through the step-out alone, and the host has no success terminal.
        var completed = routes.isEmpty() ? "" : "state completed terminal completed success%n%n".formatted();
        return parse("plan.pmwf", """
                ---
                name: plan
                description: A host unit written for the golden files of the engine.
                type: workflow
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow plan version 1 format 1
                scope plan
                start host.enter

                state host.enter
                    call %s entry %s%s
                %s        stepped_out -> plan.return

                state plan.return
                    auto test.proceed
                        done -> handed_back

                %sstate handed_back terminal handed_back failure
                """.formatted(callee.id(), entry, ARGUMENTS.getOrDefault(callee.id(), ""), routes, completed));
    }

    /** Runs one scenario in a scope of its own and returns what every advance of it left. */
    private String recorded(Scenario scenario) {
        var run = new Recording(scenario, base.resolve(scenario.name().replace(' ', '-') + "-" + scenario.top().id()));
        return run.run();
    }

    /** Compares the record of a unit with its golden file, or rewrites the file when the property is set. */
    private static void assertGolden(String unitId, String actual) {
        var name = unitId + ".txt";
        if (Boolean.getBoolean(REGENERATE)) {
            var source = Path.of("src", "test", "resources", "engine", "golden", name);
            try {
                Files.createDirectories(source.getParent());
                Files.writeString(source, actual, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("the golden file '%s' could not be written".formatted(source), e);
            }
            return;
        }
        assertEquals(read("engine/golden/" + name), actual, "the advances match the golden file");
    }

    private static String read(String resource) {
        try (var in = DefaultUnitsAdvanceGoldenTest.class.getClassLoader().getResourceAsStream(resource)) {
            Objects.requireNonNull(in, () -> "missing golden file " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What a run of the plan unit does once, at its first rest inside the execute phase. */
    private enum Intervention {
        NONE(null), FALLBACK(null), PAUSE_AFTER_TASK(PlanPauseRecord.AFTER_TASK),
        PAUSE_AFTER_PHASE(PlanPauseRecord.AFTER_PHASE), PAUSE_NOW(PlanPauseRecord.NOW);

        private final @Nullable String pausePoint;

        Intervention(@Nullable String pausePoint) {
            this.pausePoint = pausePoint;
        }
    }

    /**
     * One run: the unit the scope starts, the script of its primitives, the fates of its jobs and what the run does
     * at its first rest inside the execute phase.
     */
    private record Scenario(String name, WorkflowDefinition top, Consumer<DefaultPlanPrimitives> script,
    Map<String, List<String>> fates, Intervention intervention) {

        static Scenario of(String name, WorkflowDefinition top) {
            return new Scenario(name, top, _ -> {
                // the declared first outcome of every primitive is the script
            }, Map.of(), Intervention.NONE);
        }

        Scenario scripted(Consumer<DefaultPlanPrimitives> scripting) {
            return new Scenario(name, top, scripting, fates, intervention);
        }

        Scenario fated(String stateId, String... fatesOfState) {
            return new Scenario(name, top, script, Map.of(stateId, List.of(fatesOfState)), intervention);
        }

        Scenario intervening(Intervention intervening) {
            return new Scenario(name, top, script, fates, intervening);
        }
    }

    /** The driver of one scenario: it answers every rest with the event it awaits and writes each advance down. */
    private static final class Recording {

        private final Scenario scenario;
        private final EngineFixtures fixtures = new EngineFixtures();
        private final DefaultPlanPrimitives primitives = new DefaultPlanPrimitives();
        private final Map<String, List<String>> fates = new HashMap<>();
        private final Map<String, Integer> rests = new HashMap<>();
        private final StringBuilder out = new StringBuilder();
        private final JournalScope scope;
        private final PlanHistory history;
        private final WorkflowStatusStore store;
        private final WorkflowEngine engine;
        private final EntityKindRegistry entityKinds;
        private int historyLines;
        private int advances;
        private boolean intervened;
        private boolean steppedOut;

        Recording(Scenario scenario, Path base) {
            this.scenario = scenario;
            scenario.script().accept(primitives);
            scenario.fates().forEach((state, scripted) -> fates.put(state, new ArrayList<>(scripted)));
            scope = JournalScope.plan(base, PROJECT, PLAN_ID);
            try {
                Files.createDirectories(scope.journalFile().getParent());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            history = new PlanHistory(scope);
            store = new WorkflowStatusStore(scope);
            var callees = UNITS.values().stream().filter(unit -> !PLAN.equals(unit.id())
                    && !unit.id().equals(scenario.top().id())).toList();
            var catalog = InvariantFixtures.catalog(callees);
            entityKinds = entityKindsOf(scenario.top());
            var validator = new WorkflowValidator(primitives.registry(), List.of(), entityKinds,
                    QuestionClassRegistry.defaults(), SchemaRegistry.defaults(), catalog);
            engine = new WorkflowEngine(scenario.top(), catalog, validator, primitives.registry(),
                    (_, _) -> new EngineFixtures.NoParams(), fixtures.ports());
        }

        /**
         * The entity kinds a run is verified against: those of the corpus, and for the merge-conflict remediation the
         * decision kind with the return evaluation its class admits, which routes neither a loop-back nor a waiver.
         */
        private static EntityKindRegistry entityKindsOf(WorkflowDefinition top) {
            var callsMergeConflict = top.states().values().stream()
                    .anyMatch(state -> state.behavior() instanceof StateBehavior.SubWorkflowCall call
                            && MERGE_CONFLICT.equals(call.subWorkflowId()));
            return callsMergeConflict ? InvariantFixtures.entityKinds()
                    .with(new EntityKind("remediation-decision", null, "test.evaluate-merge-decision"))
                    : InvariantFixtures.entityKinds();
        }

        String run() {
            out.append("#### %s%n".formatted(scenario.name()));
            var step = advance("start", transaction -> engine.start(JournalScopeType.PLAN, PLAN_ID, store,
                    transaction, history));
            while (step instanceof EngineStep.Resting resting) {
                if (advances > MAX_ADVANCES) {
                    return fail("the run of '%s' ends within %d advances".formatted(scenario.name(), MAX_ADVANCES));
                }
                fixtures.clock.tick(Duration.ofMinutes(1));
                var next = next(resting.status());
                if (next.isEmpty()) {
                    out.append("cut: the state '%s' rests again%n".formatted(resting.status().state()));
                    break;
                }
                step = next.get();
            }
            return out.append('\n').toString();
        }

        /** @return the step of the next advance; empty where the run repeats and is cut */
        private Optional<EngineStep> next(WorkflowStatus status) {
            var pause = status.pause();
            if (pause != null && pause.reachedAt() != null) {
                var started = written("start of the paused plan", status.toBuilder().pause(null).build());
                // A state that waits is answered; a state the pause held before its work is advanced from.
                return Optional.of(waits(started) ? answered(started) : advance("resume",
                        transaction -> engine.advance(started, store, transaction, history)));
            }
            if (!intervened && scenario.intervention() != Intervention.NONE && status.state().startsWith("execute.")) {
                intervened = true;
                var point = scenario.intervention().pausePoint;
                if (point == null) {
                    return Optional.of(advance("fallback " + FALLBACK_STATE, transaction -> engine.unwindToFallback(
                            status, FALLBACK_STATE, store, transaction, history)));
                }
                var pausing = written("pause " + point, status.toBuilder().pause(PlanPauseRecord.builder()
                        .point(point).requestedAt(fixtures.clock.now()).channel(PlanPauseRecord.CLI).build()).build());
                return Optional.of(answered(pausing));
            }
            var seen = rests.merge(status.state() + "/" + status.callStack().size(), 1, Integer::sum);
            if (seen >= REPEATED && scenario.top() != UNITS.get(PLAN)) {
                var state = stateOf(status);
                if (steppedOut || status.callStack().isEmpty()
                        || !(state.behavior() instanceof StateBehavior.InteractiveLinks)) {
                    return Optional.empty();
                }
                steppedOut = true;
                return Optional.of(advance("step_out", transaction -> engine.stepOut(status, store, transaction,
                        history)));
            }
            return Optional.of(answered(status));
        }

        /** Whether the state waits for an event already: an operator or question wait, or a state bound to its work. */
        private boolean waits(WorkflowStatus status) {
            var behavior = stateOf(status).behavior();
            return behavior instanceof StateBehavior.InteractiveLinks || behavior instanceof StateBehavior.QuestionWait
                    || status.activeJobBinding().filter(binding -> binding.stateId().equals(status.state()))
                    .isPresent();
        }

        /** Answers the rest of the status with the event its state awaits. */
        private EngineStep answered(WorkflowStatus status) {
            var event = answer(status);
            return advance(event.getClass().getSimpleName(), transaction -> engine.advance(status, event, store,
                    transaction, history));
        }

        /** Writes a status an operator act changed, as its own committed write, and writes it down. */
        private WorkflowStatus written(String label, WorkflowStatus status) {
            committed(transaction -> {
                store.write(transaction, status);
                return status;
            });
            out.append("== %d %s%n".formatted(advances++, label));
            leftBehind();
            return status;
        }

        private EngineStep advance(String label, Function<ScopeTransaction, EngineStep> advancing) {
            var step = committed(advancing);
            out.append("== %d %s%n".formatted(advances++, label));
            out.append(switch (step) {
                case EngineStep.Resting resting -> "step: resting %s awaits %s%n".formatted(resting.stateId(),
                        resting.awaitedEvent());
                case EngineStep.Ended ended -> "step: ended %s %s%n".formatted(ended.outcomeId(),
                        ended.outcomeClass());
                case EngineStep.ConditionRaised raised -> "step: condition %s %s%n".formatted(raised.kind(),
                        raised.facts());
            });
            step.settlements().forEach(settlement -> out.append("settled: %s %s -> %s reason=%s job=%s raised=%s%n"
                    .formatted(settlement.command().commandId(), settlement.command().primitiveId(),
                            settlement.outcome(), settlement.reason(), settlement.spawnedJobId(),
                            settlement.raisedCondition())));
            leftBehind();
            return step;
        }

        /** Writes down the bytes of the status store and the history lines the last transaction appended. */
        private void leftBehind() {
            try {
                out.append("status: ").append(Files.readString(store.store()).strip()).append('\n');
                var lines = Files.exists(history.store()) ? Files.readAllLines(history.store()) : List.<String>of();
                lines.subList(historyLines, lines.size())
                        .forEach(line -> out.append("history: ").append(line).append('\n'));
                historyLines = lines.size();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** Runs in one transaction of the plan and commits it, as one locked call of the runtime does. */
        private <T> T committed(Function<ScopeTransaction, T> writing) {
            try (var lock = EngineFixtures.holdingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, _ -> {
                    // no audit record is owed
                }, Clock.fixed(fixtures.clock.now(), ZoneOffset.UTC));
                var result = writing.apply(transaction);
                transaction.commit();
                return result;
            }
        }

        /** @return the event the resting state of the status awaits */
        private EngineEvent answer(WorkflowStatus status) {
            var wait = engine.restingWait(status).orElseThrow();
            var state = stateOf(status);
            return switch (wait.awaitedEvent()) {
                case JOB_SETTLED -> new EngineEvent.JobSettled(wait.jobIds().iterator().next(), fate(wait.stateId()));
                case TASK_SETTLED -> tasksSettled(wait, state, status);
                case QUESTION_ANSWER -> questionResolved(state);
                case TIME -> new EngineEvent.TimeElapsed(fixtures.clock.now());
                case OPERATOR_ACT -> new EngineEvent.OperatorAct(wait.stateId(), assertInstanceOf(
                        StateBehavior.InteractiveLinks.class, state.behavior(), "an operator wait offers links")
                        .links().getFirst().idPattern());
                default -> fail("a resting state awaits an event the run answers");
            };
        }

        /** @return the next scripted fate of the job state, {@code succeeded} when none is scripted */
        private String fate(String stateId) {
            var scripted = fates.getOrDefault(stateId, List.of());
            return scripted.isEmpty() ? "succeeded" : scripted.removeFirst();
        }

        /** @return the settlement of the state's tasks, evaluated by the return evaluation of its entity kind */
        private EngineEvent tasksSettled(RestingWait wait, StateNode state, WorkflowStatus status) {
            var job = assertInstanceOf(StateBehavior.ModelJob.class, state.behavior(), "the state runs a model job");
            var kind = entityKinds.find(job.entityKind()).orElseThrow();
            var outcomes = new LinkedHashMap<String, String>();
            wait.taskEntities().forEach(entity -> outcomes.put(entity, "submitted"));
            return new EngineEvent.TasksSettled(outcomes, Map.of(),
                    primitives.evaluate(kind.returnEvaluationPrimitiveId(), Optional.ofNullable(status.scopeId())));
        }

        /** @return the resolution of the question with the first outcome its state routes */
        private EngineEvent questionResolved(StateNode state) {
            var outcome = assertInstanceOf(StateBehavior.QuestionWait.class, state.behavior(),
                    "the state waits on a question").transitions().getFirst().outcomeName();
            fixtures.answerQuestion(new QuestionRead.Resolved(outcome));
            return new EngineEvent.QuestionResolved("Q-001", outcome);
        }

        /** @return the current state, read from the unit on top of the call stack: two units may share a state id */
        private StateNode stateOf(WorkflowStatus status) {
            var top = scenario.top();
            var unitId = status.callStack().isEmpty() ? top.id() : status.callStack().getLast().subworkflowId();
            var unit = unitId.equals(top.id()) ? top : UNITS.get(unitId);
            return Objects.requireNonNull(unit.states().get(status.state()), "the unit holds the current state");
        }
    }
}
