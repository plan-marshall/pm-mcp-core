/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.DigestSidecar;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonCodec;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Remedy;
import de.planmarshall.core.store.LessonFrontMatter.Retired;
import de.planmarshall.core.store.LessonFrontMatter.Retired.LessonState;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.LessonSubmission.CreatingTransition;
import de.planmarshall.core.store.LessonSubmission.Submission;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ScopeIntegrity;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The retired-lesson-bodies step of the periodic sweep (Store Schemas § Lesson Record, Retirement; Store Schemas §
 * Evidence-Based Removal Sweeps): a retired lesson older than {@code retention.retired_lesson_bodies_days} loses its
 * body and keeps its front matter and its file with its digest entry consistent, a younger, active, claimed or
 * unreadable lesson keeps theirs (the boundary instant both ways), a body removed once is not removed again, each
 * removal is logged by its {@code LogRecord} and carries its audit record, and the listing names exactly the bodies
 * the run removes.
 * <p>
 * The retention window, the kind of the listing and the log identifier are the contract; the project, instants,
 * bodies, ids and the actor are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Retired lesson bodies sweep")
class RetiredLessonBodiesSweepTest {

    private static final String RETIRED_LESSON_BODY = "retired_lesson_body";
    private static final int RETENTION_DAYS = 30;

    @TempDir
    Path base;

    private Instant now;
    private Clock clock;
    private String projectId;
    private String actor;
    private JournalScope lessons;
    private LessonStore store;
    private FileLockManager locks;
    private Capture<AuditEvent> auditEvents;
    private AuditSink audit;
    private RetiredLessonBodiesSweep sweep;

