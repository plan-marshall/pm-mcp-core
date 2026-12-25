/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import static de.planmarshall.workflow.knowledge.KnowledgeFixture.START;
import static de.planmarshall.workflow.knowledge.KnowledgeFixture.corrected;
import static de.planmarshall.workflow.knowledge.KnowledgeFixture.decided;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.workflow.decision.DecisionLogs;
import de.planmarshall.workflow.decision.DecisionLogs.Completeness;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.Hit;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.NotSearched;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.Searched;
import de.planmarshall.workflow.knowledge.KnowledgeSource.Listing;
import de.planmarshall.workflow.knowledge.KnowledgeSource.Reading;
import de.planmarshall.workflow.knowledge.KnowledgeSource.Unit;

/**
 * The plan, epic and decision ids, the choices and the ADR numbers of these tests are fixture names of the id
 * grammars of the stores; the searched words are generated.
 * <p>
 * The sources and the index of the knowledge search (PM-TOOL-3): the three sources are each found, a changed source
 * is read again and an unchanged one is not, a removed one leaves the index, and a source that cannot be read is
 * named in the answer while the rest is searched.
 */
@EnableGeneratorController
@DisplayName("Knowledge index")
class KnowledgeIndexTest {

    @TempDir
    Path root;

    private KnowledgeFixture fixture;
    private KnowledgeSearch search;

    @BeforeEach
    void setUp() {
        fixture = new KnowledgeFixture(root);
        search = fixture.search(createNiceMock(FactsTrust.class));
    }

    private KnowledgeAnswer ask(String q) {
        return search.search(new KnowledgeQuery(q, null, null));
    }

    private Hit onlyHit(String q) {
        var answer = ask(q);
        assertEquals(1, answer.total(), "the word is found in exactly one record");
        return answer.hits().getFirst();
    }

    private static KnowledgeEntry entry(String key, String text) {
        return KnowledgeEntry.builder().key(key).kind(KnowledgeKind.LESSON).identifier(key).title(key).status("active")
                .text(text).link(key).trust(new KnowledgeEntry.Marked(false)).build();
    }

    @Test
    @DisplayName("a lesson, an ADR and a decision of a live plan, an archived plan, an epic and the workspace are found")
    void everySourceIsFound() {
        var lessonWord = fixture.word();
        var lessonId = fixture.lesson(fixture.words(3), fixture.word(), lessonWord, false, START);
        var adrWord = fixture.word();
        var adrPath = fixture.adr("doc/adr/007-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted",
                adrWord);
        var planWord = fixture.word();
        fixture.writeLog("plans/plan-live", List.of(decided("D-0001", "alpha", planWord, START)));
        var archiveWord = fixture.word();
        fixture.writeLog("archive/plan-done", List.of(decided("D-0001", "alpha", archiveWord, START)));
        var epicWord = fixture.word();
        fixture.writeLog("epics/epic-one", List.of(decided("D-0001", "alpha", epicWord, START)));
        var workspaceWord = fixture.word();
        fixture.writeLog("workspace", List.of(decided("D-0001", "alpha", workspaceWord, START)));

        var lesson = onlyHit(lessonWord);
        var adr = onlyHit(adrWord);
        var plan = onlyHit(planWord);
        var archive = onlyHit(archiveWord);
        var epic = onlyHit(epicWord);
        var workspace = onlyHit(workspaceWord);

        // The identifiers and links are the forms of the answer: the pm:// resources of the decision logs and paths.
        assertAll("one record of every source",
                () -> assertEquals(KnowledgeKind.LESSON, lesson.kind(), "the lesson is a hit of its kind"),
                () -> assertEquals(lessonId.value(), lesson.identifier(), "the lesson is named by its id"),
                () -> assertEquals("lessons/" + lessonId.value() + ".md", lesson.link(),
                        "the lesson is linked by its store path"),
                () -> assertEquals("active", lesson.status(), "an active lesson shows its status"),
                () -> assertEquals(KnowledgeKind.ADR, adr.kind(), "the ADR is a hit of its kind"),
                () -> assertEquals("007", adr.identifier(), "the ADR is named by its identifier"),
                () -> assertEquals(adrPath, adr.link(), "the ADR is linked by its path"),
                () -> assertEquals("plan:plan-live/D-0001", plan.identifier(), "the plan decision names its scope"),
                () -> assertEquals("pm://plan/plan-live/decision-log", plan.link(),
                        "the plan decision is linked by its resource"),
                () -> assertEquals("decided", plan.status(), "an uncorrected decision is decided"),
                () -> assertEquals("outline.approach: alpha", plan.title(), "the title is point and choice"),
                () -> assertEquals("archive:plan-done/D-0001", archive.identifier(),
                        "the archived decision names its scope"),
                () -> assertEquals("archive/plan-done/decision-log.jsonl", archive.link(),
                        "an archived plan is linked by its log path"),
                () -> assertEquals("pm://epic/epic-one/decision-log", epic.link(),
                        "the epic decision is linked by its resource"),
                () -> assertEquals("pm://workspace/decision-log", workspace.link(),
                        "the workspace decision is linked by its resource"),
                () -> assertEquals(List.of(new Searched(KnowledgeKind.LESSON, 1, 1),
                                new Searched(KnowledgeKind.ADR, 1, 1), new Searched(KnowledgeKind.DECISION, 4, 4)),
                        ask(lessonWord).searched(), "the answer says what was searched"));
    }

