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

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Remedy;
import de.planmarshall.core.store.LessonFrontMatter.Source;

/**
 * The creating transition {@code submit:lesson} of a lesson (Store Schemas § Lesson Record; Phase Workflows § Lesson
 * Creation &amp; Body; PM-WF-31, PM-IMPL-2): the single writer that creates a lesson.
 * <p>
 * The submission validates the submitted members, derives the audience with {@link LessonAudiences} from the
 * catalogue the runtime gives it, stamps the runtime's release version, records the sources the creating transition
 * resolved — the plan and the findings, jobs, landings or other references it names — and sets
 * {@code derived_from_untrusted} where the writing task was given untrusted text or the plan counts as having read
 * third-party content. It writes revision 1 through the package-private {@link LessonStore#create} in the transaction
 * that draws the id, so the id allocation and the lesson file are one transaction of the lesson scope.
 * <p>
 * No submitted member chooses a store, a route, the tool version or the audience. A violation is returned as a
 * {@link Refused} value without adding a target or writing a file.
 *
 * @since 0.1
 */
public final class LessonSubmission {

    /** The longest body the creating transition admits, in Unicode code points. */
    public static final int MAX_BODY_LENGTH = 16384;

    private final LessonStore store;
    private final Set<String> shippedComponents;
    private final String toolVersion;

    /**
     * @param store                   the lesson store the transition writes
     * @param shippedComponents       the identifiers of the components the distribution ships
     * @param toolVersion             the release version of the runtime that stamps the lesson
     * @throws IllegalArgumentException if the release version is blank
     */
    public LessonSubmission(LessonStore store, Set<String> shippedComponents, String toolVersion) {
        this.store = Objects.requireNonNull(store, "store");
        this.shippedComponents = Set.copyOf(Objects.requireNonNull(shippedComponents, "shippedComponents"));
        Objects.requireNonNull(toolVersion, "toolVersion");
        if (toolVersion.isBlank()) {
            throw new IllegalArgumentException("The release version of the runtime must not be blank");
        }
        this.toolVersion = toolVersion;
    }

    /**
     * Submits one lesson to the store: validates the submitted members, derives the audience and the untrusted mark,
     * stamps the runtime version, allocates the id and creates the lesson as a create target of the transaction.
     *
     * <p>
     * An {@code arch-constraint} add goes through {@link ArchConstraintRecurrence#add}: that entry calls
     * {@link #validate} before it reinforces an active lesson or delegates the creation here.
     *
     * @param transaction the open transaction of the lesson store, which holds the lesson store lock
     * @param submitted   the members the task submitted
     * @param facts       the facts the creating transition resolved
     * @param clock       the clock of the id, {@code created_at} and the first revision
     * @return the created lesson, or the refusal without a write
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public Outcome submit(ScopeTransaction transaction, Submission submitted, CreatingTransition facts, Clock clock) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(submitted, "submitted");
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(clock, "clock");
        var refusal = validate(submitted, facts);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var category = submitted.category();
        var rule = submitted.rule();
        var audience = LessonAudiences.classify(submitted.component(), shippedComponents);
        var sources = new ArrayList<Source>(facts.references().size() + 1);
        sources.add(new Source(Source.Kind.PLAN, facts.planId(), null));
        sources.addAll(facts.references());
        var now = clock.instant();
        var creationClock = Clock.fixed(now, ZoneOffset.UTC);
        var lessonId = store.allocate(transaction, creationClock);
        var newLesson = LessonStore.NewLesson.builder()
                .title(submitted.title())
                .component(submitted.component())
                .category(category)
                .bundle(null)
                .rule(category == Category.ARCH_CONSTRAINT ? rule : null)
                .remedy(submitted.remedy())
                .provenance(submitted.provenance())
                .audience(audience)
                .derivedFromUntrusted(facts.writingTaskGivenUntrustedText()
                        || facts.planReadThirdPartyContent())
                .toolVersion(toolVersion)
                .sources(List.copyOf(sources))
                .body(submitted.body())
                .build();
        var lesson = store.create(transaction, lessonId, newLesson, creationClock);
        return new Created(lessonId, lesson);
    }

    /**
     * Validates the submitted members and the transition facts, returning the refusal without a write where one
     * applies. The creating transition and {@link ArchConstraintRecurrence#add} share it, so an add that reinforces an
     * existing lesson refuses an invalid submission with the same rule as one that creates a lesson.
     *
     * @param submitted the members the task submitted
     * @param facts     the facts the creating transition resolved
     * @return the refusal, or empty when the submission is valid
     */
    Optional<Refused> validate(Submission submitted, CreatingTransition facts) {
        Objects.requireNonNull(submitted, "submitted");
        Objects.requireNonNull(facts, "facts");
        var memberRefusal = validateMembers(submitted);
        if (memberRefusal.isPresent()) {
            return memberRefusal;
        }
        return validateFacts(facts);
    }

