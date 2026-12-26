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
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.validation.OutlineValidator;
import de.planmarshall.core.spi.validation.TaskDerivation;
import de.planmarshall.core.store.AuditCodec;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.IntentAcceptance;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Assumption;
import de.planmarshall.core.store.IntentRecord.AssumptionStatus;
import de.planmarshall.core.store.IntentRecord.Constraint;
import de.planmarshall.core.store.IntentRecord.ConstraintSource;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.Decision;
import de.planmarshall.core.store.IntentRecord.NonGoal;
import de.planmarshall.core.store.IntentRecord.SourceClaim;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.IntentStore;
import de.planmarshall.core.store.IntentStoreFile;
import de.planmarshall.core.store.IntentSubmission;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.ChangeType;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
import de.planmarshall.core.store.OutlineRecord.Profile;
import de.planmarshall.core.store.OutlineRecord.Verification;
import de.planmarshall.core.store.OutlineStore;
import de.planmarshall.core.store.OutlineStoreFile;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.engine.ReplanActions.Judgment;
import de.planmarshall.workflow.engine.ReplanActions.NewTask;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanPorts.GapPort;
import de.planmarshall.workflow.engine.ReplanPorts.InstanceVersionPort;
import de.planmarshall.workflow.plan.UnitReference;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * A plan scope in a temporary directory for the tests of re-planning (PM-WF-17): its status, outline, intent record
 * and plan tasks as the planning phases left them, written through the stores, and the values the tests hand in.
 * Every double is an EasyMock mock; the stores are the real ones. The class is public for the tests of the chat on a
 * plan, which apply a revision through the same stores.
 */
public final class ReplanFixtures {

    // The fixture clock: the instant of every transaction of a test, so persisted starts and deadlines are exact.
    public static final Instant AT = Instant.parse("2026-12-22T09:00:00Z");

    public static final String PROJECT = "project-replan";

    public static final String PLAN = "plan-replan";

    // The phase values and state ids are the contract of the state catalogue.
    public static final String EXECUTE = "phase-5-execute";

    public static final String FINALIZE = "phase-6-finalize";

    // The fixture path of the unit text, written for the tests and never copied from the product.
    public static final String UNIT_FIXTURE = "unit-fixtures/defaults/replan.pmwf";

    private final JournalScope scope;

    private final Path base;

