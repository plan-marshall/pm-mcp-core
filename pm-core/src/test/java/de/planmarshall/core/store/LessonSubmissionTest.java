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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.LessonFrontMatter.Audience;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Source;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonSubmission.Created;
import de.planmarshall.core.store.LessonSubmission.CreatingTransition;
import de.planmarshall.core.store.LessonSubmission.Outcome;
import de.planmarshall.core.store.LessonSubmission.Refusal;
import de.planmarshall.core.store.LessonSubmission.Refused;
import de.planmarshall.core.store.LessonSubmission.Submission;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The creating transition {@code submit:lesson} (Store Schemas § Lesson Record; Phase Workflows § Lesson Creation &
 * Body; PM-WF-31, PM-IMPL-2): the single writer that creates a lesson validates its submitted members, derives the
 * audience and the untrusted mark, stamps the runtime's release version, records the sources of the creating
 * transition and writes revision 1 through the package-private {@code LessonStore.create} in the id allocation's
 * transaction.
 * <p>
 * The literals the assertions pin are the contract — the shipped component {@code default:ci-verify}, the server
 * release version {@code 0.1.2304}, the 16384-character body bound and the four cut front-matter members; the
 * title, component, plan id, references and body are generated.
 */
@EnableGeneratorController
@DisplayName("Lesson submission")
class LessonSubmissionTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-20T09:00:00Z"), ZoneOffset.UTC);
    private static final String SERVER_VERSION = "0.1.2304";
    private static final Set<String> SHIPPED = Set.of("default:ci-verify");
    private static final int MAX_BODY = LessonSubmission.MAX_BODY_LENGTH;

    @TempDir
    Path base;

    private JournalScope lessons;
    private LessonStore store;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createStore() throws IOException {
        var project = CoreGenerators.lowerCaseWords(4, 12).next();
        lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private LessonSubmission submission() {
        return new LessonSubmission(store, SHIPPED, SERVER_VERSION);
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
            var write = ScopeTransaction.open(transaction, lessons, audit, CLOCK);
            var result = work.apply(write);
            assertTrue(write.targetPaths().isEmpty(), "a refused submission stages no target");
            return result;
        }
    }

    private static Submission.SubmissionBuilder submissionBuilder() {
        return Submission.builder()
                .title(LessonFixtures.text())
                .component(LessonFixtures.text())
                .category(Category.BUG)
                .rule(null)
                .remedy(LessonFixtures.remedy())
                .provenance(Provenance.RUN_ARTIFACT)
                .body(LessonFixtures.body());
    }

    private static String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
    }

    private static CreatingTransition.CreatingTransitionBuilder transitionBuilder() {
        return CreatingTransition.builder()
                .planId(planId())
                .references(List.of())
                .writingTaskGivenUntrustedText(false)
                .planReadThirdPartyContent(false);
    }

    private Outcome submit(Submission submission, CreatingTransition facts) {
        return inTransaction(write -> submission().submit(write, submission, facts, CLOCK));
    }

    @Nested
    @DisplayName("the created lesson")
    class CreatedLesson {

        @Test
        @DisplayName("is written as revision 1 with the stamped version and derived audience")
        void createdThroughTheTransition() {
            var component = "default:ci-verify";
            var submitted = submissionBuilder().component(component).build();
            var facts = transitionBuilder().build();
            var finding = new Source(Source.Kind.FINDING, "F-" + Generators.integers(100, 999).next(), null);
            var job = new Source(Source.Kind.JOB, "J-" + Generators.integers(100, 999).next(), null);
            var landing = new Source(Source.Kind.LANDING, "L-" + Generators.integers(100, 999).next(), null);
            var factsWithReferences = facts.toBuilder().references(List.of(finding, job, landing)).build();

            var outcome = submit(submitted, factsWithReferences);

            var created = assertInstanceOf(Created.class, outcome, "the lesson is created through submit");
            var frontMatter = created.lesson().frontMatter();
            assertAll("the created lesson",
                    () -> assertEquals(1, frontMatter.revision(), "the lesson is written as revision 1"),
                    () -> assertEquals(SERVER_VERSION, frontMatter.toolVersion(), "the server version is stamped"),
                    () -> assertEquals(Audience.UPSTREAM, frontMatter.audience(), "the shipped component is upstream"),
                    () -> assertEquals(Status.UPSTREAM_PENDING, frontMatter.status(),
                            "an upstream lesson starts upstream_pending"),
                    () -> assertEquals(List.of(new Source(Source.Kind.PLAN, factsWithReferences.planId(), null),
                                    finding, job, landing), frontMatter.sources(),
                            "the sources are the plan and its references"),
                    () -> assertInstanceOf(LessonResolution.Found.class, store.get(created.lessonId()), "the created lesson is found in the store"));
        }

        @Test
        @DisplayName("of a local component is active and carries the stamped version")
        void localComponentIsActive() {
            var submitted = submissionBuilder().component(LessonFixtures.text()).build();

            var outcome = submit(submitted, transitionBuilder().build());

            var created = assertInstanceOf(Created.class, outcome, "the local lesson is created through submit");
            var frontMatter = created.lesson().frontMatter();
            assertAll("the local lesson",
                    () -> assertEquals(Audience.LOCAL, frontMatter.audience(), "the other component is local"),
                    () -> assertEquals(Status.ACTIVE, frontMatter.status(), "a local lesson is created active"),
                    () -> assertEquals(SERVER_VERSION, frontMatter.toolVersion(), "the server version is stamped"));
        }

        @Test
        @DisplayName("derives derived_from_untrusted from the facts with a clean control")
        void derivedFromUntrustedFromFacts() {
            var submitted = submissionBuilder().build();
            var untrustedTask = transitionBuilder().writingTaskGivenUntrustedText(true).build();
            var untrustedPlan = transitionBuilder().planReadThirdPartyContent(true).build();
            var clean = transitionBuilder().build();

            var markedTask = assertInstanceOf(Created.class, submit(submitted, untrustedTask),
                    "a task given untrusted text creates a lesson");
            var markedPlan = assertInstanceOf(Created.class, submit(submitted, untrustedPlan),
                    "a plan that read third-party content creates a lesson");
            var cleanLesson = assertInstanceOf(Created.class, submit(submitted, clean),
                    "a clean task creates a lesson");

            assertAll("the untrusted mark",
                    () -> assertTrue(markedTask.lesson().frontMatter().derivedFromUntrusted(),
                            "a task given untrusted text is marked untrusted"),
                    () -> assertTrue(markedPlan.lesson().frontMatter().derivedFromUntrusted(),
                            "a plan that read third-party content is untrusted"),
                    () -> assertFalse(cleanLesson.lesson().frontMatter().derivedFromUntrusted(),
                            "a clean task is not marked untrusted"));
        }

        @Test
        @DisplayName("samples the clock once across the allocation and creation")
        void samplesOneClockInstantAtTheHourBoundary() {
            var beforeBoundary = Instant.parse("2026-12-20T09:59:59Z");
            var afterBoundary = Instant.parse("2026-12-20T10:00:00Z");
            Clock steppingClock = createMock(Clock.class);
            expect(steppingClock.instant()).andReturn(beforeBoundary).times(1);
            expect(steppingClock.instant()).andReturn(afterBoundary).anyTimes();
            replay(steppingClock);

            var outcome = inTransaction(write -> submission().submit(write, submissionBuilder().build(),
                    transitionBuilder().build(), steppingClock));

            var created = assertInstanceOf(Created.class, outcome,
                    "the submission stays inside the sampled UTC hour");
            assertAll("the created lesson at the hour boundary",
                    () -> assertEquals(beforeBoundary, created.lesson().frontMatter().createdAt(),
                            "the lesson keeps the sampled creation instant"),
                    () -> assertEquals(beforeBoundary, created.lesson().frontMatter().revisions().getFirst().at(),
                            "the first revision keeps the sampled instant"));
            verify(steppingClock);
        }

        @Test
        @DisplayName("carries no golden label or override member in the encoded front matter")
        void frontMatterCarriesNoLabelOrOverride() {
            var outcome = submit(submissionBuilder().build(), transitionBuilder().build());
            var created = assertInstanceOf(Created.class, outcome, "the lesson is created through submit");
            var encoded = new String(LessonCodec.encode(created.lesson()), StandardCharsets.UTF_8);

            assertAll("the cut members are absent",
                    () -> assertFalse(encoded.contains("golden_label"), "no golden_label is written"),
                    () -> assertFalse(encoded.contains("labelled_at"), "no labelled_at is written"),
                    () -> assertFalse(encoded.contains("audience_override"), "no audience_override is written"),
                    () -> assertFalse(encoded.contains("tool_version_override"), "no tool version override is written"));
        }
    }

    @Nested
    @DisplayName("LessonStore.create")
    class Visibility {

        @Test
        @DisplayName("is not public, so the submission beside it is its only production caller")
        void createIsPackagePrivate() throws Exception {
            var create = LessonStore.class.getDeclaredMethod("create", ScopeTransaction.class, LessonId.class,
                    LessonStore.NewLesson.class, Clock.class);

            assertAll("the visibility of create",
                    () -> assertFalse(Modifier.isPublic(create.getModifiers()), "LessonStore.create is not public"),
                    () -> assertFalse(Modifier.isPrivate(create.getModifiers()),
                            "LessonStore.create is package-private"));
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        static Stream<Arguments> refusalCases() {
            var pathReference = new Source(Source.Kind.LOG,
                    CoreGenerators.lowerCaseWords(3, 8).next() + "/" + CoreGenerators.lowerCaseWords(3, 8).next(),
                    null);
            return Stream.of(
                    Arguments.of("a blank body", submissionBuilder().body("   \n\t").build(), transitionBuilder().build(),
                            Refusal.BLANK_BODY),
                    Arguments.of("a rule on a non-arch category",
                            submissionBuilder().category(Category.BUG).rule(LessonFixtures.text()).build(),
                            transitionBuilder().build(), Refusal.RULE_ON_NON_ARCH_CATEGORY),
                    Arguments.of("a missing rule",
                            submissionBuilder().category(Category.ARCH_CONSTRAINT).rule(null).build(),
                            transitionBuilder().build(), Refusal.MISSING_RULE),
                    Arguments.of("a body over the bound",
                            submissionBuilder().body("x".repeat(MAX_BODY + 1)).build(), transitionBuilder().build(),
                            Refusal.BODY_OVER_BOUND),
                    Arguments.of("a caller path as a source reference", submissionBuilder().build(),
                            transitionBuilder().references(List.of(pathReference)).build(),
                            Refusal.CALLER_PATH_AS_SOURCE));
        }

        @ParameterizedTest(name = "{0} is refused without a write")
        @MethodSource("refusalCases")
        @DisplayName("returns the refusal without adding a target or a file")
        void refusesWithoutWrite(String description, Submission submitted, CreatingTransition facts,
                Refusal expected) {
            var outcome = withoutCommit(write -> submission().submit(write, submitted, facts, CLOCK));

            var refused = assertInstanceOf(Refused.class, outcome, "the refusal is returned as a value");
            assertAll("a refused submission",
                    () -> assertEquals(expected, refused.refusal(), "the refusal names the violated rule"),
                    () -> assertTrue(store.list().isEmpty(), "the refused submission writes no lesson"));
        }

        @Test
        @DisplayName("the bound accepts a body of exactly 16384 characters")
        void acceptsBodyAtTheBound() {
            var body = "x".repeat(MAX_BODY);
            var submitted = submissionBuilder().body(body).build();

            var outcome = submit(submitted, transitionBuilder().build());

            var created = assertInstanceOf(Created.class, outcome, "a body at the bound is accepted");
            assertEquals(body.length(), created.lesson().body().length(), "the body keeps the bound length");
        }

        @Test
        @DisplayName("the bound counts Unicode code points, not UTF-16 units")
        void acceptsSupplementaryCodePointAtTheBound() {
            var supplementary = "\uD83D\uDE00";
            var body = "a".repeat(MAX_BODY - 1) + supplementary;

            var outcome = submit(submissionBuilder().body(body).build(), transitionBuilder().build());

            var created = assertInstanceOf(Created.class, outcome, "a body of 16384 code points is accepted");
            assertEquals(body, created.lesson().body(), "the body keeps its supplementary character");
        }

        @Test
        @DisplayName("a body that cannot be encoded as UTF-8 is refused without a write")
        void refusesUnencodableBody() {
            var body = "bad" + (char) 0xD800;
            var outcome = withoutCommit(write -> submission().submit(write, submissionBuilder().body(body).build(),
                    transitionBuilder().build(), CLOCK));

            assertEquals(Refusal.UNENCODABLE_BODY,
                    assertInstanceOf(Refused.class, outcome, "an unpaired surrogate is refused").refusal(),
                    "the refusal names the encoding rule");
        }
    }

    @Test
    @DisplayName("a blank title or component is refused without a write")
    void blankTitleOrComponentIsRefused() {
        var blankTitle = withoutCommit(write -> submission().submit(write,
                submissionBuilder().title("  ").build(), transitionBuilder().build(), CLOCK));
        var blankComponent = withoutCommit(write -> submission().submit(write,
                submissionBuilder().component("  ").build(), transitionBuilder().build(), CLOCK));

        assertAll("the blank members are refused",
                () -> assertEquals(Refusal.BLANK_TITLE,
                        assertInstanceOf(Refused.class, blankTitle, "a blank title is refused").refusal(),
                        "a blank title names its refusal"),
                () -> assertEquals(Refusal.BLANK_COMPONENT,
                        assertInstanceOf(Refused.class, blankComponent, "a blank component is refused").refusal(),
                        "a blank component names its refusal"),
                () -> assertTrue(store.list().isEmpty(), "the refusals write no lesson"));
    }

    @Test
    @DisplayName("a missing plan refuses the submission")
    void missingPlanIsRefused() {
        var outcome = withoutCommit(write -> submission().submit(write, submissionBuilder().build(),
                transitionBuilder().planId("  ").build(), CLOCK));

        assertEquals(Refusal.MISSING_PLAN,
                assertInstanceOf(Refused.class, outcome, "a missing plan is refused").refusal(),
                "the refusal names the missing plan");
    }

    @Test
    @DisplayName("the submission refuses a blank server version at construction")
    void blankServerVersionIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> new LessonSubmission(store, SHIPPED, "  "),
                "a blank server version is refused");
    }
}
