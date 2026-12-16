/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.scenario;

import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.random.RandomGenerator;


import org.easymock.Capture;
import org.easymock.CaptureType;

import de.planmarshall.core.profile.WorkerParameters;
import de.planmarshall.core.queue.FencedGenerations;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskId;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.QuestionRecordReader;
import de.planmarshall.core.spi.QueueTaskCreator;
import de.planmarshall.core.spi.WorkflowClock;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.consult.ConsultationService;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.engine.EngineEvent;
import de.planmarshall.workflow.engine.WorkflowEngine;
import de.planmarshall.workflow.task.ScopeIntegrityHold;
import de.planmarshall.workflow.task.SkillDelivery;
import de.planmarshall.workflow.task.TaskProtocol;
import de.planmarshall.workflow.verify.EntityKind;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;
import de.planmarshall.workflow.verify.WorkflowCatalog;
import de.planmarshall.workflow.verify.WorkflowValidator;

/**
 * The fixtures of the replay harness {@code pm-scenario} (PM-TEST-4), written for the scenario tests and copied from
 * no unit of the product: fixture plan units as DSL text, the primitives they name, a manual clock, deterministic
 * doubles of the engine ports, the queue and the task protocol of a replay, and the assembly of a {@link WorkflowEngine}
 * with the store of a scope in a directory the test gives.
 * <p>
 * Everything a replay writes is fixed by the script: the clock starts at {@link #T0} and moves by {@link #STEP} per
 * step, job ids, queue task ids, consultation ids and generation ids come from counters, and every primitive returns
 * one fixed outcome.
 * Two replays of one script with fresh fixtures therefore write the same bytes. One instance serves one replay.
 */
// Every datum in this class is a contract: the fixture DSL documents and the replay's fixed identity.
final class ScenarioFixtures {

    /** The instant the manual clock starts at. */
    static final Instant T0 = Instant.parse("2026-10-13T08:00:00Z");

    /** How far the manual clock moves per step of a replay. */
    static final Duration STEP = Duration.ofSeconds(1);

    /** The project the scopes of a replay belong to. */
    static final String PROJECT = "scenario-project";

    /** The entity kind of the fixture unit's task state: no entity unit, return evaluation {@code scenario.evaluate}. */
    static final String CHANGE_KIND = "change";

    /** The configuration digest a protocol worker's generation and its role both carry: one fixed configuration. */
    static final String DIGEST = "a".repeat(64);

    /** The re-offer budget of the state a protocol worker's task belongs to. */
    static final int RE_OFFER_BUDGET = 3;

    /** The acknowledgement deadline of the compiled worker values of the replay, in seconds. */
    static final int ACK_DEADLINE_SECONDS = 5;

    /** The bounded wait of the compiled worker values of the replay, in seconds. */
    static final int BOUNDED_WAIT_SECONDS = 10;

    /** The silence grace of the compiled worker values of the replay, in seconds. */
    static final int SILENCE_GRACE_SECONDS = 20;

    /**
     * The compiled worker values a fault compares its times with
     * ({@link de.planmarshall.core.profile.WorkerParameters}, read only): the offer's acknowledgement is due after
     * {@value #ACK_DEADLINE_SECONDS} seconds, and the silence limit is the bounded wait plus the grace,
     * {@value #BOUNDED_WAIT_SECONDS} + {@value #SILENCE_GRACE_SECONDS} seconds.
     */
    static final WorkerParameters WORKER_PARAMETERS = WorkerParameters.builder()
            .eligible(true)
            .ackDeadlineSeconds(ACK_DEADLINE_SECONDS)
            .ackInformational(false)
            .silenceGraceSeconds(SILENCE_GRACE_SECONDS)
            .idleWakeups(3)
            .boundedWaitSeconds(BOUNDED_WAIT_SECONDS)
            .progressResetsTimeout(true)
            .build();

    /** The silence limit of the compiled worker values, in seconds: the bounded wait plus the silence grace. */
    static final int SILENCE_LIMIT_SECONDS = WORKER_PARAMETERS.silenceLimitSeconds();

