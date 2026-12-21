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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.function.Consumer;
import java.util.function.Function;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.log.CoreLogMessages.INFO;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.LessonFrontMatter.Retired.LessonState;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonOperatorActs.Accepted;
import de.planmarshall.core.store.LessonOperatorActs.Refused;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The operator's acts on a lesson (Store Schemas § Lesson Record, Lesson-Store Digest, Claim and Retirement; PM-WF-31):
 * an out-of-band edit is a breach until {@code accept-edit} re-baselines the lesson's entry with an audit record, the
 * explicit retirement of a {@code present_unreadable} lesson keeps the original bytes verbatim and refuses a lesson
 * that is not unreadable, and a stale claim is released only after the repaired lesson resolves found.
 * <p>
 * The verdicts, the fixed instant and lesson id, the {@code unknown} members of the minimal front matter and the
 * stated audit event name are the contract; the project, plan, actor, bodies and the original bytes are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Lesson operator acts")
class LessonOperatorActsTest {

    private static final Instant NOW = Instant.parse("2026-11-02T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LessonId LESSON_ID = new LessonId("2026-11-02-09-001");

    @TempDir
    Path base;

    private String project;
    private String plan;
    private String actor;
    private JournalScope lessons;
    private LessonStore store;
    private RecordingLockManager locks;
    private AuditSink audit;
    private Capture<AuditEvent> auditEvents;

    @BeforeEach
    void createStore() throws IOException {
        project = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
        plan = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        actor = "operator-" + CoreGenerators.lowerCaseWords(3, 8).next();
        lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        locks = new RecordingLockManager();
        auditEvents = newCapture(CaptureType.ALL);
        audit = AuditSinkDoubles.capturing(auditEvents);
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

    private void run(Consumer<ScopeTransaction> work) {
        inTransaction(write -> {
            work.accept(write);
            return null;
        });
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

    private LessonResolution locked(LessonId lessonId) {
        return withoutCommit(write -> store.get(write, lessonId));
    }

    /** Records the digest of a file written outside a transaction, as the operator's accept-edit does. */
    private void rebaseline(LessonId lessonId) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            ScopeIntegrity.rebaseline(transaction, lessons, lessonId.fileName(), audit);
        }
    }

    private static byte[] bytesOf(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Nested
    @DisplayName("accept-edit")
    class AcceptEdit {

        @Test
        @DisplayName("an edited lesson is a breach until the act and resolves found with an audit record after it")
        void editedLessonAccepted() throws Exception {
            var original = create(LESSON_ID);
            var originalBytes = Files.readAllBytes(pathOf(LESSON_ID));
            var editedBody = LessonFixtures.body();
            var editedBytes = LessonCodec.encode(new Lesson(original.frontMatter(), editedBody));
            Files.write(pathOf(LESSON_ID), editedBytes);
            var recorded = StoreDigest.of(originalBytes);
            var current = StoreDigest.of(editedBytes);

            var preview = LessonOperatorActs.preview(store, LESSON_ID).orElseThrow();

            assertPreview(preview, recorded, current);
            assertAll("the breach before the act",
                    () -> assertEquals(LessonResolution.State.STORE_TAMPERED, locked(LESSON_ID).state(),
                            "the lesson is listed as a breach"),
                    () -> assertTrue(store.unclaimed().isEmpty(), "a tampered lesson is no candidate"));
            var outcome = withoutCommit(write -> LessonOperatorActs.acceptEdit(write, store, LESSON_ID, current));

            var accepted = assertInstanceOf(Accepted.class, outcome, "the edit is accepted");
            assertAcceptedEdit(accepted, locked(LESSON_ID), editedBody, editedBytes, recorded, current);
            var event = auditEvents.getValues().stream()
                    .filter(value -> AuditEvent.LESSON_REBASELINED.equals(value.event())).findFirst();
            assertTrue(event.isPresent(), "the act records the lesson_rebaselined audit event");
            assertAuditRecord(event.orElseThrow(), recorded, current);
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    INFO.LESSON_EDIT_ACCEPTED.resolveIdentifierString());
        }

        private void assertPreview(LessonOperatorActs.EditPreview preview, StoreDigest recorded, StoreDigest current) {
            assertAll("the preview before the act",
                    () -> assertEquals(pathOf(LESSON_ID), preview.path(), "the preview names the path"),
                    () -> assertEquals(recorded, preview.recorded(), "the preview carries the recorded digest"),
                    () -> assertEquals(current, preview.current(), "the preview carries the current digest"));
        }

        private void assertAcceptedEdit(Accepted accepted, LessonResolution after, String editedBody,
                byte[] editedBytes, StoreDigest recorded, StoreDigest current) {
            var edit = accepted.edit();
            assertAll("the accepted edit",
                    () -> assertEquals(LessonResolution.State.FOUND, accepted.state(), "the lesson resolves found"),
                    () -> assertEquals(editedBody, accepted.lesson().body(), "the accepted body is the edited one"),
                    () -> assertNotNull(edit, "the accepted edit carries the preview"),
                    () -> assertEquals(recorded, edit.recorded(), "the preview carries the recorded digest"),
                    () -> assertEquals(current, edit.current(), "the preview carries the current digest"),
                    () -> assertEquals(LessonResolution.State.FOUND, after.state(), "the store resolves found"),
                    () -> assertEquals(StoreIntegrity.VERIFIED,
                            assertInstanceOf(LessonResolution.Found.class, after,
                                    "the lesson resolves found after the act").integrity(),
                            "the sidecar entry is re-baselined"),
                    () -> assertArrayEquals(editedBytes, Files.readAllBytes(pathOf(LESSON_ID)),
                            "the file is unchanged"),
                    () -> assertEquals(current, DigestSidecar.load(lessons.sidecarFile())
                                    .digest(LESSON_ID.fileName()).orElseThrow(),
                            "the recorded digest is replaced by the current one"));
        }

        private void assertAuditRecord(AuditEvent event, StoreDigest recorded, StoreDigest current) {
            assertAll("the audit record",
                    () -> assertEquals(LESSON_ID.value(), event.details().get(AuditEvent.DETAIL_LESSON_ID),
                            "the audit record names the lesson"),
                    () -> assertEquals(recorded.size(), event.details().get(AuditEvent.DETAIL_RECORDED_SIZE),
                            "the audit record carries the recorded size"),
                    () -> assertEquals(recorded.sha256(), event.details().get(AuditEvent.DETAIL_RECORDED_SHA256),
                            "the audit record carries the recorded digest"),
                    () -> assertEquals(current.size(), event.details().get(AuditEvent.DETAIL_CURRENT_SIZE),
                            "the audit record carries the current size"),
                    () -> assertEquals(current.sha256(), event.details().get(AuditEvent.DETAIL_CURRENT_SHA256),
                            "the audit record carries the current digest"),
                    () -> assertEquals(pathOf(LESSON_ID).toString(), event.details().get(AuditEvent.DETAIL_STORE),
                            "the audit record names the lesson store"));
        }

        @Test
        @DisplayName("refuses an edit whose file changed since the confirmed digest")
        void changedSincePreviewRefused() throws Exception {
            var original = create(LESSON_ID);
            var originalBytes = Files.readAllBytes(pathOf(LESSON_ID));
            var editedBytes = LessonCodec.encode(new Lesson(original.frontMatter(), LessonFixtures.body()));
            Files.write(pathOf(LESSON_ID), editedBytes);

            var outcome = withoutCommit(write -> LessonOperatorActs.acceptEdit(write, store, LESSON_ID,
                    StoreDigest.of(originalBytes)));

            var refused = assertInstanceOf(Refused.class, outcome, "the changed edit is refused");
            assertAll("the changed file refusal",
                    () -> assertEquals(LessonResolution.State.STORE_TAMPERED, refused.state(),
                            "the refusal carries the tampered state"),
                    () -> assertArrayEquals(editedBytes, Files.readAllBytes(pathOf(LESSON_ID)),
                            "the edited lesson file stays unchanged"),
                    () -> assertEquals(StoreDigest.of(originalBytes),
                            DigestSidecar.load(lessons.sidecarFile()).digest(LESSON_ID.fileName()).orElseThrow(),
                            "the recorded digest is not re-baselined"));
        }

        @Test
        @DisplayName("refuses a lesson whose file is deleted out of band")
        void missingLessonRefused() throws Exception {
            create(LESSON_ID);
            Files.delete(pathOf(LESSON_ID));

            var outcome = withoutCommit(write -> LessonOperatorActs.acceptEdit(write, store, LESSON_ID, null));

            var refused = assertInstanceOf(Refused.class, outcome, "the missing lesson file is refused");
            assertAll("the missing file refusal",
                    () -> assertEquals(LessonResolution.State.DELETED_OUT_OF_BAND, refused.state(),
                            "the refusal names the deleted out of band state"),
                    () -> assertFalse(Files.exists(pathOf(LESSON_ID)),
                            "the missing lesson file stays absent"));
        }

        @Test
        @DisplayName("refuses a lesson whose file matches its sidecar entry and changes nothing")
        void uneditedLessonRefused() throws Exception {
            create(LESSON_ID);
            var before = Files.readAllBytes(pathOf(LESSON_ID));

            var outcome = withoutCommit(write ->
                    LessonOperatorActs.acceptEdit(write, store, LESSON_ID, StoreDigest.of(before)));

            assertInstanceOf(Refused.class, outcome, "an unedited lesson is refused");
            assertAll("the refusal",
                    () -> assertArrayEquals(before, Files.readAllBytes(pathOf(LESSON_ID)),
                            "the unedited lesson file stays unchanged"),
                    () -> assertFalse(auditEvents.getValues().stream()
                                    .anyMatch(value -> AuditEvent.LESSON_REBASELINED.equals(value.event())),
                            "no audit record was written"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO, LessonOperatorActs.class));
        }
    }

    @Nested
    @DisplayName("the explicit retirement of a present_unreadable lesson")
    class RetireUnreadable {

        @Test
        @DisplayName("keeps the original bytes verbatim as the body and writes the minimal valid front matter")
        void retirementKeepsTheOriginalBytesVerbatim() throws Exception {
            create(LESSON_ID);
            var original = "# " + LessonFixtures.text() + "\n\n" + LessonFixtures.body();
            Files.write(pathOf(LESSON_ID), bytesOf(original));
            rebaseline(LESSON_ID);
            var verdict = Verdict.OBSOLETE;
            var reason = LessonFixtures.text();

            var outcome = inTransaction(write -> LessonOperatorActs.retireUnreadable(write, store, LESSON_ID, verdict,
                    reason, null, null, actor, NOW));

            var accepted = assertInstanceOf(Accepted.class, outcome, "the retirement takes effect");
            var lesson = accepted.lesson();
            var frontMatter = lesson.frontMatter();
            var bytes = Files.readAllBytes(pathOf(LESSON_ID));
            var decoded = assertInstanceOf(LessonCodec.Readable.class, LessonCodec.decode(bytes),
                    "the retired lesson decodes");
            assertAll("the minimal valid front matter",
                    () -> assertEquals(LESSON_ID, frontMatter.lessonId(), "the lesson id is the file name's id"),
                    () -> assertEquals("unknown", frontMatter.title(), "the title is unknown"),
                    () -> assertEquals("unknown", frontMatter.component(), "the component is unknown"),
                    () -> assertEquals(Status.RETIRED, frontMatter.status(), "the status is retired"),
                    () -> assertTrue(frontMatter.derivedFromUntrusted(),
                            "the unreadable content stays marked untrusted"),
                    () -> assertEquals(LessonState.PRESENT_UNREADABLE, frontMatter.retired().lessonState(),
                            "the lesson state is present_unreadable"),
                    () -> assertEquals(verdict, frontMatter.retired().verdict(), "the verdict is recorded"),
                    () -> assertEquals(actor, frontMatter.retired().by(), "the actor is recorded"),
                    () -> assertEquals(reason, frontMatter.retired().reason(), "the reason is recorded"),
                    () -> assertEquals(original, lesson.body(), "the original bytes are the body"),
                    () -> assertEquals(original, decoded.lesson().body(),
                            "the written file keeps the original body verbatim"),
                    () -> assertEquals(StoreDigest.of(bytes), DigestSidecar.load(lessons.sidecarFile())
                                    .digest(LESSON_ID.fileName()).orElseThrow(),
                            "the digest sidecar covers the rewritten file"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    INFO.LESSON_UNREADABLE_RETIRED.resolveIdentifierString());
        }

        @Test
        @DisplayName("refuses a retirement of a lesson that is not unreadable and changes nothing")
        void notUnreadableRefused() throws Exception {
            create(LESSON_ID);
            var before = Files.readAllBytes(pathOf(LESSON_ID));

            var outcome = withoutCommit(write -> {
                var result = LessonOperatorActs.retireUnreadable(write, store, LESSON_ID, Verdict.OBSOLETE,
                        LessonFixtures.text(), null, null, actor, NOW);
                assertTrue(write.targetPaths().isEmpty(), "a refused retirement stages no target");
                return result;
            });

            var refused = assertInstanceOf(Refused.class, outcome, "a found lesson is refused");
            assertAll("the refusal",
                    () -> assertEquals(LessonResolution.State.FOUND, refused.state(),
                            "the refusal names the found state"),
                    () -> assertEquals("the lesson is not present_unreadable", refused.reason(),
                            "the refusal states the reason"),
                    () -> assertArrayEquals(before, Files.readAllBytes(pathOf(LESSON_ID)),
                            "the found lesson file stays unchanged"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO, LessonOperatorActs.class));
        }

        @Test
        @DisplayName("requires the covering clause and input of completely_covered")
        void completelyCoveredRequiresItsMembers() throws Exception {
            create(LESSON_ID);
            Files.write(pathOf(LESSON_ID), bytesOf("# " + LessonFixtures.text() + "\n"));
            rebaseline(LESSON_ID);

            assertThrows(IllegalArgumentException.class, () -> withoutCommit(write -> LessonOperatorActs
                    .retireUnreadable(write, store, LESSON_ID, Verdict.COMPLETELY_COVERED, LessonFixtures.text(), null,
                            null, actor, NOW)), "completely_covered requires its clause and input");
        }

        @Test
        @DisplayName("refuses non-UTF-8 bytes that cannot be kept verbatim as a body")
        void nonUtf8BytesAreRefused() throws Exception {
            create(LESSON_ID);
            var invalid = new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) 0xFD};
            Files.write(pathOf(LESSON_ID), invalid);
            rebaseline(LESSON_ID);

            assertThrows(IllegalArgumentException.class, () -> withoutCommit(write -> LessonOperatorActs
                    .retireUnreadable(write, store, LESSON_ID, Verdict.OBSOLETE, LessonFixtures.text(), null, null,
                            actor, NOW)), "non-UTF-8 unreadable bytes are refused for the body");
            assertArrayEquals(invalid, Files.readAllBytes(pathOf(LESSON_ID)),
                    "the refused non-UTF-8 file stays unchanged");
        }
    }

