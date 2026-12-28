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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.LessonFrontMatter.Audience;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Promotion;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Source;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonSubmission.Created;
import de.planmarshall.core.store.LessonSubmission.CreatingTransition;
import de.planmarshall.core.store.LessonSubmission.Submission;
import de.planmarshall.core.store.UpstreamRelease.AlreadyPromoted;
import de.planmarshall.core.store.UpstreamRelease.DuplicateVerdict;
import de.planmarshall.core.store.UpstreamRelease.Outcome;
import de.planmarshall.core.store.UpstreamRelease.Refusal;
import de.planmarshall.core.store.UpstreamRelease.Refused;
import de.planmarshall.core.store.UpstreamRelease.Released;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The upstream release of a lesson (Store Schemas § Lesson Record, Upstream Release and Promotion Provenance;
 * PM-ARCH-2, PM-WATCH-STORE-15, PM-WATCH-STORE-16, PM-WATCH-STORE-34): the release renders the issue body from the
 * stored record only, refuses a local lesson with {@code audience_mismatch} without a write, reports a matching
 * destination as {@code already_promoted}, detects duplicates by component and normalised rule or title, appends the
 * promotion entry and leaves the lesson {@code upstream_pending} without a provider call.
 * <p>
 * The component {@code default:ci-verify} and the promotion kind are contract values; titles, rules, plan ids, bodies
 * and destination references are generated, and the two normalised titles differ only in case and whitespace.
 */
@EnableGeneratorController
@DisplayName("Upstream release")
class UpstreamReleaseTest {

    private static final Set<String> SHIPPED = Set.of("default:ci-verify");
    private static final String SHIPPED_COMPONENT = "default:ci-verify";

    @TempDir
    Path base;

    private Instant now;
    private Clock clock;
    private String serverVersion;
    private String project;
    private JournalScope lessons;
    private LessonStore store;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createStore() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        serverVersion = "%d.%d.%d".formatted(Generators.integers(0, 9).next(), Generators.integers(0, 9).next(),
                Generators.integers(0, 9).next());
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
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

