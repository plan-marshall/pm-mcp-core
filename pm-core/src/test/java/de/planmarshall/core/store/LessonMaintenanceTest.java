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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import java.util.function.Function;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Source;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonMaintenance.Disposition;
import de.planmarshall.core.store.LessonMaintenance.Merged;
import de.planmarshall.core.store.LessonMaintenance.Refused;
import de.planmarshall.core.store.LessonMaintenance.RoutingRecord;
import de.planmarshall.core.store.LessonMaintenance.RoutingTarget;
import de.planmarshall.core.store.LessonResolution.Unavailable;

/**
 * The maintenance submits of a lesson (Store Schemas § Lesson Record, Lesson Maintenance; PM-WF-31): merge, supersede
 * and retire each change exactly the lesson files the specification states in one transaction on unclaimed found
 * lessons, a claimed or non-found lesson is refused with its state and changes nothing, and the corpus routing campaign
 * records one disposition per lesson keyed on the duplicate key, is a no-op on unchanged input and reports the
 * population delta without adopting it.
 * <p>
 * The verdicts and the fixed lesson ids at the fixed clock's hour are the contract; titles, components, bodies, plan
 * ids, reasons and the actor are generated.
 */
@EnableGeneratorController
@DisplayName("Lesson maintenance")
class LessonMaintenanceTest {

    private static final Instant NOW = Instant.parse("2026-11-02T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LessonId INTO = new LessonId("2026-11-02-09-001");
    private static final LessonId FIRST = new LessonId("2026-11-02-09-002");
    private static final LessonId SECOND = new LessonId("2026-11-02-09-003");
    private static final LessonId UNRELATED = new LessonId("2026-11-02-09-004");

    @TempDir
    Path base;

    private String project;
    private String actor;
    private String plan;
    private JournalScope lessons;
    private LessonStore store;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createStore() throws IOException {
        project = "project-" + LessonFixtures.text().toLowerCase();
        actor = "operator-" + LessonFixtures.text();
        plan = "plan-" + LessonFixtures.text().toLowerCase();
        lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private <T> T inTransaction(Function<ScopeTransaction, T> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            var write = ScopeTransaction.open(transaction, lessons, audit, CLOCK);
            var result = work.apply(write);
            write.commit();
            return result;
        }
    }

    private <T> T withoutCommit(Function<ScopeTransaction, T> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            return work.apply(ScopeTransaction.open(transaction, lessons, audit, CLOCK));
        }
    }

    private Lesson create(LessonId lessonId) {
        return inTransaction(write -> store.create(write, lessonId, LessonFixtures.newLesson().build(), CLOCK));
    }

    private Path pathOf(LessonId lessonId) {
        return LockKey.projectStore(base, project).resolve("lessons").resolve(lessonId.fileName());
    }

    private Lesson read(LessonId lessonId) {
        return assertInstanceOf(LessonResolution.Found.class, store.get(lessonId),
                "the lesson resolves found").lesson();
    }

    private void claim(LessonId lessonId) {
        inTransaction(write -> store.claim(write, lessonId, plan, NOW));
    }

    @Nested
    @DisplayName("submit merge")
    class Merge {