    @Nested
    @DisplayName("the release of a stale claim")
    class ReleaseStaleClaim {

        @Test
        @DisplayName("is refused before the repair and accepted once the repaired lesson resolves found")
        void releaseAfterRepair() throws Exception {
            create(LESSON_ID);
            run(write -> store.claim(write, LESSON_ID, plan, NOW));
            var claimed = read(LESSON_ID);
            var claimedBytes = LessonCodec.encode(claimed);
            var corrupt = "# " + LessonFixtures.text() + "\n";
            Files.write(pathOf(LESSON_ID), bytesOf(corrupt));
            rebaseline(LESSON_ID);

            var refused = withoutCommit(write -> {
                var result = LessonOperatorActs.releaseStaleClaim(write, store, LESSON_ID, plan);
                assertTrue(write.targetPaths().isEmpty(), "a refused release stages no target");
                return result;
            });

            var refusal = assertInstanceOf(Refused.class, refused, "the release before the repair is refused");
            assertAll("the refusal before the repair",
                    () -> assertEquals(LessonResolution.State.PRESENT_UNREADABLE, refusal.state(),
                            "the lesson is present_unreadable"),
                    () -> assertArrayEquals(bytesOf(corrupt), Files.readAllBytes(pathOf(LESSON_ID)),
                            "the corrupt file is unchanged"));
            Files.write(pathOf(LESSON_ID), claimedBytes);
            rebaseline(LESSON_ID);
            assertEquals(LessonResolution.State.FOUND, locked(LESSON_ID).state(),
                    "the repaired lesson resolves found");

            var accepted = inTransaction(write -> LessonOperatorActs.releaseStaleClaim(write, store, LESSON_ID, plan));

            var released = assertInstanceOf(Accepted.class, accepted, "the release after the repair is accepted");
            var stored = read(LESSON_ID);
            assertAll("the released stale claim",
                    () -> assertEquals(LessonResolution.State.FOUND, released.state(), "the lesson resolves found"),
                    () -> assertNull(stored.frontMatter().claim(), "the claim is cleared"),
                    () -> assertEquals(Status.ACTIVE, stored.frontMatter().status(), "the lesson stays active"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                    INFO.LESSON_STALE_CLAIM_RELEASED.resolveIdentifierString());
        }

        @Test
        @DisplayName("refuses a claim of another plan and an unclaimed lesson with their states")
        void releaseRefusalsNameTheirStates() {
            create(LESSON_ID);
            run(write -> store.claim(write, LESSON_ID, plan, NOW));
            var otherPlan = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
            var unclaimedId = new LessonId("2026-11-02-09-002");
            create(unclaimedId);

            var wrongPlan = withoutCommit(write -> LessonOperatorActs.releaseStaleClaim(write, store, LESSON_ID,
                    otherPlan));
            var unclaimed = withoutCommit(write -> LessonOperatorActs.releaseStaleClaim(write, store, unclaimedId,
                    plan));

            var claimedRefused = assertInstanceOf(Refused.class, wrongPlan, "the other plan's claim is refused");
            var unclaimedRefused = assertInstanceOf(Refused.class, unclaimed, "the unclaimed lesson is refused");
            assertAll("the release refusals",
                    () -> assertEquals("claimed", claimedRefused.reason(), "the refusal names the claimed state"),
                    () -> assertEquals(plan, claimedRefused.claimingPlan(), "the claiming plan is named"),
                    () -> assertEquals("unclaimed", unclaimedRefused.reason(),
                            "the refusal names the unclaimed state"));
        }
    }

}
