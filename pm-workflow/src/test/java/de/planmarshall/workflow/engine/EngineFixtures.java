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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;


import org.easymock.Capture;
import org.easymock.CaptureType;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.service.ProgressAwakeClock;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.PendingEntryReader;
import de.planmarshall.core.spi.PendingEntryReader.EntryRead;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.QuestionRecordReader;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead;
import de.planmarshall.core.spi.QuestionRecordReader.ReadRequest;
import de.planmarshall.core.spi.QueueTaskCreator;
import de.planmarshall.core.spi.QueueTaskCreator.CreateRequest;
import de.planmarshall.core.spi.QueueTaskCreator.Created;
import de.planmarshall.core.spi.WorkflowClock;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.plan.InstanceComposition;
import de.planmarshall.workflow.plan.InstanceUnits;
import de.planmarshall.workflow.testing.LockDoubles;
import de.planmarshall.workflow.verify.ConfigKeyRegistry;
import de.planmarshall.workflow.verify.EntityKind;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.FactKindRegistry;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;
import de.planmarshall.workflow.verify.WorkflowCatalog;
import de.planmarshall.workflow.verify.WorkflowValidator;

/**
 * The fixtures of the engine tests: scripted primitives, a manual clock, recording doubles of the engine ports, and the
 * assembly of an engine over units parsed from DSL text written in the tests. No fixture is copied from a unit of the
 * product.
 * <p>
 * One instance serves one test: its primitives keep the outcomes a test scripted and count their calls.
 */
// The contract of this class is the DSL documents and the wire names they bind, the fixture ids and the clock anchor.
// Its id generator's seed and its invented refusal text are arbitrary.
final class EngineFixtures {

    /** The instant the manual clock starts at. */
    static final Instant T0 = Instant.parse("2026-10-12T10:00:00Z");

    /** The plan every fixture status belongs to. */
    static final String PLAN_ID = "engine-plan";

    /** The phase of the status store the {@code execute} states of the fixtures carry. */
    static final String EXECUTE = "phase-5-execute";

    /**
     * A sub-workflow with a result record: {@code test.mark} returns its facts; {@code done} ends it with
     * {@code done}, {@code failed} with the server step-out.
     */
    static final String SUB_COMMIT = """
            ---
            name: sub.commit
            description: A unit written for the tests of pm-workflow.
            type: subworkflow
            icon: workflow.default
            entry: main
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow sub.commit version 1 format 1
            scope subworkflow
            result schema[commit-result]
            entry main -> sub.work

            state sub.work
                auto test.mark
                    done -> sub.done
                    failed -> sub.stepped-out

            state sub.done terminal done success

            state sub.stepped-out terminal stepped_out stepped_out
            """;

    /** The transitions of every fate of {@code test.fate} but {@code succeeded} and {@code killed}. */
    static final String OTHER_FATES = """
                    failed -> handed_back
                    failed_unparsed -> handed_back
                    refused -> handed_back
                    cancelled -> handed_back
                    timed_out -> handed_back
                    indeterminate -> handed_back
            """;

    /**
     * The states of a plan that rests in every kind of resting state in turn: the job a job-starting outcome reports,
     * a task state of the entity kind {@code change}, a question state of the class {@code clarification}, and a
     * composite job state that waits for time.
     */
    static final String WAIT_STATES = """
            state execute.enqueue
                auto test.enqueue
                    started -> execute.run
                    skipped -> execute.review

            state execute.run
                job test.fate
                    succeeded -> execute.review
                    killed -> handed_back
            %s
            state execute.review
                job llm change role reviewer
                    approved -> execute.ask
                    lost -> handed_back

            state execute.ask
                question clarification
                    answered -> execute.backoff

            state execute.backoff
                composite_job test.backoff
                    succeeded -> completed
                    failed -> handed_back
                    cancelled -> handed_back
            """.formatted(OTHER_FATES);

    /** The two plan terminals the fixture plan units end in. */
    static final String PLAN_TERMINALS = """

            state completed terminal merged success

            state handed_back terminal handed_back failure
            """;