        @Test
        @DisplayName("appends merged_from, replaces the body as a revision and retires each merged lesson merged")
        void mergeChangesExactlyTheStatedFiles() throws Exception {
            create(INTO);
            create(FIRST);
            create(SECOND);
            create(UNRELATED);
            var unrelatedBefore = Files.readAllBytes(pathOf(UNRELATED));
            var body = LessonFixtures.body();
            var evidence = List.of(new Source(Source.Kind.PLAN, plan, null));

            var outcome = inTransaction(write -> LessonMaintenance.merge(write, store, List.of(FIRST, SECOND), INTO,
                    body, evidence, false, actor, NOW));

            var merged = assertInstanceOf(Merged.class, outcome, "the merge takes effect");
            var revised = read(INTO);
            var frontMatter = revised.frontMatter();
            assertAll("the merge",
                    () -> assertEquals(INTO, merged.lessonId(), "the merge names the absorbing lesson"),
                    () -> assertEquals(body, revised.body(), "the absorbing body is the new revision"),
                    () -> assertEquals(2, frontMatter.revision(), "the revision counter is incremented"),
                    () -> assertEquals(2, frontMatter.revisions().size(), "the revision history is appended"),
                    () -> assertEquals(List.of(FIRST, SECOND),
                            frontMatter.mergedFrom().stream().map(LessonFrontMatter.MergedFrom::lessonId).toList(),
                            "merged_from lists the merged lessons in order"),
                    () -> assertEquals(List.of(actor, actor),
                            frontMatter.mergedFrom().stream().map(LessonFrontMatter.MergedFrom::by).toList(),
                            "merged_from records the acting task"),
                    () -> assertEquals(2,
                            frontMatter.sources().stream().filter(source -> source.kind() == Source.Kind.LESSON)
                                    .toList().size(), "the sources include the merged lessons"),
                    () -> assertTrue(frontMatter.sources().stream().anyMatch(source -> source.kind() == Source.Kind.LESSON
                            && FIRST.value().equals(source.ref())), "the first merged lesson is a source"),
                    () -> assertTrue(frontMatter.sources().stream().anyMatch(source -> source.kind() == Source.Kind.LESSON
                            && SECOND.value().equals(source.ref())), "the second merged lesson is a source"),
                    () -> assertEquals(Clock.fixed(NOW, ZoneOffset.UTC).instant().toString(),
                            frontMatter.createdAt().toString(), "the creation instant is unchanged"),
                    () -> assertEquals(2, merged.merged().size(), "both merged lessons are retired"));
            for (var id : List.of(FIRST, SECOND)) {
                var retired = read(id);
                assertAll("merged lesson " + id,
                        () -> assertEquals(Status.RETIRED, retired.frontMatter().status(), "the merged lesson is retired"),
                        () -> assertEquals(Verdict.MERGED, retired.frontMatter().retired().verdict(),
                                "the verdict is merged"),
                        () -> assertEquals(INTO, retired.frontMatter().retired().into(),
                                "the retirement names the absorbing lesson"),
                        () -> assertEquals(actor, retired.frontMatter().retired().by(), "the actor is recorded"));
            }
            assertArrayEquals(unrelatedBefore, Files.readAllBytes(pathOf(UNRELATED)),
                    "the unrelated lesson file is unchanged");
            assertArrayEquals(LessonCodec.encode(revised), Files.readAllBytes(pathOf(INTO)),
                    "the absorbing lesson file is the codec's bytes");
        }

        @Test
        @DisplayName("refuses a claimed lesson with its state and changes nothing")
        void claimedLessonRefused() throws Exception {
            create(INTO);
            create(FIRST);
            claim(INTO);
            var intoBefore = Files.readAllBytes(pathOf(INTO));
            var body = LessonFixtures.body();

            var outcome = withoutCommit(write -> {
                var result = LessonMaintenance.merge(write, store, List.of(FIRST), INTO, body,
                        List.of(LessonFixtures.source()), false, actor, NOW);
                assertTrue(write.targetPaths().isEmpty(), "a refused merge stages no target");
                return result;
            });

            var refused = assertInstanceOf(Refused.class, outcome, "the merge is refused");
            assertAll("the claimed refusal",
                    () -> assertEquals(INTO, refused.lessonId(), "the refusal names the claimed lesson"),
                    () -> assertEquals(LessonResolution.Refusal.CLAIMED, refused.refusal(), "the state is claimed"),
                    () -> assertEquals(plan, refused.claimingPlan(), "the claiming plan is named"),
                    () -> assertArrayEquals(intoBefore, Files.readAllBytes(pathOf(INTO)),
                            "the lesson file is unchanged by the refusal"));
            assertEquals(Status.ACTIVE, read(FIRST).frontMatter().status(), "the merged lesson is untouched");
        }

