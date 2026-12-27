/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.easymock.EasyMock.createNiceMock;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.PendingEntryCreation;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.primitive.StartSources.LessonAvailable;
import de.planmarshall.workflow.primitive.StartSources.LessonCheck;
import de.planmarshall.workflow.primitive.StartSources.LessonUnavailable;
import de.planmarshall.workflow.primitive.StartSources.PremiseAnswer;
import de.planmarshall.workflow.primitive.StartSources.PremiseTargets;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.screening.IngestionDoubles;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The lesson and local-changes source branches: each lesson branch (unavailable with its state, premise gone, use
 * anyway, retire, remove), the remedy kind check in the manifest source, and the clean and changed local-changes
 * checkouts.
 */
@EnableGeneratorController
@DisplayName("Lesson and local-changes sources")
class StartSourceLessonLocalTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path base;

    private EntryId entryId;
    private JournalScope workspace;
    private PendingEntryStore entries;
    private TestLocks locks;
    private AuditSink audit;
    private JournalScope lessons;
    private LessonStore lessonStore;

    @BeforeEach
    void setUp() throws Exception {
        workspace = JournalScope.workspace(base, PROJECT);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        entries = new PendingEntryStore(workspace);
        locks = new TestLocks();
        audit = createNiceMock(AuditSink.class);
        entryId = new EntryId("ent-%016x".formatted(0x3abcL));
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var tx = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            entries.create(tx, PendingEntryRecord.builder().entryId(entryId)
                    .kind(PendingEntryRecord.Kind.PLAN).createdAt(NOW).updatedAt(NOW)
                    .bootstrap(Bootstrap.builder().state("start.sources").callStack(List.of()).facts("{}")
                            .options("{}").build())
                    .build());
            tx.commit();
        }
        lessons = JournalScope.lessons(base, PROJECT);
        Files.createDirectories(lessons.pathBase());
        lessonStore = new LessonStore(lessons);
    }

    private <T> T inWorkspace(Function<ScopeTransaction, T> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var tx = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            var result = work.apply(tx);
            tx.commit();
            return result;
        }
    }

    private PremiseTargets targets(ScopeTransaction lessonTx, LessonId lessonId, ScopeTransaction entryTx) {
        return PremiseTargets.builder().lessonStore(lessonStore).lessonTx(lessonTx).lessonId(lessonId)
                .entryTx(entryTx).entries(entries).entryId(entryId).validation(IngestionDoubles.validator()).build();
    }

    private Lesson createLesson(boolean untrusted) {
        var remedy = new LessonFrontMatter.Remedy(LessonFrontMatter.Remedy.Kind.CHECK,
                "add a deterministic check for the trap", null);
        var submitted = LessonSubmission.Submission.builder().title("A lesson").component("core")
                .category(LessonFrontMatter.Category.BUG).rule(null).remedy(remedy)
                .provenance(LessonFrontMatter.Provenance.OPERATOR_ACTION).body("the lesson body").build();
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        var facts = LessonSubmission.CreatingTransition.builder().planId(planId)
                .references(List.of(new LessonFrontMatter.Source(LessonFrontMatter.Source.Kind.OPERATOR_ACTION,
                        "test", null)))
                .writingTaskGivenUntrustedText(untrusted).planReadThirdPartyContent(false).build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            var outcome = new LessonSubmission(lessonStore, Set.of(), "0.1").submit(tx, submitted, facts, CLOCK);
            tx.commit();
            return assertInstanceOf(LessonSubmission.Created.class, outcome, "The lesson is created").lesson();
        }
    }

    @Test
    @DisplayName("Should refuse a claimed and a retired lesson with their states")
    void unavailableClaimedAndRetiredLesson() {
        var claimedId = createLesson(false).frontMatter().lessonId();
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            lessonStore.claim(tx, claimedId, "plan-one", NOW);
            tx.commit();
        }
        var retiredId = createLesson(false).frontMatter().lessonId();
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            lessonStore.retire(tx, retiredId, LessonFrontMatter.Retired.builder().at(NOW).by("operator")
                    .verdict(LessonFrontMatter.Retired.Verdict.OBSOLETE).reason("no longer applies")
                    .lessonState(LessonFrontMatter.Retired.LessonState.FOUND).build());
            tx.commit();
        }

        LessonCheck claimed;
        LessonCheck retired;
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            claimed = StartSources.checkLesson(lessonStore, tx, claimedId);
            retired = StartSources.checkLesson(lessonStore, tx, retiredId);
        }

        assertEquals("claimed", assertInstanceOf(LessonUnavailable.class, claimed, "The claimed lesson is unavailable")
                .cause(), "A claimed lesson should report claimed");
        assertEquals("retired", assertInstanceOf(LessonUnavailable.class, retired, "The retired lesson is unavailable")
                .cause(), "A retired lesson should report retired");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"absent", "untracked", "store_tampered", "deleted_out_of_band"})
    @DisplayName("Should answer the choice of a lesson and the re-check of the start with one refusal per state")
    void oneRefusalPerState(String state) throws Exception {
        // The state names are the contract of the refusal; each state is made on the real store.
        var lessonId = createLesson(false).frontMatter().lessonId();
        var file = assertInstanceOf(LessonResolution.Found.class, lessonStore.get(lessonId), "Control: it is found")
                .path();
        switch (state) {
            case "absent" -> lessonId = new LessonId("2020-01-01-00-001");
            case "untracked" -> {
                lessonId = new LessonId("2020-01-01-00-002");
                Files.copy(file, file.resolveSibling(lessonId.value() + ".md"));
            }
            case "store_tampered" -> Files.writeString(file, Files.readString(file) + "changed");
            default -> Files.delete(file);
        }

        LessonCheck check;
        LessonResolution resolution;
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            check = StartSources.checkLesson(lessonStore, tx, lessonId);
            resolution = lessonStore.get(tx, lessonId);
        }

        assertEquals(state, assertInstanceOf(LessonUnavailable.class, check, "The lesson should be unavailable")
                .cause(), "The choice should name the state");
        assertEquals(Optional.of(state), StartGate.lessonRefusal(resolution), "The re-check should name the state");
    }

    @Test
    @DisplayName("Should send a gone premise to the wait and each answer to its end")
    void premiseBranches() throws Exception {
        var lesson = createLesson(false);
        var lessonId = lesson.frontMatter().lessonId();

        var gone = StartSources.checkPremise(List.of("src/A.java", "src/B.java"),
                path -> !"src/B.java".equals(path));
        var premiseGone = assertInstanceOf(StartSources.PremiseGone.class, gone, "A missing cited file is gone");
        assertTrue(premiseGone.evidence().contains("src/B.java"), "The evidence should name the missing reference");

        var use = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.premiseAnswer(PremiseAnswer.USE, lesson, premiseGone.evidence(),
                        targets(null, lessonId, tx), NOW), "Use should store the lesson"));
        assertTrue(use.source().reference().contains("add a deterministic check for the trap"),
                "A check remedy should be in the manifest source");
        assertTrue(use.source().reference().contains("check"),
                "The remedy reference should name its kind");

        var manifestBefore = entries.readSources(entryId).orElseThrow();
        var filesBefore = sourceFiles();
        var remove = StartSources.premiseAnswer(PremiseAnswer.REMOVE, lesson, premiseGone.evidence(),
                targets(null, lessonId, null), NOW);
        assertEquals("source-lesson.done", assertInstanceOf(StoreOutcome.None.class, remove,
                "Remove should add no source").target(), "Remove should end the lesson's unit");
        assertEquals(manifestBefore, entries.readSources(entryId).orElseThrow(),
                "Remove should leave the manifest as it was");
        assertEquals(filesBefore, sourceFiles(), "Remove should leave the source files as they were");
        assertEquals(lesson, assertInstanceOf(LessonResolution.Found.class, lessonStore.get(lessonId),
                "Remove should keep the lesson").lesson(), "Remove should leave the lesson as it was");

        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            var retired = StartSources.premiseAnswer(PremiseAnswer.RETIRE, lesson, premiseGone.evidence(),
                    targets(tx, lessonId, null), NOW);
            tx.commit();
            assertInstanceOf(StoreOutcome.None.class, retired, "Retire should add no source");
        }
        var resolution = lessonStore.get(lessonId);
        assertTrue(resolution instanceof LessonResolution.Found found
                && found.lesson().frontMatter().status() == LessonFrontMatter.Status.RETIRED,
                "The lesson store should hold the retired lesson");
    }

    @Test
    @DisplayName("Should fail the retirement of a lesson another plan claimed meanwhile and leave it claimed")
    void retireOfALessonClaimedMeanwhile() {
        var lesson = createLesson(false);
        var lessonId = lesson.frontMatter().lessonId();
        var claimant = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        StoreOutcome outcome;
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            lessonStore.claim(tx, lessonId, claimant, NOW);
            tx.commit();
        }
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            outcome = StartSources.premiseAnswer(PremiseAnswer.RETIRE, lesson, "missing: src/B.java",
                    targets(tx, lessonId, null), NOW);
        }

        var failed = assertInstanceOf(StoreOutcome.Failed.class, outcome, "The claimed lesson should not retire");
        var stored = assertInstanceOf(LessonResolution.Found.class, lessonStore.get(lessonId),
                "The lesson should stay in the store").lesson().frontMatter();
        assertAll("the refused retirement",
                () -> assertEquals("source-lesson.choose", failed.stage(), "It should lead back to the choice"),
                () -> assertEquals("claimed", failed.cause(), "It should name the claim as its cause"),
                () -> assertEquals(claimant, failed.detail(), "It should name the claiming plan"),
                () -> assertEquals(LessonFrontMatter.Status.ACTIVE, stored.status(), "The lesson should stay active"),
                () -> assertEquals(claimant, stored.claim().planId(), "The claim should stay with its plan"));
    }

    private List<Path> sourceFiles() throws Exception {
        try (var files = Files.walk(entries.sourcesDirectory(entryId))) {
            return files.filter(Files::isRegularFile).sorted().toList();
        }
    }

    @Test
    @DisplayName("Should store an untrusted lesson untrusted and unscreened")
    void untrustedDerivedLesson() {
        var lesson = createLesson(true);

        var stored = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.storeLesson(tx, entries, entryId, lesson, null, IngestionDoubles.validator(), NOW), "The lesson should be stored"));

        assertEquals(Trust.UNTRUSTED, stored.source().trust(), "A derived lesson should be untrusted");
        assertEquals(Verdict.UNSCREENED, stored.source().verdict(), "An untrusted lesson should be unscreened");
    }

    @Test
    @DisplayName("Should write the remedy and the evidence of an untrusted lesson into its screened file alone")
    void untrustedRemedyIsScreened() throws Exception {
        var lesson = createLesson(true);
        var statement = lesson.frontMatter().remedy().statement();
        var evidence = "missing: src/" + CoreGenerators.lowerCaseWords(3, 12).next();

        var source = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class, StartSources.storeLesson(tx, entries,
                entryId, lesson, evidence, IngestionDoubles.validator(), NOW), "The lesson should be stored")).source();

        var sources = entries.sourcesDirectory(entryId);
        var text = Files.readString(sources.resolve(source.files().getFirst().path()));
        var request = PendingEntryCreation.composeRequest(sources, entries.readSources(entryId).orElseThrow());
        assertAll("the untrusted lesson",
                () -> assertTrue(text.contains(statement), "The screened file should hold the remedy"),
                () -> assertTrue(text.contains(evidence), "The screened file should hold the evidence"),
                () -> assertFalse(request.contains(statement), "The request should not hold the remedy"),
                () -> assertFalse(request.contains(evidence), "The request should not hold the evidence"));
    }

    @Test
    @DisplayName("Should store a lesson when the check lesson is available")
    void availableLesson() {
        var lessonId = createLesson(false).frontMatter().lessonId();
        LessonCheck check;
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            check = StartSources.checkLesson(lessonStore, tx, lessonId);
        }

        assertEquals(lessonId, assertInstanceOf(LessonAvailable.class, check, "The lesson should be available")
                .lesson().frontMatter().lessonId(), "The available lesson should keep its id");
    }

    @Test
    @DisplayName("Should fail the local changes on a clean checkout and store a changed one")
    void localChanges() {
        var clean = inWorkspaceNoCommit(tx -> StartSources.storeLocalChanges(tx, entries, entryId, false, "main",
                NOW));
        assertEquals(StartSources.NO_LOCAL_CHANGES,
                assertInstanceOf(StoreOutcome.Failed.class, clean, "A clean checkout should fail").cause(),
                "A clean checkout should report no_local_changes");
        var stored = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.storeLocalChanges(tx, entries, entryId, true, "main", NOW),
                "A changed checkout should store the capture"));
        assertEquals(1, stored.manifest().sources().size(), "The changed checkout should add one source");
        assertEquals("start.sources", StartSources.notNow().target(), "not_now should return to start.sources");
    }

    private <T> T inWorkspaceNoCommit(Function<ScopeTransaction, T> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            return work.apply(ScopeTransaction.open(lock, workspace, audit, CLOCK));
        }
    }
}