    @Test
    @DisplayName("a changed lesson is found by its new text and no longer by its old one")
    void changedLessonIsReadAgain() {
        var oldWord = fixture.word();
        var newWord = fixture.word();
        var lessonId = fixture.lesson(fixture.words(3), fixture.word(), oldWord, false, START);
        var before = ask(oldWord);

        fixture.revise(lessonId, newWord, START.plusSeconds(60));

        assertAll("a revised lesson",
                () -> assertEquals(1, before.total(), "the old text is found before the revision"),
                () -> assertEquals(lessonId.value(), onlyHit(newWord).identifier(), "the new text is found"),
                () -> assertEquals(0, ask(oldWord).total(), "the old text is found no longer"));
    }

    @Test
    @DisplayName("an appended decision, a new ADR and a removed ADR change the index before the next query")
    void changedFilesAndLogsAreFollowed() throws Exception {
        var firstWord = fixture.word();
        var secondWord = fixture.word();
        var adrWord = fixture.word();
        fixture.writeLog("plans/plan-live", List.of(decided("D-0001", "alpha", firstWord, START)));
        var before = ask(secondWord).total() + ask(adrWord).total();

        fixture.writeLog("plans/plan-live", List.of(decided("D-0001", "alpha", firstWord, START),
                decided("D-0002", "beta", secondWord, START.plusSeconds(5))));
        var adrPath = fixture.adr("doc/adr/007-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted",
                adrWord);
        var added = ask(secondWord).total() + ask(adrWord).total();
        Files.delete(fixture.checkout().resolve(adrPath));
        fixture.untrack(adrPath);

        assertAll("sources that change between two queries",
                () -> assertEquals(0, before, "nothing is found before the sources hold it"),
                () -> assertEquals(2, added, "the appended decision and the new ADR are found"),
                () -> assertEquals(0, ask(adrWord).total(), "the removed ADR left the index"),
                () -> assertEquals(1, ask(firstWord).total(), "the unchanged decision is still found"));
    }