        @Test
        @DisplayName("refuses a merged lesson that is claimed or not resolved found with its state")
        void mergedLessonRefused() throws Exception {
            create(INTO);
            create(FIRST);
            claim(FIRST);
            var firstBefore = Files.readAllBytes(pathOf(FIRST));

            var claimed = assertInstanceOf(Refused.class, withoutCommit(write -> LessonMaintenance.merge(write, store,
                    List.of(FIRST), INTO, LessonFixtures.body(), List.of(LessonFixtures.source()), false, actor, NOW)),
                    "a claimed merged lesson refuses the merge");
            var absentId = new LessonId("2026-11-02-09-099");
            var absent = assertInstanceOf(Refused.class, withoutCommit(write -> LessonMaintenance.merge(write, store,
                    List.of(absentId), INTO, LessonFixtures.body(), List.of(LessonFixtures.source()), false, actor,
                    NOW)), "an absent merged lesson refuses the merge");
            assertAll("the merged lesson refusals",
                    () -> assertEquals(FIRST, claimed.lessonId(), "the claimed lesson is named"),
                    () -> assertEquals(LessonResolution.Refusal.CLAIMED, claimed.refusal(),
                            "the refusal names the claimed state"),
                    () -> assertEquals(plan, claimed.claimingPlan(), "the claiming plan is named"),
                    () -> assertEquals(absentId, absent.lessonId(), "the absent lesson is named"),
                    () -> assertEquals(LessonResolution.Refusal.ABSENT, absent.refusal(),
                            "the refusal names the absent state"),
                    () -> assertArrayEquals(firstBefore, Files.readAllBytes(pathOf(FIRST)),
                            "the merged lesson file stays unchanged"));
        }

        @Test
        @DisplayName("a merge of a flagged and an unflagged lesson keeps the untrusted mark")
        void mergePropagatesTheUntrustedMark() {
            inTransaction(write -> store.create(write, FIRST,
                    LessonFixtures.newLesson().derivedFromUntrusted(true).build(), CLOCK));
            create(INTO);

            var outcome = inTransaction(write -> LessonMaintenance.merge(write, store, List.of(FIRST), INTO,
                    LessonFixtures.body(), List.of(LessonFixtures.source()), false, actor, NOW));

            var merged = assertInstanceOf(Merged.class, outcome, "the merge of the flagged lesson takes effect");
            assertAll("the untrusted mark",
                    () -> assertTrue(read(INTO).frontMatter().derivedFromUntrusted(),
                            "the merged lesson keeps the untrusted mark"),
                    () -> assertEquals(INTO, merged.lessonId(), "the merge names the absorbing lesson"));
        }

        @Test
        @DisplayName("refuses a retired lesson and changes nothing")
        void retiredLessonRefused() throws Exception {
            create(INTO);
            create(FIRST);
            inTransaction(write -> LessonMaintenance.retire(write, store, FIRST, Verdict.OBSOLETE,
                    LessonFixtures.text(), null, null, actor, NOW));
            var before = Files.readAllBytes(pathOf(FIRST));

            var outcome = withoutCommit(write -> LessonMaintenance.merge(write, store, List.of(FIRST), INTO,
                    LessonFixtures.body(), List.of(LessonFixtures.source()), false, actor, NOW));

            var refused = assertInstanceOf(Refused.class, outcome, "the merge refuses the retired lesson");
            assertAll("the retired refusal",
                    () -> assertEquals(FIRST, refused.lessonId(), "the refusal names the retired lesson"),
                    () -> assertEquals(LessonResolution.Refusal.RETIRED, refused.refusal(),
                            "the refusal names the retired state"),
                    () -> assertArrayEquals(before, Files.readAllBytes(pathOf(FIRST)),
                            "the retired lesson file is unchanged"));
        }