    /**
     * The fallback state of a fixture plan unit that calls a sub-workflow. Rule 6 admits only the phase's fallback
     * state, {@code plan.return} or {@code finalize.hand-back}, as the target of a plan's {@code stepped_out} route, so
     * every calling fixture plan routes its step-out here, and the fallback hands the plan back: whatever
     * {@code test.step} returns, it enters {@code handed_back}, the terminal the step-out entered before the rule was
     * enforced. It is not part of {@link #PLAN_TERMINALS}, because a plan that calls nothing would not reach it.
     */
    static final String PLAN_RETURN = """

            state plan.return
                auto test.step
                    done -> handed_back
                    failed -> handed_back
            """;

    /** The entity kind of the fixtures' task states: no entity unit, return evaluation {@code test.evaluate-change}. */
    static final String CHANGE_KIND = "change";

    /**
     * The entity kind of an architecture enrichment task, one task per module: no entity unit, return evaluation
     * {@code test.evaluate-change}. It is not among {@link EntityKindRegistry#defaults()} (ADR 009), so the fixtures
     * register it as they register {@link #CHANGE_KIND}.
     */
    static final String ENRICH_KIND = "enrich-module";

    /** The phase of the status store of the workspace scope. */
    static final String WORKSPACE_PHASE = "workspace";

    /** The state of the workspace fixture unit that hosts no task. */
    static final String WORKSPACE_IDLE = "workspace.idle";

    /** The task state of the workspace fixture unit that fans the {@link #ENRICH_KIND} tasks out, one per module. */
    static final String WORKSPACE_ENRICH = "workspace.enrich";

    /** The task state of the workspace fixture unit that hosts the one lesson review task. */
    static final String WORKSPACE_REVIEW = "workspace.review";

    /**
     * A workspace unit whose task states host the entities a workspace scope addresses besides its bootstraps: the
     * fan-out of {@link #ENRICH_KIND} tasks, keyed in {@code active_tasks} by their entity {@code enrich-<module_id>},
     * and the lesson review ({@code job llm lessons-review role lessons}, the default kind {@code lessons-review}),
     * which names no scope entity and is addressed by its {@code queue_task_id}. Its states inherit the phase of the
     * workspace scope, as the units the workspace scope hosts do.
     */
    static final String WORKSPACE_UNIT = """
            ---
            name: workspace
            description: A unit written for the tests of pm-workflow.
            type: system
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow workspace version 1 format 1
            scope workspace
            start workspace.idle

            state workspace.idle
                auto test.step
                    done -> workspace.enrich
                    failed -> workspace.review

            state workspace.enrich
                job llm enrich-module role architect each test.list-modules
                    approved -> workspace.idle
                    lost -> workspace.idle

            state workspace.review
                job llm lessons-review role lessons
                    reviewed -> workspace.idle
                    infeasible -> workspace.idle
                    lost -> workspace.idle
            """;

    /** An {@code auto} primitive: {@code done}, {@code failed}. */
    final Scripted<StepOutcome> step = new Scripted<>("test.step", StepOutcome.class, AwaitedEvent.NONE);

    /** A second {@code auto} primitive, which contributes the facts of a result record: {@code done}, {@code failed}. */
    final Scripted<StepOutcome> mark = new Scripted<>("test.mark", StepOutcome.class, AwaitedEvent.NONE);

    /** A link primitive of a resting link state: {@code done}, {@code failed}. */
    final Scripted<StepOutcome> proceed = new Scripted<>("test.proceed", StepOutcome.class, AwaitedEvent.NONE);

    /** A link primitive with a free text parameter: {@code done}. */
    final NoteStep note = new NoteStep();

    /** A {@code job} primitive: {@code succeeded}, {@code failed}, {@code cancelled}. */
    final Scripted<JobOutcome> build = new Scripted<>("test.build", JobOutcome.class, AwaitedEvent.JOB_SETTLED);

    /** A {@code composite_job} primitive that waits for time: {@code succeeded}, {@code failed}, {@code cancelled}. */
    final Scripted<JobOutcome> backoff = new Scripted<>("test.backoff", JobOutcome.class, AwaitedEvent.TIME);

