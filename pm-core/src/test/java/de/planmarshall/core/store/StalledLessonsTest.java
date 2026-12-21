/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.StalledLessons.StoreResolution;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code stalled_lessons} population (Store Schemas § Lesson Record, Claim; Domain Extensions § Recipe Workflows):
 * the lessons with a stale claim are listed with the claiming plan and the raw file, a healthy claim and an unclaimed
 * lesson are not listed, a lesson whose file presence differs from its listing is reported by its own state and never
 * omitted or read as absent, and every zero result carries the store-resolution discriminator.
 * <p>
 * The plan phases, the state names, the fixed instant and lesson ids at the fixed clock's hour and the empty delimiter
 * of the empty list are the contract; the project, plan ids, bodies and the corrupt file's text are generated.
 */
@EnableGeneratorController
@DisplayName("Stalled lessons population")
class StalledLessonsTest {

    private static final Instant NOW = Instant.parse("2026-11-02T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LessonId STALE_ID = new LessonId("2026-11-02-09-001");
    private static final LessonId HEALTHY_ID = new LessonId("2026-11-02-09-002");
    private static final LessonId UNCLAIMED_ID = new LessonId("2026-11-02-09-003");

    @TempDir
    Path base;

    private String project;
    private String plan;
    private String endedPlan;
    private JournalScope lessons;
    private LessonStore store;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createStore() throws IOException {
        project = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
        plan = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        endedPlan = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private <T> T inTransaction(JournalScope scope, Function<ScopeTransaction, T> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var result = work.apply(write);
            write.commit();
            return result;
        }
    }

    private void run(Consumer<ScopeTransaction> work) {
        inTransaction(lessons, write -> {
            work.accept(write);
            return null;
        });
    }

    private Lesson create(LessonId lessonId) {
        return inTransaction(lessons,
                write -> store.create(write, lessonId, LessonFixtures.newLesson().build(), CLOCK));
    }

    private Path pathOf(LessonId lessonId) {
        return LockKey.projectStore(base, project).resolve("lessons").resolve(lessonId.fileName());
    }

    private void makeUnreadable(LessonId lessonId, String text) throws IOException {
        Files.write(pathOf(lessonId), text.getBytes(StandardCharsets.UTF_8));
        rebaseline(lessonId);
    }

    private void rebaseline(LessonId lessonId) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            ScopeIntegrity.rebaseline(transaction, lessons, lessonId.fileName(), audit);
        }
    }

    private void writePlanStatus(String planId, String phase, @Nullable String outcome) {
        var scope = JournalScope.plan(base, project, planId);
        try {
            Files.createDirectories(scope.pathBase().resolve("mcp"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase(phase)
                .state("finalize.done")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .outcome(outcome == null ? null : PlanOutcome.of(outcome).orElseThrow())
                .createdAt(NOW)
                .phaseEnteredAt(NOW)
                .updatedAt(NOW)
                .retained(Map.of())
                .build();
        var statusStore = new WorkflowStatusStore(scope);
        inTransaction(scope, write -> {
            statusStore.write(write, status);
            return null;
        });
    }

    @Nested
    @DisplayName("the population")
    class PopulationTest {

        @Test
        @DisplayName("lists a stale claim and leaves a healthy claim and an unclaimed lesson out")
        void listsOnlyTheStaleClaim() throws Exception {
            var stale = create(STALE_ID);
            var corrupt = "# No front matter " + LessonFixtures.text() + "\n";
            makeUnreadable(STALE_ID, corrupt);
            create(HEALTHY_ID);
            run(write -> store.claim(write, HEALTHY_ID, plan, NOW));
            writePlanStatus(plan, "phase-5-execute", null);
            create(UNCLAIMED_ID);

            var population = StalledLessons.population(store);

            assertAll("the stalled population",
                    () -> assertEquals(StoreResolution.RESOLVED, population.storeResolution(),
                            "the store is resolved and scanned"),
                    () -> assertTrue(population.storeScanned(), "the resolution says it was scanned"),
                    () -> assertEquals(1, population.entries().size(), "only the stale claim is listed"),
                    () -> assertEquals(STALE_ID, population.entries().getFirst().lessonId(),
                            "the stale claim names the unreadable lesson"),
                    () -> assertEquals(LessonResolution.State.PRESENT_UNREADABLE,
                            population.entries().getFirst().state(), "the entry carries its state"),
                    () -> assertEquals(corrupt, population.entries().getFirst().rawFile(),
                            "the entry carries the raw file"),
                    () -> assertNull(population.entries().getFirst().claimingPlan(),
                            "the claim of an unreadable lesson cannot be read"),
                    () -> assertEquals(Status.ACTIVE, stale.frontMatter().status(),
                            "the stale lesson came from a created lesson"));
        }

        @Test
        @DisplayName("lists the lesson the claim of an ended plan still names with that plan")
        void endedPlanClaimIsListedWithItsPlan() throws Exception {
            create(HEALTHY_ID);
            run(write -> store.claim(write, HEALTHY_ID, endedPlan, NOW));
            writePlanStatus(endedPlan, "completed", "merged");
            var claimedRaw = Files.readString(pathOf(HEALTHY_ID));

            var population = StalledLessons.population(store);

            assertAll("the ended plan's claim",
                    () -> assertEquals(1, population.entries().size(), "the ended plan's claim is listed"),
                    () -> assertEquals(HEALTHY_ID, population.entries().getFirst().lessonId(),
                            "the stale entry names the claimed lesson"),
                    () -> assertEquals(endedPlan, population.entries().getFirst().claimingPlan(),
                            "the claiming plan is named"),
                    () -> assertEquals(LessonResolution.State.FOUND, population.entries().getFirst().state(),
                            "the stale entry carries the found state"),
                    () -> assertEquals(claimedRaw, population.entries().getFirst().rawFile(),
                            "the raw file is carried"));
        }

        @Test
        @DisplayName("lists an empty shell claimed by an ended plan with that plan")
        void emptyShellClaimOfEndedPlanIsListed() throws Exception {
            create(HEALTHY_ID);
            run(write -> store.claim(write, HEALTHY_ID, endedPlan, NOW));
            var claimed = assertInstanceOf(LessonResolution.Found.class, store.get(HEALTHY_ID),
                    "the claimed lesson resolves found").lesson();
            Files.write(pathOf(HEALTHY_ID), LessonCodec.encode(new Lesson(claimed.frontMatter(), " ")));
            rebaseline(HEALTHY_ID);
            writePlanStatus(endedPlan, "completed", "merged");

            var population = StalledLessons.population(store);

            assertAll("the empty shell claim of an ended plan",
                    () -> assertEquals(1, population.entries().size(), "the empty shell claim is listed"),
                    () -> assertEquals(HEALTHY_ID, population.entries().getFirst().lessonId(),
                            "the stale entry names the empty shell lesson"),
                    () -> assertEquals(endedPlan, population.entries().getFirst().claimingPlan(),
                            "the claiming plan is named"),
                    () -> assertEquals(LessonResolution.State.EMPTY_SHELL,
                            population.entries().getFirst().state(),
                            "the stale entry carries the empty shell state"));
        }

        @Test
        @DisplayName("does not treat an unreadable plan status as an ended plan")
        void unreadablePlanStatusIsNotListed() throws Exception {
            create(HEALTHY_ID);
            run(write -> store.claim(write, HEALTHY_ID, endedPlan, NOW));
            var statusFile = JournalScope.plan(base, project, endedPlan).resolve("mcp/status.json");
            Files.createDirectories(statusFile.getParent());
            Files.writeString(statusFile, LessonFixtures.text());

            var population = StalledLessons.population(store);

            assertAll("the unreadable plan status",
                    () -> assertTrue(population.entries().isEmpty(),
                            "the claim of an unreadable plan status is not listed"),
                    () -> assertEquals(StoreResolution.RESOLVED, population.storeResolution(),
                            "the store scan itself stays resolved"));
        }

        @Test
        @DisplayName("reports a lesson whose file presence differs from its listing by its own state")
        void filePresenceDifferenceIsReportedByItsState() throws Exception {
            var deleted = create(HEALTHY_ID);
            Files.delete(pathOf(HEALTHY_ID));
            var untrackedId = new LessonId("2026-11-02-09-004");
            var untrackedContent = LessonFixtures.body();
            Files.writeString(pathOf(untrackedId), untrackedContent);

            var population = StalledLessons.population(store);

            assertAll("the file presence difference",
                    () -> assertTrue(population.entries().stream().anyMatch(entry -> entry.lessonId().equals(HEALTHY_ID)
                                    && entry.state() == LessonResolution.State.DELETED_OUT_OF_BAND),
                            "the deleted lesson reports its deleted state"),
                    () -> assertNull(population.entries().stream()
                                    .filter(entry -> entry.lessonId().equals(HEALTHY_ID)).findFirst().orElseThrow().rawFile(),
                            "the deleted lesson carries no raw file"),
                    () -> assertTrue(population.entries().stream().anyMatch(entry -> entry.lessonId().equals(untrackedId)
                                    && entry.state() == LessonResolution.State.UNTRACKED
                                    && untrackedContent.equals(entry.rawFile())),
                            "the untracked file is reported untracked with its raw file"),
                    () -> assertFalse(population.entries().stream()
                                    .anyMatch(entry -> entry.state() == LessonResolution.State.ABSENT),
                            "nothing is read as absent"),
                    () -> assertEquals(HEALTHY_ID, deleted.frontMatter().lessonId(),
                            "the deleted lesson was a created lesson"));
        }
    }

    @Nested
    @DisplayName("the store-resolution discriminator")
    class Discriminator {

        @Test
        @DisplayName("accompanies an empty result as resolved when the store exists and was scanned")
        void emptyResolvedStoreCarriesTheDiscriminator() {
            var population = StalledLessons.population(store);

            assertAll("the empty resolved result",
                    () -> assertTrue(population.entries().isEmpty(), "the store holds no stale claim"),
                    () -> assertEquals(StoreResolution.RESOLVED, population.storeResolution(),
                            "the store was resolved and scanned"),
                    () -> assertTrue(population.storeScanned(), "the discriminator says scanned"));
        }

        @Test
        @DisplayName("accompanies an empty result as root_absent when the lesson directory does not exist")
        void absentRootCarriesTheDiscriminator() {
            var absentStore = new LessonStore(JournalScope.lessons(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next()));

            var population = StalledLessons.population(absentStore);

            assertAll("the absent root",
                    () -> assertTrue(population.entries().isEmpty(), "an absent root lists no entry"),
                    () -> assertEquals(StoreResolution.ROOT_ABSENT, population.storeResolution(),
                            "the discriminator says root_absent"),
                    () -> assertFalse(population.storeScanned(), "the discriminator says not scanned"));
        }

        @Test
        @DisplayName("accompanies an empty result as root_unreadable when the lesson store path is not a directory")
        void unreadableRootCarriesTheDiscriminator() throws Exception {
            var projectStore = LockKey.projectStore(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next());
            Files.createDirectories(projectStore);
            var unreadableProject = projectStore.getFileName().toString();
            Files.writeString(projectStore.resolve("lessons"), "not a directory");
            var unreadableStore = new LessonStore(JournalScope.lessons(base, unreadableProject));

            var population = StalledLessons.population(unreadableStore);

            assertAll("the unreadable root",
                    () -> assertTrue(population.entries().isEmpty(), "an unreadable root lists no entry"),
                    () -> assertEquals(StoreResolution.ROOT_UNREADABLE, population.storeResolution(),
                            "the discriminator says root_unreadable"),
                    () -> assertFalse(population.storeScanned(), "the discriminator says not scanned"));
        }
    }
}