        @Test
        @DisplayName("refuses malformed merge and retire requests before staging")
        // S5778 presumes a checked exception; the refusals here are unchecked IllegalArgumentException.
        @SuppressWarnings("java:S5778")
        void malformedRequestsAreRefused() {
            create(INTO);
            create(FIRST);
            var blank = " ";
            withoutCommit(write -> {
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.merge(write, store, List.of(),
                                INTO, LessonFixtures.body(), List.of(LessonFixtures.source()), false, actor, NOW),
                        "a merge with no ids is refused by its validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.merge(write, store,
                        List.of(INTO), INTO, LessonFixtures.body(), List.of(LessonFixtures.source()), false, actor,
                        NOW), "a merge into itself is refused by its validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.merge(write, store,
                        List.of(FIRST, FIRST), INTO, LessonFixtures.body(), List.of(LessonFixtures.source()), false,
                        actor, NOW), "a merge with a repeated id is refused by its validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.merge(write, store,
                                List.of(FIRST), INTO, blank, List.of(LessonFixtures.source()), false, actor, NOW),
                        "a merge with a blank body is refused by its validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.merge(write, store,
                                List.of(FIRST), INTO, LessonFixtures.body(), List.of(), false, actor, NOW),
                        "a merge with empty sources is refused by its validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.merge(write, store,
                                List.of(FIRST), INTO, LessonFixtures.body(),
                                List.of(new Source(Source.Kind.LESSON, "not-a-lesson", null)), false, actor, NOW),
                        "a malformed lesson citation fails validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.merge(write, store,
                        List.of(FIRST), INTO, LessonFixtures.body(), List.of(LessonFixtures.source()), false,
                        blank, NOW), "a blank actor is refused by the validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.supersede(write, store, FIRST,
                                FIRST, LessonFixtures.text(), actor, NOW),
                        "a supersession into itself is refused by its validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.retire(write, store, FIRST,
                                Verdict.MERGED, LessonFixtures.text(), null, null, actor, NOW),
                        "the merged verdict is refused by the retire validation");
                assertThrows(IllegalArgumentException.class, () -> LessonMaintenance.retire(write, store, FIRST,
                                Verdict.SUPERSEDED, LessonFixtures.text(), null, null, actor, NOW),
                        "the superseded verdict is refused by the retire validation");
                return null;
            });
        }
    }

    @Nested
    @DisplayName("submit supersede and retire")
    class SupersedeAndRetire {

        @Test
        @DisplayName("supersede retires with the verdict superseded and into naming the successor")
        void supersede() {
            create(FIRST);
            create(INTO);
            var reason = LessonFixtures.text();

            var outcome = inTransaction(write -> LessonMaintenance.supersede(write, store, FIRST, INTO,
                    reason, actor, NOW));

            assertInstanceOf(LessonResolution.Retired.class, outcome, "the lesson is retired");
            var retired = read(FIRST).frontMatter().retired();
            assertAll("the supersession",
                    () -> assertEquals(Verdict.SUPERSEDED, retired.verdict(), "the verdict is superseded"),
                    () -> assertEquals(INTO, retired.into(), "the successor is named"),
                    () -> assertEquals(actor, retired.by(), "the actor is recorded"),
                    () -> assertEquals(reason, retired.reason(), "the reason is recorded"));
        }

        @Test
        @DisplayName("refuses a successor that is absent and leaves the lesson active")
        void supersedeRefusesMissingSuccessor() throws Exception {
            create(FIRST);
            var before = Files.readAllBytes(pathOf(FIRST));
            var missing = new LessonId("2026-11-02-09-077");

            var outcome = withoutCommit(write -> LessonMaintenance.supersede(write, store, FIRST, missing,
                    LessonFixtures.text(), actor, NOW));

            var unavailable = assertInstanceOf(Unavailable.class, outcome,
                    "the missing successor refuses the supersession");
            assertAll("the missing successor refusal",
                    () -> assertEquals(missing, unavailable.lessonId(),
                            "the refusal names the missing successor"),
                    () -> assertEquals(LessonResolution.Refusal.ABSENT, unavailable.refusal(),
                            "the refusal names the absent state"),
                    () -> assertEquals(Status.ACTIVE, read(FIRST).frontMatter().status(),
                            "the lesson stays active"),
                    () -> assertArrayEquals(before, Files.readAllBytes(pathOf(FIRST)),
                            "the retiring lesson file stays unchanged"));
        }

        @Test
        @DisplayName("retire records the given verdict and requires the covering clause and input")
        void retireVerdicts() {
            create(FIRST);
            create(SECOND);
            var clause = LessonFixtures.text();
            var input = LessonFixtures.text();

            var retired = inTransaction(write -> LessonMaintenance.retire(write, store, FIRST, Verdict.OBSOLETE,
                    LessonFixtures.text(), null, null, actor, NOW));
            assertThrows(IllegalArgumentException.class, () -> withoutCommit(write -> LessonMaintenance.retire(write,
                            store, SECOND, Verdict.COMPLETELY_COVERED, LessonFixtures.text(), null, null, actor, NOW)),
                    "completely_covered requires its clause and input");
            var covered = inTransaction(write -> LessonMaintenance.retire(write, store, SECOND,
                    Verdict.COMPLETELY_COVERED, LessonFixtures.text(), clause, input, actor, NOW));

            assertInstanceOf(LessonResolution.Retired.class, retired, "the obsolete lesson is retired");
            assertInstanceOf(LessonResolution.Retired.class, covered, "the covered lesson is retired");
            assertAll("the retirements",
                    () -> assertEquals(Verdict.OBSOLETE, read(FIRST).frontMatter().retired().verdict(),
                            "the given verdict is recorded"),
                    () -> assertEquals(Verdict.COMPLETELY_COVERED, read(SECOND).frontMatter().retired().verdict(),
                            "the covered verdict is recorded"),
                    () -> assertEquals(clause, read(SECOND).frontMatter().retired().coveringClause(),
                            "the covering clause is recorded"),
                    () -> assertEquals(input, read(SECOND).frontMatter().retired().coveringInput(),
                            "the covering input is recorded"));
        }

        @Test
        @DisplayName("refuses a claimed or absent lesson with its state and changes nothing")
        void refusals() throws Exception {
            create(FIRST);
            claim(FIRST);
            var before = Files.readAllBytes(pathOf(FIRST));

            var reason = LessonFixtures.text();
            var supersede = withoutCommit(write -> {
                var result = LessonMaintenance.supersede(write, store, FIRST, INTO, reason, actor, NOW);
                assertTrue(write.targetPaths().isEmpty(), "a refused supersession stages no target");
                return result;
            });
            var retire = withoutCommit(write -> {
                var result = LessonMaintenance.retire(write, store, FIRST, Verdict.OBSOLETE, reason, null, null,
                        actor, NOW);
                assertTrue(write.targetPaths().isEmpty(), "a refused retirement stages no target");
                return result;
            });
            var missing = new LessonId("2026-11-02-09-088");
            var absent = withoutCommit(write -> LessonMaintenance.retire(write, store, missing, Verdict.OBSOLETE,
                    reason, null, null, actor, NOW));

            var supersedeUnavailable = assertInstanceOf(Unavailable.class, supersede, "supersede is refused");
            var retireUnavailable = assertInstanceOf(Unavailable.class, retire,
                    "the duplicate retire is refused");
            var absentUnavailable = assertInstanceOf(Unavailable.class, absent, "the absent lesson is refused");
            assertAll("the refusals",
                    () -> assertEquals(LessonResolution.Refusal.CLAIMED, supersedeUnavailable.refusal(),
                            "supersede refuses the claim"),
                    () -> assertEquals(plan, supersedeUnavailable.claimingPlan(), "the claiming plan is named"),
                    () -> assertEquals(LessonResolution.Refusal.CLAIMED, retireUnavailable.refusal(),
                            "retire refuses the claim"),
                    () -> assertEquals(plan, retireUnavailable.claimingPlan(), "the claiming plan is named"),
                    () -> assertEquals(LessonResolution.Refusal.ABSENT, absentUnavailable.refusal(),
                            "the absent state is reported"),
                    () -> assertArrayEquals(before, Files.readAllBytes(pathOf(FIRST)),
                            "the lesson file stays unchanged"));
        }
    }

    @Nested
    @DisplayName("the corpus routing campaign")
    class CorpusRouting {

        private List<RoutingTarget> targets(Disposition first, Disposition second) {
            return List.of(
                    new RoutingTarget(INTO, LessonMaintenance.duplicateKey(read(INTO).frontMatter()), first),
                    new RoutingTarget(FIRST, LessonMaintenance.duplicateKey(read(FIRST).frontMatter()), second));
        }

        @Test
        @DisplayName("records one disposition per lesson keyed on the duplicate key and is a no-op on unchanged input")
        void recordsAndNoOpOnUnchangedInput() {
            create(INTO);
            create(FIRST);
            var derived = targets(Disposition.ROUTED, Disposition.RECLASSIFIED);

            var firstRun = LessonMaintenance.runRouting(derived, List.of(), derived);

            assertAll("the first run",
                    () -> assertFalse(firstRun.noOp(), "the first run writes dispositions"),
                    () -> assertEquals(2, firstRun.newlyRecorded().size(), "one disposition per lesson"),
                    () -> assertEquals(2, firstRun.recorded().size(), "the run holds the records"),
                    () -> assertEquals(derived.stream().map(RoutingTarget::key).sorted().toList(),
                            firstRun.recorded().stream().map(RoutingRecord::key).toList(),
                            "the records are keyed on the duplicate key"));
            var secondRun = LessonMaintenance.runRouting(derived, firstRun.recorded(), derived);

            assertAll("the re-run on unchanged input",
                    () -> assertTrue(secondRun.noOp(), "the re-run changes nothing"),
                    () -> assertTrue(secondRun.newlyRecorded().isEmpty(), "no disposition is written again"),
                    () -> assertEquals(firstRun.recorded(), secondRun.recorded(), "the records stay as they were"));
        }

        @Test
        @DisplayName("keeps one disposition per lesson when two lessons share a duplicate key")
        void duplicateKeysKeepOneDispositionPerLesson() {
            create(INTO);
            create(FIRST);
            var key = LessonMaintenance.duplicateKey(read(INTO).frontMatter());
            var derived = List.of(
                    new RoutingTarget(INTO, key, Disposition.ROUTED),
                    new RoutingTarget(FIRST, key, Disposition.RECLASSIFIED));

            var firstRun = LessonMaintenance.runRouting(derived, List.of(), derived);
            var secondRun = LessonMaintenance.runRouting(derived, firstRun.recorded(), derived);

            assertAll("duplicate keys",
                    () -> assertEquals(2, firstRun.recorded().size(), "both duplicate-key lessons are recorded"),
                    () -> assertEquals(List.of(INTO, FIRST),
                            firstRun.recorded().stream().map(RoutingRecord::lessonId).toList(),
                            "the records are ordered by key then lesson id"),
                    () -> assertEquals(2, firstRun.newlyRecorded().size(), "both dispositions are newly recorded"),
                    () -> assertTrue(secondRun.noOp(), "the re-run on unchanged input is a no-op"));
        }

        @Test
        @DisplayName("reports a dropped recorded disposition instead of treating it as a no-op")
        void droppedRecordIsNotANoOp() {
            create(INTO);
            create(FIRST);
            var derived = targets(Disposition.ROUTED, Disposition.RECLASSIFIED);
            var recorded = LessonMaintenance.runRouting(derived, List.of(), derived).recorded();
            var into = derived.getFirst();

            var run = LessonMaintenance.runRouting(List.of(into), recorded, List.of(into));

            assertAll("the dropped record",
                    () -> assertFalse(run.noOp(), "dropping a recorded disposition is not a no-op"),
                    () -> assertTrue(run.newlyRecorded().isEmpty(), "no disposition is newly recorded"),
                    () -> assertEquals(1, run.droppedRecords().size(), "the dropped record is reported"),
                    () -> assertEquals(FIRST, run.droppedRecords().getFirst().lessonId(),
                            "the dropped record names its lesson"),
                    () -> assertEquals(List.of(into.key()),
                            run.recorded().stream().map(RoutingRecord::key).toList(),
                            "the held records are only the derived ones"));
        }

        @Test
        @DisplayName("reports added and removed ids without adopting them when the population differs")
        void populationDeltaIsReportedWithoutAdopting() {
            create(INTO);
            create(FIRST);
            create(SECOND);
            var derived = List.of(
                    new RoutingTarget(INTO, LessonMaintenance.duplicateKey(read(INTO).frontMatter()),
                            Disposition.ROUTED),
                    new RoutingTarget(FIRST, LessonMaintenance.duplicateKey(read(FIRST).frontMatter()),
                            Disposition.ROUTED));
            var recorded = LessonMaintenance.runRouting(derived, List.of(), derived).recorded();
            var action = List.of(
                    new RoutingTarget(INTO, LessonMaintenance.duplicateKey(read(INTO).frontMatter()),
                            Disposition.ROUTED),
                    new RoutingTarget(SECOND, LessonMaintenance.duplicateKey(read(SECOND).frontMatter()),
                            Disposition.RECLASSIFIED));

            var run = LessonMaintenance.runRouting(derived, recorded, action);

            assertAll("the population delta",
                    () -> assertTrue(run.populationDiffers(), "the run reports a population difference"),
                    () -> assertEquals(List.of(SECOND), run.added(), "the added id is reported"),
                    () -> assertEquals(List.of(FIRST), run.removed(), "the removed id is reported"),
                    () -> assertTrue(run.newlyRecorded().isEmpty(), "the population delta adopts nothing"),
                    () -> assertEquals(recorded, run.recorded(), "the recorded dispositions are not adopted"));
        }
    }

    @Test
    @DisplayName("the duplicate key of a lesson is its component, category and normalised rule or title")
    void duplicateKey() {
        var component = LessonFixtures.text();
        var word = LessonFixtures.text();
        var title = "  " + word + "   " + LessonFixtures.text() + " ";
        var first = LessonFixtures.frontMatterBuilder().component(component).title(title).build();
        var second = LessonFixtures.frontMatterBuilder().component(component).title(title.toLowerCase()).build();
        var other = LessonFixtures.frontMatterBuilder().component(component + LessonFixtures.text()).title(title)
                .build();
        var rule = LessonFixtures.text();
        var archFirst = LessonFixtures.frontMatterBuilder().component(component).category(Category.ARCH_CONSTRAINT)
                .rule(rule.toUpperCase()).title(LessonFixtures.text()).build();
        var archSecond = LessonFixtures.frontMatterBuilder().component(component).category(Category.ARCH_CONSTRAINT)
                .rule(rule).title(LessonFixtures.text()).build();

        assertAll("the duplicate key",
                () -> assertEquals(LessonMaintenance.duplicateKey(first), LessonMaintenance.duplicateKey(second),
                        "case and whitespace normalise to one key"),
                () -> assertNotEquals(LessonMaintenance.duplicateKey(first), LessonMaintenance.duplicateKey(other),
                        "a different component is a different key"),
                () -> assertEquals(LessonMaintenance.duplicateKey(archFirst),
                        LessonMaintenance.duplicateKey(archSecond),
                        "an arch-constraint key uses the normalised rule"));
    }
}