    /** An {@code auto} primitive with an attempt cap: {@code again}, and {@code spent} once the cap is reached. */
    final Scripted<CapOutcome> cap = new Scripted<>("test.cap", CapOutcome.class, AwaitedEvent.NONE);

    /** The {@code auto} primitive of {@code epic.next-work}: {@code cancel_landed}. */
    final Scripted<LandedOutcome> nextWork = new Scripted<>("test.next-work", LandedOutcome.class, AwaitedEvent.NONE);

    /** A {@code job} primitive whose outcomes are every fate of a job record. */
    final Scripted<FateOutcome> job = new Scripted<>("test.fate", FateOutcome.class, AwaitedEvent.JOB_SETTLED);

    /** An {@code auto} primitive that enqueues a job: {@code started} reports it, {@code skipped} enqueues none. */
    final Scripted<EnqueueOutcome> enqueue = new Scripted<>("test.enqueue", EnqueueOutcome.class, AwaitedEvent.NONE);

    /** The return-evaluation primitive of the entity kind {@code change}: {@code approved}. */
    final Scripted<ApprovedOutcome> evaluateChange = new Scripted<>("test.evaluate-change", ApprovedOutcome.class,
            AwaitedEvent.NONE);

    /** The clock of the engine. */
    final ManualClock clock = new ManualClock(T0);

    /** The seeded generator of command and correlation ids. */
    final RandomGenerator ids = new SplittableRandom(0L);

    /** The job requests the job port is handed, in order. */
    final Capture<StartRequest> jobRequests = newCapture(CaptureType.ALL);

    /** The queue task requests the task port is handed, in order. */
    final Capture<CreateRequest> taskRequests = newCapture(CaptureType.ALL);

    /** The entry reads the address resolver makes, in order. */
    final Capture<PendingEntryReader.ReadRequest> entryRequests = newCapture(CaptureType.ALL);

    /** Whether the next starts are refused. */
    boolean refusing;

    /** The answer of every later question read. */
    private QuestionRead answer = new QuestionRead.Open();

    /** The answer of every later read of an entry; every other entry is deleted. */
    private final Map<EntryId, EntryRead> answers = new HashMap<>();

    /** The job port of the engine. */
    final JobStarter jobStarter = jobStarter();

    /** The queue task port of the engine. */
    final QueueTaskCreator taskCreator = taskCreator();

    /** The question port of the engine. */
    final QuestionRecordReader questionReader = questionReader();

    /** The pending entry port of the address resolver. */
    final PendingEntryReader entryReader = entryReader();

    private JobStarter jobStarter() {
        JobStarter starter = createMock(JobStarter.class);
        expect(starter.start(capture(jobRequests))).andAnswer(() -> refusing
                ? new StartResult.Refused("no build slot")
                : new StartResult.Started("b-%016x".formatted(jobRequests.getValues().size()))).anyTimes();
        replay(starter);
        return starter;
    }

    private QueueTaskCreator taskCreator() {
        QueueTaskCreator creator = createMock(QueueTaskCreator.class);
        expect(creator.create(capture(taskRequests)))
                .andAnswer(() -> new Created("qt-%016x".formatted(taskRequests.getValues().size()))).anyTimes();
        replay(creator);
        return creator;
    }

    private QuestionRecordReader questionReader() {
        QuestionRecordReader reader = createMock(QuestionRecordReader.class);
        expect(reader.read(anyObject(ReadRequest.class))).andAnswer(() -> answer).anyTimes();
        replay(reader);
        return reader;
    }

    private PendingEntryReader entryReader() {
        PendingEntryReader reader = createMock(PendingEntryReader.class);
        expect(reader.read(capture(entryRequests))).andAnswer(() -> answers.getOrDefault(
                ((PendingEntryReader.ReadRequest) getCurrentArguments()[0]).entryId(),
                new EntryRead.Deleted())).anyTimes();
        replay(reader);
        return reader;
    }

    /**
     * @param read the read every later question read answers
     */
    void answerQuestion(QuestionRead read) {
        answer = read;
    }

