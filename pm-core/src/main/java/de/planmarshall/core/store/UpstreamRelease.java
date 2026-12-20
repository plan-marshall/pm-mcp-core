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

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.LessonFrontMatter.Audience;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Promotion;
import de.planmarshall.core.store.LessonFrontMatter.Source;
import de.planmarshall.core.store.LessonFrontMatter.Status;

/**
 * The upstream release of a lesson (Store Schemas § Lesson Record, Upstream Release, Duplicates and Promotion
 * Provenance; PM-ARCH-2, PM-WATCH-STORE-15, PM-WATCH-STORE-16, PM-WATCH-STORE-34): the operator's reviewed release of an
 * {@code upstream} lesson.
 * <p>
 * The release renders the issue body from the stored record only — the body, the component, the producing plan id of
 * the creation revision's plan source and the recorded {@code tool_version}, never a value sampled at release time — detects
 * duplicates by {@code (component, normalised rule)} for {@code arch-constraint} lessons and
 * {@code (component, normalised title)} for every other category, appends the promotion entry, makes no provider call
 * and leaves the lesson {@code upstream_pending}. A {@code local} lesson is refused {@code audience_mismatch} stating
 * its audience and leaving the file untouched; a lesson whose {@code promotions[]} already names the destination is
 * reported {@code already_promoted}.
 *
 * @since 0.1
 */
@UtilityClass
public class UpstreamRelease {

    private static final Pattern WHITESPACE = Pattern.compile("\\p{IsWhite_Space}+");
    private static final String UNKNOWN_PLAN = "unknown";
    private static final String LESSON_ID = "lessonId";
    private static final String LESSON = "lesson";

    /**
     * Releases an {@code upstream} lesson to the given destination at the given instant.
     *
     * @param transaction the open transaction of the lesson store, which holds the lesson store lock
     * @param store       the lesson store
     * @param lessonId    the lesson to release
     * @param destination the destination that absorbs the lesson
     * @param now         the instant of the promotion entry
     * @return the release with its rendered body and duplicate check, {@code already_promoted}, or a refusal
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public static Outcome release(ScopeTransaction transaction, LessonStore store, LessonId lessonId,
            Promotion destination, Instant now) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(lessonId, LESSON_ID);
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(now, "now");
        var resolution = store.get(transaction, lessonId);
        if (!(resolution instanceof LessonResolution.Found found)) {
            return new Refused(lessonId, Refusal.UNAVAILABLE,
                    "the lesson resolves " + resolution.state().wireName(), null);
        }
        var lesson = found.lesson();
        var frontMatter = lesson.frontMatter();
        if (frontMatter.audience() != Audience.UPSTREAM) {
            return new Refused(lessonId, Refusal.AUDIENCE_MISMATCH,
                    "the lesson's audience is " + frontMatter.audience().wireName(), null);
        }
        if (frontMatter.status() != Status.UPSTREAM_PENDING) {
            return new Refused(lessonId, Refusal.UNAVAILABLE,
                    "the lesson status is " + frontMatter.status().wireName(), null);
        }
        if (frontMatter.promotions().stream()
                .anyMatch(promotion -> promotion.kind() == destination.kind()
                        && promotion.ref().equals(destination.ref()))) {
            return new AlreadyPromoted(lessonId, lesson);
        }
        var duplicates = duplicates(transaction, store, lessonId, frontMatter);
        if (!duplicates.duplicates().isEmpty()) {
            return new Refused(lessonId, Refusal.DUPLICATE,
                    "the lesson duplicates " + duplicates.duplicates(), duplicates);
        }
        var issueBody = renderIssueBody(lesson);
        var promotions = new ArrayList<>(frontMatter.promotions());
        promotions.add(new Promotion(destination.kind(), destination.ref(), now));
        var next = lesson.frontMatter().toBuilder().promotions(List.copyOf(promotions)).build();
        var released = new Lesson(next, lesson.body());
        transaction.replace(LessonStore.storePath(lessonId), LessonCodec.encode(released));
        return new Released(lessonId, released, issueBody, duplicates);
    }

    /**
     * Renders the issue body of an {@code upstream} lesson from the stored record only: the component, the producing
     * plan id of its creation revision's plan source, the recorded {@code tool_version} and the Markdown body
     * verbatim.
     *
     * @param lesson the stored lesson
     * @return the rendered issue body
     */
    public static String renderIssueBody(Lesson lesson) {
        Objects.requireNonNull(lesson, LESSON);
        var frontMatter = lesson.frontMatter();
        var creationSources = frontMatter.revisions().getFirst().sources();
        var planId = creationSources.stream()
                .filter(source -> source.kind() == Source.Kind.PLAN)
                .map(Source::ref)
                .findFirst()
                .orElse(UNKNOWN_PLAN);
        return "Component: " + frontMatter.component() + "\nPlan: " + planId + "\nTool version: "
                + frontMatter.toolVersion() + "\n\n" + lesson.body();
    }

    /**
     * Normalises a duplicate-key value: Unicode NFC, case-folded to lower case, every whitespace run collapsed to one
     * space and the ends stripped.
     *
     * @param value the rule or title to normalise
     * @return the normalised key value
     */
    static String normalise(String value) {
        var folded = Normalizer.normalize(Objects.requireNonNull(value, "value"), Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT);
        return WHITESPACE.matcher(folded).replaceAll(" ").strip();
    }

