/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.domain.SkillLoadingAxis;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.VerificationDerivation.Derived;
import de.planmarshall.core.spi.VerificationDerivation.Refused;
import de.planmarshall.core.spi.validation.TaskDerivation.Failed;
import de.planmarshall.core.spi.validation.TaskDerivation.LoopBack;
import de.planmarshall.core.spi.validation.TaskDerivation.MethodVariant;
import de.planmarshall.core.spi.validation.TaskDerivation.PreconditionUnmet;
import de.planmarshall.core.spi.validation.TaskDerivation.Result;
import de.planmarshall.core.spi.validation.TaskDerivation.SkillResolution;
import de.planmarshall.core.store.InfeasibleAnswers;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.ChangeType;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
import de.planmarshall.core.store.OutlineRecord.Profile;
import de.planmarshall.core.store.OutlineRecord.Verification;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.RecordingLockManager;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The task derivation ({@link TaskDerivation}): the profile-to-task mapping in the bound method variant, the
 * verbatim {@code intent_gloss}, the predecessor chain and cross-deliverable edges, the verification skill and
 * command rules, the build-map precondition, the non-idempotent batch and the additive loop-back derivation with the
 * refused graph and the dropped deliverable, and the derivation dry-run in {@link OutlineValidator}.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("Task derivation and dry-run")
class TaskDerivationTest {

    @TempDir
    Path base;

    private RecordingLockManager locks;
    private AuditSink audit;
    private JournalScope scope;
    private Clock clock;

    private SkillResolution skills;

    private static SkillResolution skillsMock() {
        SkillResolution mock = createMock(SkillResolution.class);
        expect(mock.resolve(EasyMock.anyString(), EasyMock.<Profile>anyObject()))
                .andReturn(List.of("skill://pm/core/SKILL.md", "skill://java-core/implementation/SKILL.md"))
                .anyTimes();
        replay(mock);
        return mock;
    }