    /**
     * @param entryId the entry, in the form of {@link EntryId}
     * @param read    the read of every later request for it
     */
    void answerEntry(String entryId, EntryRead read) {
        answers.put(new EntryId(entryId), read);
    }

    /** @return the typed {@code entry_id} of every read, in order */
    List<EntryId> entryReads() {
        return entryRequests.getValues().stream().map(PendingEntryReader.ReadRequest::entryId).toList();
    }

    /** @return the ports of the engine: the EasyMock doubles and the manual clock of this fixture */
    WorkflowEngine.Ports ports() {
        return WorkflowEngine.Ports.builder().jobs(jobStarter).tasks(taskCreator).questions(questionReader)
                .clock(clock).ids(ids).build();
    }

    /**
     * @param progress the awake-clock stamp seam the engine records a progress into
     * @return the ports of the engine with the stamp seam mounted
     */
    WorkflowEngine.Ports ports(ProgressAwakeClock progress) {
        return WorkflowEngine.Ports.builder().jobs(jobStarter).tasks(taskCreator).questions(questionReader)
                .clock(clock).ids(ids).progress(progress).build();
    }

    /**
     * @param progress the awake-clock stamp seam the engine records a progress into
     * @param project  the project the engine writes for
     * @return the ports of the engine with the stamp seam and the project mounted
     */
    WorkflowEngine.Ports ports(ProgressAwakeClock progress, Supplier<String> project) {
        return WorkflowEngine.Ports.builder().jobs(jobStarter).tasks(taskCreator).questions(questionReader)
                .clock(clock).ids(ids).progress(progress).project(project).build();
    }

    /**
     * @param bindingContext the context of a call-time bind: worktree root, staging set and configuration values
     * @return the ports of the engine with the bind context mounted
     */
    WorkflowEngine.Ports ports(InputBindingContext bindingContext) {
        return WorkflowEngine.Ports.builder().jobs(jobStarter).tasks(taskCreator).questions(questionReader)
                .clock(clock).ids(ids).bindingContext(bindingContext).build();
    }

    /**
     * @param root    the worktree root the paths are confined against
     * @param staging the paths of the scope's staging set
     * @param config  the configuration values by key
     * @return the bind context of a test, an EasyMock double
     */
    static InputBindingContext bindingContext(Path root, Set<String> staging,
            Map<String, String> config) {
        InputBindingContext context = createMock(InputBindingContext.class);
        expect(context.worktreeRoot()).andReturn(root).anyTimes();
        expect(context.stagingSet()).andReturn(staging).anyTimes();
        expect(context.configValue(anyString())).andAnswer(
                () -> Optional.ofNullable(config.get((String) getCurrentArguments()[0]))).anyTimes();
        replay(context);
        return context;
    }

    /** @return the address resolver over this fixture's pending entry port and {@link #entityKinds()} */
    EntityAddressResolver resolver() {
        return new EntityAddressResolver(entryReader, entityKinds());
    }

    /** @return the registry of every primitive of this fixture */
    PrimitiveRegistry registry() {
        return new PrimitiveRegistry(List.of(step.primitive(), mark.primitive(), proceed.primitive(), note.primitive(),
                build.primitive(), backoff.primitive(), cap.primitive(), nextWork.primitive(), job.primitive(),
                enqueue.primitive(), evaluateChange.primitive()));
    }

    /**
     * Parses a unit written in a test; it must follow the grammar.
     *
     * @param name   the name its source locations carry
     * @param source the text of the unit
     * @return the tree of the unit
     */
    static WorkflowDefinition parse(String name, String source) {
        var result = WorkflowParser.parse(name, source, UnitOrigin.DEFAULT);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the unit text follows the grammar")
                .definition();
    }

    /**
     * Parses a plan unit with the start state given, the states given and {@link #PLAN_TERMINALS}.
     *
     * @param start  the start state
     * @param states the states before the terminals
     * @return the tree of the unit
     */
    static WorkflowDefinition plan(String start, String states) {
        return parse("plan.pmwf", """
                ---
                name: plan
                description: A unit written for the tests of pm-workflow.
                type: workflow
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow plan version 1 format 1
                scope plan
                start %s

                %s%s""".formatted(start, states, PLAN_TERMINALS));
    }