    @Test
    @DisplayName("an unchanged source is not opened a second time, a changed one is, a removed one leaves the index")
    void unchangedUnitIsNotReadAgain() {
        var firstWord = fixture.word();
        var secondWord = fixture.word();
        // The unit key and its stamps are values of the mocked source alone.
        var unchanged = new Listing(List.of(new Unit("a", "stamp-1")), List.of());
        var changed = new Listing(List.of(new Unit("a", "stamp-2")), List.of());
        var removed = new Listing(List.of(), List.of());
        KnowledgeSource source = createMock(KnowledgeSource.class);
        expect(source.kind()).andReturn(KnowledgeKind.LESSON).anyTimes();
        expect(source.list()).andReturn(unchanged).times(2).andReturn(changed).andReturn(removed);
        expect(source.read(new Unit("a", "stamp-1"), unchanged))
                .andReturn(new Reading(List.of(entry("a", firstWord)), List.of(), 1)).once();
        expect(source.read(new Unit("a", "stamp-2"), changed))
                .andReturn(new Reading(List.of(entry("a", secondWord)), List.of(), 1)).once();
        replay(source);
        var mocked = new KnowledgeSearch(List.of(source), List::of, createNiceMock(FactsTrust.class));

        var first = mocked.search(new KnowledgeQuery(firstWord, null, null));
        var second = mocked.search(new KnowledgeQuery(firstWord, null, null));
        var afterChange = mocked.search(new KnowledgeQuery(secondWord, null, null));
        var afterRemoval = mocked.search(new KnowledgeQuery(secondWord, null, null));

        verify(source);
        assertAll("one unit over four listings",
                () -> assertEquals(1, first.total(), "the first query reads the unit"),
                () -> assertEquals(first.hits(), second.hits(), "the second query answers from the index"),
                () -> assertEquals(1, afterChange.total(), "a new stamp is read again"),
                () -> assertEquals(0, afterRemoval.total(), "a unit no longer listed left the index"),
                () -> assertEquals(List.of(new Searched(KnowledgeKind.LESSON, 0, 0)), afterRemoval.searched(),
                        "an empty source is still named as searched"));
    }

    @Test
    @DisplayName("a unit without a stamp is read on every query")
    void unitWithoutStampIsReadEveryTime() {
        var word = fixture.word();
        // The unit key is a value of the mocked source alone.
        var listing = new Listing(List.of(new Unit("a", null)), List.of());
        KnowledgeSource source = createMock(KnowledgeSource.class);
        expect(source.kind()).andReturn(KnowledgeKind.DECISION).anyTimes();
        expect(source.list()).andReturn(listing).times(2);
        expect(source.read(new Unit("a", null), listing))
                .andReturn(new Reading(List.of(entry("a", word)), List.of(), 1)).times(2);
        replay(source);
        var mocked = new KnowledgeSearch(List.of(source), List::of, createNiceMock(FactsTrust.class));

        var first = mocked.search(new KnowledgeQuery(word, null, null));
        var second = mocked.search(new KnowledgeQuery(word, null, null));

        verify(source);
        assertEquals(first.hits(), second.hits(), "both queries read the unit and agree");
    }

    @Test
    @DisplayName("a reading that names something it could not search is read again, also at an unchanged stamp")
    void failedReadingIsNotKept() {
        var word = fixture.word();
        // The unit key, its stamp and the reason are values of the mocked source alone.
        var unit = new Unit("a", "stamp-1");
        var listing = new Listing(List.of(unit), List.of());
        var failed = new Reading(List.of(), List.of(new NotSearched(KnowledgeKind.LESSON, "a", "unreadable", false)),
                0);
        KnowledgeSource source = createMock(KnowledgeSource.class);
        expect(source.kind()).andReturn(KnowledgeKind.LESSON).anyTimes();
        expect(source.list()).andReturn(listing).times(3);
        expect(source.read(unit, listing)).andReturn(failed)
                .andReturn(new Reading(List.of(entry("a", word)), List.of(), 1));
        replay(source);
        var mocked = new KnowledgeSearch(List.of(source), List::of, createNiceMock(FactsTrust.class));

        var first = mocked.search(new KnowledgeQuery(word, null, null));
        var second = mocked.search(new KnowledgeQuery(word, null, null));
        var third = mocked.search(new KnowledgeQuery(word, null, null));

        verify(source);
        assertAll("a unit that could not be read once",
                () -> assertEquals(failed.notSearched(), first.notSearched(), "the failed reading is named"),
                () -> assertEquals(1, second.total(), "the next query reads the unit again"),
                () -> assertEquals(second.hits(), third.hits(), "a whole reading is kept by its stamp"));
    }

