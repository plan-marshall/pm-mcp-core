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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createNiceMock;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.discovery.FileInventorySource;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.DecisionRecordCodec;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonFrontMatter.Retired;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.decision.DecisionLogs;
import de.planmarshall.workflow.task.TestLocks;

/**
 * A project on disk for the tests of the knowledge search: a lesson store written through its transactions, a
 * checkout with ADR files, and decision logs written with the store's codec. Every word it hands out is generated and
 * differs from every word it handed out before, so a query for one word finds the one record that holds it.
 */
final class KnowledgeFixture {

    // The project id and the first instant are fixture values no assertion compares.
    static final String PROJECT = "project-a";
    static final Instant START = Instant.parse("2026-12-01T10:00:00Z");

    private final Path base;
    private final Path checkout;
    private final JournalScope lessons;
    private final LessonStore lessonStore;
    private final TestLocks locks = new TestLocks();
    private final AuditSink audit = createNiceMock(AuditSink.class);
    private final Set<String> words = new HashSet<>();
    private final Set<String> tracked = new TreeSet<>();
    private final List<String> moduleIds = new ArrayList<>();
    private boolean complete = true;

    KnowledgeFixture(Path root) {
        try {
            base = Files.createDirectories(root.resolve("base"));
            checkout = Files.createDirectories(root.resolve("checkout"));
            lessons = JournalScope.lessons(base, PROJECT);
            Files.createDirectories(lessons.pathBase());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        lessonStore = new LessonStore(lessons);
    }

    /** @return a generated lower-case word this fixture has not handed out before */
    String word() {
        var word = CoreGenerators.lowerCaseWords(9, 14).next();
        while (!words.add(word)) {
            word = CoreGenerators.lowerCaseWords(9, 14).next();
        }
        return word;
    }

    /** @return a generated sentence of that many new words */
    String words(int count) {
        var sentence = new StringBuilder();
        for (var index = 0; index < count; index++) {
            sentence.append(index == 0 ? "" : " ").append(word());
        }
        return sentence.toString();
    }

    Path checkout() {
        return checkout;
    }

    Path lessonFile(LessonId lessonId) {
        return lessonStore.store(lessonId);
    }

    /** @return the journal file of the lesson scope, which exists while a transaction of the scope is open */
    Path lessonJournal() {
        return lessons.journalFile();
    }

    Path lessonDirectory() {
        return lessonStore.directoryPath();
    }

    void module(String moduleId) {
        moduleIds.add(moduleId);
    }

    void incompleteListing() {
        complete = false;
    }

    KnowledgeSearch search(FactsTrust factsTrust) {
        return KnowledgeSearch.of(KnowledgeSearch.Sources.builder().lessons(lessonStore)
                .decisionLogs(DecisionLogs.project(base, PROJECT)).checkout(checkout)
                .files(() -> new FileInventorySource(Set.copyOf(tracked), Set.of(), complete))
                .moduleIds(() -> List.copyOf(moduleIds)).factsTrust(factsTrust).build());
    }

    // ------------------------------------------------------------------ lessons

    LessonId lesson(String title, String component, String body, boolean untrusted, Instant at) {
        // The remedy and the reference are members the schema requires; no assertion compares them.
        var remedy = new LessonFrontMatter.Remedy(LessonFrontMatter.Remedy.Kind.CHECK,
                "add a deterministic check for the trap", null);
        var submitted = LessonSubmission.Submission.builder().title(title).component(component)
                .category(LessonFrontMatter.Category.BUG).rule(null).remedy(remedy)
                .provenance(LessonFrontMatter.Provenance.OPERATOR_ACTION).body(body).build();
        var facts = LessonSubmission.CreatingTransition.builder().planId("plan-" + word())
                .references(List.of(reference())).writingTaskGivenUntrustedText(untrusted)
                .planReadThirdPartyContent(false).build();
        var clock = Clock.fixed(at, ZoneOffset.UTC);
        var outcome = inLessons(clock,
                tx -> new LessonSubmission(lessonStore, Set.of(), "0.1").submit(tx, submitted, facts, clock));
        return assertInstanceOf(LessonSubmission.Created.class, outcome, "the lesson of the fixture is created")
                .lesson().frontMatter().lessonId();
    }

    void revise(LessonId lessonId, String body, Instant at) {
        inLessons(Clock.fixed(at, ZoneOffset.UTC),
                tx -> lessonStore.revise(tx, lessonId, body, List.of(reference()), false, at));
    }

    void retireInto(LessonId lessonId, Retired.Verdict verdict, LessonId into, Instant at) {
        inLessons(Clock.fixed(at, ZoneOffset.UTC), tx -> lessonStore.retire(tx, lessonId,
                Retired.builder().at(at).by("operator").verdict(verdict).into(into).reason("replaced")
                        .lessonState(Retired.LessonState.FOUND).build()));
    }

    private static LessonFrontMatter.Source reference() {
        return new LessonFrontMatter.Source(LessonFrontMatter.Source.Kind.OPERATOR_ACTION, "fixture", null);
    }

    private <T> T inLessons(Clock clock, Function<ScopeTransaction, T> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, clock);
            var result = work.apply(tx);
            tx.commit();
            return result;
        }
    }

    // ------------------------------------------------------------------ ADRs

    /** Writes a tracked ADR file in the form of the template and answers its path. */
    String adr(String path, String title, String status, String body) {
        var number = path.substring(path.lastIndexOf('/') + 1, path.lastIndexOf('/') + 4);
        return file(path, String.join("\n", "= ADR " + number + ": " + title, ":nofooter:", "", "== Status", "", status,
                "", "== Date", "", "2026-12-0" + (tracked.size() % 9 + 1), "", "== Context", "", body, ""));
    }

    /** Writes a tracked file of the checkout with that text and answers its path. */
    String file(String path, String text) {
        try {
            var file = checkout.resolve(path);
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        tracked.add(path);
        return path;
    }

    void track(String path) {
        tracked.add(path);
    }

    void untrack(String path) {
        tracked.remove(path);
    }

    Set<String> tracked() {
        return Set.copyOf(tracked);
    }

    // ------------------------------------------------------------------ decision logs

    /** The log file of a scope directory such as {@code plans/plan-a}, {@code archive/plan-b} or {@code workspace}. */
    Path log(String scopeDirectory) {
        return base.resolve("projects").resolve(PROJECT).resolve(scopeDirectory).resolve("decision-log.jsonl");
    }

    void writeLog(String scopeDirectory, List<DecisionRecord> records) {
        var lines = new StringBuilder();
        for (var line : records) {
            lines.append(new String(DecisionRecordCodec.write(line), UTF_8)).append('\n');
        }
        try {
            var file = log(scopeDirectory);
            Files.createDirectories(file.getParent());
            Files.writeString(file, lines.toString(), UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A decision an operator took: its rationale is the operator's own and is never marked untrusted. */
    static DecisionRecord decided(String decisionId, @Nullable String choice, String rationale, Instant at) {
        return decided(decisionId, choice, rationale, at, Decider.builder().kind(DeciderKind.OPERATOR).build(),
                null);
    }

    /** A decision a role took over the facts of that digest; {@code null} when the decision names no snapshot. */
    static DecisionRecord decidedByRole(String decisionId, String rationale, @Nullable String factsDigest,
            Instant at) {
        return decided(decisionId, null, rationale, at,
                Decider.builder().kind(DeciderKind.ROLE).role("outline").build(), factsDigest);
    }

    private static DecisionRecord decided(String decisionId, @Nullable String choice, String rationale, Instant at,
            Decider decider, @Nullable String factsDigest) {
        // The decision point, the state and the subject are members the schema requires.
        return DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(decisionId)
                .decisionPoint("outline.approach").stateId("outline.decide")
                .subject(new Subject(SubjectKind.PLAN, null)).decisionKind(DecisionRecord.DecisionKind.APPROACH)
                .decider(decider).evidence(new Evidence(factsDigest, List.of())).measurements(List.of())
                .choice(choice).rationale(rationale).at(at).build();
    }

    static DecisionRecord corrected(String decisionId, Cause cause, Instant at) {
        return DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED).decisionId(decisionId)
                .decider(Decider.builder().kind(DeciderKind.OPERATOR).build()).cause(cause).ref("causing-ref")
                .at(at).build();
    }
}