    /**
     * Parses a plan unit that calls a sub-workflow: {@link #plan(String, String)} with the fallback state
     * {@link #PLAN_RETURN} its {@code stepped_out} routes enter.
     *
     * @param start  the start state
     * @param states the states before the fallback and the terminals
     * @return the tree of the unit
     */
    static WorkflowDefinition callingPlan(String start, String states) {
        return plan(start, states + PLAN_RETURN);
    }

    /** The entry the fixture sub-workflows bind, which a frame of {@link #frame(String, String, String)} records. */
    static final String MAIN_ENTRY = "main";

    /**
     * @param callerWorkflowId the calling unit
     * @param callerStateId    the calling state
     * @param subworkflowId    the called sub-workflow
     * @return a frame of the store through the entry {@link #MAIN_ENTRY} without bound arguments, pushed at
     *         {@link #T0} in {@link #EXECUTE}
     */
    static WorkflowStatus.CallFrame frame(String callerWorkflowId, String callerStateId, String subworkflowId) {
        return frame(callerWorkflowId, callerStateId, subworkflowId, MAIN_ENTRY);
    }

    /**
     * @param callerWorkflowId the calling unit
     * @param callerStateId    the calling state
     * @param subworkflowId    the called sub-workflow
     * @param entry            the entry of the sub-workflow the call went through
     * @return a frame of the store without bound arguments, pushed at {@link #T0} in {@link #EXECUTE}
     */
    static WorkflowStatus.CallFrame frame(String callerWorkflowId, String callerStateId, String subworkflowId,
            String entry) {
        return new WorkflowStatus.CallFrame(callerWorkflowId, callerStateId, subworkflowId, entry, Map.of(),
                Map.of(), CommandId.random(),
                CorrelationId.random(), T0);
    }

    /**
     * @param callees the sub-workflows the units may call
     * @return the verifier over this fixture's primitives and the callees
     */
    WorkflowValidator validator(WorkflowDefinition... callees) {
        return validator(ConfigKeyRegistry.empty(), callees);
    }

    /**
     * @param configKeys the keys of the closed configuration a unit may read
     * @param callees    the sub-workflows the units may call
     * @return the verifier over this fixture's primitives, the configuration keys and the callees
     */
    WorkflowValidator validator(ConfigKeyRegistry configKeys, WorkflowDefinition... callees) {
        return new WorkflowValidator(registry(), List.of(), entityKinds(), QuestionClassRegistry.defaults(),
                SchemaRegistry.defaults(), WorkflowCatalog.of(callees),
                new WorkflowValidator.Reads(configKeys, FactKindRegistry.empty()));
    }

    /**
     * The default entity kinds carry no test identifier, so the fixtures register their own kinds, as the verifier
     * tests do. {@link #CHANGE_KIND} and {@link #ENRICH_KIND} have no entity unit: no fixture state asks, and the
     * engine runs no entity unit, so the catalog of the fixtures need not hold one.
     *
     * @return the default entity kinds plus {@link #CHANGE_KIND} and {@link #ENRICH_KIND}
     */
    static EntityKindRegistry entityKinds() {
        return EntityKindRegistry.defaults()
                .with(new EntityKind(CHANGE_KIND, null, "test.evaluate-change"))
                .with(new EntityKind(ENRICH_KIND, null, "test.evaluate-change"));
    }

    /**
     * Assembles an engine whose binder binds the empty parameter record of every fixture primitive.
     *
     * @param unit    the top-level unit
     * @param callees the sub-workflows the units may call
     * @return the engine
     */
    WorkflowEngine engine(WorkflowDefinition unit, WorkflowDefinition... callees) {
        return engine(unit, ports(), callees);
    }