    /**
     * The fixture plan unit: an {@code auto} state, a job state, a task state of the role {@code reviewer}, a question
     * state of the class {@code review}, a question state of the class {@code clarification}, and the two terminals.
     * The job is started through the job port, so its id is {@code b-0000000000000001} in every replay.
     */
    static final String PLAN_UNIT = """
            ---
            name: scenario.plan
            description: A unit written for the tests of pm-workflow.
            type: workflow
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow scenario.plan version 1 format 1
            scope plan
            start execute.prepare

            state execute.prepare
                auto scenario.prepare
                    done -> execute.build
                    failed -> handed_back

            state execute.build
                job scenario.build
                    succeeded -> execute.review
                    failed -> handed_back
                    failed_unparsed -> handed_back
                    refused -> handed_back
                    cancelled -> handed_back
                    timed_out -> handed_back
                    killed -> handed_back
                    indeterminate -> handed_back

            state execute.review
                job llm change role reviewer
                    approved -> execute.ask
                    rejected -> handed_back
                    lost -> handed_back

            state execute.ask
                question review
                    approve -> execute.confirm
                    revise -> completed

            state execute.confirm
                question clarification
                    answered -> completed

            state completed terminal merged success

            state handed_back terminal handed_back failure
            """;

    /** The clock of the engine and of the transactions. */
    final ManualClock clock = new ManualClock(T0);

    final RandomGenerator ids = new SplittableRandom(0L);

    /** The job requests the job port is handed, in order. */
    final Capture<StartRequest> jobRequests = newCapture(CaptureType.ALL);

    /** The job port of the engine. */
    final JobStarter jobStarter = jobStarter();

    /** The lock manager of the replay's queue and fence store: no lock of the operating system. */
    final Locks locks = new Locks();

    /** The queue of the replay, {@code projects/scenario-project/queue/} below the replay's directory. */
    QueueStore queue;

    /** The fence store of the replay's queue: the generations the harness fenced. */
    FencedGenerations fences;

    /** The consultation service over the replay's queue. */
    ConsultationService consultations;

    /** The queue task port of the engine: it writes a real record into {@link #queue}. */
    QueueTasks queueTasks;

    /** The question port of the engine. */
    final ScriptedQuestionRecordReader questionReader = new ScriptedQuestionRecordReader();

    /** The free-parameter primitive of the operator unit, which records the notes its links submitted. */
    final Note note = new Note();

    private TaskProtocol protocol;
    private List<String> consultRoles = List.of();
    private int generations;
    private int consultationIds;

    private final Path directory;

    /**
     * @param base the directory the stores of the replay live in
     */
    ScenarioFixtures(Path base) {
        directory = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        queue = QueueStore.ofProject(directory, PROJECT, locks);
        buildRuntime();
    }

    /**
     * Rebuilds the runtime's objects over the same directory, as a runtime restart does: the stores keep their bytes and
     * the runtime's in-memory objects are replaced. The harness's own furniture (the manual clock, the id counters, the
     * lock manager, the question reader and the job-request capture) is not the runtime's and stays.
     */
    void restart() {
        queue = QueueStore.ofProject(directory, PROJECT, locks);
        buildRuntime();
    }

    private void buildRuntime() {
        fences = new FencedGenerations(queue.directory(), queue.lockKey(), locks);
        consultations = new ConsultationService(queue, this::consultationId,
                ScopeIntegrityHold.NEVER);
        queueTasks = new QueueTasks(queue, clock, this::roleClass);
        protocol = TaskProtocol.builder(queue, locks)
                .fences(fences)
                .pause(planId -> false)
                .jobState(generationId -> false)
                .skills(new SkillDelivery())
                .build();
    }

    /** @return the task protocol of the replay, over the replay's queue and fence store */
    TaskProtocol protocol() {
        return protocol;
    }

    /** @return the next generation of the replay, {@code l-} and 16 hex digits, from a counter */
    String generation() {
        generations++;
        return "l-%016x".formatted(generations);
    }

    /**
     * The id seam of the replay's consultation service (ADR {@code workflow-consult/005}): {@code qt-c} and 15 hex
     * digits from a counter, a range apart from the ids {@link QueueTasks} hands out, so a script names the id of its
     * consultation and two replays write the same bytes.
     *
     * @return the next consultation id of the replay
     */
    QueueTaskId consultationId() {
        consultationIds++;
        return new QueueTaskId("qt-c%015x".formatted(consultationIds));
    }

    /** @return the roles the unit of the replay declares with {@code consult role} */
    List<String> consultRoles() {
        return consultRoles;
    }

    /**
     * @param role a role a scenario consults
     * @return the class the replay gives the role: the consulted role reads, every other role writes
     */
    RoleClass roleClass(String role) {
        return consultRoles.contains(role) ? RoleClass.READ_ONLY : RoleClass.WRITER;
    }