    private <T> T withoutCommit(Function<ScopeTransaction, T> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            return work.apply(ScopeTransaction.open(transaction, lessons, audit, clock));
        }
    }

    private Lesson moreLesson(Submission.SubmissionBuilder builder) {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        var facts = CreatingTransition.builder().planId(planId).references(List.of())
                .writingTaskGivenUntrustedText(false).planReadThirdPartyContent(false).build();
        var outcome = inTransaction(write -> new LessonSubmission(store, SHIPPED, serverVersion)
                .submit(write, builder.provenance(Provenance.RUN_ARTIFACT).build(), facts, clock));
        return assertInstanceOf(Created.class, outcome, "the lesson is created through submit").lesson();
    }

    private static Submission.SubmissionBuilder submission(String component, String title, Category category,
            @Nullable String rule) {
        return Submission.builder()
                .title(title)
                .component(component)
                .category(category)
                .rule(rule)
                .remedy(LessonFixtures.remedy())
                .provenance(Provenance.RUN_ARTIFACT)
                .body(LessonFixtures.body());
    }

    private Promotion destination() {
        return new Promotion(Promotion.Kind.ISSUE,
                "issue-" + Generators.integers(1000, 9999).next(), now);
    }

    private LessonId id(Lesson lesson) {
        return lesson.frontMatter().lessonId();
    }

    private Path lessonFile(LessonId lessonId) {
        return LockKey.projectStore(base, project).resolve("lessons").resolve(lessonId.fileName());
    }

    private Outcome release(LessonId lessonId, Promotion destination, Instant now) {
        return inTransaction(write -> UpstreamRelease.release(write, store, lessonId, destination, now));
    }

    private Outcome releaseWithoutCommit(LessonId lessonId, Promotion destination, Instant now) {
        return withoutCommit(write -> {
            var outcome = UpstreamRelease.release(write, store, lessonId, destination, now);
            assertTrue(write.targetPaths().isEmpty(), "a refused release stages no target");
            return outcome;
        });
    }

    @Nested
    @DisplayName("an upstream lesson")
    class Upstream {

        @Test
        @DisplayName("renders the issue body from the stored record and appends the promotion entry")
        void rendersAndPromotes() {
            var body = "# Lesson\n\n" + LessonFixtures.text() + "\n";
            var lesson = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.BUG, null)
                    .body(body));
            var destination = destination();

            var outcome = release(id(lesson), destination, now.plusSeconds(3600));

            var released = assertInstanceOf(Released.class, outcome, "the upstream lesson is released");
            var planId = lesson.frontMatter().sources().stream().filter(source -> source.kind() == Source.Kind.PLAN)
                    .findFirst().orElseThrow().ref();
            assertAll("the release",
                    () -> assertTrue(released.issueBody().contains(body), "the body carries the lesson's text"),
                    () -> assertTrue(released.issueBody().contains(SHIPPED_COMPONENT),
                            "the body names the component"),
                    () -> assertTrue(released.issueBody().contains(planId), "the body names the producing plan"),
                    () -> assertTrue(released.issueBody().contains(serverVersion),
                            "the body names the recorded tool version"),
                    () -> assertFalse(released.issueBody().contains(now.plusSeconds(3600).toString()),
                            "no value is sampled at release time"),
                    () -> assertEquals(Status.UPSTREAM_PENDING, released.lesson().frontMatter().status(),
                            "the lesson stays upstream_pending"),
                    () -> assertEquals(1, released.lesson().frontMatter().promotions().size(),
                            "the promotion entry is appended"));
            var promotion = released.lesson().frontMatter().promotions().getFirst();
            assertAll("the promotion entry",
                    () -> assertEquals(Promotion.Kind.ISSUE, promotion.kind(), "the destination kind is kept"),
                    () -> assertEquals(destination.ref(), promotion.ref(), "the destination reference is kept"),
                    () -> assertEquals(now.plusSeconds(3600), promotion.at(), "the release instant is recorded"),
                    () -> assertEquals(body, released.lesson().body(), "the lesson body is unchanged"));
        }

        @Test
        @DisplayName("renders the issue body identically at any release instant")
        void renderIsIndependentOfReleaseTime() {
            var lesson = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.BUG, null));
            var earlyDestination = destination();
            var lateDestination = new Promotion(earlyDestination.kind(), earlyDestination.ref() + "-late", now);

            var early = assertInstanceOf(Released.class,
                    release(id(lesson), earlyDestination, now.plusSeconds(60)),
                    "the early release renders the body");
            var late = assertInstanceOf(Released.class,
                    release(id(lesson), lateDestination, now.plusSeconds(86400)),
                    "the late release renders the body");

            assertEquals(early.issueBody(), late.issueBody(),
                    "release time does not change the rendered body");
        }

        @Test
        @DisplayName("renders the producing plan from the creation revision after a body revision")
        void rendersTheCreationRevisionPlan() {
            var lesson = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.BUG, null));
            var planId = lesson.frontMatter().sources().stream().filter(source -> source.kind() == Source.Kind.PLAN)
                    .findFirst().orElseThrow().ref();
            var revisedBody = LessonFixtures.body();
            var revisedSources = List.of(new Source(Source.Kind.LOG,
                    "log-" + CoreGenerators.lowerCaseWords(3, 8).next(), null));
            inTransaction(write -> store.revise(write, id(lesson), revisedBody, revisedSources, false,
                    now.plusSeconds(60)));

            var released = assertInstanceOf(Released.class, release(id(lesson), destination(), now),
                    "the revised lesson is released");

            assertAll("the creation revision plan",
                    () -> assertTrue(released.issueBody().contains("Plan: " + planId),
                            "the body names the producing plan of the creation revision"),
                    () -> assertTrue(released.issueBody().contains(revisedBody),
                            "the body carries the current revision text"));
        }

        @Test
        @DisplayName("reports a matching destination as already_promoted")
        void alreadyPromoted() {
            var lesson = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.BUG, null));
            var destination = destination();
            inTransaction(write -> UpstreamRelease.release(write, store, id(lesson), destination, now));

            var outcome = releaseWithoutCommit(id(lesson), destination, now.plusSeconds(60));

            assertInstanceOf(AlreadyPromoted.class, outcome, "a matching destination is already_promoted");
            assertEquals(1, store.get(id(lesson)) instanceof LessonResolution.Found found
                    ? found.lesson().frontMatter().promotions().size() : -1, "no second promotion is appended");
        }

        @Test
        @DisplayName("a matching promotion entry is suppressed for the same kind and reference")
        void alreadyPromotedKeepsPromotions() {
            var lesson = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.BUG, null));
            var destination = destination();
            inTransaction(write -> UpstreamRelease.release(write, store, id(lesson), destination, now));

            releaseWithoutCommit(id(lesson), destination, now.plusSeconds(120));

            var found = assertInstanceOf(LessonResolution.Found.class, store.get(id(lesson)),
                    "the lesson is still found");
            assertEquals(List.of(destination.kind() + ":" + destination.ref()),
                    found.lesson().frontMatter().promotions().stream().map(p -> p.kind() + ":" + p.ref()).toList(),
                    "the promotion entries are unchanged");
        }

        @Test
        @DisplayName("a released lesson stays upstream and pending")
        void releasedLessonStillUpstreamPending() {
            var lesson = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.BUG, null));

            var released = assertInstanceOf(Released.class, release(id(lesson), destination(), now),
                    "the upstream lesson is released");

            assertEquals(Audience.UPSTREAM, released.lesson().frontMatter().audience(),
                    "the audience stays upstream");
        }
    }

    @Nested
    @DisplayName("a local lesson")
    class Local {

        @Test
        @DisplayName("is refused audience_mismatch stating its audience and changing nothing")
        void localIsRefusedAndByteEqual() throws Exception {
            var lesson = moreLesson(submission(LessonFixtures.text(), LessonFixtures.text(), Category.BUG, null));
            var file = lessonFile(id(lesson));
            var before = Files.readAllBytes(file);

            var outcome = releaseWithoutCommit(id(lesson), destination(), now);

            var refused = assertInstanceOf(Refused.class, outcome, "the local lesson is refused");
            assertAll("the local refusal",
                    () -> assertEquals(Refusal.AUDIENCE_MISMATCH, refused.refusal(),
                            "the refusal is audience_mismatch"),
                    () -> assertTrue(refused.detail().contains("local"), "the refusal states its audience"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file),
                            "the refused release leaves the file byte-equal"));
        }
    }

    @Nested
    @DisplayName("duplicates")
    class Duplicates {

        @Test
        @DisplayName("two lessons on one component with different titles are no duplicates")
        void differentTitlesAreNoDuplicates() {
            var title = LessonFixtures.text();
            // longer than the first by construction: two drawn titles can be equal, and they are compared without case
            var other = title + LessonFixtures.text();
            var first = moreLesson(submission(SHIPPED_COMPONENT, title, Category.BUG, null));
            var second = moreLesson(submission(SHIPPED_COMPONENT, other, Category.BUG, null));

            var released = assertInstanceOf(Released.class, release(id(second), destination(), now),
                    "the second lesson is released without a duplicate");

            var check = released.duplicates();
            assertAll("the no_duplicate verdict",
                    () -> assertEquals(DuplicateVerdict.NO_DUPLICATE, check.verdict(),
                            "different titles are no duplicates"),
                    () -> assertEquals(1, check.comparedCount(), "one lesson shares the component"),
                    () -> assertEquals(List.of(id(first)), check.comparedIds(), "the compared id is listed"),
                    () -> assertTrue(check.duplicates().isEmpty(), "no duplicate id is reported"));
        }

        @Test
        @DisplayName("two lessons with one normalised title are duplicates")
        void normalisedTitlesAreDuplicates() {
            var word = CoreGenerators.lowerCaseWords(4, 10).next();
            var first = moreLesson(submission(SHIPPED_COMPONENT, "  " + word.toUpperCase(Locale.ROOT) + "   ",
                    Category.BUG, null));
            var second = moreLesson(submission(SHIPPED_COMPONENT, word, Category.BUG, null));

            var outcome = releaseWithoutCommit(id(second), destination(), now);

            var refused = assertInstanceOf(Refused.class, outcome, "the duplicate lesson is refused");
            assertAll("the duplicate refusal",
                    () -> assertEquals(Refusal.DUPLICATE, refused.refusal(), "the refusal is duplicate"),
                    () -> assertEquals(DuplicateVerdict.DUPLICATE, refused.duplicates().verdict(),
                            "the duplicate verdict names the match"),
                    () -> assertEquals(List.of(id(first)), refused.duplicates().duplicates(),
                            "the matching lesson id is reported"));
        }

        @Test
        @DisplayName("the Unicode whitespace boundary is stripped after collapsing")
        void unicodeWhitespaceIsNormalised() {
            var word = CoreGenerators.lowerCaseWords(4, 10).next();
            // U+00A0 is the non-breaking-space boundary the normaliser strips after collapsing.
            var first = moreLesson(submission(SHIPPED_COMPONENT, word + "\u00A0", Category.BUG, null));
            var second = moreLesson(submission(SHIPPED_COMPONENT, " " + word + " ", Category.BUG, null));

            var outcome = releaseWithoutCommit(id(second), destination(), now);

            var refused = assertInstanceOf(Refused.class, outcome, "the Unicode whitespace variant is a duplicate");
            assertEquals(List.of(id(first)), refused.duplicates().duplicates(),
                    "the non-breaking-space title matches the key");
        }

        @Test
        @DisplayName("a duplicate pair names the other lesson and retiring one releases the other")
        void duplicatePairStaysReleasable() {
            var title = LessonFixtures.text();
            var first = moreLesson(submission(SHIPPED_COMPONENT, title, Category.BUG, null));
            var second = moreLesson(submission(SHIPPED_COMPONENT, title, Category.BUG, null));
            var destination = destination();

            var firstRefusal = assertInstanceOf(Refused.class, releaseWithoutCommit(id(first), destination, now),
                    "releasing the first of the duplicate pair is refused");
            var secondRefusal = assertInstanceOf(Refused.class, releaseWithoutCommit(id(second), destination, now),
                    "releasing the second of the duplicate pair is refused");
            assertAll("the duplicate refusals name the other lesson",
                    () -> assertEquals(Refusal.DUPLICATE, firstRefusal.refusal(), "the first refusal is duplicate"),
                    () -> assertEquals(Refusal.DUPLICATE, secondRefusal.refusal(), "the second refusal is duplicate"),
                    () -> assertTrue(firstRefusal.detail().contains(id(second).value()),
                            "the first refusal names the other lesson"),
                    () -> assertTrue(secondRefusal.detail().contains(id(first).value()),
                            "the second refusal names the other lesson"));
            inTransaction(write -> store.retire(write, id(first),
                    LessonFixtures.retirement(Verdict.OBSOLETE).build()));

            var released = assertInstanceOf(Released.class, release(id(second), destination, now.plusSeconds(60)),
                    "retiring one lesson releases the other");

            assertAll("the released duplicate",
                    () -> assertEquals(List.of(destination.kind() + ":" + destination.ref()),
                            released.lesson().frontMatter().promotions().stream()
                                    .map(promotion -> promotion.kind() + ":" + promotion.ref()).toList(),
                            "the surviving lesson is released with its promotion"),
                    () -> assertEquals(Status.UPSTREAM_PENDING, released.lesson().frontMatter().status(),
                            "the released lesson stays upstream_pending"));
        }

        @Test
        @DisplayName("arch-constraint lessons duplicate by component and normalised rule")
        void archConstraintRuleKey() {
            var rule = CoreGenerators.lowerCaseWords(4, 10).next();
            var first = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.ARCH_CONSTRAINT,
                    rule));
            var sameRule = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.ARCH_CONSTRAINT,
                    " " + rule.toUpperCase(Locale.ROOT) + " "));
            var otherRule = moreLesson(submission(SHIPPED_COMPONENT, LessonFixtures.text(), Category.ARCH_CONSTRAINT,
                    CoreGenerators.lowerCaseWords(4, 10).next()));

            var duplicate = releaseWithoutCommit(id(sameRule), destination(), now);
            var distinct = release(id(otherRule), destination(), now);

            assertAll("the rule duplicate key",
                    () -> assertEquals(Refusal.DUPLICATE,
                            assertInstanceOf(Refused.class, duplicate, "the same rule is refused").refusal(),
                            "a normalised rule match is a duplicate"),
                    () -> assertEquals(List.of(id(first)),
                            ((Refused) duplicate).duplicates().duplicates(),
                            "the matching arch-constraint id is reported"),
                    () -> assertEquals(DuplicateVerdict.NO_DUPLICATE,
                            assertInstanceOf(Released.class, distinct, "a different rule is released").duplicates()
                                    .verdict(),
                            "a different rule is no duplicate"));
        }
    }
}