    /**
     * @param unit    the top-level unit
     * @param ports   the ports of the engine, the instance ports included
     * @param callees the sub-workflows the unit calls
     * @return the engine
     */
    WorkflowEngine engine(WorkflowDefinition unit, WorkflowEngine.Ports ports, WorkflowDefinition... callees) {
        return new WorkflowEngine(unit, WorkflowCatalog.of(callees), validator(callees), registry(),
                (primitive, status) -> new NoParams(), ports);
    }

    /**
     * @param composition the instance composition port
     * @param units       the units of a version in force
     * @return the four ports of this fixture, with the two instance ports mounted
     */
    WorkflowEngine.Ports instancePorts(InstanceComposition composition,
            InstanceUnits units) {
        return WorkflowEngine.Ports.builder().jobs(jobStarter).tasks(taskCreator).questions(questionReader)
                .clock(clock).ids(ids).composition(composition).units(units).build();
    }

    /**
     * @param composition the instance composition port
     * @param units       the units of a version in force
     * @param progress    the awake-clock stamp seam the engine records a progress into
     * @param project     the project the engine writes for
     * @return the ports of this fixture, with the two instance ports, the stamp seam and the project mounted
     */
    WorkflowEngine.Ports instancePorts(InstanceComposition composition, InstanceUnits units,
            ProgressAwakeClock progress, Supplier<String> project) {
        return WorkflowEngine.Ports.builder().jobs(jobStarter).tasks(taskCreator).questions(questionReader)
                .clock(clock).ids(ids).composition(composition).units(units).progress(progress).project(project)
                .build();
    }

    /**
     * A lock transaction that holds every key: the test is the only writer of its scope, so every store it writes
     * passes the held-key guard (ADR 026: no hand-written double).
     *
     * @return the lock transaction of a test that owns its scope
     */
    static LockTransaction holdingEverything() {
        return LockDoubles.holdingEverything();
    }