    @Test
    @DisplayName("a log read in part is not read again at an unchanged revision and is named in every answer")
    void tornLogIsKeptUnderItsRevision() {
        var word = fixture.word();
        // The scope and the revision are values of the mocked port alone.
        DecisionLogs logs = createMock(DecisionLogs.class);
        expect(logs.revision()).andReturn(Optional.of("revision-1")).times(2);
        expect(logs.logs()).andReturn(List.of(new DecisionLogs.Log("archive:plan-torn", Completeness.PARTIAL,
                List.of(decided("D-0001", null, word, START))))).once();
        replay(logs);
        var mocked = new KnowledgeSearch(List.of(new DecisionSource(logs)), List::of,
                createNiceMock(FactsTrust.class));

        var first = mocked.search(new KnowledgeQuery(word, null, null));
        var second = mocked.search(new KnowledgeQuery(word, null, null));

        verify(logs);
        assertAll("two queries over a torn log",
                () -> assertEquals(1, second.total(), "the readable part is still searched"),
                () -> assertEquals(List.of(new NotSearched(KnowledgeKind.DECISION, "archive:plan-torn", "incomplete",
                        true)), second.notSearched(), "the second answer names the log again"),
                () -> assertEquals(first.notSearched(), second.notSearched(), "both answers name the same log"));
    }

    @Test
    @DisplayName("a log that could not be read is read again, because its cause may lie outside the revision")
    void unreadableLogIsReadAgain() {
        var word = fixture.word();
        // The scope and the revision are values of the mocked port alone.
        DecisionLogs logs = createMock(DecisionLogs.class);
        expect(logs.revision()).andReturn(Optional.of("revision-1")).times(2);
        expect(logs.logs()).andReturn(List.of(new DecisionLogs.Log("plan:a", Completeness.UNREADABLE, List.of())))
                .andReturn(List.of(new DecisionLogs.Log("plan:a", List.of(decided("D-0001", null, word, START)))));
        replay(logs);
        var mocked = new KnowledgeSearch(List.of(new DecisionSource(logs)), List::of,
                createNiceMock(FactsTrust.class));

        var first = mocked.search(new KnowledgeQuery(word, null, null));
        var second = mocked.search(new KnowledgeQuery(word, null, null));

        verify(logs);
        assertAll("a log that is readable at the second query",
                () -> assertEquals(List.of(new NotSearched(KnowledgeKind.DECISION, "plan:a", "unreadable", false)),
                        first.notSearched(), "the unreadable log is named"),
                () -> assertEquals(1, second.total(), "the log is read again"));
    }

    @Test
    @DisplayName("a directory whose name is no identifier is no plan and no epic, and every kind is searched")
    void strayDirectoriesArePassedOver() throws Exception {
        var word = fixture.word();
        fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
        fixture.adr("doc/adr/907-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted", word);
        fixture.writeLog("plans/plan-live", List.of(decided("D-0001", "alpha", word, START)));
        fixture.writeLog("archive/plan-done", List.of(decided("D-0001", "alpha", word, START)));
        fixture.writeLog("epics/epic-one", List.of(decided("D-0001", "alpha", word, START)));
        // A name with a period is outside the identifier grammar of the stores.
        for (var parent : List.of("plans", "archive", "epics")) {
            fixture.writeLog(parent + "/plan-x.bak", List.of(decided("D-0001", "alpha", word, START)));
        }

        var answer = ask(word);

        assertAll("a store with stray directories",
                () -> assertEquals(5, answer.total(), "every record of the project is found"),
                () -> assertEquals(List.of(), answer.notSearched(), "a stray directory is no source"));
    }

    @Test
    @DisplayName("a lesson the sidecar records and whose file is gone is named as not searched")
    void removedLessonIsNamed() throws Exception {
        var word = fixture.word();
        fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
        var gone = fixture.lesson(fixture.words(3), fixture.word(), fixture.word(), false, START);
        Files.delete(fixture.lessonFile(gone));

        var answer = ask(word);

        // The reason is the wire name of the store's own state.
        assertAll("a lesson removed by hand",
                () -> assertEquals(1, answer.total(), "the other lesson is searched"),
                () -> assertEquals(List.of(new NotSearched(KnowledgeKind.LESSON, gone.value(), "deleted_out_of_band",
                        false)), answer.notSearched(), "the removed lesson is named"));
    }

