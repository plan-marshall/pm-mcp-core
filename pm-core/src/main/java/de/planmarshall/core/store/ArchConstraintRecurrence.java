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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Retired.LessonState;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonMaintenance.DuplicateKey;

/**
 * The recurrence of an {@code arch-constraint} lesson and its quiet-window retirement (Store Schemas § Lesson Record,
 * arch-constraint Recurrence; PM-ARCH-2): an add whose {@code component} and normalised {@code rule} are both those of
 * an active or {@code upstream_pending} {@code arch-constraint} lesson, compared by the duplicate key of
 * {@link LessonMaintenance#duplicateKey}, reinforces it — increments {@code recurrence_count}, refreshes {@code last_seen} and
 * keeps {@code derived_from_untrusted} true when the add carries an untrusted fact — instead of allocating a new
 * lesson; a retired lesson is never reinforced. Every other add is created through
 * {@link LessonSubmission}. The submission's validation runs before a reinforcement acts. The transaction's staged
 * targets are read before the committed listing, so two matching adds in one transaction reinforce the staged lesson
 * rather than creating a second, and a committed record whose path is a staged target is skipped — a lesson staged
 * retired is not read again as active — while the stopped journal of the scope is recovered first. The references of a
 * reinforcing add are not recorded — the stored body and its {@code sources[]} stay — so a lesson cited only among
 * them does not enter the persisted derivation; only the add's two untrusted facts extend the mark.
 * <p>
 * The quiet-window retirement is the operator's sweep act, never the automatic sweep: {@link #quietCandidates} lists
 * the active {@code arch-constraint} lessons whose {@code last_seen} lies before the window with their evidence, and
 * {@link #applyQuietRetirement} retires exactly that evidence with the verdict {@code obsolete}, leaving a claimed
 * lesson alone and reporting its state. The sweep run surface calls these functions through a port; this class builds
 * no sweep surface.
 *
 * @since 0.1
 */
@UtilityClass
public class ArchConstraintRecurrence {