    /**
     * A status of the fixture plan at a state, with no frame.
     *
     * @param phase the phase of the status store
     * @param state the current state
     * @return the status
     */
    static WorkflowStatus planStatus(String phase, String state) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PLAN_ID)
                .phase(phase)
                .state(state)
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(T0)
                .phaseEnteredAt(T0)
                .updatedAt(T0)
                .retained(Map.of())
                .build();
    }

    /**
     * A status of the fixture plan at a state, with no frame and an instance version in force.
     *
     * @param phase           the phase of the status store
     * @param state           the current state
     * @param instanceVersion the instance version in force
     * @return the status
     */
    static WorkflowStatus planStatus(String phase, String state, int instanceVersion) {
        return planStatus(phase, state).toBuilder().instanceVersion(instanceVersion).build();
    }

    /** @return the tree of {@link #WORKSPACE_UNIT} */
    static WorkflowDefinition workspaceUnit() {
        return parse("workspace.pmwf", WORKSPACE_UNIT);
    }

    /**
     * A status of the workspace scope at a state of {@link #WORKSPACE_UNIT}, with no frame.
     *
     * @param state the current state
     * @param tasks the active tasks of the state by the key {@code active_tasks} holds them under
     * @return the status
     */
    static WorkflowStatus workspaceStatus(String state, Map<String, WorkflowStatus.TaskEntry> tasks) {
        return planStatus(WORKSPACE_PHASE, state).toBuilder()
                .scopeType(JournalScopeType.WORKSPACE)
                .scopeId(null)
                .activeTasks(tasks)
                .build();
    }

    /**
     * @param queueTaskId the queue task
     * @param role        the role of the task
     * @return the entry of a queued task, not yet leased
     */
    static WorkflowStatus.TaskEntry queuedTask(String queueTaskId, String role) {
        return new WorkflowStatus.TaskEntry(queueTaskId, role, "queued", null, null);
    }

    /** The empty parameter record of every fixture primitive. */
    record NoParams() {
    }

    /**
     * The free parameter of {@link NoteStep}.
     *
     * @param note the operator's note
     */
    record NoteParams(@FreeParam(minLength = 1, maxLength = 80) String note) {
    }

    /** A link primitive with one free text parameter; it records the notes it ran with and returns {@code done}. */
    static final class NoteStep {

        final List<String> notes = new ArrayList<>();

        private final Primitive<NoteParams, StepOutcome> mock = mock();

        @SuppressWarnings("unchecked")
        private Primitive<NoteParams, StepOutcome> mock() {
            Primitive<NoteParams, StepOutcome> note = createMock(Primitive.class);
            expect(note.id()).andReturn("test.note").anyTimes();
            expect(note.parameterType()).andReturn(NoteParams.class).anyTimes();
            expect(note.outcomeType()).andReturn(StepOutcome.class).anyTimes();
            expect(note.awaitedEvent()).andReturn(AwaitedEvent.NONE).anyTimes();
            expect(note.producedArtifacts()).andReturn(Set.of()).anyTimes();
            expect(note.requiredArtifacts()).andReturn(Set.of()).anyTimes();
            expect(note.waivableGates()).andReturn(Set.of()).anyTimes();
            expect(note.enqueuesJob()).andReturn(false).anyTimes();
            expect(note.cycleMeasure()).andReturn(CycleMeasure.NONE).anyTimes();
            expect(note.exhaustionOutcome()).andReturn(Optional.empty()).anyTimes();
            expect(note.execute(anyObject(WorkflowExecutionContext.class), anyObject(NoteParams.class)))
                    .andAnswer(() -> {
                        notes.add(((NoteParams) getCurrentArguments()[1]).note());
                        return new PrimitiveResult<>(StepOutcome.DONE, Map.of(), null);
                    }).anyTimes();
            replay(note);
            return note;
        }

        /** @return the EasyMock primitive the registry holds */
        Primitive<NoteParams, StepOutcome> primitive() {
            return mock;
        }
    }

    /** The outcomes of {@code test.step}, {@code test.mark} and {@code test.proceed}. */
    enum StepOutcome implements PrimitiveOutcome {
        DONE("done", OutcomeClass.SUCCESS), FAILED("failed", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        StepOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The outcomes of a job, {@code cancelled} included as on every job primitive. */
    enum JobOutcome implements PrimitiveOutcome {
        SUCCEEDED("succeeded", OutcomeClass.SUCCESS), FAILED("failed", OutcomeClass.FAILURE),
        CANCELLED("cancelled", OutcomeClass.INDETERMINATE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        JobOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The outcomes of {@code test.cap}: {@code spent} is its exhaustion outcome. */
    enum CapOutcome implements PrimitiveOutcome {
        AGAIN("again", OutcomeClass.SUCCESS), SPENT("spent", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        CapOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The fates of a job record, the outcomes of {@code test.fate}. */
    enum FateOutcome implements PrimitiveOutcome {
        SUCCEEDED("succeeded", OutcomeClass.SUCCESS), FAILED("failed", OutcomeClass.FAILURE),
        FAILED_UNPARSED("failed_unparsed", OutcomeClass.FAILURE), REFUSED("refused", OutcomeClass.FAILURE),
        CANCELLED("cancelled", OutcomeClass.INDETERMINATE), TIMED_OUT("timed_out", OutcomeClass.FAILURE),
        KILLED("killed", OutcomeClass.INDETERMINATE), INDETERMINATE("indeterminate", OutcomeClass.INDETERMINATE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        FateOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The outcomes of {@code test.enqueue}: {@code started} reports the job it started. */
    enum EnqueueOutcome implements PrimitiveOutcome {
        STARTED("started", OutcomeClass.SUCCESS), SKIPPED("skipped", OutcomeClass.SKIP);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        EnqueueOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }

        @Override
        public boolean startsJob() {
            return this == STARTED;
        }
    }

    /** The one outcome of the return evaluation of {@code change}. */
    enum ApprovedOutcome implements PrimitiveOutcome {
        APPROVED;

        @Override
        public String wireName() {
            return "approved";
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    /** The one outcome of {@code test.next-work}. */
    enum LandedOutcome implements PrimitiveOutcome {
        CANCEL_LANDED;

        @Override
        public String wireName() {
            return "cancel_landed";
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    /**
     * A scripted primitive: the outcomes a test scripts, in order, then its first outcome; it counts its calls and
     * records their scopes. The double is an EasyMock primitive; this holder is the script it was recorded with.
     * {@code test.cap} declares an attempt cap with the exhaustion outcome {@code spent}.
     *
     * @param <R> the outcome enum
     */
    static final class Scripted<R extends Enum<R> & PrimitiveOutcome> {

        private final String id;
        private final Class<R> outcomeType;
        private final AwaitedEvent awaitedEvent;
        private final Deque<PrimitiveResult<R>> script = new ArrayDeque<>();
        private final List<Optional<String>> scopes = new ArrayList<>();
        private final Primitive<NoParams, R> mock;

        Scripted(String id, Class<R> outcomeType, AwaitedEvent awaitedEvent) {
            this.id = id;
            this.outcomeType = outcomeType;
            this.awaitedEvent = awaitedEvent;
            mock = mock();
        }

        @SuppressWarnings("unchecked")
        private Primitive<NoParams, R> mock() {
            Primitive<NoParams, R> primitive = createMock(Primitive.class);
            expect(primitive.id()).andReturn(id).anyTimes();
            expect(primitive.parameterType()).andReturn(NoParams.class).anyTimes();
            expect(primitive.outcomeType()).andReturn(outcomeType).anyTimes();
            expect(primitive.awaitedEvent()).andReturn(awaitedEvent).anyTimes();
            expect(primitive.producedArtifacts()).andReturn(Set.of()).anyTimes();
            expect(primitive.requiredArtifacts()).andReturn(Set.of()).anyTimes();
            expect(primitive.waivableGates()).andReturn(Set.of()).anyTimes();
            expect(primitive.enqueuesJob()).andReturn(EnqueueOutcome.class.equals(outcomeType)).anyTimes();
            expect(primitive.cycleMeasure())
                    .andReturn(CapOutcome.class.equals(outcomeType) ? CycleMeasure.ATTEMPT_CAP : CycleMeasure.NONE)
                    .anyTimes();
            expect(primitive.exhaustionOutcome()).andReturn(CapOutcome.class.equals(outcomeType)
                    ? Optional.of(CapOutcome.SPENT.wireName()) : Optional.empty()).anyTimes();
            expect(primitive.execute(anyObject(WorkflowExecutionContext.class), anyObject(NoParams.class)))
                    .andAnswer(() -> {
                        scopes.add(((WorkflowExecutionContext) getCurrentArguments()[0]).scopeId());
                        var next = script.poll();
                        return next != null ? next
                                : new PrimitiveResult<>(outcomeType.getEnumConstants()[0], Map.of(), null);
                    }).anyTimes();
            replay(primitive);
            return primitive;
        }

        /**
         * @param outcome the outcome of the next call
         * @return this primitive
         */
        Scripted<R> then(R outcome) {
            return then(outcome, Map.of());
        }

        /**
         * @param outcome the outcome of the next call
         * @param facts   the facts the next call returns
         * @return this primitive
         */
        Scripted<R> then(R outcome, Map<String, Object> facts) {
            script.add(new PrimitiveResult<>(outcome, facts, null));
            return this;
        }

        /**
         * @param outcome the outcome of the next call, which reports the job it started
         * @param jobId   the job the next call reports
         * @return this primitive
         */
        Scripted<R> thenSpawning(R outcome, String jobId) {
            script.add(new PrimitiveResult<>(outcome, Map.of(), jobId));
            return this;
        }

        /** @return how often the primitive ran */
        int calls() {
            return scopes.size();
        }

        /** @return the scope of every call, in order */
        List<Optional<String>> scopes() {
            return scopes;
        }

        /** @return the EasyMock primitive the registry holds */
        Primitive<NoParams, R> primitive() {
            return mock;
        }
    }

    /** A clock a test moves by hand. */
    static final class ManualClock implements WorkflowClock {

        private Instant now;

        ManualClock(Instant start) {
            now = start;
        }

        /**
         * @param step how far to move the clock
         * @return the new instant
         */
        Instant tick(Duration step) {
            now = now.plus(step);
            return now;
        }

        @Override
        public Instant now() {
            return now;
        }
    }

}