    @BeforeEach
    void setUp() throws IOException {
        ValidationFixtures.reseed();
        locks = new RecordingLockManager();
        audit = createNiceMock(AuditSink.class);
        skills = skillsMock();
        clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);
        scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(2, 10).next(),
                "plan-" + CoreGenerators.lowerCaseWords(2, 10).next());
        Files.createDirectories(scope.journalFile().getParent());
        Files.createDirectories(scope.resolve(PlanTaskWriter.TASKS_DIRECTORY));
    }

    // Contract literals: the build commands the fixtures declare and derive.
    private static final String DECLARED_COMMAND = "mvn -pl pm-core verify";
    private static final String DERIVED_COMMAND = "mvn -pl pm-core test";

    private static Deliverable deliverable(int number, String gloss, List<Integer> depends,
            List<Profile> profiles, List<String> paths, List<String> commands) {
        // A deliverable declares at least one command and criterion pair, which an implementing task requires.
        var declared = commands.isEmpty() ? List.of(DECLARED_COMMAND) : commands;
        return deliverableWith(number, gloss, depends, profiles, paths,
                declared.stream().map(command -> new Verification(command, "the checks are green")).toList());
    }

    private static Deliverable deliverableWith(int number, String gloss, List<Integer> depends,
            List<Profile> profiles, List<String> paths, List<Verification> verification) {
        var files = paths.stream().map(path -> new AffectedFile(path, FileIntent.WRITE_REPLACE, null)).toList();
        return Deliverable.builder()
                .number(number)
                .title("Deliverable " + number)
                .intentGloss(gloss)
                .changeType(ChangeType.FEATURE)
                .executionMode(ExecutionMode.AUTOMATED)
                .domain("java-core")
                .module("pm-core")
                .depends(depends)
                .profiles(profiles)
                .affectedFiles(files)
                .changePerFile("Changes the behaviour the deliverable describes")
                .verification(verification)
                .satisfies(List.of("AC-1"))
                .build();
    }

    private static OutlineRecord outline(Deliverable... deliverables) {
        return new OutlineRecord("A solution summary long enough for the outline rule", null,
                List.of(deliverables));
    }

    /** A loop-back whose re-entry at the outline named the given infeasible tasks. */
    private LoopBack loopBack(OutlineRecord revised, String... named) {
        return new LoopBack(revised, new InfeasibleAnswers(Set.of(), Set.of(named)), clock.instant());
    }

    private static VerificationDerivation port(String... commands) {
        VerificationDerivation mock = createMock(VerificationDerivation.class);
        expect(mock.derive(EasyMock.anyObject())).andReturn(new Derived(List.of(commands)))
                .anyTimes();
        replay(mock);
        return mock;
    }

    private List<PlanTaskRecord> derive(Deliverable... deliverables) {
        var outcome = TaskDerivation.derive(outline(deliverables), MethodVariant.TEST_FIRST, skills,
                port("mvn -pl pm-core test"));
        return assertInstanceOf(TaskDerivation.Applied.class, outcome, "The outline should derive").tasks();
    }

    private static PlanTaskRecord task(List<PlanTaskRecord> tasks, String id) {
        return tasks.stream().filter(task -> task.taskId().equals(id)).findFirst().orElseThrow();
    }

    private static PlanTaskRecord withDependencies(PlanTaskRecord task, List<String> dependsOn,
            List<String> derivationDependsOn) {
        return PlanTaskRecord.builder()
                .taskId(task.taskId())
                .deliverableId(task.deliverableId())
                .title(task.title())
                .profile(task.profile())
                .status(task.status())
                .dependsOn(dependsOn)
                .derivationDependsOn(derivationDependsOn)
                .disposition(task.disposition())
                .costSize(task.costSize())
                .predictedCostTokens(task.predictedCostTokens())
                .predictedCostBasis(task.predictedCostBasis())
                .envelopeId(task.envelopeId())
                .skills(task.skills())
                .targetFiles(task.targetFiles())
                .verification(task.verification())
                .steps(task.steps())
                .build();
    }

    @Nested
    @DisplayName("the pure derivation")
    class Pure {

        @Test
        @DisplayName("orders the tasks by the bound method variant and chains and links them")
        void orderWithinAndAcrossDeliverables() {
            var one = deliverable(1, "The first gloss sentence", List.of(),
                    List.of(Profile.IMPLEMENTATION, Profile.MODULE_TESTING, Profile.VERIFICATION),
                    List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The second gloss sentence", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());

            var first = derive(one, two);
            var after = TaskDerivation.derive(outline(one, two), MethodVariant.TESTS_AFTER, skills,
                    port("mvn -pl pm-core test"));

            var afterTasks = assertInstanceOf(TaskDerivation.Applied.class, after, "The outline should derive")
                    .tasks();
            assertAll("The method order",
                    () -> assertEquals(List.of(PlanTaskRecord.Profile.MODULE_TESTING,
                                    PlanTaskRecord.Profile.IMPLEMENTATION, PlanTaskRecord.Profile.VERIFICATION,
                                    PlanTaskRecord.Profile.IMPLEMENTATION),
                            first.stream().map(PlanTaskRecord::profile).toList(),
                            "test-first orders testing before implementation"),
                    () -> assertEquals("TASK-001", task(first, "TASK-001").taskId(),
                            "The first task has the first id"),
                    () -> assertEquals(List.of(), task(first, "TASK-001").dependsOn(),
                            "The head task without a prerequisite has no dependency"),
                    () -> assertEquals(List.of("TASK-001"), task(first, "TASK-002").dependsOn(),
                            "The second task depends on its predecessor"),
                    () -> assertEquals(List.of("TASK-002"), task(first, "TASK-003").dependsOn(),
                            "The verification task follows its predecessor"),
                    () -> assertEquals(List.of("TASK-003"), task(first, "TASK-004").dependsOn(),
                            "The head depends on the prerequisite's tail"),
                    () -> assertEquals(List.of(PlanTaskRecord.Profile.IMPLEMENTATION,
                                    PlanTaskRecord.Profile.MODULE_TESTING, PlanTaskRecord.Profile.VERIFICATION,
                                    PlanTaskRecord.Profile.IMPLEMENTATION),
                            afterTasks.stream().map(PlanTaskRecord::profile).toList(),
                            "tests-after orders implementation before module testing"));
        }

        @Test
        @DisplayName("copies the intent gloss verbatim and gives verification the core skill alone")
        void glossSkillsAndCommands() {
            var gloss = "Copies this sentence verbatim into the tasks";
            var one = deliverable(1, gloss, List.of(),
                    List.of(Profile.IMPLEMENTATION, Profile.VERIFICATION),
                    List.of("pm-core/src/main/java/A.java"), List.of("mvn verify"));
            VerificationDerivation mock = createMock(VerificationDerivation.class);
            expect(mock.derive(List.of("pm-core/src/main/java/A.java")))
                    .andReturn(new Derived(List.of("mvn -pl pm-core test"))).times(2);
            replay(mock);

            var tasks = assertInstanceOf(TaskDerivation.Applied.class,
                    TaskDerivation.derive(outline(one), MethodVariant.TEST_FIRST, skills, mock),
                    "The outline should derive").tasks();

            var implementation = task(tasks, "TASK-001");
            var verification = task(tasks, "TASK-002");
            assertAll("The copied values",
                    () -> assertEquals(gloss, implementation.title(), "The title copies the gloss"),
                    () -> assertEquals(gloss, implementation.steps().getFirst().description(),
                            "The step description copies the gloss"),
                    () -> assertEquals(List.of("mvn -pl pm-core test", "mvn verify"),
                            implementation.verification().commands(),
                            "The derived command precedes the declared one"),
                    () -> assertEquals(List.of("mvn -pl pm-core test", "mvn verify"),
                            verification.verification().commands(),
                            "The verification task carries both commands too"),
                    () -> assertEquals(List.of(SkillLoadingAxis.VERIFICATION_SKILL_URI),
                            verification.skills(), "A verification task carries the core skill alone"),
                    () -> assertEquals(List.of("skill://pm/core/SKILL.md",
                                    "skill://java-core/implementation/SKILL.md"),
                            implementation.skills(), "An implementation task carries both tiers"));
        }

        @Test
        @DisplayName("refuses a declared command whose tasks receive none")
        void failsWithoutDerivedCommands() {
            var one = deliverable(1, "The gloss of the failing deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of("mvn verify"));

            var outcome = TaskDerivation.derive(outline(one), MethodVariant.TEST_FIRST, skills, port());

            var failed = assertInstanceOf(Failed.class, outcome, "The derivation should fail");
            assertTrue(failed.reason().contains("verification_commands_missing"),
                    "The failure names the missing verification command");
        }

        @Test
        @DisplayName("fails a deliverable whose paths are all unverified instead of deriving an empty command list")
        void failsWhenEveryPathIsUnverified() {
            var path = "notes/" + CoreGenerators.lowerCaseWords(3, 10).next() + ".txt";
            VerificationDerivation mock = createMock(VerificationDerivation.class);
            expect(mock.derive(List.of(path))).andReturn(new Derived(List.of(), List.of(path)));
            replay(mock);
            var one = deliverableWith(1, "The gloss of the unclaimed deliverable", List.of(),
                    List.of(Profile.VERIFICATION), List.of(path), List.of());

            var outcome = TaskDerivation.derive(outline(one), MethodVariant.TEST_FIRST, skills, mock);

            var failed = assertInstanceOf(Failed.class, outcome, "An all-unclaimed deliverable should fail");
            assertAll("The unverified refusal",
                    () -> assertTrue(failed.reason().startsWith(TaskDerivation.VERIFICATION_PATHS_UNVERIFIED),
                            "The failure names the unverified paths rule"),
                    () -> assertTrue(failed.reason().contains(path), "The failure names the unverified path"));
        }

        @Test
        @DisplayName("flags a deliverable verified in part with the paths the port returned unverified")
        void flagsPartlyClaimedDeliverable() {
            var claimed = "pm-core/src/main/java/" + CoreGenerators.lowerCaseWords(3, 10).next() + ".java";
            var unclaimed = "notes/" + CoreGenerators.lowerCaseWords(3, 10).next() + ".txt";
            VerificationDerivation mock = createMock(VerificationDerivation.class);
            expect(mock.derive(List.of(claimed, unclaimed)))
                    .andReturn(new Derived(List.of("mvn -pl pm-core test"), List.of(unclaimed)));
            expect(mock.derive(List.of("pm-core/src/main/java/B.java")))
                    .andReturn(new Derived(List.of("mvn -pl pm-core test")));
            replay(mock);
            var one = deliverable(1, "The gloss of the partly claimed deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of(claimed, unclaimed), List.of("mvn verify"));
            var two = deliverable(2, "The gloss of the fully claimed deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of("mvn verify"));

            var applied = assertInstanceOf(TaskDerivation.Applied.class,
                    TaskDerivation.derive(outline(one, two), MethodVariant.TEST_FIRST, skills, mock),
                    "A partly claimed deliverable still derives");

            assertAll("The flag",
                    () -> assertEquals(List.of(new TaskDerivation.UnverifiedPaths(1, List.of(unclaimed))),
                            applied.unverified(), "Only the partly claimed deliverable is flagged"),
                    () -> assertEquals(2, applied.tasks().size(), "Both deliverables derive their task"),
                    () -> assertEquals(List.of(claimed, unclaimed), applied.tasks().getFirst().declaredPaths(),
                            "The derivation records the declared paths"),
                    () -> assertEquals(applied.tasks().getFirst().targetFiles(),
                            applied.tasks().getFirst().derivationPaths(),
                            "A derived task derives over its declared paths"));
        }

        @Test
        @DisplayName("refuses an implementing task whose only criterion is blank, as a missing one")
        void refusesTaskWithBlankCriterion() {
            var one = deliverableWith(1, "The gloss of the deliverable with a blank criterion", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"),
                    List.of(new Verification(DECLARED_COMMAND, "     ")));

            var outcome = TaskDerivation.derive(outline(one), MethodVariant.TEST_FIRST, skills,
                    port(DERIVED_COMMAND));

            var failed = assertInstanceOf(Failed.class, outcome, "A blank criterion should be refused");
            assertTrue(failed.reason().startsWith(TaskDerivation.VERIFICATION_CRITERION_MISSING),
                    "The failure names the missing criterion");
        }

        @ParameterizedTest
        @EnumSource(value = Profile.class, names = {"IMPLEMENTATION", "MODULE_TESTING", "INTEGRATION_TESTING"})
        @DisplayName("refuses an implementing or testing task whose deliverable declares no criterion")
        void refusesTaskWithoutCriterion(Profile profile) {
            var one = deliverableWith(1, "The gloss of the deliverable with no criterion", List.of(),
                    List.of(profile), List.of("pm-core/src/main/java/A.java"), List.of());

            var outcome = TaskDerivation.derive(outline(one), MethodVariant.TEST_FIRST, skills,
                    port("mvn -pl pm-core test"));

            var failed = assertInstanceOf(Failed.class, outcome, "A task with no criterion should be refused");
            assertTrue(failed.reason().startsWith(TaskDerivation.VERIFICATION_CRITERION_MISSING),
                    "The failure names the missing criterion");
        }

        @Test
        @DisplayName("accepts a task with a command and a criterion and a verification task with no criterion")
        void acceptsCriterionAndReadOnlyControl() {
            var one = deliverable(1, "The gloss of the deliverable with a criterion", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of("mvn verify"));
            var two = deliverableWith(2, "The gloss of the read-only deliverable", List.of(),
                    List.of(Profile.VERIFICATION), List.of("pm-core/src/main/java/B.java"), List.of());

            var applied = assertInstanceOf(TaskDerivation.Applied.class,
                    TaskDerivation.derive(outline(one, two), MethodVariant.TEST_FIRST, skills,
                            port("mvn -pl pm-core test")), "The matched control derives");

            assertAll("The matched control",
                    () -> assertTrue(applied.unverified().isEmpty(), "A fully claimed outline carries no flag"),
                    () -> assertEquals(List.of("the checks are green"),
                            applied.tasks().getFirst().verification().criteria(),
                            "The implementing task carries its criterion"),
                    () -> assertTrue(applied.tasks().getLast().verification().criteria().isEmpty(),
                            "The verification task needs no criterion"));
        }

        @Test
        @DisplayName("returns build_map_unseeded as precondition_unmet naming build_map")
        void buildMapRefusalIsPreconditionUnmet() {
            VerificationDerivation mock = createMock(VerificationDerivation.class);
            expect(mock.derive(List.of("pm-core/src/main/java/A.java")))
                    .andReturn(new Refused(Refused.BUILD_MAP_UNSEEDED));
            replay(mock);
            var one = deliverable(1, "The gloss of the unseeded build map", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());

            var outcome = TaskDerivation.derive(outline(one), MethodVariant.TEST_FIRST, skills, mock);

            var unmet = assertInstanceOf(PreconditionUnmet.class, outcome, "The refusal is precondition_unmet");
            assertAll("The precondition",
                    () -> assertEquals("build_map", unmet.aspect(), "The aspect is build_map"),
                    () -> assertEquals(Refused.BUILD_MAP_UNSEEDED, unmet.reason(),
                            "The reason is the port's refusal"));
        }

        @Test
        @DisplayName("refuses the task graph derived from a D1 to D2 to D1 outline")
        void refusesCycleAcrossDeliverables() {
            var one = deliverable(1, "The gloss of the first deliverable", List.of(2),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the second deliverable", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());

            var outcome = TaskDerivation.derive(outline(one, two), MethodVariant.TEST_FIRST, skills,
                    port("mvn test"));

            var failed = assertInstanceOf(Failed.class, outcome, "The cyclic outline should fail");
            assertTrue(failed.reason().contains("task_dependency_cycle"),
                    "The refusal names task_dependency_cycle");
        }
    }

    @Nested
    @DisplayName("the dry-run in OutlineValidator")
    class DryRun {

        @Test
        @DisplayName("reports a non-derivable outline as the dry-run violation and accepts a derivable one")
        void dryRunViolationAndControl() {
            var intent = ValidationFixtures.intent(
                    new Criterion("AC-1", "WHEN a plan is refined THE system SHALL write the outline record",
                            CriterionKind.NEW, VerifiedBy.TEST));
            var notDerivable = outline(deliverable(1, "The gloss of the non-derivable outline", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"),
                    List.of("mvn verify")));
            var derivable = outline(deliverable(1, "The gloss of the derivable outline", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of()));
            var refused = new OutlineValidator(MethodVariant.TEST_FIRST, skills, port())
                    .validate(notDerivable, intent);
            var accepted = new OutlineValidator(MethodVariant.TEST_FIRST, skills, port(DERIVED_COMMAND))
                    .validate(derivable, intent);

            assertAll("The dry-run",
                    () -> assertEquals(1, refused.size(), "The non-derivable outline is refused once"),
                    () -> assertEquals(OutlineValidator.RULE_TASK_DERIVATION, refused.getFirst().ruleKey(),
                            "The dry-run carries its own rule id"),
                    () -> assertTrue(refused.getFirst().message().contains("verification_commands_missing"),
                            "The violation names the derivation failure"),
                    () -> assertTrue(accepted.isEmpty(), "The derivable outline is accepted"),
                    () -> assertTrue(new OutlineValidator(MethodVariant.TEST_FIRST, skills, port()).derivationWired(),
                            "The validator with its ports is wired"),
                    () -> assertFalse(new OutlineValidator().derivationWired(),
                            "The validator without ports is not wired"));
        }
    }

    @Nested
    @DisplayName("the write entries")
    class Writes {

        @Test
        @DisplayName("writes nothing at the entry when task files already exist")
        void writesNothingWhenTasksExist() {
            var existing = derive(deliverable(1, "The gloss of the existing task", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of()));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var outcome = TaskDerivation.deriveAtEntry(write, existing,
                        outline(deliverable(1, "The gloss of the existing task", List.of(),
                                List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"),
                                List.of())),
                        MethodVariant.TEST_FIRST, skills, port(DERIVED_COMMAND));

                var unchanged = assertInstanceOf(TaskDerivation.Unchanged.class, outcome,
                        "Existing task files leave the entry unchanged");
                assertEquals(existing, unchanged.tasks(), "The existing tasks are returned unchanged");
                var noTarget = assertThrows(IllegalStateException.class, write::commit,
                        "An unchanged entry stages no transaction target");
                assertTrue(noTarget.getMessage().contains("has no target"),
                        "The commit refuses because the transaction is empty");
            }
            assertFalse(Files.exists(scope.resolve(PlanTaskWriter.storePath("TASK-001"))),
                    "No task file is written by the unchanged entry");
        }

        @Test
        @DisplayName("writes the batch at the entry and refreshes the method order after a loop-back")
        void additiveDerivationAfterLoopBack() {
            var firstOutline = outline(deliverable(1, "The gloss of the revised deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of()));
            List<PlanTaskRecord> existing;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var derived = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAtEntry(write, List.of(), firstOutline, MethodVariant.TEST_FIRST,
                                skills, port("mvn test")), "The first derivation should be applied");
                existing = derived.tasks();
                write.commit();
            }
            var revised = outline(deliverable(1, "The gloss of the revised deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION, Profile.MODULE_TESTING),
                    List.of("pm-core/src/main/java/A.java"), List.of()));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var outcome = TaskDerivation.deriveAfterLoopBack(write, existing, loopBack(revised),
                        MethodVariant.TEST_FIRST, skills, port("mvn test"));
                assertInstanceOf(TaskDerivation.Applied.class, outcome, "The loop-back should add the new task");
                write.commit();
            }

            var files = List.of(PlanTaskWriter.storePath("TASK-001"), PlanTaskWriter.storePath("TASK-002"));
            var implementation = PlanTaskCodec.read(scope.resolve(files.getFirst()), bytes(files.getFirst()));
            var moduleTesting = PlanTaskCodec.read(scope.resolve(files.get(1)), bytes(files.get(1)));
            assertAll("The additive derivation",
                    () -> assertTrue(Files.exists(scope.resolve(files.getFirst())),
                            "The existing task file stays"),
                    () -> assertTrue(Files.exists(scope.resolve(files.get(1))),
                            "The new task file is written"),
                    () -> assertEquals(PlanTaskRecord.Profile.MODULE_TESTING, moduleTesting.profile(),
                            "The new task is the module-testing profile"),
                    () -> assertEquals(List.of(), moduleTesting.dependsOn(),
                            "The testing task heads the test-first order"),
                    () -> assertEquals(List.of("TASK-002"), implementation.dependsOn(),
                            "The retained implementation follows the new testing task"));
        }

        @Test
        @DisplayName("adds revised prerequisite tails to a new task after completed history")
        void newTaskAfterCompletedHistoryCarriesPrerequisite() {
            var one = deliverable(1, "The gloss of the prerequisite deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the completed deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            var completed = task(initial, "TASK-002").start().complete();
            var existing = List.of(task(initial, "TASK-001"), completed);
            var revised = outline(one, deliverable(2, "The gloss of the completed deliverable", List.of(1),
                    List.of(Profile.IMPLEMENTATION, Profile.VERIFICATION),
                    List.of("pm-core/src/main/java/B.java"), List.of()));
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, existing,
                                loopBack(revised), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)),
                        "The new verification task after history is applied").tasks();
                write.commit();
            }

            var verification = task(applied, "TASK-003");
            assertAll("The new verification task",
                    () -> assertEquals(List.of("TASK-002", "TASK-001"), verification.dependsOn(),
                            "The new task keeps predecessor and prerequisite"),
                    () -> assertEquals(PlanTaskRecord.Status.COMPLETED, task(applied, "TASK-002").status(),
                            "The completed task keeps its status"));
        }

        @Test
        @DisplayName("derives the successor of an infeasible prerequisite, and the new task waits for it")
        void infeasiblePrerequisiteGetsItsSuccessor() {
            var one = deliverable(1, "The gloss of the infeasible prerequisite", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the completed deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            var infeasible = task(initial, "TASK-001").start().infeasible(PlanTaskRecord.Disposition.builder()
                    .by(PlanTaskRecord.DispositionBy.WORKER).reason("the build map is missing")
                    .evidence("the failing log").recordedAt(clock.instant()).build());
            var completed = task(initial, "TASK-002").start().complete();
            var existing = List.of(infeasible, completed);
            var revised = outline(one, deliverable(2, "The gloss of the completed deliverable", List.of(1),
                    List.of(Profile.IMPLEMENTATION, Profile.VERIFICATION),
                    List.of("pm-core/src/main/java/B.java"), List.of()));
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var outcome = TaskDerivation.deriveAfterLoopBack(write, existing,
                        loopBack(revised, "TASK-001"), MethodVariant.TEST_FIRST,
                        skills, port(DERIVED_COMMAND));
                applied = assertInstanceOf(TaskDerivation.Applied.class, outcome,
                        "The loop-back should be applied").tasks();
                write.commit();
            }

            var successor = task(applied, "TASK-003");
            assertAll("The successor of the infeasible task",
                    () -> assertEquals(infeasible, task(applied, "TASK-001"),
                            "The infeasible task keeps status and evidence"),
                    () -> assertEquals("D1", successor.deliverableId(), "The successor is of its deliverable"),
                    () -> assertEquals(PlanTaskRecord.Profile.IMPLEMENTATION, successor.profile(),
                            "The successor takes the profile it held"),
                    () -> assertEquals(Status.PENDING, successor.status(), "The successor is pending"),
                    () -> assertEquals(List.of(), successor.dependsOn(),
                            "The successor does not wait for the old task"),
                    () -> assertEquals(List.of("TASK-002", "TASK-003"), task(applied, "TASK-004").dependsOn(),
                            "The new task waits for the successor"),
                    () -> assertTrue(Files.exists(scope.resolve(PlanTaskWriter.storePath("TASK-003"))),
                            "The successor is written to the store"));
        }

        @Test
        @DisplayName("points a pending task that waited for an infeasible one at the successor")
        void pendingDependentWaitsForTheSuccessor() {
            var one = deliverable(1, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            var infeasible = task(initial, "TASK-001").start().infeasible(PlanTaskRecord.Disposition.builder()
                    .by(PlanTaskRecord.DispositionBy.WORKER).reason(CoreGenerators.lowerCaseWords(5, 40).next())
                    .evidence(CoreGenerators.lowerCaseWords(5, 40).next()).recordedAt(clock.instant()).build());
            var existing = List.of(infeasible, task(initial, "TASK-002"));
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var outcome = TaskDerivation.deriveAfterLoopBack(write, existing,
                        loopBack(outline(one, two), "TASK-001"), MethodVariant.TEST_FIRST,
                        skills, port(DERIVED_COMMAND));
                applied = assertInstanceOf(TaskDerivation.Applied.class, outcome,
                        "The loop-back should be applied").tasks();
                write.commit();
            }

            assertAll("The dependent of the infeasible task",
                    () -> assertEquals(List.of("TASK-001"), task(initial, "TASK-002").dependsOn(),
                            "Matched control: it waited for the old task"),
                    () -> assertEquals(List.of("TASK-003"), task(applied, "TASK-002").dependsOn(),
                            "The dependent waits for the successor"),
                    () -> assertEquals(List.of("TASK-003"), task(applied, "TASK-002").derivationDependsOn(),
                            "The derivation edge names the successor"),
                    () -> assertEquals(List.of("TASK-002"), PlanTaskRecord.runnableTasks(applied.stream()
                                    .map(task -> "TASK-003".equals(task.taskId()) ? task.start().complete() : task)
                                    .toList()).stream().map(PlanTaskRecord::taskId).toList(),
                            "The dependent runs once the successor is done"));
        }

        private static PlanTaskRecord infeasible(PlanTaskRecord task) {
            return task.start().infeasible(PlanTaskRecord.Disposition.builder()
                    .by(PlanTaskRecord.DispositionBy.WORKER).reason(CoreGenerators.lowerCaseWords(5, 40).next())
                    .evidence(CoreGenerators.lowerCaseWords(5, 40).next())
                    .recordedAt(Instant.parse("2026-12-25T09:00:00Z")).build());
        }

        private Result afterLoopBack(List<PlanTaskRecord> existing, LoopBack loopBack) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                return TaskDerivation.deriveAfterLoopBack(write, existing, loopBack, MethodVariant.TEST_FIRST, skills,
                        port(DERIVED_COMMAND));
            }
        }

        private List<PlanTaskRecord> applied(List<PlanTaskRecord> existing, LoopBack loopBack) {
            return assertInstanceOf(TaskDerivation.Applied.class, afterLoopBack(existing, loopBack),
                    "The loop-back should be applied").tasks();
        }

        /** Another task of the deliverable, as a re-planning adds one; the derivation wrote none of its edges. */
        private static PlanTaskRecord another(PlanTaskRecord task, String taskId, PlanTaskRecord.Profile profile) {
            return task.toBuilder().taskId(taskId).profile(profile).dependsOn(List.of())
                    .derivationDependsOn(List.of()).skills(List.of("skill://pm/fixture/" + taskId)).build();
        }

        private Deliverable implementing() {
            return deliverable(1, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(),
                    List.of(Profile.IMPLEMENTATION, Profile.VERIFICATION), List.of("pm-core/src/main/java/A.java"),
                    List.of());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanTaskRecord.Profile.class, names = {"IMPLEMENTATION", "DOCUMENTATION"})
        @DisplayName("writes a successor for an infeasible second task of a profile, and for a documentation task")
        void everyNamedInfeasibleTaskGetsItsOwnSuccessor(PlanTaskRecord.Profile profile) {
            var one = implementing();
            var initial = derive(one);
            var first = task(initial, "TASK-001").start().complete();
            var second = infeasible(another(task(initial, "TASK-001"), "TASK-003", profile));
            var existing = List.of(first, task(initial, "TASK-002"), second);

            var tasks = applied(existing, loopBack(outline(one), "TASK-003"));

            var successor = task(tasks, "TASK-004");
            assertAll("The successor of the second task",
                    () -> assertEquals(4, tasks.size(), "Exactly one task is written for it"),
                    () -> assertEquals("TASK-003", successor.replaces(), "The successor names the task it replaces"),
                    () -> assertEquals(profile, successor.profile(), "The successor keeps the profile"),
                    () -> assertEquals(List.of("TASK-004"), task(tasks, "TASK-002").dependsOn(),
                            "The verification waits for the successor"),
                    () -> assertEquals(second, task(tasks, "TASK-003"), "The infeasible task keeps its evidence"));
        }

        @Test
        @DisplayName("keeps the skills of a documentation task, which no outline profile resolves")
        void documentationSuccessorKeepsTheSkills() {
            var one = implementing();
            var initial = derive(one);
            var documentation = infeasible(
                    another(task(initial, "TASK-001"), "TASK-003", PlanTaskRecord.Profile.DOCUMENTATION));

            var tasks = applied(List.of(task(initial, "TASK-001"), task(initial, "TASK-002"), documentation),
                    loopBack(outline(one), "TASK-003"));

            assertEquals(documentation.skills(), task(tasks, "TASK-004").skills(), "The successor keeps the skills");
        }

        @Test
        @DisplayName("writes one successor for each of two infeasible tasks of the same profile")
        void twoInfeasibleTasksGetTwoSuccessors() {
            var one = implementing();
            var initial = derive(one);
            var existing = List.of(infeasible(task(initial, "TASK-001")), task(initial, "TASK-002"),
                    infeasible(another(task(initial, "TASK-001"), "TASK-003", PlanTaskRecord.Profile.IMPLEMENTATION)));

            var tasks = applied(existing, loopBack(outline(one), "TASK-001", "TASK-003"));

            assertAll("One successor each",
                    () -> assertEquals("TASK-001", task(tasks, "TASK-004").replaces(), "The first has a successor"),
                    () -> assertEquals("TASK-003", task(tasks, "TASK-005").replaces(), "The second has a successor"),
                    () -> assertEquals(5, tasks.size(), "No further task is derived for the profile"));
        }

        @Test
        @DisplayName("writes the successor also where the revised deliverable no longer declares the profile")
        void undeclaredProfileGetsASuccessor() {
            var one = implementing();
            var initial = derive(one);
            var revised = outline(deliverable(1, one.intentGloss(), List.of(), List.of(Profile.VERIFICATION),
                    List.of("pm-core/src/main/java/A.java"), List.of()));

            var tasks = applied(List.of(infeasible(task(initial, "TASK-001")), task(initial, "TASK-002")),
                    loopBack(revised, "TASK-001"));

            assertEquals("TASK-001", task(tasks, "TASK-003").replaces(), "The undeclared profile has a successor");
        }

        @Test
        @DisplayName("carries the criteria of the infeasible task where the revised deliverable declares none")
        void successorCarriesTheCriteria() {
            var one = implementing();
            var initial = derive(one);
            var replaced = infeasible(task(initial, "TASK-001"));
            var revised = outline(deliverableWith(1, one.intentGloss(), List.of(), List.of(Profile.VERIFICATION),
                    List.of("pm-core/src/main/java/A.java"), List.of()));

            var tasks = applied(List.of(replaced, task(initial, "TASK-002")), loopBack(revised, "TASK-001"));

            assertEquals(replaced.verification().criteria(), task(tasks, "TASK-003").verification().criteria(),
                    "The successor keeps the criteria of the task");
        }

        @Test
        @DisplayName("lets a pending task of the same profile that waited for the infeasible one wait for its successor")
        void dependentOfTheSameProfileWaitsForTheSuccessor() {
            var one = implementing();
            var initial = derive(one);
            var waiting = withDependencies(another(task(initial, "TASK-001"), "TASK-003",
                    PlanTaskRecord.Profile.IMPLEMENTATION), List.of("TASK-001"), List.of("TASK-001"));

            var tasks = applied(List.of(infeasible(task(initial, "TASK-001")), task(initial, "TASK-002"), waiting),
                    loopBack(outline(one), "TASK-001"));

            assertEquals(List.of("TASK-004"), task(tasks, "TASK-003").dependsOn(),
                    "The dependent waits for the successor");
        }

        @Test
        @DisplayName("writes no second successor for a task that has one, nor for one a revision answered")
        void answeredTaskGetsNoSecondSuccessor() {
            var one = implementing();
            var initial = derive(one);
            var replaced = infeasible(task(initial, "TASK-001"));
            var revised = infeasible(
                    another(task(initial, "TASK-001"), "TASK-003", PlanTaskRecord.Profile.IMPLEMENTATION));
            var successor = another(task(initial, "TASK-001"), "TASK-004", PlanTaskRecord.Profile.IMPLEMENTATION)
                    .toBuilder().replaces("TASK-001").build();

            var tasks = applied(List.of(replaced, task(initial, "TASK-002"), revised, successor),
                    new LoopBack(outline(one), new InfeasibleAnswers(Set.of("TASK-003"), Set.of("TASK-001")),
                            clock.instant()));

            assertAll("Settled tasks",
                    () -> assertEquals(4, tasks.size(), "No task is derived for a settled one"),
                    () -> assertEquals(List.of("TASK-004"), task(tasks, "TASK-002").dependsOn(),
                            "The chain holds the successor alone"));
        }

        @Test
        @DisplayName("keeps the place of an infeasible task nobody answered: no task is derived for its profile")
        void unansweredInfeasibleTaskKeepsItsPlace() {
            var one = deliverable(1, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var initial = derive(one);
            var existing = List.of(infeasible(task(initial, "TASK-001")));

            assertEquals(existing, applied(existing, loopBack(outline(one))), "The loop-back does not hide the task");
        }

        @Test
        @DisplayName("links no dependent to an infeasible task nobody answered, but to the task that ended before it")
        void dependentIsNotLinkedToAnUnansweredTask() {
            var one = deliverable(1, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            var unanswered = infeasible(
                    another(task(initial, "TASK-001"), "TASK-003", PlanTaskRecord.Profile.IMPLEMENTATION));
            var existing = List.of(task(initial, "TASK-001").start().complete(), task(initial, "TASK-002"), unanswered);

            var tasks = applied(existing, loopBack(outline(one, two)));

            assertEquals(List.of("TASK-001"), task(tasks, "TASK-002").dependsOn(),
                    "The dependent waits for the completed task alone");
        }

        @Test
        @DisplayName("derives the new tasks beside an infeasible task nobody answered without an edge to it")
        void newTasksAreNotLinkedToAnUnansweredTask() {
            var one = deliverable(1, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var existing = List.of(infeasible(task(derive(one), "TASK-001")));
            var widened = deliverable(1, one.intentGloss(), List.of(),
                    List.of(Profile.IMPLEMENTATION, Profile.VERIFICATION), List.of("pm-core/src/main/java/A.java"),
                    List.of());
            var two = deliverable(2, CoreGenerators.lowerCaseWords(10, 40).next(), List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());

            var laterProfile = applied(existing, loopBack(outline(widened)));
            var dependent = applied(existing, loopBack(outline(one, two)));

            assertAll("The new tasks",
                    () -> assertEquals(List.of(), task(laterProfile, "TASK-002").dependsOn(),
                            "A later profile has no edge to the task"),
                    () -> assertEquals(List.of(), task(dependent, "TASK-002").dependsOn(),
                            "A dependent deliverable has no edge to it"));
        }

        @Test
        @DisplayName("refuses the graph when a pending task waits for an infeasible task nobody answered")
        void dependentOfAnUnansweredTaskIsRefused() {
            var one = implementing();
            var initial = derive(one);

            var failed = assertInstanceOf(Failed.class,
                    afterLoopBack(List.of(infeasible(task(initial, "TASK-001")), task(initial, "TASK-002")),
                            loopBack(outline(one))), "The unanswered task holds its dependent");

            // The reason is the refusal detail of the graph check.
            assertTrue(failed.reason().startsWith("task_dependency_unresolved: TASK-002 depends on TASK-001"),
                    "The refusal names both tasks");
        }

        @Test
        @DisplayName("retires a superseded prerequisite edge when its deliverable is dropped")
        void droppedPrerequisiteRetiresStaleEdge() {
            var one = deliverable(1, "The gloss of the dropped prerequisite", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the dependent deliverable", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            var revised = outline(deliverable(2, "The gloss of the dependent deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of()));
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, initial,
                                loopBack(revised), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)),
                        "The dropped prerequisite should not refuse the revision").tasks();
                write.commit();
            }

            assertAll("The retired prerequisite edge",
                    () -> assertEquals(Status.REMOVED, task(applied, "TASK-001").status(),
                            "The dropped prerequisite task is removed"),
                    () -> assertEquals(List.of(), task(applied, "TASK-002").dependsOn(),
                            "The retained dependent retires the superseded edge"));
        }

        @Test
        @DisplayName("a dependent head also waits for a newly derived nonterminal prerequisite task")
        void dependentHeadWaitsForNewNonterminalPrerequisite() {
            var one = deliverable(1, "The gloss of the prerequisite deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the dependent deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            var completed = task(initial, "TASK-001").start().complete();
            var existing = List.of(completed, task(initial, "TASK-002"));
            var revised = outline(
                    deliverable(1, "The gloss of the prerequisite deliverable", List.of(),
                            List.of(Profile.IMPLEMENTATION, Profile.MODULE_TESTING),
                            List.of("pm-core/src/main/java/A.java"), List.of()),
                    deliverable(2, "The gloss of the dependent deliverable", List.of(1),
                            List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of()));
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, existing,
                                loopBack(revised), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)),
                        "The dependent head with the new prerequisite task is applied").tasks();
                write.commit();
            }

            var newTesting = task(applied, "TASK-003");
            assertAll("The prerequisite completion points",
                    () -> assertEquals(PlanTaskRecord.Status.PENDING, newTesting.status(),
                            "The new testing task is pending"),
                    () -> assertEquals(List.of("TASK-001", "TASK-003"),
                            task(applied, "TASK-002").dependsOn(),
                            "The head waits on tail and new nonterminal task"),
                    () -> assertEquals(List.of(), newTesting.derivationDependsOn(),
                            "The new task carries no derivation predecessor"));
        }

        @Test
        @DisplayName("retained profile tasks keep the bound method order when the outline drops a profile")
        void retainedProfilesStayInBoundMethodOrder() {
            var initial = assertInstanceOf(TaskDerivation.Applied.class,
                    TaskDerivation.derive(outline(deliverable(1, "The gloss of the retained deliverable", List.of(),
                            List.of(Profile.IMPLEMENTATION, Profile.MODULE_TESTING),
                            List.of("pm-core/src/main/java/A.java"), List.of())),
                            MethodVariant.TESTS_AFTER, skills, port("mvn -pl pm-core test")),
                    "The outline derives into tasks").tasks();
            var revised = outline(deliverable(1, "The gloss of the retained deliverable", List.of(),
                    List.of(Profile.MODULE_TESTING), List.of("pm-core/src/main/java/A.java"), List.of()));
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, initial,
                                loopBack(revised), MethodVariant.TESTS_AFTER,
                                skills, port(DERIVED_COMMAND)),
                        "The retained profile tasks stay in method order").tasks();
                commitUnlessEmpty(write);
            }

            assertAll("The retained method order",
                    () -> assertEquals(List.of(), task(applied, "TASK-001").dependsOn(),
                            "Implementation stays before module testing"),
                    () -> assertEquals(List.of("TASK-001"), task(applied, "TASK-002").dependsOn(),
                            "Module testing still follows implementation"));
        }

        @Test
        @DisplayName("preserves a task-owned dependency on loop-back")
        void preservesTaskOwnedDependencyOnLoopBack() {
            var one = deliverable(1, "The gloss of the prerequisite deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the dependent deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            var existing = List.of(task(initial, "TASK-001"),
                    withDependencies(task(initial, "TASK-002"), List.of("TASK-001"), List.of()));
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, existing,
                                loopBack(outline(one, two)), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)),
                        "The task-owned dependency survives the loop-back").tasks();
                commitUnlessEmpty(write);
            }

            assertAll("The task-owned dependency",
                    () -> assertEquals(List.of("TASK-001"), task(applied, "TASK-002").dependsOn(),
                            "The submitted dependency survives"),
                    () -> assertEquals(List.of(), task(applied, "TASK-002").derivationDependsOn(),
                            "The dependency stays outside derivation ownership"));
        }

        @Test
        @DisplayName("drops the non-completed tasks of a removed deliverable and keeps completed and infeasible")
        void droppedDeliverableRemovalAndEvidence() {
            var one = deliverable(1, "The gloss of the kept deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the dropped pending task", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var three = deliverable(3, "The gloss of the dropped infeasible task", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/C.java"), List.of());
            var derived = derive(one, two, three);
            var completed = task(derived, "TASK-001").start().complete();
            var infeasible = task(derived, "TASK-003").start().infeasible(PlanTaskRecord.Disposition.builder()
                    .by(PlanTaskRecord.DispositionBy.WORKER).reason("the evidence is missing")
                    .evidence("the failing log").recordedAt(Instant.parse("2026-12-20T00:00:00Z")).build());
            var existing = List.of(completed, task(derived, "TASK-002"), infeasible);
            var revised = outline(one);
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var outcome = TaskDerivation.deriveAfterLoopBack(write, existing,
                        loopBack(revised), MethodVariant.TEST_FIRST,
                        skills, port(DERIVED_COMMAND));
                applied = assertInstanceOf(TaskDerivation.Applied.class, outcome,
                        "The loop-back should be applied").tasks();
                write.commit();
            }

            var removed = PlanTaskCodec.read(scope.resolve(PlanTaskWriter.storePath("TASK-002")),
                    bytes(PlanTaskWriter.storePath("TASK-002")));
            var removedFromApplied = task(applied, "TASK-002");
            var keptInfeasible = task(applied, "TASK-003");
            var keptCompleted = task(applied, "TASK-001");
            assertAll("The dropped deliverable",
                    () -> assertEquals(Status.REMOVED, removed.status(), "The pending task is removed"),
                    () -> assertEquals(removed, removedFromApplied, "The applied graph carries the removal"),
                    () -> assertEquals(PlanTaskRecord.DispositionBy.OUTLINE_GATE, removed.disposition().by(),
                            "The disposition is recorded as outline_gate"),
                    () -> assertEquals(clock.instant(), removed.disposition().recordedAt(),
                            "The disposition records the transition instant"),
                    () -> assertEquals(Status.INFEASIBLE, keptInfeasible.status(),
                            "The infeasible task keeps its status"),
                    () -> assertEquals("the failing log", keptInfeasible.disposition().evidence(),
                            "The infeasible task keeps its evidence"),
                    () -> assertEquals(Status.COMPLETED, keptCompleted.status(),
                            "The completed task keeps its status"));
        }

        @Test
        @DisplayName("re-adds a dropped deliverable with a fresh task keeping the removed disposition")
        void readdedDeliverableDerivesFreshTask() {
            var one = deliverable(1, "The gloss of the kept deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the dropped deliverable", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(one, two);
            List<PlanTaskRecord> afterDrop;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                afterDrop = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, initial,
                                loopBack(outline(one)), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)), "The dropped deliverable is applied").tasks();
                write.commit();
            }
            var removed = task(afterDrop, "TASK-002");
            List<PlanTaskRecord> afterReadd;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                afterReadd = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, afterDrop,
                                new LoopBack(outline(one, two), InfeasibleAnswers.none(), clock.instant().plusSeconds(60)),
                                MethodVariant.TEST_FIRST, skills, port(DERIVED_COMMAND)),
                        "The re-added deliverable is applied").tasks();
                write.commit();
            }
            var fresh = task(afterReadd, "TASK-003");

            assertAll("The re-added deliverable",
                    () -> assertEquals(removed, task(afterReadd, "TASK-002"),
                            "The removed task keeps its original disposition"),
                    () -> assertEquals(PlanTaskRecord.DispositionBy.OUTLINE_GATE,
                            task(afterReadd, "TASK-002").disposition().by(),
                            "The removed task stays removed by the outline gate"),
                    () -> assertEquals(Status.PENDING, fresh.status(), "The re-added deliverable gets a new task"),
                    () -> assertEquals("D2", fresh.deliverableId(), "The fresh task belongs to the re-added deliverable"),
                    () -> assertEquals(List.of("TASK-001"), fresh.dependsOn(),
                            "The fresh head depends on the prerequisite tail"));
        }

        @Test
        @DisplayName("drops every non-completed task of a multi-task deliverable")
        void dropsMultiTaskDeliverable() {
            var dropped = deliverable(1, "The gloss of the multi-task deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION, Profile.MODULE_TESTING),
                    List.of("pm-core/src/main/java/A.java"), List.of());
            var kept = deliverable(2, "The gloss of the kept deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var initial = derive(dropped, kept);
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, initial,
                                loopBack(outline(kept)), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)), "The multi-task deliverable is dropped").tasks();
                write.commit();
            }

            assertAll("The dropped multi-task deliverable",
                    () -> assertEquals(Status.REMOVED, task(applied, "TASK-001").status(),
                            "The first dropped task is removed"),
                    () -> assertEquals(Status.REMOVED, task(applied, "TASK-002").status(),
                            "The second dropped task is removed"),
                    () -> assertEquals(Status.PENDING, task(applied, "TASK-003").status(),
                            "The kept deliverable task stays pending"),
                    () -> assertTrue(Files.exists(scope.resolve(PlanTaskWriter.storePath("TASK-001"))),
                            "The first removed task file is written"),
                    () -> assertTrue(Files.exists(scope.resolve(PlanTaskWriter.storePath("TASK-002"))),
                            "The second removed task file is written"));
        }

        @Test
        @DisplayName("derives re-added prerequisites regardless of the revised outline order")
        void readdedPrerequisiteOutOfOrder() {
            var one = deliverable(1, "The gloss of deliverable one", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of deliverable two", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            var three = deliverable(3, "The gloss of deliverable three", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/C.java"), List.of());
            var initial = derive(one, two, three);
            List<PlanTaskRecord> afterDrop;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                afterDrop = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, initial,
                                loopBack(outline(three)), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)),
                        "The first two deliverables are dropped").tasks();
                write.commit();
            }
            List<PlanTaskRecord> afterReadd;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                afterReadd = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, afterDrop,
                                new LoopBack(outline(three, two, one), InfeasibleAnswers.none(), clock.instant().plusSeconds(60)),
                                MethodVariant.TEST_FIRST, skills, port(DERIVED_COMMAND)),
                        "The dropped deliverables are re-added").tasks();
                write.commit();
            }
            var freshTwo = afterReadd.stream().filter(task -> "D2".equals(task.deliverableId())
                    && task.status() == Status.PENDING).findFirst().orElseThrow();
            var freshOne = afterReadd.stream().filter(task -> "D1".equals(task.deliverableId())
                    && task.status() == Status.PENDING).findFirst().orElseThrow();

            assertAll("The re-added deliverables",
                    () -> assertEquals(List.of(freshOne.taskId()), freshTwo.dependsOn(),
                            "The re-added dependent depends on its re-added prerequisite"),
                    () -> assertEquals(List.of(), freshOne.dependsOn(), "The prerequisite has no dependency"));
        }

        @Test
        @DisplayName("updates retained dependent edges when a prerequisite gains a new tail")
        void updatesRetainedDependentEdges() {
            var one = deliverable(1, "The gloss of deliverable one", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of deliverable two", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            List<PlanTaskRecord> initial;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                initial = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAtEntry(write, List.of(), outline(one, two),
                                MethodVariant.TEST_FIRST, skills, port("mvn test")),
                        "The initial tasks are applied").tasks();
                write.commit();
            }
            var revisedOne = deliverable(1, "The gloss of deliverable one", List.of(),
                    List.of(Profile.IMPLEMENTATION, Profile.VERIFICATION),
                    List.of("pm-core/src/main/java/A.java"), List.of());
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, initial,
                                loopBack(outline(revisedOne, two)), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)),
                        "The loop-back that adds a verification task is applied").tasks();
                write.commit();
            }
            var dependent = task(applied, "TASK-002");
            var verification = task(applied, "TASK-003");

            assertAll("The retained dependent edge",
                    () -> assertEquals(List.of("TASK-001"), verification.dependsOn(),
                            "The new verification task follows the existing tail"),
                    () -> assertEquals(List.of("TASK-003"), dependent.dependsOn(),
                            "The retained dependent follows the new tail"),
                    () -> assertEquals(dependent, PlanTaskCodec.read(
                                    scope.resolve(PlanTaskWriter.storePath("TASK-002")),
                                    bytes(PlanTaskWriter.storePath("TASK-002"))),
                            "The amended dependent is persisted"));
        }

        @Test
        @DisplayName("adds a new prerequisite edge to a retained deliverable")
        void addsNewPrerequisiteEdge() {
            var one = deliverable(1, "The gloss of deliverable one", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of deliverable two", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            List<PlanTaskRecord> initial;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                initial = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAtEntry(write, List.of(), outline(one, two),
                                MethodVariant.TEST_FIRST, skills, port("mvn test")),
                        "The initial tasks are applied").tasks();
                write.commit();
            }
            var revisedTwo = deliverable(2, "The gloss of deliverable two", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            List<PlanTaskRecord> applied;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                applied = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAfterLoopBack(write, initial,
                                loopBack(outline(one, revisedTwo)), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)),
                        "The loop-back that adds a prerequisite is applied").tasks();
                write.commit();
            }
            var dependent = task(applied, "TASK-002");

            assertAll("The new prerequisite edge",
                    () -> assertEquals(2, applied.size(), "No new task is created for the edge"),
                    () -> assertEquals(List.of("TASK-001"), dependent.dependsOn(),
                            "The retained dependent now follows its prerequisite tail"),
                    () -> assertEquals(dependent, PlanTaskCodec.read(
                                    scope.resolve(PlanTaskWriter.storePath("TASK-002")),
                                    bytes(PlanTaskWriter.storePath("TASK-002"))),
                            "The amended dependent is persisted"));
        }

        @Test
        @DisplayName("stages nothing when the loop-back graph is refused")
        void refusedLoopBackStagesNothing() {
            var one = deliverable(1, "The gloss of the kept deliverable", List.of(),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var two = deliverable(2, "The gloss of the dropped deliverable", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            List<PlanTaskRecord> initial;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                initial = assertInstanceOf(TaskDerivation.Applied.class,
                        TaskDerivation.deriveAtEntry(write, List.of(), outline(one, two), MethodVariant.TEST_FIRST,
                                skills, port(DERIVED_COMMAND)), "The initial tasks are applied").tasks();
                write.commit();
            }
            var revisedOne = deliverable(1, "The gloss of the kept deliverable", List.of(2),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/A.java"), List.of());
            var revisedTwo = deliverable(2, "The gloss of the revised deliverable", List.of(1),
                    List.of(Profile.IMPLEMENTATION), List.of("pm-core/src/main/java/B.java"), List.of());
            TaskDerivation.Result outcome;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                outcome = TaskDerivation.deriveAfterLoopBack(write, initial,
                        loopBack(outline(revisedOne, revisedTwo)), MethodVariant.TEST_FIRST,
                        skills, port(DERIVED_COMMAND));
                commitUnlessEmpty(write);
            }

            var failed = assertInstanceOf(TaskDerivation.Failed.class, outcome,
                    "The loop-back graph is refused");
            assertAll("The refused loop-back",
                    () -> assertTrue(failed.reason().contains("task_dependency_cycle"),
                            "The failure names the cross-deliverable cycle"),
                    () -> assertEquals(initial.get(0), PlanTaskCodec.read(
                                    scope.resolve(PlanTaskWriter.storePath("TASK-001")),
                                    bytes(PlanTaskWriter.storePath("TASK-001"))),
                            "The dropped task file stays unchanged"),
                    () -> assertEquals(initial.get(1), PlanTaskCodec.read(
                                    scope.resolve(PlanTaskWriter.storePath("TASK-002")),
                                    bytes(PlanTaskWriter.storePath("TASK-002"))),
                            "The dependent task file stays unchanged"));
        }

        private void commitUnlessEmpty(ScopeTransaction write) {
            try {
                write.commit();
            } catch (IllegalStateException noTargets) {
                if (!noTargets.getMessage().contains("has no target")) {
                    throw noTargets;
                }
            }
        }

        private byte[] bytes(String relative) {
            try {
                return Files.readAllBytes(scope.resolve(relative));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

    }
}