    @Test
    @DisplayName("a query that arrives while another brings the index up to date waits and reads nothing again")
    void concurrentQueriesShareOneRead() throws Exception {
        var word = fixture.word();
        // The unit key and its stamp are values of the mocked source alone.
        var listing = new Listing(List.of(new Unit("a", "stamp-1")), List.of());
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        KnowledgeSource source = createMock(KnowledgeSource.class);
        expect(source.kind()).andReturn(KnowledgeKind.LESSON).anyTimes();
        expect(source.list()).andAnswer(() -> {
            entered.countDown();
            release.await();
            return listing;
        }).andReturn(listing);
        expect(source.read(new Unit("a", "stamp-1"), listing))
                .andReturn(new Reading(List.of(entry("a", word)), List.of(), 1)).once();
        replay(source);
        var mocked = new KnowledgeSearch(List.of(source), List::of, createNiceMock(FactsTrust.class));
        var answers = new CopyOnWriteArrayList<KnowledgeAnswer>();
        Runnable query = () -> answers.add(mocked.search(new KnowledgeQuery(word, null, null)));

        var first = Thread.ofPlatform().start(query);
        var inside = entered.await(30, TimeUnit.SECONDS);
        var second = Thread.ofPlatform().start(query);
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (second.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        var waited = second.getState() == Thread.State.BLOCKED;
        release.countDown();
        first.join();
        second.join();

        verify(source);
        assertAll("two queries at once",
                () -> assertTrue(inside, "the first query is inside the update"),
                () -> assertTrue(waited, "the second query waits for the first"),
                () -> assertEquals(2, answers.size(), "both queries are answered"),
                () -> assertEquals(1, answers.getFirst().total(), "the first answer finds the record"),
                () -> assertEquals(answers.getFirst(), answers.getLast(), "both queries give the same answer"));
    }

    @Test
    @DisplayName("an unreadable lesson, an unverified lesson and a log with a torn tail are named; the rest is searched")
    void unreadableSourcesAreNamed() throws Exception {
        var goodWord = fixture.word();
        var tamperedWord = fixture.word();
        var tornWord = fixture.word();
        var good = fixture.lesson(fixture.words(3), fixture.word(), goodWord, false, START);
        var tampered = fixture.lesson(fixture.words(3), fixture.word(), tamperedWord, false, START);
        Files.writeString(fixture.lessonFile(tampered), "\nedited out of band\n", UTF_8, StandardOpenOption.APPEND);
        // A file named like a lesson that holds no front matter: the id is a literal of the id grammar.
        var unreadable = "2026-01-01-00-001";
        Files.writeString(fixture.lessonDirectory().resolve(unreadable + ".md"), fixture.word(), UTF_8);
        fixture.writeLog("plans/plan-torn", List.of(decided("D-0001", "alpha", tornWord, START)));
        Files.writeString(fixture.log("plans/plan-torn"), "{\"event\":\"decided\",\"decis", UTF_8,
                StandardOpenOption.APPEND);
        fixture.incompleteListing();

        var answer = ask(goodWord);

        // The reasons are the closed names of the stores' own states.
        assertAll("sources that cannot be read whole",
                () -> assertEquals(good.value(), answer.hits().getFirst().identifier(),
                        "the readable lesson is searched"),
                () -> assertEquals(0, ask(tamperedWord).total(), "an unverified lesson is not searched"),
                () -> assertEquals(1, ask(tornWord).total(), "the readable part of a torn log is searched"),
                () -> assertTrue(answer.notSearched().contains(new NotSearched(KnowledgeKind.LESSON,
                        tampered.value(), "digest_unverified", false)), "the unverified lesson is named"),
                () -> assertTrue(answer.notSearched().contains(new NotSearched(KnowledgeKind.LESSON, unreadable,
                        "no_opening_fence", false)), "the unreadable lesson is named"),
                () -> assertTrue(answer.notSearched().contains(new NotSearched(KnowledgeKind.DECISION,
                        "plan:plan-torn", "incomplete", true)), "the torn log is named as searched in part"),
                () -> assertTrue(answer.notSearched().contains(new NotSearched(KnowledgeKind.ADR, "tracked files",
                        "listing_incomplete", true)), "an incomplete file listing is named"),
                () -> assertEquals(4, answer.notSearched().size(), "nothing else is named"),
                () -> assertEquals(new Searched(KnowledgeKind.LESSON, 1, 1), answer.searched().getFirst(),
                        "what was searched stands beside it"));
    }

    @Test
    @DisplayName("a lesson kept as verified is not searched while the journal of its scope is open")
    void openJournalWithdrawsAKeptLesson() throws Exception {
        var word = fixture.word();
        var lessonId = fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
        var before = ask(word);

        // An existing journal file is the store's sign of a transaction that is open or was interrupted.
        Files.writeString(fixture.lessonJournal(), "{}", UTF_8);
        var during = ask(word);
        Files.delete(fixture.lessonJournal());

        assertAll("a kept lesson around an open transaction",
                () -> assertEquals(1, before.total(), "the lesson is found before the transaction"),
                () -> assertEquals(0, during.total(), "the lesson is not searched during it"),
                () -> assertEquals(List.of(lessonId.value()),
                        during.notSearched().stream().map(NotSearched::source).toList(),
                        "the lesson is named as not searched"),
                () -> assertEquals(1, ask(word).total(), "the lesson is found again afterwards"));
    }

    @Test
    @DisplayName("a lesson file that is a symbolic link is named as unreadable and the rest is searched")
    void linkedLessonIsNamed() throws Exception {
        var word = fixture.word();
        var lessonId = fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
        // A link named like a lesson: the id is a literal of the id grammar.
        var linked = "2026-01-01-00-001";
        Files.createSymbolicLink(fixture.lessonDirectory().resolve(linked + ".md"), fixture.lessonFile(lessonId));

        var answer = ask(word);

        assertAll("a linked lesson file",
                () -> assertEquals(List.of(lessonId.value()),
                        answer.hits().stream().map(Hit::identifier).toList(), "the real lesson is searched"),
                () -> assertEquals(List.of(new NotSearched(KnowledgeKind.LESSON, linked, "unreadable", false)),
                        answer.notSearched(), "the link is named as unreadable"));
    }

    @Test
    @DisplayName("an ADR file that cannot be read is named with its reason")
    void unreadableAdrIsNamed() {
        var word = fixture.word();
        fixture.adr("doc/adr/007-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted", word);
        var untitled = fixture.file("doc/adr/008-%s.adoc".formatted(fixture.word()), fixture.word());

        var answer = ask(word);

        assertAll("an unreadable ADR file",
                () -> assertEquals(1, answer.total(), "the readable ADR is searched"),
                () -> assertEquals(List.of(new NotSearched(KnowledgeKind.ADR, untitled, "no_title", false)),
                        answer.notSearched(), "the other file is named with its reason"),
                () -> assertTrue(answer.searched().contains(new Searched(KnowledgeKind.ADR, 1, 1)),
                        "the answer says how many ADR files were read"));
    }

    @Test
    @DisplayName("a corrected record is no hit of its own: the decision it corrects shows that it was corrected")
    void correctedDecisionShowsItsStatus() {
        var word = fixture.word();
        fixture.writeLog("plans/plan-live", List.of(decided("D-0001", "alpha", word, START),
                decided("D-0002", "beta", fixture.word(), START.plusSeconds(1)),
                corrected("D-0001", Cause.REVERTED, START.plusSeconds(2)),
                corrected("D-0001", Cause.REPLANNED, START.plusSeconds(3))));

        var answer = ask(word);

        // The status names the causes by their wire names.
        assertAll("a decision corrected later",
                () -> assertEquals(1, answer.total(), "the corrections are no hits of their own"),
                () -> assertEquals("corrected later (reverted, replanned)", answer.hits().getFirst().status(),
                        "the decision shows its corrections"),
                () -> assertTrue(answer.searched().contains(new Searched(KnowledgeKind.DECISION, 1, 2)),
                        "two decisions are the records of the log"));
    }

    @Test
    @DisplayName("the decision source reads through the port and links an unknown scope by its name")
    void decisionSourceOverAFixedPort() {
        var word = fixture.word();
        var scope = fixture.word();
        var logs = DecisionLogs.of(new DecisionLogs.Log(scope, List.of(decided("D-0001", null, word, START))));
        var fixed = new KnowledgeSearch(List.of(new DecisionSource(logs)), List::of,
                createNiceMock(FactsTrust.class));

        var hit = fixed.search(new KnowledgeQuery(word, null, null)).hits().getFirst();

        assertAll("a decision of a fixed port",
                () -> assertEquals(scope, hit.link(), "an unknown scope is linked by its name"),
                () -> assertEquals("outline.approach", hit.title(), "without a choice the title is the point"));
    }
}