    /**
     * Adds a lesson: when the submission is an {@code arch-constraint} lesson whose component and rule are those of an
     * active or {@code upstream_pending} {@code arch-constraint} lesson, that lesson is reinforced; the same rule for
     * another component is another lesson; a retired lesson is never
     * reinforced and the submission creates the lesson instead.
     *
     * @param transaction the open transaction of the lesson store, which holds the lesson store lock
     * @param store       the lesson store
     * @param submission  the creating transition of {@link LessonSubmission}
     * @param submitted   the members the task submitted
     * @param facts       the facts the creating transition resolved
     * @param clock       the clock of the id, the creation or the reinforcement's last-seen date
     * @return the reinforced or created lesson, or the refusal of the submission
     */
    public static AddOutcome add(ScopeTransaction transaction, LessonStore store, LessonSubmission submission,
            LessonSubmission.Submission submitted, LessonSubmission.CreatingTransition facts, Clock clock) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(submission, "submission");
        Objects.requireNonNull(submitted, "submitted");
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(clock, "clock");
        var refusal = submission.validate(submitted, facts);
        if (refusal.isPresent()) {
            return new Refused(refusal.get().refusal(), refusal.get().detail());
        }
        if (submitted.category() == Category.ARCH_CONSTRAINT && submitted.rule() != null
                && !submitted.rule().isBlank()) {
            var untrusted = facts.writingTaskGivenUntrustedText() || facts.planReadThirdPartyContent();
            var reinforced = reinforceMatching(transaction, store,
                    DuplicateKey.ofRule(submitted.component(), submitted.rule()), untrusted, clock.instant());
            if (reinforced.isPresent()) {
                return reinforced.get();
            }
        }
        var outcome = submission.submit(transaction, submitted, facts, clock);
        return switch (outcome) {
            case LessonSubmission.Created created -> new Created(created.lessonId(), created.lesson());
            case LessonSubmission.Refused refused -> new Refused(refused.refusal(), refused.detail());
        };
    }

    /**
     * Lists the quiet-window candidates of the operator's sweep: every active {@code arch-constraint} lesson resolved
     * found with a verified digest whose {@code last_seen} lies before the window, that is older than the given number
     * of days. A lesson whose {@code last_seen} is exactly the boundary date is inside the window and survives; a
     * claimed lesson is listed as a candidate so that the apply can report its state.
     *
     * @param store     the lesson store
     * @param quietDays the quiet window in days, {@code retention.arch_constraint_quiet_days}
     * @param today     the UTC date of the sweep
     * @return the candidates with their evidence
     * @throws IllegalArgumentException if the quiet window is negative
     */
    public static Candidates quietCandidates(LessonStore store, int quietDays, LocalDate today) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(today, "today");
        if (quietDays < 0) {
            throw new IllegalArgumentException("The quiet window is 0 days or more: " + quietDays);
        }
        var cutoff = today.minusDays(quietDays);
        var candidates = new ArrayList<Candidate>();
        for (var resolution : store.list()) {
            if (!(resolution instanceof LessonResolution.Found found)
                    || found.integrity() != StoreIntegrity.VERIFIED) {
                continue;
            }
            var frontMatter = found.lesson().frontMatter();
            if (frontMatter.status() != Status.ACTIVE || frontMatter.category() != Category.ARCH_CONSTRAINT
                    || frontMatter.lastSeen() == null || !frontMatter.lastSeen().isBefore(cutoff)) {
                continue;
            }
            candidates.add(new Candidate(found.lessonId(), frontMatter.lastSeen(),
                    ChronoUnit.DAYS.between(frontMatter.lastSeen(), today)));
        }
        return new Candidates(quietDays, today, List.copyOf(candidates));
    }

    /**
     * Applies the quiet-window retirement over the evidence the candidate listing produced: each candidate whose
     * recorded front matter still carries the evidence is retired with the verdict {@code obsolete}; a claimed lesson
     * is left alone and reported as refused with its state; a candidate whose evidence changed is skipped.
     *
     * @param transaction the open transaction of the lesson store, which holds the lesson store lock
     * @param store       the lesson store
     * @param evidence    the candidates with their evidence from {@link #quietCandidates}
     * @param by          the step id, plan id or operator principal that retires the lessons
     * @param now         the instant of the retirements
     * @return what the apply retired, refused and skipped
     */
    public static Report applyQuietRetirement(ScopeTransaction transaction, LessonStore store, Candidates evidence,
            String by, Instant now) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(evidence, "evidence");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(by, "by");
        if (by.isBlank()) {
            throw new IllegalArgumentException("The retiring principal must not be blank");
        }
        var retired = new ArrayList<Retired>();
        var refused = new ArrayList<RefusedLesson>();
        var skipped = new ArrayList<SkippedLesson>();
        for (var candidate : evidence.candidates()) {
            var resolution = store.get(transaction, candidate.lessonId());
            if (!(resolution instanceof LessonResolution.Found found)) {
                skipped.add(new SkippedLesson(candidate.lessonId(),
                        "the lesson resolves " + resolution.state().wireName()));
                continue;
            }
            var frontMatter = found.lesson().frontMatter();
            if (frontMatter.status() != Status.ACTIVE || frontMatter.category() != Category.ARCH_CONSTRAINT
                    || frontMatter.lastSeen() == null || !frontMatter.lastSeen().equals(candidate.lastSeen())) {
                skipped.add(new SkippedLesson(candidate.lessonId(), "the recorded evidence differs"));
                continue;
            }
            if (frontMatter.claim() != null) {
                refused.add(new RefusedLesson(candidate.lessonId(), LessonResolution.Refusal.CLAIMED,
                        frontMatter.claim().planId()));
                continue;
            }
            var retirement = LessonFrontMatter.Retired.builder()
                    .at(now)
                    .by(by)
                    .verdict(Verdict.OBSOLETE)
                    .reason("quiet arch-constraint lesson: last seen %s, older than the %d-day window"
                            .formatted(candidate.lastSeen(), evidence.quietDays()))
                    .lessonState(LessonState.FOUND)
                    .build();
            switch (store.retire(transaction, candidate.lessonId(), retirement)) {
                case LessonResolution.Retired outcome -> retired.add(new Retired(candidate.lessonId(), outcome.lesson()));
                case LessonResolution.Unavailable outcome -> refused.add(new RefusedLesson(candidate.lessonId(),
                        outcome.refusal(), outcome.claimingPlan()));
                case LessonResolution.Claimed _, LessonResolution.Released _, LessonResolution.Revised _ ->
                    skipped.add(new SkippedLesson(candidate.lessonId(), "the retirement did not act"));
            }
        }
        return new Report(List.copyOf(retired), List.copyOf(refused), List.copyOf(skipped));
    }

    private static Optional<Reinforced> reinforceMatching(ScopeTransaction transaction, LessonStore store,
            DuplicateKey target, boolean derivedFromUntrusted, Instant now) {
        store.recover(transaction);
        var stagedPaths = transaction.targetPaths();
        for (var path : stagedPaths) {
            var staged = stagedReinforcement(transaction, path, target, derivedFromUntrusted, now);
            if (staged.isPresent()) {
                return staged;
            }
        }
        for (var resolution : store.list()) {
            if (resolution instanceof LessonResolution.Found listed
                    && stagedPaths.contains(LessonStore.storePath(listed.lessonId()))) {
                continue;
            }
            var committed = committedReinforcement(transaction, store, resolution, target, derivedFromUntrusted, now);
            if (committed.isPresent()) {
                return committed;
            }
        }
        return Optional.empty();
    }

    private static Optional<Reinforced> stagedReinforcement(ScopeTransaction transaction, String path,
            DuplicateKey target,
            boolean derivedFromUntrusted, Instant now) {
        var lessonId = LessonId.fromFileName(path);
        if (lessonId.isEmpty()) {
            return Optional.empty();
        }
        var content = transaction.targetContent(path);
        if (content.isEmpty() || !(LessonCodec.decode(content.get()) instanceof LessonCodec.Readable readable)) {
            return Optional.empty();
        }
        var frontMatter = readable.lesson().frontMatter();
        if (!matches(frontMatter, target)) {
            return Optional.empty();
        }
        var reinforced = reinforceLesson(frontMatter, readable.lesson().body(), derivedFromUntrusted, now);
        transaction.replaceTargetContent(path, LessonCodec.encode(reinforced));
        return Optional.of(new Reinforced(lessonId.get(), reinforced));
    }

    private static Optional<Reinforced> committedReinforcement(ScopeTransaction transaction, LessonStore store,
            LessonResolution resolution, DuplicateKey target, boolean derivedFromUntrusted, Instant now) {
        if (!(resolution instanceof LessonResolution.Found listed)) {
            return Optional.empty();
        }
        var locked = store.get(transaction, listed.lessonId());
        if (!(locked instanceof LessonResolution.Found found)) {
            return Optional.empty();
        }
        var frontMatter = found.lesson().frontMatter();
        if (!matches(frontMatter, target)) {
            return Optional.empty();
        }
        var reinforced = reinforceLesson(frontMatter, found.lesson().body(), derivedFromUntrusted, now);
        transaction.replace(LessonStore.storePath(found.lessonId()), LessonCodec.encode(reinforced));
        return Optional.of(new Reinforced(found.lessonId(), reinforced));
    }

    /**
     * Whether a finding reinforces the lesson: the lesson is live, an {@code arch-constraint} lesson, and has the
     * duplicate key of the finding, that is the same component and the same normalised rule. The key is the one the
     * duplicate check of the upstream release compares ({@link LessonMaintenance#duplicateKey}).
     */
    private static boolean matches(LessonFrontMatter frontMatter, DuplicateKey target) {
        return (frontMatter.status() == Status.ACTIVE || frontMatter.status() == Status.UPSTREAM_PENDING)
                && frontMatter.category() == Category.ARCH_CONSTRAINT
                && frontMatter.rule() != null && LessonMaintenance.duplicateKey(frontMatter).equals(target);
    }

    private static Lesson reinforceLesson(LessonFrontMatter frontMatter, String body, boolean derivedFromUntrusted,
            Instant now) {
        var previous = frontMatter.recurrenceCount();
        var next = frontMatter.toBuilder()
                .recurrenceCount(previous == null ? LessonFrontMatter.MIN_RECURRENCE_COUNT : previous + 1)
                .lastSeen(LocalDate.ofInstant(now, ZoneOffset.UTC))
                .derivedFromUntrusted(frontMatter.derivedFromUntrusted() || derivedFromUntrusted)
                .build();
        return new Lesson(next, body);
    }

    /**
     * The outcome of an add: the reinforced or created lesson, or the refusal the submission returned.
     *
     * @since 0.1
     */
    public sealed interface AddOutcome permits Reinforced, Created, Refused {
    }

    /**
     * The add reinforced an {@code active} or {@code upstream_pending} {@code arch-constraint} lesson.
     *
     * @param lessonId the reinforced lesson
     * @param lesson   the lesson as it is recorded after the reinforcement
     * @since 0.1
     */
    public record Reinforced(LessonId lessonId, Lesson lesson) implements AddOutcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Reinforced {
            Objects.requireNonNull(lessonId, "lessonId");
            Objects.requireNonNull(lesson, "lesson");
        }
    }

    /**
     * The add created a new lesson through the submission.
     *
     * @param lessonId the id the store allocated
     * @param lesson   the lesson as it is written
     * @since 0.1
     */
    public record Created(LessonId lessonId, Lesson lesson) implements AddOutcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Created {
            Objects.requireNonNull(lessonId, "lessonId");
            Objects.requireNonNull(lesson, "lesson");
        }
    }

    /**
     * The add was refused by the submission without a write.
     *
     * @param refusal why the submission was refused
     * @param detail  the human-readable statement of the refusal
     * @since 0.1
     */
    public record Refused(LessonSubmission.Refusal refusal, String detail) implements AddOutcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * One quiet-window candidate with its evidence: the lesson, its recorded {@code last_seen} and its age in days.
     *
     * @param lessonId  the candidate lesson
     * @param lastSeen  the recorded last-seen UTC date
     * @param ageDays   the age of the last-seen date in days
     * @since 0.1
     */
    public record Candidate(LessonId lessonId, LocalDate lastSeen, long ageDays) {

        /** @throws NullPointerException if a component is {@code null} */
        public Candidate {
            Objects.requireNonNull(lessonId, "lessonId");
            Objects.requireNonNull(lastSeen, "lastSeen");
        }
    }

    /**
     * The quiet-window candidates of a sweep with the window and the sweep day they were decided on.
     *
     * @param quietDays  the quiet window in days
     * @param today      the UTC date of the sweep
     * @param candidates the candidates in the order of the lesson ids
     * @since 0.1
     */
    public record Candidates(int quietDays, LocalDate today, List<Candidate> candidates) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the quiet window is negative
         */
        public Candidates {
            if (quietDays < 0) {
                throw new IllegalArgumentException("The quiet window is 0 days or more: " + quietDays);
            }
            Objects.requireNonNull(today, "today");
            candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
        }
    }

    /**
     * What the apply of the quiet-window retirement did, per candidate.
     *
     * @param retired the candidates retired with {@code obsolete}
     * @param refused the candidates refused with their state
     * @param skipped the candidates whose evidence no longer matched
     * @since 0.1
     */
    public record Report(List<Retired> retired, List<RefusedLesson> refused, List<SkippedLesson> skipped) {

        /** @throws NullPointerException if a component is {@code null} */
        public Report {
            retired = List.copyOf(Objects.requireNonNull(retired, "retired"));
            refused = List.copyOf(Objects.requireNonNull(refused, "refused"));
            skipped = List.copyOf(Objects.requireNonNull(skipped, "skipped"));
        }
    }

    /**
     * A lesson the apply retired with the verdict {@code obsolete}.
     *
     * @param lessonId the retired lesson
     * @param lesson   the lesson as it is recorded after the retirement
     * @since 0.1
     */
    public record Retired(LessonId lessonId, Lesson lesson) {

        /** @throws NullPointerException if a component is {@code null} */
        public Retired {
            Objects.requireNonNull(lessonId, "lessonId");
            Objects.requireNonNull(lesson, "lesson");
        }
    }

    /**
     * A candidate whose retirement was refused with its state.
     *
     * @param lessonId     the refused lesson
     * @param refusal      why the retirement did not act
     * @param claimingPlan the claiming plan for the refusal {@code claimed}; {@code null} otherwise
     * @since 0.1
     */
    public record RefusedLesson(LessonId lessonId, LessonResolution.Refusal refusal,
    @Nullable String claimingPlan) {

        /** @throws NullPointerException if a required component is {@code null} */
        public RefusedLesson {
            Objects.requireNonNull(lessonId, "lessonId");
            Objects.requireNonNull(refusal, "refusal");
            if ((refusal == LessonResolution.Refusal.CLAIMED) != (claimingPlan != null)) {
                throw new IllegalArgumentException(
                        "A claiming plan is named exactly for the refusal 'claimed'");
            }
        }
    }

    /**
     * A candidate whose recorded evidence changed before the apply, so no retirement was attempted.
     *
     * @param lessonId the skipped lesson
     * @param reason   why the candidate was skipped
     * @since 0.1
     */
    public record SkippedLesson(LessonId lessonId, String reason) {

        /** @throws NullPointerException if a component is {@code null} */
        public SkippedLesson {
            Objects.requireNonNull(lessonId, "lessonId");
            Objects.requireNonNull(reason, "reason");
        }
    }
}