    private JobStarter jobStarter() {
        JobStarter starter = createMock(JobStarter.class);
        expect(starter.start(capture(jobRequests)))
                .andAnswer(() -> new StartResult.Started("b-%016x".formatted(jobRequests.getValues().size())))
                .anyTimes();
        replay(starter);
        return starter;
    }

    /**
     * Parses a unit; it must follow the grammar.
     *
     * @param name   the name its source locations carry
     * @param source the text of the unit
     * @return the tree of the unit
     * @throws IllegalArgumentException if the parser refuses the text, naming the diagnostic
     */
    static WorkflowDefinition parse(String name, String source) {
        return switch (WorkflowParser.parse(name, source, UnitOrigin.DEFAULT)) {
            case ParseResult.Parsed parsed -> parsed.definition();
            case ParseResult.Refused refused -> throw new IllegalArgumentException(
                    "%s was refused: %s".formatted(name, refused.diagnostic()));
        };
    }

    /** @return the fixture plan unit {@link #PLAN_UNIT} */
    static WorkflowDefinition planUnit() {
        return parse("scenario-plan.pmwf", PLAN_UNIT);
    }

    /**
     * The fixture operator unit: a plan that starts in an operator wait offering a plain link and a link with one free
     * parameter, both running the same {@code auto} step.
     */
    static final String OPERATOR_UNIT = """
            ---
            name: scenario.operator
            description: A unit written for the tests of pm-workflow.
            type: workflow
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow scenario.operator version 1 format 1
            scope plan
            start execute.wait

            state execute.wait
                link next proceed ()
                    do scenario.prepare
                        done -> completed
                        failed -> handed_back
                link submit choose (note: text[1..80])
                    do scenario.note
                        done -> completed
                        failed -> handed_back

            state completed terminal merged success

            state handed_back terminal handed_back failure
            """;

    /** @return the fixture operator unit {@link #OPERATOR_UNIT} */
    static WorkflowDefinition operatorUnit() {
        return parse("scenario-operator.pmwf", OPERATOR_UNIT);
    }

    /**
     * The fixture consult unit: a plan whose only state is a task state of the role {@code author} that declares the
     * consultation of the role {@code reviewer}, with the two terminals.
     */
    static final String CONSULT_UNIT = """
            ---
            name: scenario.ask
            description: A unit written for the tests of pm-workflow.
            type: workflow
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow scenario.ask version 1 format 1
            scope plan
            start execute.review

            state execute.review
                job llm change role author
                consult role reviewer
                    approved -> completed
                    rejected -> handed_back
                    lost -> handed_back

            state completed terminal merged success

            state handed_back terminal handed_back failure
            """;

    /** @return the fixture consult unit {@link #CONSULT_UNIT} */
    static WorkflowDefinition consultUnit() {
        return parse("scenario-ask.pmwf", CONSULT_UNIT);
    }

    /**
     * The fixture return evaluation of a task: {@code submitted} evaluates to the success outcome {@code approved},
     * {@code infeasible} to {@code rejected}, and {@code lost} to {@code lost}. A task that asked is not evaluated:
     * the question of an asking task state arrives with the task protocol.
     *
     * @param taskOutcome the closed outcome of a task
     * @return the outcome the task state takes
     * @throws IllegalArgumentException if the task outcome is {@code asked} or not closed
     */
    static String evaluate(String taskOutcome) {
        return switch (taskOutcome) {
            case "submitted" -> EvaluateOutcome.APPROVED.wireName();
            case "infeasible" -> EvaluateOutcome.REJECTED.wireName();
            case "lost" -> "lost";
            case "asked" -> throw new IllegalArgumentException(
                    "the fixture return evaluation does not evaluate an asked task; asking task states arrive with "
                            + "task-queue-and-protocol");
            default -> throw new IllegalArgumentException("'%s' is no outcome of a task".formatted(taskOutcome));
        };
    }

    /** @return the registry of the primitives the fixture unit names */
    PrimitiveRegistry registry() {
        return new PrimitiveRegistry(List.of(
                new Fixed<>("scenario.prepare", StepOutcome.DONE, AwaitedEvent.NONE),
                new Fixed<>("scenario.build", FateOutcome.SUCCEEDED, AwaitedEvent.JOB_SETTLED),
                new Fixed<>("scenario.evaluate", EvaluateOutcome.APPROVED, AwaitedEvent.NONE),
                note));
    }

