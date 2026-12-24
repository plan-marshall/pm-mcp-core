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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ArchConstraintRecurrence.AddOutcome;
import de.planmarshall.core.store.ArchConstraintRecurrence.Candidates;
import de.planmarshall.core.store.ArchConstraintRecurrence.Created;
import de.planmarshall.core.store.ArchConstraintRecurrence.Refused;
import de.planmarshall.core.store.ArchConstraintRecurrence.Reinforced;
import de.planmarshall.core.store.ArchConstraintRecurrence.Report;
import de.planmarshall.core.store.LessonFrontMatter.Audience;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonSubmission.CreatingTransition;
import de.planmarshall.core.store.LessonSubmission.Submission;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The recurrence of an {@code arch-constraint} lesson and its quiet-window retirement (Store Schemas § Lesson Record,
 * arch-constraint Recurrence; PM-WATCH-STORE-34): an add with a matching active or upstream_pending rule reinforces
 * the lesson instead of allocating one (a retired lesson is never reinforced), and the operator's sweep retires the
 * quiet lessons outside the window with the verdict
 * {@code obsolete} while leaving a claimed lesson alone and reporting its state.
 * <p>
 * The quiet-window days, the boundary dates and the {@code operator} principal are the contract values; rules,
 * titles, bodies and the claiming plan id are generated.
 */