    public ReplanFixtures(Path base) {
        this.base = base;
        this.scope = JournalScope.plan(base, PROJECT, PLAN);
        try {
            Files.createDirectories(scope.journalFile().getParent());
            Files.createDirectories(scope.resolve(PlanTaskWriter.TASKS_DIRECTORY));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        committed(transaction -> {
            new WorkflowStatusStore(scope).write(transaction, WorkflowStatus.builder().scopeType(JournalScopeType.PLAN)
                    .scopeId(PLAN).phase(EXECUTE).state("execute.replan").callStack(List.of())
                    .policyCounters(Map.of()).waiverRequests(List.of()).retryCounters(RetryCounters.empty())
                    .activeJobs(Map.of()).activeTasks(Map.of()).createdAt(AT).phaseEnteredAt(AT).updatedAt(AT)
                    .retained(Map.of()).build());
            new OutlineStoreFile(scope).accept(transaction, new OutlineStore.Revision(1, AT, "TASK-001", outline()));
            assertInstanceOf(IntentAcceptance.Accepted.class, new IntentStoreFile(scope).accept(transaction,
                    IntentSubmission.REFINE, new IntentStore.Revision(1, AT, "TASK-001", intent()), context()),
                    "the fixture intent record is accepted");
            PlanTaskWriter.writeBatch(transaction, List.of(), tasks());
            return null;
        });
    }

    public JournalScope scope() {
        return scope;
    }

    /** Runs one transaction of the plan's scope and commits it, as one locked call of the runtime does. */
    public <T> T committed(Function<ScopeTransaction, T> work) {
        return committed(AT, work);
    }

    public <T> T committed(Instant at, Function<ScopeTransaction, T> work) {
        var transaction = open(at);
        var result = work.apply(transaction);
        // Every transition of the engine writes the status, so a transaction that decided to change nothing else
        // still has its target, as it has in the engine.
        var store = new WorkflowStatusStore(scope);
        store.read(transaction).ifPresent(_ -> store.update(transaction, status -> status));
        transaction.commit();
        return result;
    }

    /** Opens a transaction the test leaves uncommitted, to show what a refusal staged. */
    public ScopeTransaction open(Instant at) {
        return ScopeTransaction.open(LockDoubles.holdingEverything(), scope, event -> {
            // no audit record is owed by a status write
        }, Clock.fixed(at, ZoneOffset.UTC));
    }

    public WorkflowStatus status() {
        return new WorkflowStatusStore(scope).read().orElseThrow();
    }

    public void update(UnaryOperator<WorkflowStatus> change) {
        committed(transaction -> new WorkflowStatusStore(scope).update(transaction, change));
    }

    public OutlineStore outlineStore() {
        return new OutlineStoreFile(scope).snapshot().orElseThrow();
    }

    public IntentStore intentStore() {
        return new IntentStoreFile(scope).snapshot().orElseThrow();
    }

    public List<PlanTaskRecord> storedTasks() {
        var stored = new ArrayList<PlanTaskRecord>();
        for (var number = 1; number < 20; number++) {
            var file = scope.resolve(PlanTaskWriter.storePath("TASK-%03d".formatted(number)));
            StoreSnapshot.read(file).content().ifPresent(document -> stored.add(PlanTaskCodec.read(file, document)));
        }
        return stored;
    }

    public PlanTaskRecord storedTask(String taskId) {
        return storedTasks().stream().filter(task -> task.taskId().equals(taskId)).findFirst().orElseThrow();
    }

    public Optional<String> file(String storePath) {
        return StoreSnapshot.read(scope.resolve(storePath)).content()
                .map(document -> new String(document, StandardCharsets.UTF_8));
    }

    public IntentAcceptance.Context context() {
        return new IntentAcceptance.Context(PLAN, questionId -> Optional.empty(), null, base);
    }

    /** Raises a pending trigger in the status, as a checkpoint leaves it for the unit. */
    public ReplanTrigger pending(ReplanTrigger.Kind kind) {
        var trigger = CoreGenerators.replanTriggers().next(kind);
        update(status -> status.withReplanPending(trigger));
        return trigger;
    }

    /** Raises a pending trigger {@code infeasible} whose evidence is the named tasks, as the envelope return gives it. */
    public ReplanTrigger pendingInfeasible(String... taskIds) {
        var trigger = CoreGenerators.replanTriggers().next(ReplanTrigger.Kind.INFEASIBLE).toBuilder()
                .evidenceKey(String.join(",", taskIds)).build();
        update(status -> status.withReplanPending(trigger));
        return trigger;
    }

    /** The settled infeasible tasks, as a caller of the envelope return, the exit barrier and the triggers reads them. */
    public Set<String> settledInfeasible() {
        return status().infeasibleAnswers().settled(storedTasks(), outlineStore());
    }

    /** Makes every dependency of a stored plan task an edge the task owns, as a task of a revision carries them. */
    public void ownsItsDependencies(String taskId) {
        var task = storedTask(taskId).toBuilder().derivationDependsOn(List.of()).build();
        committed(transaction -> {
            transaction.replace(PlanTaskWriter.storePath(taskId), PlanTaskCodec.write(task));
            return null;
        });
    }

    /** Adds a dependency the stored plan task owns: one the derivation did not write and does not repair. */
    public void ownsADependencyOn(String taskId, String dependency) {
        var stored = storedTask(taskId);
        var dependsOn = new ArrayList<>(stored.dependsOn());
        dependsOn.add(dependency);
        var task = stored.toBuilder().dependsOn(dependsOn).build();
        committed(transaction -> {
            transaction.replace(PlanTaskWriter.storePath(taskId), PlanTaskCodec.write(task));
            return null;
        });
    }

    /** An amendment whose fields differ from the deliverable as it stands: it carries another intent gloss. */
    public static RevisedDeliverable amended(OutlineRecord outline, int number) {
        var known = outline.deliverable(number).orElseThrow();
        var fields = Deliverable.builder().number(known.number()).title(known.title()).intentGloss(text(5, 60))
                .changeType(known.changeType()).executionMode(known.executionMode()).domain(known.domain())
                .module(known.module()).depends(known.depends()).designNotes(known.designNotes())
                .profiles(known.profiles()).affectedFiles(known.affectedFiles())
                .changePerFile(known.changePerFile()).verification(known.verification())
                .satisfies(known.satisfies()).build();
        return new RevisedDeliverable(number, ReplanRecord.Change.AMENDED, known.title(), fields);
    }

    /** Sets a stored plan task infeasible by its worker, as an ended envelope leaves it. */
    public void infeasible(String taskId) {
        var task = storedTask(taskId).infeasible(PlanTaskRecord.Disposition.builder()
                .by(PlanTaskRecord.DispositionBy.WORKER).reason(text(5, 40)).recordedAt(AT).build());
        committed(transaction -> {
            transaction.replace(PlanTaskWriter.storePath(taskId), PlanTaskCodec.write(task));
            return null;
        });
    }

    /** The status of a plan in a phase and a state, with nothing recorded. */
    public static WorkflowStatus status(String phase, String state) {
        return EngineFixtures.planStatus(phase, state);
    }

    /** The queued revision of a chat on this plan, as the operator's accept writes it. */
    public static QueuedRevision queued() {
        return QueuedRevision.builder().chatId("chat-" + text(4, 10)).turnId("turn-" + text(4, 10))
                .subject(new QueuedRevision.Subject(QueuedRevision.SubjectKind.PLAN, PLAN))
                .applies(QueuedRevision.Applies.afterTask("TASK-001")).build();
    }

    // --- the plan as the planning phases left it ----------------------------------------------------------------

    /** Three deliverables: 2 depends on 1, 3 stands alone; the criteria AC-1 to AC-3 are satisfied one each. */
    public static OutlineRecord outline() {
        return new OutlineRecord(text(20, 80), text(1, 40),
                List.of(deliverable(1, List.of(), "AC-1"), deliverable(2, List.of(1), "AC-2"),
                        deliverable(3, List.of(), "AC-3")));
    }

    public static Deliverable deliverable(int number, List<Integer> depends, String satisfies) {
        // The path is the fixture's: one file per deliverable, so two deliverables never share a file.
        return new Deliverable(number, "Deliverable " + number + " " + text(3, 20), text(5, 60),
                ChangeType.FEATURE, ExecutionMode.AUTOMATED, CoreGenerators.lowerCaseWords(1, 30).next(),
                CoreGenerators.lowerCaseWords(1, 30).next(), depends, text(1, 60),
                List.of(Profile.IMPLEMENTATION),
                List.of(new AffectedFile("pm-core/src/main/java/Fixture%d.java".formatted(number),
                        FileIntent.WRITE_NEW, null)),
                text(10, 80), List.of(new Verification(text(1, 40), text(5, 60))), List.of(satisfies));
    }

    public static IntentRecord intent() {
        return intent(List.of(criterion("AC-1"), criterion("AC-2"), criterion("AC-3")));
    }

    public static IntentRecord intent(List<Criterion> criteria) {
        return new IntentRecord(CoreGenerators.punctuatedTexts(20, 60).next(),
                CoreGenerators.punctuatedTexts(10, 40).next(), criteria, null, null,
                List.of(new NonGoal("NG-1", CoreGenerators.punctuatedTexts(5, 40).next())),
                List.of(new Constraint("CN-1", CoreGenerators.punctuatedTexts(10, 60).next(),
                        ConstraintSource.OPERATOR, null)),
                List.of(new Decision("DC-1", CoreGenerators.punctuatedTexts(10, 60).next(),
                        List.of(text(2, 20), text(2, 20)), DeciderKind.ROLE, null, null, null)),
                List.of(new Assumption("AN-1", CoreGenerators.punctuatedTexts(5, 40).next(),
                        AssumptionStatus.VERIFIED, false, null)),
                List.of(), List.of(),
                List.of(new SourceClaim(CoreGenerators.punctuatedTexts(10, 60).next(), "goal", null)));
    }

    public static Criterion criterion(String id) {
        // The statement follows the EARS form the intent record checks; its wording is the fixture's.
        return new Criterion(id, "WHEN a plan is revised THE system SHALL keep the criterion %s".formatted(id),
                CriterionKind.NEW, VerifiedBy.TEST);
    }

    /** One task per deliverable; TASK-002 depends on TASK-001 as its deliverable does. */
    public static List<PlanTaskRecord> tasks() {
        return List.of(task("TASK-001", "D1", List.of()), task("TASK-002", "D2", List.of("TASK-001")),
                task("TASK-003", "D3", List.of()));
    }

    public static PlanTaskRecord task(String id, String deliverable, List<String> dependsOn) {
        return PlanTaskRecord.builder().taskId(id).deliverableId(deliverable).title(text(5, 20))
                .profile(PlanTaskRecord.Profile.IMPLEMENTATION).status(PlanTaskRecord.Status.PENDING)
                .dependsOn(dependsOn).derivationDependsOn(dependsOn).skills(List.of("skill://pm/core/SKILL.md"))
                .targetFiles(List.of("module/" + text(4, 10) + ".java"))
                .verification(new PlanTaskRecord.Verification(List.of(text(3, 20)), List.of(text(5, 40)), false))
                .steps(List.of(PlanTaskRecord.Step.builder().stepNumber(1).description(text(5, 20))
                        .status(PlanTaskRecord.StepStatus.PENDING).build()))
                .build();
    }

    // --- what a submit carries ----------------------------------------------------------------------------------

    public static Judgment judgment(String... corrects) {
        return new Judgment(text(10, 80), Generators.integers(0, 100).next(), List.of(corrects));
    }

    public static RevisedDeliverable kept(OutlineRecord outline, int number) {
        var deliverable = outline.deliverable(number).orElseThrow();
        return new RevisedDeliverable(number, ReplanRecord.Change.KEPT,
                deliverable.title(), null);
    }

    public static RevisedDeliverable changed(OutlineRecord outline, int number,
            ReplanRecord.Change change) {
        var deliverable = outline.deliverable(number).orElseThrow();
        return new RevisedDeliverable(number, change, deliverable.title(), change.revises() ? deliverable : null);
    }

    public static NewTask newTask(String key, int deliverable, String... dependsOn) {
        return NewTask.builder().key(key).title(text(5, 20)).deliverable(deliverable)
                .profile(PlanTaskRecord.Profile.IMPLEMENTATION).dependsOn(List.of(dependsOn))
                .steps(List.of(text(5, 20))).skills(List.of("skill://pm/core/SKILL.md"))
                .targetFiles(List.of("module/" + text(4, 10) + ".java"))
                .verification(new PlanTaskRecord.Verification(List.of(text(3, 20)), List.of(text(5, 40)), false)).build();
    }

    public RevisionGuards.Input guards(ReplanActions.Submit submit) {
        return RevisionGuards.Input.builder().outline(outlineStore()).intent(intentStore().current().intentRecord())
                .tasks(storedTasks()).submit(submit).knownDecisions(Set.of("D-0001", "D-0002"))
                .validator(wiredValidator()).at(AT).build();
    }

    /**
     * The validator with the derivation dry-run wired, as the assembly hands it in: every profile resolves the
     * fixture skill and every path derives one verification command. A revision is refused without the dry-run.
     */
    public static OutlineValidator wiredValidator() {
        TaskDerivation.SkillResolution skills = createNiceMock(TaskDerivation.SkillResolution.class);
        expect(skills.resolve(anyObject(), anyObject())).andStubReturn(List.of("skill://pm/core/SKILL.md"));
        VerificationDerivation verification = createNiceMock(VerificationDerivation.class);
        // The command is the fixture's: the dry-run only asks that a path derives one.
        expect(verification.derive(anyObject()))
                .andStubReturn(new VerificationDerivation.Derived(List.of("verify fixture")));
        replay(skills, verification);
        return new OutlineValidator(TaskDerivation.MethodVariant.TESTS_AFTER, skills, verification);
    }

    // --- the unit and its declarations --------------------------------------------------------------------------

    public static String unitText() {
        try (var in = ReplanFixtures.class.getClassLoader().getResourceAsStream(UNIT_FIXTURE)) {
            return new String(Objects.requireNonNull(in, UNIT_FIXTURE).readAllBytes(),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String digest(String text) {
        return AuditCodec.sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }

    public static UnitReference bound(String text) {
        return UnitReference.builder().unit("replan").file("replan.pmwf").digest(digest(text))
                .origin(UnitOrigin.PROJECT).build();
    }

    public static WorkflowDefinition parse(String text) {
        return assertInstanceOf(ParseResult.Parsed.class,
                WorkflowParser.parse("replan.pmwf", text, UnitOrigin.PROJECT), "the unit text follows the grammar")
                .definition();
    }

    public static ReplanDeclarations declarations() {
        return declarations(unitText());
    }

    public static ReplanDeclarations declarations(String text) {
        return assertInstanceOf(ReplanDeclarations.Read.class, ReplanDeclarations.of(parse(text), digest(text)),
                "the unit declares values within its bounds").declarations();
    }

    // --- ports ---------------------------------------------------------------------------------------------------

    /** Strict mocks of every port: a call the test did not expect fails it. */
    public static ReplanPorts strictPorts() {
        return ReplanPorts.builder().decisionLog(createMock(DecisionLogPort.class))
                .amendments(createMock(AmendmentPort.class)).declaredFootprint(createMock(DeclaredFootprintPort.class))
                .gaps(createMock(GapPort.class)).instanceVersions(createMock(InstanceVersionPort.class))
                .waitRows(createMock(PrerequisiteWaitRowPort.class)).reports(createMock(ReportSink.class)).build();
    }

    /** Replayed strict mocks of every port, for a path that calls none of them. */
    public static ReplanPorts strictPortsReplayed() {
        var ports = strictPorts();
        replay(mocks(ports));
        return ports;
    }

    /**
     * Replayed nice mocks of every port, for a test that asserts the stores and not the port calls: the footprint is
     * re-derived without a refusal and the composed instance version is {@code 2}.
     */
    public static ReplanPorts nicePorts() {
        DeclaredFootprintPort footprint = createNiceMock(DeclaredFootprintPort.class);
        expect(footprint.check(anyObject())).andStubReturn(Optional.empty());
        expect(footprint.rederive(anyObject(), anyObject())).andStubReturn(Optional.empty());
        InstanceVersionPort versions = createNiceMock(InstanceVersionPort.class);
        expect(versions.compose(anyObject(), anyObject())).andStubReturn(2);
        var ports = ReplanPorts.builder().decisionLog(createNiceMock(DecisionLogPort.class))
                .amendments(createNiceMock(AmendmentPort.class)).declaredFootprint(footprint)
                .gaps(createNiceMock(GapPort.class)).instanceVersions(versions)
                .waitRows(createNiceMock(PrerequisiteWaitRowPort.class)).reports(createNiceMock(ReportSink.class))
                .build();
        replay(mocks(ports));
        return ports;
    }

    /** The nice ports with the production writer of the gaps, for a test that asserts the stored gap records. */
    public static ReplanPorts portsWritingGaps() {
        var nice = nicePorts();
        return ReplanPorts.builder().decisionLog(nice.decisionLog()).amendments(nice.amendments())
                .declaredFootprint(nice.declaredFootprint()).gaps(new StatusGapPort())
                .instanceVersions(nice.instanceVersions()).waitRows(nice.waitRows()).reports(nice.reports()).build();
    }

    public static Object[] mocks(ReplanPorts ports) {
        return Arrays.stream(ReplanPorts.class.getRecordComponents()).map(component -> {
            try {
                return component.getAccessor().invoke(ports);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("the port %s cannot be read".formatted(component.getName()), e);
            }
        }).toArray();
    }

    private static String text(int min, int max) {
        return Generators.letterStrings(min, max).next();
    }
}