    @BeforeEach
    void create() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_900_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        projectId = RuntimeGenerators.projectIds().next();
        actor = "operator-" + Generators.letterStrings(3, 10).next();
        lessons = JournalScope.lessons(base, projectId);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        auditEvents = newCapture(CaptureType.ALL);
        audit = AuditSinkDoubles.capturing(auditEvents);
        locks = new FileLockManager(audit);
        sweep = new RetiredLessonBodiesSweep(base, locks, audit, clock,
                new SweepRetention(90, 5, RETENTION_DAYS, 90));
    }

    private <T> T inTransaction(Function<ScopeTransaction, T> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            var write = ScopeTransaction.open(transaction, lessons, audit, clock);
            var result = work.apply(write);
            write.commit();
            return result;
        }
    }

    private LessonId createActive() {
        var submission = Submission.builder()
                .title(Generators.letterStrings(1, 20).next())
                .component(Generators.letterStrings(1, 20).next())
                .category(Category.BUG)
                .rule(null)
                .remedy(new Remedy(Remedy.Kind.CHECK, Generators.letterStrings(10, 40).next(), null))
                .provenance(Provenance.RUN_ARTIFACT)
                .body("# Lesson\n\n" + Generators.letterStrings(1, 30).next())
                .build();
        var facts = CreatingTransition.builder()
                .planId("plan-" + Generators.letterStrings(3, 10).next())
                .references(List.of())
                .writingTaskGivenUntrustedText(false)
                .planReadThirdPartyContent(false)
                .build();
        var outcome = inTransaction(write -> new LessonSubmission(store, Set.of(), "1.0.0").submit(write, submission,
                facts, clock));
        return assertInstanceOf(LessonSubmission.Created.class, outcome, "the lesson is created").lessonId();
    }

    private void retire(LessonId lessonId, Instant retiredAt) {
        inTransaction(write -> store.retire(write, lessonId, Retired.builder()
                .at(retiredAt)
                .by(actor)
                .verdict(Verdict.OBSOLETE)
                .into(null)
                .reason(Generators.letterStrings(5, 30).next())
                .coveringClause(null)
                .coveringInput(null)
                .lessonState(LessonState.FOUND)
                .build()));
    }

    private void claim(LessonId lessonId) {
        inTransaction(write -> store.claim(write, lessonId,
                "plan-" + CoreGenerators.lowerCaseWords(3, 10).next(), now));
    }

    private Path pathOf(LessonId lessonId) {
        return LockKey.projectStore(base, projectId).resolve("lessons").resolve(lessonId.fileName());
    }

    private LessonResolution.Found found(LessonId lessonId) {
        return assertInstanceOf(LessonResolution.Found.class, store.get(lessonId), "the lesson resolves found");
    }

    private static List<String> ids(List<ResidueLister.Candidate> candidates) {
        return candidates.stream().map(ResidueLister.Candidate::id).toList();
    }

    private List<AuditEvent> removalEvents() {
        return auditEvents.getValues().stream()
                .filter(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())).toList();
    }

    @Test
    @DisplayName("removes an older retired lesson's body, keeps the boundary, younger, active, claimed and unreadable ones")
    void boundaryAndUntouchedLessons() throws Exception {
        var older = createActive();
        retire(older, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1));
        var boundary = createActive();
        retire(boundary, now.minus(RETENTION_DAYS, ChronoUnit.DAYS));
        var younger = createActive();
        retire(younger, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).plusSeconds(1));
        var active = createActive();
        var claimed = createActive();
        claim(claimed);
        var unreadable = createActive();
        var corrupt = "# Unreadable " + Generators.letterStrings(1, 20).next();
        Files.writeString(pathOf(unreadable), corrupt);
        var unreadableBytes = Files.readAllBytes(pathOf(unreadable));
        var olderFrontMatter = found(older).lesson().frontMatter();
        var otherBytes = new ArrayList<byte[]>();
        for (var kept : List.of(boundary, younger, active, claimed)) {
            otherBytes.add(Files.readAllBytes(pathOf(kept)));
        }

        var listed = sweep.list(projectId, now);

        assertAll("the listing",
                () -> assertEquals(List.of(older.value()), ids(listed), "only the older retired lesson is listed here"),
                () -> assertEquals(RETIRED_LESSON_BODY, listed.getFirst().kind(), "the kind names the residue item"),
                () -> assertTrue(listed.getFirst().evidence().contains("retired at "),
                        "the evidence is the recorded retirement"));
        var outcome = sweep.run(projectId, now);

        var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the sweep reports a done outcome");
        assertTrue(done.report().startsWith("retired lesson bodies: removed 1"),
                "the sweep report names one removed body");
        assertRemovedBody(older, olderFrontMatter);
        assertUntouchedLessons(List.of(boundary, younger, active, claimed), otherBytes, unreadable,
                unreadableBytes);
        assertRemovalAudit(older);
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                INFO.RETIRED_LESSON_BODY_REMOVED.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, older.value());
    }

    private void assertRemovedBody(LessonId older, LessonFrontMatter olderFrontMatter) throws IOException {
        var bytes = Files.readAllBytes(pathOf(older));
        var decoded = assertInstanceOf(LessonCodec.Readable.class, LessonCodec.decode(bytes),
                "the body-less retired lesson still decodes");
        var after = decoded.lesson();
        assertAll("the removed body",
                () -> assertTrue(after.body().isBlank(), "the removed lesson body is blank"),
                () -> assertEquals(olderFrontMatter, after.frontMatter(), "the front matter is unchanged"),
                () -> assertEquals(Status.RETIRED, after.frontMatter().status(), "the lesson stays retired"),
                () -> assertEquals(Optional.of(StoreDigest.of(bytes)),
                        DigestSidecar.load(lessons.sidecarFile()).digest(older.fileName()),
                        "the digest entry stays consistent"),
                () -> assertInstanceOf(LessonResolution.EmptyShell.class, store.get(older),
                        "the removed body resolves an empty shell"));
    }

    private void assertUntouchedLessons(List<LessonId> kept, List<byte[]> otherBytes, LessonId unreadable,
            byte[] unreadableBytes) throws IOException {
        for (var index = 0; index < otherBytes.size(); index++) {
            var id = kept.get(index);
            assertArrayEquals(otherBytes.get(index), Files.readAllBytes(pathOf(id)),
                    "the untouched lesson keeps its original bytes");
        }
        assertArrayEquals(unreadableBytes, Files.readAllBytes(pathOf(unreadable)),
                "the unreadable lesson is untouched");
    }

    private void assertRemovalAudit(LessonId older) {
        var events = removalEvents();
        assertAll("the audit and log records",
                () -> assertEquals(1, events.size(), "one removal audit record is written"),
                () -> assertEquals(RETIRED_LESSON_BODY, events.getFirst().details().get(AuditEvent.DETAIL_KIND),
                        "the audit record names the kind"),
                () -> assertEquals(older.value(), events.getFirst().details().get(AuditEvent.DETAIL_ID),
                        "the audit record names the lesson"),
                () -> assertTrue(events.getFirst().details().containsKey(AuditEvent.DETAIL_TRANSACTION_ID),
                        "the audit record carries its transaction id"));
    }

    @Test
    @DisplayName("does not remove a body twice and reports the sweep as done")
    void bodyRemovedOnceIsNotRemovedAgain() throws Exception {
        var retired = createActive();
        retire(retired, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1));
        sweep.run(projectId, now);
        var bytes = Files.readAllBytes(pathOf(retired));
        var digest = DigestSidecar.load(lessons.sidecarFile()).digest(retired.fileName());
        var events = removalEvents().size();

        var listing = sweep.list(projectId, now);
        var outcome = sweep.run(projectId, now);

        var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the second pass is a done outcome");
        assertAll("the second pass",
                () -> assertTrue(listing.isEmpty(), "the removed body is not listed a second time"),
                () -> assertEquals("retired lesson bodies: none", done.report(),
                        "the second pass reports the sweep as done"),
                () -> assertArrayEquals(bytes, Files.readAllBytes(pathOf(retired)), "the retired file is unchanged"),
                () -> assertEquals(digest, DigestSidecar.load(lessons.sidecarFile()).digest(retired.fileName()),
                        "the digest entry of the retired lesson is unchanged"),
                () -> assertEquals(events, removalEvents().size(), "no second removal audit record is written"));
    }

    private void rebaseline(LessonId lessonId) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            ScopeIntegrity.rebaseline(transaction, lessons, lessonId.fileName(), audit);
        }
    }

    @Test
    @DisplayName("skips a candidate whose recorded retirement changed before its removal")
    void changedEvidenceIsSkipped() {
        var retired = createActive();
        var oldAt = now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1);
        retire(retired, oldAt);
        var lesson = found(retired).lesson();
        var changed = Retired.builder().at(oldAt.plusSeconds(60)).by(actor).verdict(Verdict.OBSOLETE).into(null)
                .reason(Generators.letterStrings(5, 30).next()).coveringClause(null).coveringInput(null)
                .lessonState(LessonState.FOUND).build();
        LockManager manager = createMock(LockManager.class);
        expect(manager.openTransaction()).andAnswer(() -> locks.openTransaction());
        expect(manager.openTransaction()).andAnswer(() -> {
            Files.write(pathOf(retired),
                    LessonCodec.encode(new Lesson(lesson.frontMatter().toBuilder().retired(changed).build(),
                            lesson.body())));
            rebaseline(retired);
            return locks.openTransaction();
        });
        replay(manager);
        var hookSweep = new RetiredLessonBodiesSweep(base, manager, audit, clock,
                new SweepRetention(90, 5, RETENTION_DAYS, 90));

        var outcome = hookSweep.run(projectId, now);

        var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome,
                "the evidence-changed candidate is skipped with a done result");
        assertAll("the changed candidate",
                () -> assertTrue(done.report().contains("kept: evidence changed"),
                        "the report names the changed evidence"),
                () -> assertEquals(0, removalEvents().size(), "no removal audit record is written"),
                () -> assertTrue(!found(retired).lesson().body().isBlank(),
                        "the unchanged body is kept in the lesson"));
    }

    @Test
    @DisplayName("recovers a journal left by an owed audit record before discovering candidates")
    void journalLeftByAuditFailureIsRecovered() throws Exception {
        var retired = createActive();
        retire(retired, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1));
        AuditSink refusing = createMock(AuditSink.class);
        refusing.append(anyObject(AuditEvent.class));
        expectLastCall().andThrow(new UncheckedIOException(new IOException("audit refused")));
        replay(refusing);
        var failing = new RetiredLessonBodiesSweep(base, locks, refusing, clock,
                new SweepRetention(90, 5, RETENTION_DAYS, 90));

        var first = failing.run(projectId, now);

        var failed = assertInstanceOf(RecoveryStep.Outcome.Failed.class, first,
                "the owed audit record fails the step");
        assertAll("the owed audit failure",
                () -> assertTrue(failed.reason().contains("audit record of lesson " + retired.value()),
                        "the failure names the owed audit record"),
                () -> assertTrue(failed.reason().contains("removed before the fault: [lesson " + retired.value() + "]"),
                        "the failure names the removed lesson"),
                () -> assertTrue(Files.exists(lessons.journalFile()), "the journal stays for retry"));
        Capture<AuditEvent> retryEvents = newCapture(CaptureType.ALL);
        var retry = new RetiredLessonBodiesSweep(base, locks, AuditSinkDoubles.capturing(retryEvents), clock,
                new SweepRetention(90, 5, RETENTION_DAYS, 90));

        var second = retry.run(projectId, now);

        var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, second,
                "the retry recovers the journal and reports done");
        assertAll("the recovered journal",
                () -> assertFalse(Files.exists(lessons.journalFile()), "the recovered journal is removed"),
                () -> assertEquals("retired lesson bodies: none", done.report(),
                        "the retry finds no body left to remove"),
                () -> assertTrue(retryEvents.getValues().stream()
                        .anyMatch(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())),
                        "the owed audit record is delivered by the recovery"));
    }

    @Test
    @DisplayName("reports what was removed before a fault in the middle of the run")
    void partialRemovalFaultReportsWhatWasRemoved() {
        var first = createActive();
        retire(first, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1));
        var second = createActive();
        retire(second, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1));
        LockManager manager = createMock(LockManager.class);
        expect(manager.openTransaction()).andAnswer(() -> locks.openTransaction());
        expect(manager.openTransaction()).andAnswer(() -> locks.openTransaction());
        expect(manager.openTransaction()).andThrow(new IllegalStateException("lock unavailable"));
        replay(manager);
        var failing = new RetiredLessonBodiesSweep(base, manager, audit, clock,
                new SweepRetention(90, 5, RETENTION_DAYS, 90));

        var outcome = failing.run(projectId, now);

        var failed = assertInstanceOf(RecoveryStep.Outcome.Failed.class, outcome,
                "the lock fault fails the step");
        assertAll("the partial removal",
                () -> assertTrue(failed.reason().contains("removed before the fault: [lesson " + first.value() + "]"),
                        "the failure report names the removed first lesson"),
                () -> assertFalse(failed.reason().contains(second.value()),
                        "the unstarted second lesson is not reported removed"),
                () -> assertInstanceOf(LessonResolution.EmptyShell.class, store.get(first),
                        "the first lesson body is removed"),
                () -> assertTrue(!found(second).lesson().body().isBlank(),
                        "the second lesson keeps its body"));
    }

    @Test
    @DisplayName("reports an unreadable lesson store as a failed outcome")
    void unreadableStoreFails() throws Exception {
        var retired = createActive();
        retire(retired, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1));
        Files.writeString(lessons.sidecarFile(), Generators.letterStrings(5, 30).next());

        var outcome = sweep.run(projectId, now);

        var failed = assertInstanceOf(RecoveryStep.Outcome.Failed.class, outcome,
                "the unreadable store fails the step");
        assertTrue(failed.reason().startsWith("retired lesson bodies not swept"),
                "the failure report names the sweep step");
    }

    @Test
    @DisplayName("the listing names exactly the bodies the run removes")
    void listingNamesExactlyTheRemovedBodies() {
        var first = createActive();
        retire(first, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(1));
        var kept = createActive();
        retire(kept, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).plusSeconds(1));
        var second = createActive();
        retire(second, now.minus(RETENTION_DAYS, ChronoUnit.DAYS).minusSeconds(2));

        var listed = sweep.list(projectId, now);
        var outcome = sweep.run(projectId, now);

        var removed = removalEvents().stream().map(event -> event.details().get(AuditEvent.DETAIL_ID)).toList();
        assertAll("the list-apply equality",
                () -> assertEquals(2, listed.size(), "the listing names both removable lesson bodies"),
                () -> assertEquals(listed.stream().map(ResidueLister.Candidate::id).sorted().toList(),
                        removed.stream().sorted().toList(), "the run removes exactly the listed lesson bodies"),
                () -> assertTrue(ids(listed).containsAll(List.of(first.value(), second.value())),
                        "both older retired lessons are listed as candidates"),
                () -> assertTrue(!ids(listed).contains(kept.value()), "the boundary retired lesson is not listed"),
                () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the run reports a done outcome"));
    }
}
