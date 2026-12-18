/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.decision.NoneFitsAndLater.QuorumRevision;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.question.QuestionBound;
import de.planmarshall.workflow.question.QuestionBound.Axis;
import de.planmarshall.workflow.question.QuestionBound.Key;
import de.planmarshall.workflow.testing.LockDoubles;
import org.jspecify.annotations.Nullable;

/**
 * <em>None fits</em> and <em>later</em> (Model Work § The Decision Structure; State Catalogue § {@code decision.answer},
 * § {@code decision.announce}). The state ids, the answer {@code none_fits}, the question and task id forms and the
 * envelope text are the contract of the catalogue and the store; the other values are generated.
 */
@EnableGeneratorController
@DisplayName("None fits and later")
class NoneFitsAndLaterTest {

    private static final Instant AT = Instant.parse("2026-12-18T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    @TempDir
    Path root;

    @Test
    @DisplayName("none fits is offered by a role that can ask anew or a quorum that can vote again")
    void noneFitsOfferedByTheTwoConditions() {
        assertAll("The two conditions offer none fits",
                () -> assertTrue(NoneFitsAndLater.noneFitsOffered(true, false, false),
                        "a role that can ask anew offers none fits"),
                () -> assertTrue(NoneFitsAndLater.noneFitsOffered(false, true, false),
                        "a quorum that can vote again offers none fits"),
                () -> assertFalse(NoneFitsAndLater.noneFitsOffered(false, false, false),
                        "no role and no quorum refuses none fits"),
                () -> assertFalse(NoneFitsAndLater.noneFitsOffered(false, true, true),
                        "a quorum that voted again already refuses none fits"));
    }

    @Test
    @DisplayName("a worker's none fits answer is carried in facts.answers with its ask link state")
    void workersNoneFitsFactAndAskLink() {
        var questionText = Generators.letterStrings(12, 40).next();
        var note = Generators.letterStrings(5, 30).next();
        var bound = new QuestionBound();
        var entry = new Key(Axis.STATE_ENTRY, CoreGenerators.lowerCaseWords(3, 10).next());
        var planTask = new Key(Axis.PLAN_TASK, "TASK-001");
        bound.count(entry, planTask);
        bound.count(entry, planTask);

        var withinBound = NoneFitsAndLater.workerContinues("Q-001", "TASK-001", questionText, note,
                NoneFitsAndLater.askOfferedAgain(bound, entry, planTask));
        bound.count(entry, planTask);
        var boundSpent = NoneFitsAndLater.askOfferedAgain(bound, entry, planTask);

        assertAll("The continuing task carries none fits in facts.answers",
                () -> assertEquals(AnswerFact.Kind.NONE_FITS, withinBound.fact().kind(),
                        "the fact kind is none fits"),
                () -> assertEquals("none_fits", withinBound.fact().branchKey(),
                        "the branch key is none_fits"),
                () -> assertEquals(note, withinBound.fact().text(), "the fact carries the note"),
                () -> assertEquals(1, withinBound.answers().items().size(), "the answer fact is carried"),
                () -> assertTrue(withinBound.askOfferedAgain(), "the ask link is offered within the bound"),
                () -> assertFalse(boundSpent, "the ask link is withheld once the bound is spent"));
    }

    @Test
    @DisplayName("a quorum's none fits writes the new revision the quorum votes on")
    void quorumNoneFitsRevises() throws IOException {
        var project = CoreGenerators.lowerCaseWords(3, 10).next();
        var plan = CoreGenerators.lowerCaseWords(3, 10).next();
        var base = root.toRealPath();
        var scope = JournalScope.plan(base, project, plan);
        Files.createDirectories(scope.pathBase());
        Files.createDirectories(scope.journalFile().getParent());
        var decision = new QuestionRecord.Decision(Generators.letterStrings(5, 20).next(),
                Generators.letterStrings(5, 20).next(), Generators.letterStrings(10, 30).next(), List.of(),
                QuestionRecord.Reversibility.COSTLY);
        var envelope = "{}";
        var first = asked("Q-001", "Q-001", envelope, decision);
        var second = asked("Q-002", "Q-001", envelope, null);
        var log = new QuestionLog(scope);
        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            log.ask(write, List.of(first, second));
            write.commit();
        }
        var revision = NoneFitsAndLater.quorumRevision(List.of(first, second), 1, decision, AT.plusSeconds(1));

        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            log.revise(write, revision.lines());
            write.commit();
        }
        var lines = log.read();

        assertAll("The new revision is written for the quorum",
                () -> assertEquals("decision.record", revision.stateId(), "the answer enters the record state"),
                () -> assertEquals(2, revision.revision(), "the new revision is the current plus one"),
                () -> assertEquals(QuestionEvent.REVISED, lines.current("Q-001").orElseThrow().event(),
                        "the first part carries the revised line"),
                () -> assertEquals(2, lines.current("Q-001").orElseThrow().revision(),
                        "the first part carries the new revision"),
                () -> assertEquals(2, lines.current("Q-002").orElseThrow().revision(),
                        "the second part carries the new revision"),
                () -> assertEquals(decision, lines.current("Q-001").orElseThrow().decision(),
                        "the decision rides on the first question only"),
                () -> assertNull(lines.current("Q-002").orElseThrow().decision(),
                        "the second part carries no decision"),
                () -> assertEquals(QuorumRevision.class, revision.getClass(),
                        "the result is a quorum revision"));
    }

    @Test
    @DisplayName("later answers nothing and leaves the decision open and announced")
    void laterChangesNoRecord() {
        var later = NoneFitsAndLater.later();

        assertAll("Later changes no record",
                () -> assertEquals("decision.announce", later.stateId(), "later returns to announce"),
                () -> assertTrue(later.decisionOpen(), "the decision stays open"),
                () -> assertTrue(later.lines().isEmpty(), "later writes no log line"));
    }

    private static QuestionRecord asked(String questionId, String questionSet, String envelope,
            QuestionRecord.@Nullable Decision decision) {
        var builder = QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity("none-fits-test").questionSet(questionSet).revision(1).envelope(envelope).at(AT);
        if (decision != null) {
            builder.decision(decision);
        }
        return builder.build();
    }
}