    /** @return the default entity kinds plus {@link #CHANGE_KIND}, which needs no entity unit */
    static EntityKindRegistry entityKinds() {
        return EntityKindRegistry.defaults()
                .with(new EntityKind(CHANGE_KIND, null, "scenario.evaluate"));
    }

    /**
     * Assembles the engine of a unit over the fixture primitives and this instance's ports; the engine verifies the
     * unit first.
     *
     * @param unit the top-level unit
     * @return the engine
     */
    WorkflowEngine engine(WorkflowDefinition unit) {
        consultRoles = consultRoles(unit);
        var registry = registry();
        var validator = new WorkflowValidator(registry, List.of(), entityKinds(), QuestionClassRegistry.defaults(),
                SchemaRegistry.defaults(), WorkflowCatalog.of());
        var ports = WorkflowEngine.Ports.builder().jobs(jobStarter).tasks(queueTasks).questions(questionReader)
                .clock(clock).ids(ids).build();
        return new WorkflowEngine(unit, WorkflowCatalog.of(), validator, registry, new ScenarioParameterBinder(), ports);
    }

    /**
     * @param unit a unit of a replay
     * @return the roles its task states declare with {@code consult role}, in source order and without duplicates
     */
    private static List<String> consultRoles(WorkflowDefinition unit) {
        return unit.states().values().stream()
                .map(StateNode::behavior)
                .filter(behavior -> behavior instanceof StateBehavior.ModelJob)
                .map(behavior -> (StateBehavior.ModelJob) behavior)
                .flatMap(job -> job.consultRoles().stream())
                .distinct()
                .toList();
    }

    /** The binder of the fixture primitives: no parameters, but an operator link's {@code note} for {@code scenario.note}. */
    private static final class ScenarioParameterBinder implements WorkflowEngine.ParameterBinder {

        @Override
        public Record bind(Primitive<?, ?> primitive, WorkflowStatus status) {
            return new NoParams();
        }

        @Override
        public Record bind(Primitive<?, ?> primitive, WorkflowStatus status, Map<String, String> parameters) {
            if ("scenario.note".equals(primitive.id())) {
                if (!parameters.containsKey("note")) {
                    throw new IllegalArgumentException("the link of 'scenario.note' takes its free parameter 'note'");
                }
                return new NoteParams(parameters.get("note"));
            }
            return bind(primitive, status);
        }
    }