@EnableGeneratorController
@DisplayName("Arch-constraint recurrence")
class ArchConstraintRecurrenceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final int QUIET_DAYS = 90;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final String OPERATOR = "operator";

    @TempDir
    Path base;

    private JournalScope lessons;
    private LessonStore store;
    private RecordingLockManager locks;
    private AuditSink audit;
    private String serverVersion;
    private String component;

    @BeforeEach
    void createStore() throws IOException {
        var project = CoreGenerators.lowerCaseWords(4, 12).next();
        lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        serverVersion = "%d.%d.%d".formatted(Generators.integers(0, 9).next(), Generators.integers(0, 9).next(),
                Generators.integers(0, 9).next());
        component = "component-" + CoreGenerators.lowerCaseWords(3, 12).next();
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

    private LessonSubmission submission() {
        return new LessonSubmission(store, Set.of(), serverVersion);
    }

    private LessonSubmission submission(String shippedComponent) {
        return new LessonSubmission(store, Set.of(shippedComponent), serverVersion);
    }

    /** @return an {@code arch-constraint} submission for the component of the test, which a case may replace */
    private Submission.SubmissionBuilder arch(String rule, String title, String body) {
        return Submission.builder()
                .title(title)
                .component(component)
                .category(Category.ARCH_CONSTRAINT)
                .rule(rule)
                .remedy(LessonFixtures.remedy())
                .provenance(Provenance.RUN_ARTIFACT)
                .body(body);
    }

    private static CreatingTransition facts() {
        return CreatingTransition.builder()
                .planId("plan-" + CoreGenerators.lowerCaseWords(3, 10).next())
                .references(List.of())
                .writingTaskGivenUntrustedText(false)
                .planReadThirdPartyContent(false)
                .build();
    }

    private AddOutcome add(Submission submitted, Clock clock) {
        return add(submitted, facts(), clock);
    }

    private AddOutcome add(Submission submitted, CreatingTransition facts, Clock clock) {
        return add(submission(), submitted, facts, clock);
    }

    private AddOutcome add(LessonSubmission lessonSubmission, Submission submitted, Clock clock) {
        return add(lessonSubmission, submitted, facts(), clock);
    }

    private AddOutcome add(LessonSubmission lessonSubmission, Submission submitted, CreatingTransition facts,
            Clock clock) {
        return inTransaction(write -> ArchConstraintRecurrence.add(write, store, lessonSubmission, submitted, facts,
                clock));
    }

    private AddOutcome addWithoutCommit(Submission submitted, Clock clock) {
        return withoutCommit(write -> {
            var outcome = ArchConstraintRecurrence.add(write, store, submission(), submitted, facts(), clock);
            assertTrue(write.targetPaths().isEmpty(), "a refused add stages no transaction target");
            return outcome;
        });
    }

    private static Clock atDate(LocalDate date) {
        return Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).plusHours(9).toInstant(), ZoneOffset.UTC);
    }

    private Lesson archAt(LocalDate lastSeen) {
        var outcome = add(arch("rule-" + CoreGenerators.lowerCaseWords(4, 10).next(), LessonFixtures.text(),
                LessonFixtures.body()).build(), atDate(lastSeen));
        return assertInstanceOf(Created.class, outcome, "the arch-constraint lesson is created").lesson();
    }

    private Candidates candidates() {
        return ArchConstraintRecurrence.quietCandidates(store, QUIET_DAYS, TODAY);
    }

    private Report apply(Candidates evidence) {
        return inTransaction(write -> ArchConstraintRecurrence.applyQuietRetirement(write, store, evidence,
                OPERATOR, NOW));
    }

    private Report applyWithoutCommit(Candidates evidence) {
        return withoutCommit(write -> {
            var outcome = ArchConstraintRecurrence.applyQuietRetirement(write, store, evidence, OPERATOR, NOW);
            assertTrue(write.targetPaths().isEmpty(), "a refused retirement stages no target");
            return outcome;
        });
    }

    private Lesson stored(LessonId lessonId) {
        return assertInstanceOf(LessonResolution.Found.class, store.get(lessonId),
                "the stored lesson resolves found").lesson();
    }

    @Nested
    @DisplayName("an add")
    class Add {

        @Test
        @DisplayName("creates the first lesson and reinforces it on the second add with the same rule")
        void secondAddReinforces() {
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var firstBody = LessonFixtures.body();
            var first = assertInstanceOf(Created.class, add(arch(rule, LessonFixtures.text(), firstBody).build(),
                    CLOCK), "the first add creates the lesson").lesson();
            var lessonId = first.frontMatter().lessonId();
            var secondClock = Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC);

            var second = assertInstanceOf(Reinforced.class,
                    add(arch(" " + rule.toUpperCase(Locale.ROOT) + " ", LessonFixtures.text(),
                                    LessonFixtures.body()).build(),
                            secondClock),
                    "the second add reinforces the first lesson");

            var reinforced = stored(lessonId);
            assertAll("the reinforced lesson",
                    () -> assertEquals(lessonId, second.lessonId(), "the reinforced id is the first lesson"),
                    () -> assertEquals(2, reinforced.frontMatter().recurrenceCount(),
                            "the recurrence count is incremented"),
                    () -> assertEquals(LocalDate.of(2026, 12, 21), reinforced.frontMatter().lastSeen(),
                            "the last-seen date is refreshed"),
                    () -> assertEquals(firstBody, reinforced.body(), "the body is not replaced"),
                    () -> assertEquals(1, store.list().size(), "no second lesson is allocated"));
        }

        @Test
        @DisplayName("creates a lesson for a different rule and records the first recurrence")
        void differentRuleCreatesLesson() {
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var otherRule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();

            var first = assertInstanceOf(Created.class,
                    add(arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), CLOCK),
                    "the first rule creates a lesson").lesson();
            var second = assertInstanceOf(Created.class,
                    add(arch(otherRule, LessonFixtures.text(), LessonFixtures.body()).build(),
                            Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC)),
                    "a different rule creates a lesson").lesson();

            assertAll("the created arch-constraint lessons",
                    () -> assertNotEquals(first.frontMatter().lessonId(), second.frontMatter().lessonId(), "the different rule allocates another id"),
                    () -> assertEquals(2, store.list().size(), "the store holds both lessons"),
                    () -> assertEquals(1, first.frontMatter().recurrenceCount(),
                            "the first recurrence count is one"),
                    () -> assertEquals(LocalDate.of(2026, 12, 20), first.frontMatter().lastSeen(),
                            "the first last-seen date is the creation day"));
        }

        @ParameterizedTest(name = "shipped components: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("the same rule for a second component creates a second lesson and leaves the first's count alone")
        void sameRuleForAnotherComponentCreatesLesson(boolean shipped) {
            var other = "other-" + CoreGenerators.lowerCaseWords(3, 12).next();
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var submission = new LessonSubmission(store, shipped ? Set.of(component, other) : Set.of(),
                    serverVersion);
            var expected = shipped ? Status.UPSTREAM_PENDING : Status.ACTIVE;
            var first = assertInstanceOf(Created.class,
                    add(submission, arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), CLOCK),
                    "the first component creates its lesson");

            var second = assertInstanceOf(Created.class,
                    add(submission, arch(" " + rule.toUpperCase(Locale.ROOT) + " ", LessonFixtures.text(),
                                    LessonFixtures.body()).component(other).build(),
                            Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC)),
                    "the second component creates its own lesson");

            assertAll("the two lessons of one rule",
                    () -> assertNotEquals(first.lessonId(), second.lessonId(),
                            "the second component has another lesson"),
                    () -> assertEquals(expected, stored(first.lessonId()).frontMatter().status(),
                            "the first lesson has the expected status"),
                    () -> assertEquals(1, stored(first.lessonId()).frontMatter().recurrenceCount(),
                            "the first lesson's count is left alone"),
                    () -> assertEquals(LocalDate.of(2026, 12, 20), stored(first.lessonId()).frontMatter().lastSeen(),
                            "the first lesson keeps its last-seen date"),
                    () -> assertEquals(1, stored(second.lessonId()).frontMatter().recurrenceCount(),
                            "the second lesson starts at one"),
                    () -> assertEquals(2, store.list().size(), "the store holds both lessons"));
        }

        @Test
        @DisplayName("refuses an invalid submission before it reinforces a matching lesson")
        void invalidSubmissionIsRefusedBeforeReinforcing() {
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var first = assertInstanceOf(Created.class,
                    add(arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), CLOCK),
                    "the valid add creates the lesson").lesson();
            var lessonId = first.frontMatter().lessonId();

            var outcome = addWithoutCommit(arch(rule, " ", LessonFixtures.body()).build(),
                    Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC));

            assertAll("the refused reinforcing add",
                    () -> assertEquals(LessonSubmission.Refusal.BLANK_TITLE,
                            assertInstanceOf(Refused.class, outcome, "the add is refused as blank title").refusal(),
                            "the refusal is the submission refusal"),
                    () -> assertEquals(1, stored(lessonId).frontMatter().recurrenceCount(),
                            "the matching lesson is not reinforced"),
                    () -> assertEquals(LocalDate.of(2026, 12, 20), stored(lessonId).frontMatter().lastSeen(),
                            "the matching lesson keeps its last-seen date"));
        }

        @Test
        @DisplayName("marks the reinforced lesson untrusted when the add carries untrusted facts")
        void reinforcementAppliesTheUntrustedFacts() {
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var first = assertInstanceOf(Created.class,
                    add(arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), CLOCK),
                    "the clean add creates the lesson").lesson();
            var lessonId = first.frontMatter().lessonId();
            var untrusted = CreatingTransition.builder()
                    .planId("plan-" + CoreGenerators.lowerCaseWords(3, 10).next())
                    .references(List.of())
                    .writingTaskGivenUntrustedText(true)
                    .planReadThirdPartyContent(false)
                    .build();

            var second = assertInstanceOf(Reinforced.class,
                    add(arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), untrusted,
                            Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC)),
                    "the untrusted add reinforces the matching lesson");

            assertAll("the untrusted reinforcement",
                    () -> assertFalse(first.frontMatter().derivedFromUntrusted(),
                            "the clean first add is not marked untrusted"),
                    () -> assertEquals(lessonId, second.lessonId(), "the reinforced id is the first lesson"),
                    () -> assertTrue(stored(lessonId).frontMatter().derivedFromUntrusted(),
                            "the reinforcement sets the untrusted mark"));
        }

        @Test
        @DisplayName("reinforces a lesson staged in the same transaction instead of staging a second")
        void secondAddInSameTransactionReinforcesStagedLesson() {
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var later = Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC);
            var outcomes = inTransaction(write -> List.of(
                    ArchConstraintRecurrence.add(write, store, submission(),
                            arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), facts(), CLOCK),
                    ArchConstraintRecurrence.add(write, store, submission(),
                            arch(" " + rule.toUpperCase(Locale.ROOT) + " ", LessonFixtures.text(),
                                    LessonFixtures.body()).build(), facts(), later)));

            var first = assertInstanceOf(Created.class, outcomes.getFirst(), "the first add stages a lesson");
            var second = assertInstanceOf(Reinforced.class, outcomes.get(1),
                    "the second add reinforces the staged lesson");

            assertAll("the staged reinforcement",
                    () -> assertEquals(first.lessonId(), second.lessonId(), "the staged lesson keeps its id"),
                    () -> assertEquals(1, store.list().size(), "only one lesson is committed"),
                    () -> assertEquals(2, stored(first.lessonId()).frontMatter().recurrenceCount(),
                            "the staged count is incremented"),
                    () -> assertEquals(LocalDate.of(2026, 12, 21), stored(first.lessonId()).frontMatter().lastSeen(),
                            "the staged last-seen date is refreshed"));
        }

        @Test
        @DisplayName("a second add with the same component and rule reinforces the upstream_pending lesson")
        void secondAddReinforcesUpstreamPending() {
            var shippedComponent = "component-" + CoreGenerators.lowerCaseWords(3, 10).next();
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var first = assertInstanceOf(Created.class,
                    add(submission(shippedComponent),
                            arch(rule, LessonFixtures.text(), LessonFixtures.body()).component(shippedComponent)
                                    .build(),
                            CLOCK),
                    "the shipped component creates an upstream lesson").lesson();
            var lessonId = first.frontMatter().lessonId();

            var second = assertInstanceOf(Reinforced.class,
                    add(submission(shippedComponent),
                            arch(rule, LessonFixtures.text(), LessonFixtures.body()).component(shippedComponent)
                                    .build(),
                            Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC)),
                    "the second add reinforces the upstream_pending lesson");

            assertAll("the reinforced upstream lesson",
                    () -> assertEquals(Audience.UPSTREAM, stored(lessonId).frontMatter().audience(),
                            "the shipped component classifies as upstream"),
                    () -> assertEquals(Status.UPSTREAM_PENDING, stored(lessonId).frontMatter().status(),
                            "the first lesson is upstream_pending"),
                    () -> assertEquals(lessonId, second.lessonId(), "the reinforced id is the first lesson"),
                    () -> assertEquals(2, stored(lessonId).frontMatter().recurrenceCount(),
                            "the recurrence count is incremented"),
                    () -> assertEquals(1, store.list().size(), "no second upstream_pending lesson is allocated"));
        }

        @Test
        @DisplayName("the same add against a retired upstream_pending lesson creates a new one")
        void retiredUpstreamPendingIsNotReinforced() {
            var shippedComponent = "component-" + CoreGenerators.lowerCaseWords(3, 10).next();
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var first = assertInstanceOf(Created.class,
                    add(submission(shippedComponent),
                            arch(rule, LessonFixtures.text(), LessonFixtures.body()).component(shippedComponent)
                                    .build(),
                            CLOCK),
                    "the shipped component creates an upstream lesson").lesson();
            var firstId = first.frontMatter().lessonId();
            inTransaction(write -> store.retire(write, firstId,
                    LessonFixtures.retirement(Verdict.OBSOLETE).build()));

            var second = assertInstanceOf(Created.class,
                    add(submission(shippedComponent),
                            arch(rule, LessonFixtures.text(), LessonFixtures.body()).component(shippedComponent)
                                    .build(),
                            Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC)),
                    "a retired upstream_pending lesson is never reinforced");

            assertAll("the replacement upstream lesson",
                    () -> assertNotEquals(firstId, second.lessonId(), "the new lesson carries another id"),
                    () -> assertEquals(2, store.list().size(), "both lessons remain in the store"),
                    () -> assertEquals(Status.RETIRED, stored(firstId).frontMatter().status(),
                            "the first lesson stays retired"),
                    () -> assertEquals(Status.UPSTREAM_PENDING, stored(second.lessonId()).frontMatter().status(),
                            "the new lesson is upstream_pending"),
                    () -> assertEquals(1, stored(second.lessonId()).frontMatter().recurrenceCount(),
                            "the new lesson starts its recurrence at one"));
        }

        @Test
        @DisplayName("creates a new lesson when the matching committed lesson is retired in the same transaction")
        void retiredCommittedLessonIsNotReinforced() {
            var rule = "rule-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var first = assertInstanceOf(Created.class,
                    add(arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), CLOCK),
                    "the matching lesson is created").lesson();
            var firstId = first.frontMatter().lessonId();
            var retirement = LessonFixtures.retirement(Verdict.OBSOLETE).build();
            var later = Clock.fixed(NOW.plusSeconds(86_400), ZoneOffset.UTC);

            var outcome = inTransaction(write -> {
                var retired = store.retire(write, firstId, retirement);
                assertInstanceOf(LessonResolution.Retired.class, retired, "the matching lesson is staged retired");
                return ArchConstraintRecurrence.add(write, store, submission(),
                        arch(rule, LessonFixtures.text(), LessonFixtures.body()).build(), facts(), later);
            });

            var created = assertInstanceOf(Created.class, outcome,
                    "the add after the staged retirement creates a new lesson");
            assertAll("the replacement lesson",
                    () -> assertNotEquals(firstId, created.lessonId(), "the new lesson carries another id"),
                    () -> assertEquals(2, store.list().size(), "both lessons remain in the store"),
                    () -> assertEquals(Status.RETIRED, stored(firstId).frontMatter().status(),
                            "the first lesson stays retired"),
                    () -> assertEquals(1, stored(created.lessonId()).frontMatter().recurrenceCount(),
                            "the new lesson starts its recurrence at one"));
        }
    }

    @Nested
    @DisplayName("the quiet-window retirement")
    class QuietWindow {

        @Test
        @DisplayName("survives a lesson inside the window and retires one outside it obsolete")
        void boundaryDayBothWays() {
            var inside = archAt(TODAY.minusDays(QUIET_DAYS - 1));
            var boundary = archAt(TODAY.minusDays(QUIET_DAYS));
            var outside = archAt(TODAY.minusDays(QUIET_DAYS + 1));

            var evidence = candidates();

            assertAll("the candidate evidence",
                    () -> assertEquals(QUIET_DAYS, evidence.quietDays(), "the evidence keeps the quiet days"),
                    () -> assertEquals(TODAY, evidence.today(), "the evidence keeps the sweep day"),
                    () -> assertEquals(List.of(outside.frontMatter().lessonId()),
                            evidence.candidates().stream().map(ArchConstraintRecurrence.Candidate::lessonId).toList(),
                            "only the lesson outside the window is a candidate"));
            var report = apply(evidence);

            assertAll("the applied retirement",
                    () -> assertEquals(List.of(outside.frontMatter().lessonId()),
                            report.retired().stream().map(ArchConstraintRecurrence.Retired::lessonId).toList(),
                            "the outside lesson is retired"),
                    () -> assertTrue(report.refused().isEmpty(), "no retirement is refused"),
                    () -> assertTrue(report.skipped().isEmpty(), "no candidate evidence is stale"));
            var retired = stored(outside.frontMatter().lessonId());
            assertAll("the retired lesson",
                    () -> assertEquals(Status.RETIRED, retired.frontMatter().status(),
                            "the outside lesson is retired"),
                    () -> assertEquals(Verdict.OBSOLETE, retired.frontMatter().retired().verdict(),
                            "the verdict is obsolete"),
                    () -> assertEquals(OPERATOR, retired.frontMatter().retired().by(),
                            "the operator is the retiring principal"),
                    () -> assertFalse(retired.frontMatter().retired().reason().isBlank(),
                            "the retirement states a reason"),
                    () -> assertEquals(Status.ACTIVE, stored(inside.frontMatter().lessonId()).frontMatter().status(),
                            "the lesson inside the window survives"),
                    () -> assertEquals(Status.ACTIVE, stored(boundary.frontMatter().lessonId()).frontMatter().status(),
                            "the lesson at the boundary survives"));
        }

        @Test
        @DisplayName("refuses a claimed lesson with its state and leaves it claimed")
        void claimedLessonIsRefusedWithState() {
            var claimed = archAt(TODAY.minusDays(QUIET_DAYS + 1));
            var lessonId = claimed.frontMatter().lessonId();
            var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
            inTransaction(write -> store.claim(write, lessonId, planId, NOW));
            var evidence = candidates();

            var report = applyWithoutCommit(evidence);

            assertAll("the claimed candidate",
                    () -> assertTrue(report.retired().isEmpty(), "the claimed lesson is not retired"),
                    () -> assertEquals(1, report.refused().size(), "the claimed lesson is refused"),
                    () -> assertEquals(lessonId, report.refused().getFirst().lessonId(),
                            "the refusal names the claimed lesson"),
                    () -> assertEquals(LessonResolution.Refusal.CLAIMED, report.refused().getFirst().refusal(),
                            "the refusal names the claimed state"),
                    () -> assertEquals(planId, report.refused().getFirst().claimingPlan(),
                            "the refusal names the claiming plan"));
            var current = stored(lessonId);
            assertAll("the claimed lesson is left alone",
                    () -> assertEquals(Status.ACTIVE, current.frontMatter().status(),
                            "the claimed lesson stays active"),
                    () -> assertEquals(planId, current.frontMatter().claim().planId(),
                            "the claim is kept as it was"));
        }
    }
}