    private static DuplicateCheck duplicates(ScopeTransaction transaction, LessonStore store, LessonId lessonId,
            LessonFrontMatter frontMatter) {
        var arch = frontMatter.category() == Category.ARCH_CONSTRAINT;
        var key = normalise(arch ? frontMatter.rule() : frontMatter.title());
        var compared = new ArrayList<LessonId>();
        var matching = new ArrayList<LessonId>();
        for (var resolution : store.list()) {
            var found = comparable(transaction, store, lessonId, frontMatter, resolution);
            if (found.isPresent()) {
                var other = found.get().lesson().frontMatter();
                compared.add(found.get().lessonId());
                if (normalise(arch ? other.rule() : other.title()).equals(key)) {
                    matching.add(found.get().lessonId());
                }
            }
        }
        return DuplicateCheck.builder()
                .verdict(matching.isEmpty() ? DuplicateVerdict.NO_DUPLICATE : DuplicateVerdict.DUPLICATE)
                .comparedCount(compared.size())
                .comparedIds(List.copyOf(compared))
                .duplicates(List.copyOf(matching))
                .build();
    }

    private static Optional<LessonResolution.Found> comparable(ScopeTransaction transaction, LessonStore store,
            LessonId lessonId, LessonFrontMatter frontMatter, LessonResolution resolution) {
        if (!(resolution instanceof LessonResolution.Found listed) || listed.lessonId().equals(lessonId)) {
            return Optional.empty();
        }
        var locked = store.get(transaction, listed.lessonId());
        if (!(locked instanceof LessonResolution.Found found)) {
            return Optional.empty();
        }
        var other = found.lesson().frontMatter();
        var arch = frontMatter.category() == Category.ARCH_CONSTRAINT;
        if (other.status() == Status.RETIRED || !other.component().equals(frontMatter.component())
                || (other.category() == Category.ARCH_CONSTRAINT) != arch) {
            return Optional.empty();
        }
        return Optional.of(found);
    }

    /**
     * The outcome of a release.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Released, AlreadyPromoted, Refused {

        /** @return the lesson the release was about */
        LessonId lessonId();
    }

    /**
     * The lesson was released: the issue body is rendered, the promotion entry appended and the lesson stays
     * {@code upstream_pending}.
     *
     * @param lessonId   the lesson the release was about
     * @param lesson     the lesson as it is recorded after the release
     * @param issueBody  the rendered issue body
     * @param duplicates the duplicate check with the compared population
     * @since 0.1
     */
    @Builder
    public record Released(LessonId lessonId, Lesson lesson, String issueBody, DuplicateCheck duplicates)
            implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Released {
            Objects.requireNonNull(lessonId, LESSON_ID);
            Objects.requireNonNull(lesson, LESSON);
            Objects.requireNonNull(issueBody, "issueBody");
            Objects.requireNonNull(duplicates, "duplicates");
        }
    }

    /**
     * The lesson's {@code promotions[]} already names the destination, so it is not routed again.
     *
     * @param lessonId the lesson the release was about
     * @param lesson   the recorded lesson
     * @since 0.1
     */
    public record AlreadyPromoted(LessonId lessonId, Lesson lesson) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public AlreadyPromoted {
            Objects.requireNonNull(lessonId, LESSON_ID);
            Objects.requireNonNull(lesson, LESSON);
        }
    }

    /**
     * The release was refused and the lesson was not changed.
     *
     * @param lessonId   the lesson the release was about
     * @param refusal    why the release was refused
     * @param detail     the human-readable statement of the refusal
     * @param duplicates the duplicate check when the refusal is {@link Refusal#DUPLICATE}; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Refused(LessonId lessonId, Refusal refusal, String detail, @Nullable DuplicateCheck duplicates)
            implements Outcome {

        /** @throws NullPointerException if a required component is {@code null} */
        public Refused {
            Objects.requireNonNull(lessonId, LESSON_ID);
            Objects.requireNonNull(refusal, "refusal");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Why a release was refused, with the wire name a representation reports.
     *
     * @since 0.1
     */
    public enum Refusal {
        /** The lesson is {@code local}, not {@code upstream}. */
        AUDIENCE_MISMATCH("audience_mismatch"),
        /** Another lesson shares the component and the normalised rule or title. */
        DUPLICATE("duplicate"),
        /** The lesson does not resolve found or is retired. */
        UNAVAILABLE("unavailable");

        private final String wireName;

        Refusal(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the refusal in a representation */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The duplicate check of a release, carrying the compared population count and ids.
     *
     * @param verdict       whether a duplicate was found
     * @param comparedCount the number of lessons compared
     * @param comparedIds   the ids of the compared lessons
     * @param duplicates    the ids of the matching lessons
     * @since 0.1
     */
    @Builder
    public record DuplicateCheck(DuplicateVerdict verdict, int comparedCount, List<LessonId> comparedIds,
    List<LessonId> duplicates) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the count disagrees with the compared ids
         */
        public DuplicateCheck {
            Objects.requireNonNull(verdict, "verdict");
            comparedIds = List.copyOf(Objects.requireNonNull(comparedIds, "comparedIds"));
            duplicates = List.copyOf(Objects.requireNonNull(duplicates, "duplicates"));
            if (comparedCount != comparedIds.size()) {
                throw new IllegalArgumentException(
                        "The compared count %d does not match the %d compared ids".formatted(comparedCount,
                                comparedIds.size()));
            }
        }
    }

    /**
     * The verdict of a duplicate check, the closed values of the specification.
     *
     * @since 0.1
     */
    public enum DuplicateVerdict {
        /** No other lesson shares the component and the normalised rule or title. */
        NO_DUPLICATE("no_duplicate"),
        /** Another lesson shares the component and the normalised rule or title. */
        DUPLICATE("duplicate");

        private final String wireName;

        DuplicateVerdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the verdict in a representation */
        public String wireName() {
            return wireName;
        }
    }
}