    /**
     * Creates the journal scope of a scope in a directory, with the directories its journal and status store need.
     *
     * @param directory the directory the stores of the replay live in
     * @param type      the scope type
     * @param scopeId   the scope id, {@code null} for the workspace
     * @return the journal scope
     * @throws IllegalArgumentException if the type is the lesson store
     * @throws UncheckedIOException     if a directory cannot be created
     */
    static JournalScope scope(Path directory, JournalScopeType type, String scopeId) {
        var scope = switch (type) {
            case PLAN -> JournalScope.plan(directory, PROJECT, scopeId);
            case EPIC -> JournalScope.epic(directory, PROJECT, scopeId);
            case WORKSPACE -> JournalScope.workspace(directory, PROJECT);
            case MACHINE -> JournalScope.machine(directory);
            case LESSONS -> throw new IllegalArgumentException("a scenario does not start the lesson store");
        };
        try {
            Files.createDirectories(scope.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return scope;
    }

    /**
     * @param type    the scope type a scenario starts
     * @param scopeId the scope id, {@code null} for the workspace and the machine
     * @return the scope a queue task of that scope carries
     * @throws IllegalArgumentException if the type is the lesson store
     */
    static QueueTaskRecord.Scope taskScope(JournalScopeType type, String scopeId) {
        return switch (type) {
            case PLAN -> new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, scopeId);
            case EPIC -> new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.EPIC, scopeId);
            case WORKSPACE -> new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.WORKSPACE, null);
            case MACHINE -> new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.MACHINE, null);
            case LESSONS -> throw new IllegalArgumentException("a scenario does not start the lesson store");
        };
    }

    /**
     * Opens a transaction of a scope at the clock's current instant, under a lock that holds every key: the replay is
     * the only writer of its scope.
     *
     * @param scope the scope
     * @return the open transaction
     */
    ScopeTransaction transaction(JournalScope scope) {
        return ScopeTransaction.open(new HoldingEverything(), scope, event -> {
            // a status write owes no audit record
        }, Clock.fixed(clock.now(), ZoneOffset.UTC));
    }

    /** The empty parameter record of every fixture primitive. */
    record NoParams() {
    }

    /** The outcomes of {@code scenario.prepare}. */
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

    /** The fates of a job record as {@link EngineEvent.JobSettled} states them: the outcomes of {@code scenario.build}. */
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

    /** The outcomes of the return evaluation {@code scenario.evaluate} of {@link #CHANGE_KIND}. */
    enum EvaluateOutcome implements PrimitiveOutcome {
        APPROVED("approved", OutcomeClass.SUCCESS), REJECTED("rejected", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        EvaluateOutcome(String wireName, OutcomeClass outcomeClass) {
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

    /**
     * A primitive that returns one fixed outcome on every call.
     *
     * @param <R> the outcome enum
     */
    static final class Fixed<R extends Enum<R> & PrimitiveOutcome> implements Primitive<NoParams, R> {

        private final String id;
        private final R outcome;
        private final AwaitedEvent awaitedEvent;

        Fixed(String id, R outcome, AwaitedEvent awaitedEvent) {
            this.id = id;
            this.outcome = outcome;
            this.awaitedEvent = awaitedEvent;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Class<NoParams> parameterType() {
            return NoParams.class;
        }

        @Override
        public Class<R> outcomeType() {
            return outcome.getDeclaringClass();
        }

        @Override
        public PrimitiveResult<R> execute(WorkflowExecutionContext context, NoParams parameters) {
            return new PrimitiveResult<>(outcome, Map.of(), null);
        }

        @Override
        public AwaitedEvent awaitedEvent() {
            return awaitedEvent;
        }
    }

    /** The parameters of {@code scenario.note}: the free parameter an operator link declares. */
    record NoteParams(@FreeParam(minLength = 1, maxLength = 80) String note) {
    }

    /** The primitive {@code scenario.note} of the fixture operator unit: records its note, always {@code done}. */
    static final class Note implements Primitive<NoteParams, StepOutcome> {

        private final List<String> notes = new ArrayList<>();

        /** @return the notes the operator links submitted, in order */
        List<String> notes() {
            return List.copyOf(notes);
        }

        @Override
        public String id() {
            return "scenario.note";
        }

        @Override
        public Class<NoteParams> parameterType() {
            return NoteParams.class;
        }

        @Override
        public Class<StepOutcome> outcomeType() {
            return StepOutcome.class;
        }

        @Override
        public PrimitiveResult<StepOutcome> execute(WorkflowExecutionContext context, NoteParams parameters) {
            notes.add(parameters.note());
            return new PrimitiveResult<>(StepOutcome.DONE, Map.of(), null);
        }

        @Override
        public AwaitedEvent awaitedEvent() {
            return AwaitedEvent.NONE;
        }
    }

    /** A clock the replay moves by {@link ScenarioFixtures#STEP} per step. */
    static final class ManualClock implements WorkflowClock {

        private Instant now;

        ManualClock(Instant start) {
            now = start;
        }

        /** Moves the clock by one {@link ScenarioFixtures#STEP}. */
        void tick() {
            now = now.plus(STEP);
        }

        /** Moves the clock to the given instant, never back. */
        void advanceTo(Instant instant) {
            if (instant.isAfter(now)) {
                now = instant;
            }
        }

        @Override
        public Instant now() {
            return now;
        }
    }

    /**
     * The queue task port of a replay: it writes the real record of the task the engine creates into the replay's queue
     * and hands out {@code qt-} and 16 hex digits from a counter, so two replays write the same bytes. The record's class
     * is the class the replay gives the requested role.
     */
    static final class QueueTasks implements QueueTaskCreator {

        private final QueueStore queue;
        private final WorkflowClock clock;
        private final Function<String, RoleClass> roleClasses;
        private final List<CreateRequest> requests = new ArrayList<>();
        private QueueTaskRecord.Scope scope = new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, "scenario");
        private long sequence;

        QueueTasks(QueueStore queue, WorkflowClock clock, Function<String, RoleClass> roleClasses) {
            this.queue = Objects.requireNonNull(queue, "queue");
            this.clock = Objects.requireNonNull(clock, "clock");
            this.roleClasses = Objects.requireNonNull(roleClasses, "roleClasses");
            this.sequence = seedSequence(queue.records());
        }

        /**
         * @param records the queue's records
         * @return the greatest {@code qt-} id of the work records, compared unsigned so a seeded id whose high bit is
         *         set is not read as negative, or {@code 0} when there is none
         */
        static long seedSequence(List<QueueTaskRecord> records) {
            return records.stream()
                    .filter(entry -> entry.kind() == QueueTaskRecord.Kind.WORK)
                    .mapToLong(entry -> Long.parseUnsignedLong(entry.queueTaskId().substring("qt-".length()), 16))
                    .reduce(0L, (left, right) -> Long.compareUnsigned(left, right) >= 0 ? left : right);
        }

        /**
         * @param value the scope the replay started; the records of its tasks carry it
         */
        void scope(QueueTaskRecord.Scope value) {
            scope = Objects.requireNonNull(value, "scope");
        }

        /** @return the requests the engine sent, in order */
        List<CreateRequest> requests() {
            return List.copyOf(requests);
        }

        @Override
        public Created create(CreateRequest request) {
            Objects.requireNonNull(request, "request");
            var queueTaskId = nextFreeTaskId();
            requests.add(request);
            queue.create(QueueTaskRecord.builder()
                    .queueTaskId(queueTaskId)
                    .kind(QueueTaskRecord.Kind.WORK)
                    .role(request.role())
                    .taskClass(taskClass(request.role()))
                    .scope(scope)
                    .entity(request.entityKey())
                    .stateId(request.stateId())
                    .formDowngraded(false)
                    .status(QueueTaskRecord.Status.QUEUED)
                    .continuation(null)
                    .lease(null)
                    .attempts(List.of())
                    .signals(List.of())
                    .consultations(List.of())
                    .consultationOf(null)
                    .outcome(null)
                    .reason(null)
                    .questionId(null)
                    .createdAt(clock.now())
                    .closedAt(null)
                    .build());
            return new Created(queueTaskId);
        }

        /**
         * @return the next {@code qt-} id the queue does not hold; a seed at the top of the unsigned range wraps to
         *         zero, and an id the queue already holds is skipped
         */
        private String nextFreeTaskId() {
            String candidate;
            do {
                candidate = "qt-%016x".formatted(++sequence);
            } while (queue.read(candidate).isPresent());
            return candidate;
        }

        private QueueTaskRecord.TaskClass taskClass(String role) {
            return switch (roleClasses.apply(role)) {
                case WRITER -> QueueTaskRecord.TaskClass.WRITER;
                case READ_ONLY -> QueueTaskRecord.TaskClass.READ_ONLY;
                case ZERO_TOOL -> QueueTaskRecord.TaskClass.ZERO_TOOL;
            };
        }
    }

    /** A question reader that reports the resolution the replay set for a question, and every other one open. */
    static final class ScriptedQuestionRecordReader implements QuestionRecordReader {

        private final Map<String, String> resolutions = new HashMap<>();

        /**
         * @param questionId the question
         * @param outcome    the outcome it is resolved with from now on
         */
        void resolve(String questionId, String outcome) {
            resolutions.put(questionId, outcome);
        }

        @Override
        public QuestionRead read(ReadRequest request) {
            var outcome = resolutions.get(request.questionId());
            return outcome == null ? new QuestionRead.Open() : new QuestionRead.Resolved(outcome);
        }
    }

    /**
     * A lock manager for the replay's queue and fence store: it takes no lock of the operating system and answers
     * {@link LockTransaction#holds(LockKey)} for the keys a transaction acquired until it closes.
     * <p>
     * It repeats {@code de.planmarshall.workflow.task.TestLocks} on purpose: that double is package-private in the test
     * tree of {@code workflow.task}, so this package cannot reach it, and making it public would open the task tests'
     * fixture to every package of the module; the scenario package keeps its own fixtures (ADR
     * {@code workflow-scenario/006}).
     */
    static final class Locks implements LockManager {

        @Override
        public LockTransaction openTransaction() {
            return new LockTransaction() {

                private final Set<LockKey> own = new HashSet<>();

                @Override
                public void acquire(LockKey key) {
                    own.add(key);
                }

                @Override
                public boolean holds(LockKey key) {
                    return own.contains(key);
                }

                @Override
                public void close() {
                    own.clear();
                }
            };
        }
    }

    /** A lock transaction that holds every key: a replay is the only writer of its scope. */
    private static final class HoldingEverything implements LockTransaction {

        @Override
        public void acquire(LockKey key) {
            // every key is held already
        }

        @Override
        public boolean holds(LockKey key) {
            return true;
        }

        @Override
        public void close() {
            // nothing to release
        }
    }
}