    private static Optional<Refused> validateMembers(Submission submitted) {
        var titleRefusal = validateTitle(submitted.title());
        if (titleRefusal.isPresent()) {
            return titleRefusal;
        }
        var componentRefusal = validateComponent(submitted.component());
        if (componentRefusal.isPresent()) {
            return componentRefusal;
        }
        var ruleRefusal = validateRule(submitted);
        if (ruleRefusal.isPresent()) {
            return ruleRefusal;
        }
        return validateBody(submitted.body());
    }

    private static Optional<Refused> validateTitle(String title) {
        return title.isBlank()
                ? Optional.of(refused(Refusal.BLANK_TITLE, "A lesson title must not be blank"))
                : Optional.empty();
    }

    private static Optional<Refused> validateComponent(String component) {
        return component.isBlank()
                ? Optional.of(refused(Refusal.BLANK_COMPONENT, "A lesson component must not be blank"))
                : Optional.empty();
    }

    private static Optional<Refused> validateRule(Submission submitted) {
        var category = submitted.category();
        var rule = submitted.rule();
        if (category == Category.ARCH_CONSTRAINT) {
            return rule == null || rule.isBlank()
                    ? Optional.of(refused(Refusal.MISSING_RULE, "An arch-constraint lesson requires a rule"))
                    : Optional.empty();
        }
        return rule != null
                ? Optional.of(refused(Refusal.RULE_ON_NON_ARCH_CATEGORY,
                "A rule belongs to the category 'arch-constraint', not to '" + category.wireName() + "'"))
                : Optional.empty();
    }

    private static Optional<Refused> validateBody(String body) {
        if (body.isBlank()) {
            return Optional.of(refused(Refusal.BLANK_BODY, "A lesson body must not be blank"));
        }
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(body)) {
            return Optional.of(refused(Refusal.UNENCODABLE_BODY, "A lesson body must be UTF-8 encodable"));
        }
        return body.codePointCount(0, body.length()) > MAX_BODY_LENGTH
                ? Optional.of(refused(Refusal.BODY_OVER_BOUND,
                "A lesson body is at most %d characters".formatted(MAX_BODY_LENGTH)))
                : Optional.empty();
    }

    private static Optional<Refused> validateFacts(CreatingTransition facts) {
        var planRefusal = validatePlan(facts.planId());
        if (planRefusal.isPresent()) {
            return planRefusal;
        }
        for (var reference : facts.references()) {
            var referenceRefusal = validateReference(reference);
            if (referenceRefusal.isPresent()) {
                return referenceRefusal;
            }
        }
        return Optional.empty();
    }

    private static Optional<Refused> validatePlan(String planId) {
        if (planId.isBlank()) {
            return Optional.of(refused(Refusal.MISSING_PLAN, "The creating transition requires a plan"));
        }
        return isPathLike(planId)
                ? Optional.of(refused(Refusal.CALLER_PATH_AS_SOURCE,
                "The plan reference is an identifier, not a caller path: " + planId))
                : Optional.empty();
    }

    private static Optional<Refused> validateReference(Source reference) {
        if (isPathLike(reference.ref())) {
            return Optional.of(refused(Refusal.CALLER_PATH_AS_SOURCE,
                    "A source reference is an identifier, not a caller path: " + reference.ref()));
        }
        return reference.kind() == Source.Kind.LESSON && LessonId.parse(reference.ref()).isEmpty()
                ? Optional.of(refused(Refusal.INVALID_LESSON_REFERENCE,
                "A lesson source names a lesson id: " + reference.ref()))
                : Optional.empty();
    }

    private static Refused refused(Refusal refusal, String detail) {
        return new Refused(refusal, detail);
    }

    private static boolean isPathLike(String reference) {
        return reference.indexOf('/') >= 0 || reference.indexOf('\\') >= 0 || reference.startsWith("~")
                || ".".equals(reference) || "..".equals(reference);
    }

    /**
     * The members a task submits for a lesson (Phase Workflows § Lesson Creation &amp; Body): the title, component,
     * category, the rule of an {@code arch-constraint} lesson, the remedy with its kind, the provenance and the body.
     *
     * @param title      the title, the lesson's short name
     * @param component  the component the lesson is about
     * @param category   the kind of the lesson
     * @param rule       the recurrence key of an {@code arch-constraint} lesson; {@code null} otherwise
     * @param remedy     what would have prevented the mistake, with its kind
     * @param provenance what the lesson derives from
     * @param body       the Markdown body, 1 to 16384 Unicode code points
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Submission(String title, String component, Category category, @Nullable String rule, Remedy remedy,
    Provenance provenance, String body) {

        /** @throws NullPointerException if a member the schema requires is {@code null} */
        public Submission {
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(component, "component");
            Objects.requireNonNull(category, "category");
            Objects.requireNonNull(remedy, "remedy");
            Objects.requireNonNull(provenance, "provenance");
            Objects.requireNonNull(body, "body");
        }
    }

    /**
     * The facts the creating transition resolved: the plan the lesson is produced in, the references the server
     * resolved for the lesson's sources as identifiers, and the two facts that mark a lesson derived from untrusted
     * text. A path-like reference is refused as a caller path; a store path of a file is never a submit reference.
     *
     * @param planId                      the plan the creating transition runs in, written as the plan source
     * @param references                  the other sources the server resolved, never a caller path
     * @param writingTaskGivenUntrustedText whether the writing task's facts delivered text marked untrusted
     * @param planReadThirdPartyContent   whether the plan counts as having read third-party content
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record CreatingTransition(String planId, List<Source> references,
    boolean writingTaskGivenUntrustedText, boolean planReadThirdPartyContent) {

        /** @throws NullPointerException if the plan id or the reference list is {@code null} */
        public CreatingTransition {
            Objects.requireNonNull(planId, "planId");
            references = List.copyOf(Objects.requireNonNull(references, "references"));
        }
    }

    /**
     * The outcome of a submission: the created lesson, or a refusal returned as a value without a write.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Created, Refused {
    }

    /**
     * The lesson was created as revision 1.
     *
     * @param lessonId the id the store allocated
     * @param lesson   the lesson as it is written
     * @since 0.1
     */
    public record Created(LessonId lessonId, Lesson lesson) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Created {
            Objects.requireNonNull(lessonId, "lessonId");
            Objects.requireNonNull(lesson, "lesson");
        }
    }

    /**
     * The submission was refused without adding a target or writing a file.
     *
     * @param refusal why the submission was refused
     * @param detail  the human-readable statement of the refusal
     * @since 0.1
     */
    public record Refused(Refusal refusal, String detail) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Why a submission was refused, with the wire name a representation reports.
     *
     * @since 0.1
     */
    public enum Refusal {
        /** The title is blank. */
        BLANK_TITLE("blank_title"),
        /** The component is blank. */
        BLANK_COMPONENT("blank_component"),
        /** An {@code arch-constraint} lesson carries no rule. */
        MISSING_RULE("missing_rule"),
        /** A category other than {@code arch-constraint} carries a rule. */
        RULE_ON_NON_ARCH_CATEGORY("rule_on_non_arch_category"),
        /** The body is blank. */
        BLANK_BODY("blank_body"),
        /** The body cannot be encoded as UTF-8, for example an unpaired surrogate. */
        UNENCODABLE_BODY("unencodable_body"),
        /** The body is longer than {@link LessonSubmission#MAX_BODY_LENGTH} code points. */
        BODY_OVER_BOUND("body_over_bound"),
        /** The creating transition names no plan. */
        MISSING_PLAN("missing_plan"),
        /** A source reference is a caller path instead of an identifier the server resolved. */
        CALLER_PATH_AS_SOURCE("caller_path_as_source"),
        /** A lesson source reference names no lesson id. */
        INVALID_LESSON_REFERENCE("invalid_lesson_reference");

        private final String wireName;

        Refusal(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the refusal in a representation */
        public String wireName() {
            return wireName;
        }
    }
}
