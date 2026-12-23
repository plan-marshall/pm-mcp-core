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
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.MergedFrom;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Revision;
import de.planmarshall.core.store.LessonFrontMatter.Source;
import de.planmarshall.core.store.LessonFrontMatter.Status;

/**
 * The maintenance submits of a lesson (Store Schemas § Lesson Record, Lesson Maintenance; PM-WF-31): the transitions
 * only a recipe the operator starts may issue — {@code submit merge (ids, into)}, {@code submit supersede (id, by)}
 * and {@code submit retire (id, verdict)}.
 * <p>
 * Each submit is one transaction under the lesson store lock (the caller's open transaction of the lesson scope) and
 * acts on unclaimed lessons resolved {@link LessonResolution.State#FOUND}. A claimed lesson, a retired lesson and a
 * lesson whose resolution is not found are refused with the state they carry and the claiming plan where one holds
 * it; nothing is staged then. Every refusal is a value, never an exception.
 * <p>
 * {@link #merge} appends the merged lessons to {@code merged_from[]} of {@code into}, replaces its body as a new
 * revision whose sources include the merged lessons as {@code lesson} sources and retires each merged lesson with the
 * verdict {@code merged} and {@code into}. {@link #supersede} retires the lesson with the verdict {@code superseded}
 * and {@code into} naming its successor. {@link #retire} retires with the given verdict of the closed set; the
 * {@code completely_covered} verdict carries its {@code covering_clause} and {@code covering_input}.
 * <p>
 * {@link #runRouting} is the corpus routing campaign: it records one disposition per lesson ({@code routed},
 * {@code reclassified} or {@code retired}) keyed on the duplicate key, is a no-op on unchanged input and, where the
 * population differs between derivation and action, reports the added and the removed ids without adopting them.
 *
 * @since 0.1
 */
@UtilityClass
public class LessonMaintenance {

    private static final String STORE = "store";
    private static final String RECORDED = "recorded";

    /**
     * The outcome of a merge: the revised target with its retired lesson ids, or the refusal of one lesson.
     *
     * @since 0.1
     */
    public sealed interface MergeOutcome permits Merged, Refused {
    }

    /**
     * The merge took effect: {@code into} carries the new revision and the merged lessons are retired.
     *
     * @param lessonId the lesson merged into
     * @param lesson   the lesson as it is recorded after the merge
     * @param merged   the retired merged lessons in the order of the request
     * @since 0.1
     */
    public record Merged(LessonId lessonId, Lesson lesson, List<LessonResolution.Retired> merged)
            implements MergeOutcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Merged {
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(lesson, LessonResolution.LESSON);
            merged = List.copyOf(Objects.requireNonNull(merged, "merged"));
        }
    }

    /**
     * One lesson of the request was unavailable and nothing was changed.
     *
     * @param lessonId     the unavailable lesson
     * @param refusal      the state the lesson is in
     * @param claimingPlan the claiming plan for the refusal {@code claimed}; {@code null} otherwise
     * @since 0.1
     */
    public record Refused(LessonId lessonId, LessonResolution.Refusal refusal,
    @Nullable String claimingPlan) implements MergeOutcome {

        /** @throws NullPointerException if a required component is {@code null} */
        public Refused {
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(refusal, "refusal");
            if ((refusal == LessonResolution.Refusal.CLAIMED) != (claimingPlan != null)) {
                throw new IllegalArgumentException(
                        "A claiming plan is named exactly for the refusal 'claimed', not for '%s'"
                                .formatted(refusal.wireName()));
            }
        }
    }

    /**
     * The corpus routing dispositions of a lesson.
     *
     * @since 0.1
     */
    public enum Disposition {
        /** The lesson is routed. */
        ROUTED("routed"),
        /** The lesson is reclassified. */
        RECLASSIFIED("reclassified"),
        /** The lesson is retired through the in-file retirement. */
        RETIRED("retired");

        private final String wireName;

        Disposition(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the disposition in a representation */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The duplicate key of a lesson: its component, whether it is an {@code arch-constraint} lesson and the normalised
     * rule (for an {@code arch-constraint}) or title (for every other category).
     *
     * @param component     the component of the lesson
     * @param archConstraint whether the lesson is an {@code arch-constraint} lesson
     * @param normalised    the normalised rule or title
     * @since 0.1
     */
    public record DuplicateKey(String component, boolean archConstraint, String normalised)
            implements Comparable<DuplicateKey> {

        private static final Comparator<DuplicateKey> ORDER = Comparator.comparing(DuplicateKey::component)
                .thenComparing(DuplicateKey::archConstraint).thenComparing(DuplicateKey::normalised);

        /** @throws NullPointerException if a component is {@code null} */
        public DuplicateKey {
            Objects.requireNonNull(component, "component");
            Objects.requireNonNull(normalised, "normalised");
        }

        /**
         * The key of an {@code arch-constraint} finding that is no lesson yet: the one a lesson of that component
         * and rule has, so the recurrence of a finding and the duplicate check of a lesson compare the same value.
         *
         * @param component the component the finding names
         * @param rule      the rule the finding states, not yet normalised
         * @return the duplicate key of an {@code arch-constraint} lesson of that component and rule
         * @throws NullPointerException if an argument is {@code null}
         */
        public static DuplicateKey ofRule(String component, String rule) {
            return new DuplicateKey(component, true, UpstreamRelease.normalise(rule));
        }

        @Override
        public int compareTo(DuplicateKey other) {
            return ORDER.compare(this, other);
        }
    }

    /**
     * One derived routing target: the lesson, its duplicate key and the disposition the campaign derives for it.
     *
     * @param lessonId    the lesson
     * @param key         the duplicate key the campaign is keyed on
     * @param disposition the derived disposition
     * @since 0.1
     */
    public record RoutingTarget(LessonId lessonId, DuplicateKey key, Disposition disposition) {

        /** @throws NullPointerException if a component is {@code null} */
        public RoutingTarget {
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(disposition, "disposition");
        }
    }

    /**
     * One disposition the campaign records, keyed on the duplicate key.
     *
     * @param key         the duplicate key
     * @param lessonId    the lesson the disposition was recorded for
     * @param disposition the recorded disposition
     * @since 0.1
     */
    public record RoutingRecord(DuplicateKey key, LessonId lessonId, Disposition disposition) {

        /** @throws NullPointerException if a component is {@code null} */
        public RoutingRecord {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(disposition, "disposition");
        }
    }

    /**
     * The outcome of one routing run: the records it holds, the records it newly wrote (empty on a no-op or on a
     * population difference), the previously recorded records it no longer holds, and the delta of the population
     * between derivation and action, without adopting it.
     *
     * @param recorded       the records the run holds, sorted by the duplicate key and then the lesson id
     * @param newlyRecorded  the records this run adds or changes; empty on a no-op or a population difference
     * @param droppedRecords the previously recorded records this run no longer holds; empty on a no-op or a
     *                       population difference
     * @param added          the ids the action population has and the derived population lacks
     * @param removed        the ids the derived population has and the action population lacks
     * @since 0.1
     */
    @Builder
    public record RoutingRun(List<RoutingRecord> recorded, List<RoutingRecord> newlyRecorded,
    List<RoutingRecord> droppedRecords, List<LessonId> added, List<LessonId> removed) {

        /** @throws NullPointerException if a component is {@code null} */
        public RoutingRun {
            recorded = List.copyOf(Objects.requireNonNull(recorded, RECORDED));
            newlyRecorded = List.copyOf(Objects.requireNonNull(newlyRecorded, "newlyRecorded"));
            droppedRecords = List.copyOf(Objects.requireNonNull(droppedRecords, "droppedRecords"));
            added = List.copyOf(Objects.requireNonNull(added, "added"));
            removed = List.copyOf(Objects.requireNonNull(removed, "removed"));
        }

        /** @return whether the population differs between derivation and action */
        public boolean populationDiffers() {
            return !added.isEmpty() || !removed.isEmpty();
        }

        /** @return whether the run changed nothing */
        public boolean noOp() {
            return newlyRecorded.isEmpty() && droppedRecords.isEmpty() && !populationDiffers();
        }
    }

    /**
     * Merges lessons into another one: appends the merged lessons to {@code merged_from[]} of {@code into}, replaces
     * its body by the next revision carrying the given sources (the merged lessons added as {@code lesson} sources)
     * and retires each merged lesson with the verdict {@code merged} and {@code into}. All lessons are checked before
     * anything is staged, so a refusal changes nothing.
     *
     * @param transaction          the open transaction of the lesson store, which holds the lesson store lock
     * @param store                the lesson store
     * @param ids                  the lessons to merge
     * @param into                 the lesson that absorbs them
     * @param body                 the new body of the merged lesson, verbatim
     * @param sources              the evidence of the new body; the merged lessons are added as lesson sources
     * @param derivedFromUntrusted whether the facts of the writing task delivered untrusted text
     * @param by                   the queue task id of the lessons task, or the operator principal
     * @param now                  the instant of the merge
     * @return the merged lessons and the revised lesson, or the refusal of the first unavailable lesson
     * @throws IllegalArgumentException if the transaction belongs to another scope, the id list is empty, an id
     *                                  repeats, {@code into} is one of the ids, the body is blank, the sources are empty
     *                                  or name no lesson id, or the actor is blank
     */
    // java:S107 does not apply: the submit's request fields stay explicit inputs, one per value of the merge request.
    @SuppressWarnings("java:S107")
    public static MergeOutcome merge(ScopeTransaction transaction, LessonStore store, List<LessonId> ids,
            LessonId into, String body, List<Source> sources, boolean derivedFromUntrusted, String by, Instant now) {
        Objects.requireNonNull(store, STORE);
        store.requireOwnScope(transaction);
        Objects.requireNonNull(ids, "ids");
        Objects.requireNonNull(into, LessonResolution.LESSON_ID);
        Objects.requireNonNull(body, "body");
        var evidence = List.copyOf(Objects.requireNonNull(sources, "sources"));
        Objects.requireNonNull(now, "now");
        requireActor(by);
        validateMergeRequest(ids, into, body, evidence);
        var checkedInto = availability(store, transaction, into);
        if (checkedInto.refusal() != null) {
            return new Refused(into, checkedInto.refusal(), checkedInto.claimingPlan());
        }
        for (var id : ids) {
            var checked = availability(store, transaction, id);
            if (checked.refusal() != null) {
                return new Refused(id, checked.refusal(), checked.claimingPlan());
            }
        }
        var datedSources = new ArrayList<Source>(evidence);
        for (var id : ids) {
            if (datedSources.stream().noneMatch(source -> source.kind() == Source.Kind.LESSON
                    && id.value().equals(source.ref()))) {
                datedSources.add(new Source(Source.Kind.LESSON, id.value(), null));
            }
        }
        var newSources = List.copyOf(datedSources);
        var frontMatter = checkedInto.found().lesson().frontMatter();
        var revision = frontMatter.revision() + 1;
        var mergedFrom = new ArrayList<>(frontMatter.mergedFrom());
        for (var id : ids) {
            mergedFrom.add(new MergedFrom(id, now, by));
        }
        var next = frontMatter.toBuilder()
                .derivedFromUntrusted(frontMatter.derivedFromUntrusted() || derivedFromUntrusted
                        || store.citesUntrustedLesson(transaction, newSources)
                        || store.citesUntrustedMergedFrom(transaction, frontMatter))
                .revision(revision)
                .sources(newSources)
                .revisions(LessonStore.append(frontMatter.revisions(),
                        Revision.builder().n(revision).at(now).sources(newSources)
                                .bodySha256(StoreSnapshot.sha256(body.getBytes(StandardCharsets.UTF_8))).build()))
                .mergedFrom(List.copyOf(mergedFrom))
                .build();
        var revised = new Lesson(next, body);
        transaction.replace(LessonStore.storePath(into), LessonCodec.encode(revised));
        var retired = new ArrayList<LessonResolution.Retired>(ids.size());
        for (var id : ids) {
            var retirement = LessonFrontMatter.Retired.builder()
                    .at(now)
                    .by(by)
                    .verdict(Verdict.MERGED)
                    .into(into)
                    .reason("merged into " + into.value())
                    .coveringClause(null)
                    .coveringInput(null)
                    .lessonState(LessonFrontMatter.Retired.LessonState.FOUND)
                    .build();
            retired.add(assertRetired(store.retire(transaction, id, retirement), id));
        }
        return new Merged(into, revised, retired);
    }

    /**
     * Supersedes a lesson: retires it with the verdict {@code superseded} and {@code into} naming its successor.
     *
     * @param transaction the open transaction of the lesson store, which holds the lesson store lock
     * @param store       the lesson store
     * @param lessonId    the lesson to retire
     * @param successor   the lesson that supersedes it
     * @param reason      the reason of the retirement
     * @param by          the queue task id of the lessons task, or the operator principal
     * @param now         the instant of the supersession
     * @return the retirement, or the refusal of the state the lesson is in
     * @throws IllegalArgumentException if the transaction belongs to another scope, the successor is the lesson
     *                                  itself, or the actor is blank
     */
    public static LessonResolution.Outcome supersede(ScopeTransaction transaction, LessonStore store,
            LessonId lessonId, LessonId successor, String reason, String by, Instant now) {
        Objects.requireNonNull(store, STORE);
        store.requireOwnScope(transaction);
        Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
        Objects.requireNonNull(successor, "successor");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(now, "now");
        requireActor(by);
        if (lessonId.equals(successor)) {
            throw new IllegalArgumentException("A lesson cannot supersede itself: " + lessonId);
        }
        var checkedLesson = availability(store, transaction, lessonId);
        if (checkedLesson.refusal() != null) {
            return new LessonResolution.Unavailable(lessonId, checkedLesson.refusal(), checkedLesson.claimingPlan());
        }
        var checkedSuccessor = availability(store, transaction, successor);
        if (checkedSuccessor.refusal() != null) {
            return new LessonResolution.Unavailable(successor, checkedSuccessor.refusal(),
                    checkedSuccessor.claimingPlan());
        }
        var retirement = LessonFrontMatter.Retired.builder()
                .at(now)
                .by(by)
                .verdict(Verdict.SUPERSEDED)
                .into(successor)
                .reason(reason)
                .coveringClause(null)
                .coveringInput(null)
                .lessonState(LessonFrontMatter.Retired.LessonState.FOUND)
                .build();
        return store.retire(transaction, lessonId, retirement);
    }

    /**
     * Retires a lesson with the given verdict of the closed set: {@code completely_covered} requires its
     * {@code covering_clause} and {@code covering_input}; {@code merged} and {@code superseded} require {@code into}
     * and are issued by {@link #merge} and {@link #supersede}.
     *
     * @param transaction    the open transaction of the lesson store, which holds the lesson store lock
     * @param store          the lesson store
     * @param lessonId       the lesson to retire
     * @param verdict        the verdict of the retirement
     * @param reason         the reason of the retirement
     * @param coveringClause the clause that covers the lesson for {@code completely_covered}; {@code null} otherwise
     * @param coveringInput  the concrete input that clause's worked example resolves; {@code null} otherwise
     * @param by             the queue task id of the lessons task, or the operator principal
     * @param now            the instant of the retirement
     * @return the retirement, or the refusal of the state the lesson is in
     * @throws IllegalArgumentException if the transaction belongs to another scope, the verdict is {@code merged} or
     *                                  {@code superseded}, the actor is blank, or the verdict's required members are
     *                                  missing
     */
    // java:S107 does not apply: the submit's request fields stay explicit inputs, one per value of the retire request.
    @SuppressWarnings("java:S107")
    public static LessonResolution.Outcome retire(ScopeTransaction transaction, LessonStore store,
            LessonId lessonId, Verdict verdict, String reason, @Nullable String coveringClause,
            @Nullable String coveringInput, String by, Instant now) {
        Objects.requireNonNull(store, STORE);
        store.requireOwnScope(transaction);
        Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(now, "now");
        requireActor(by);
        if (verdict == Verdict.MERGED || verdict == Verdict.SUPERSEDED) {
            throw new IllegalArgumentException(
                    "The verdict '%s' is issued by its own submit with the lesson it names".formatted(
                            verdict.wireName()));
        }
        var retirement = LessonFrontMatter.Retired.builder()
                .at(now)
                .by(by)
                .verdict(verdict)
                .into(null)
                .reason(reason)
                .coveringClause(coveringClause)
                .coveringInput(coveringInput)
                .lessonState(LessonFrontMatter.Retired.LessonState.FOUND)
                .build();
        return store.retire(transaction, lessonId, retirement);
    }

    /**
     * The duplicate key of a lesson: the one comparison of two lessons, or of a lesson and a finding, for being the
     * same. The duplicate detection of the upstream release and the recurrence of an {@code arch-constraint} lesson
     * both compare this key and nothing else.
     *
     * @param frontMatter the front matter of the lesson
     * @return its duplicate key
     */
    public static DuplicateKey duplicateKey(LessonFrontMatter frontMatter) {
        Objects.requireNonNull(frontMatter, "frontMatter");
        var arch = frontMatter.category() == Category.ARCH_CONSTRAINT;
        var value = arch ? frontMatter.rule() : frontMatter.title();
        return new DuplicateKey(frontMatter.component(), arch, UpstreamRelease.normalise(value));
    }

    /**
     * Runs the corpus routing campaign: records one disposition per lesson identified by the duplicate key and the
     * lesson id. Where the action population differs from the derived population by lesson id, the run reports the
     * added and the removed ids and adopts nothing; otherwise it returns the records for the derived identities,
     * reports the newly recorded and dropped records, and is a no-op on unchanged input.
     *
     * @param derived  the targets the derivation produced, each keyed on its duplicate key
     * @param recorded the dispositions an earlier run recorded
     * @param action   the targets the action observes, each keyed on its duplicate key
     * @return the records held, what was newly recorded and dropped, and the delta of the population
     * @throws IllegalArgumentException if a population or the recorded dispositions name one lesson more than once
     */
    public static RoutingRun runRouting(List<RoutingTarget> derived, List<RoutingRecord> recorded,
            List<RoutingTarget> action) {
        Objects.requireNonNull(derived, "derived");
        Objects.requireNonNull(recorded, RECORDED);
        Objects.requireNonNull(action, "action");
        var derivedByIdentity = byIdentity(derived, "derived");
        byIdentity(action, "action");
        var delta = populationDelta(derived, action);
        if (delta.differs()) {
            return new RoutingRun(recorded, List.of(), List.of(), delta.added(), delta.removed());
        }
        var existing = recordedByIdentity(recorded);
        SortedMap<RoutingIdentity, RoutingRecord> output = new TreeMap<>(IDENTITY_ORDER);
        var newly = new ArrayList<RoutingRecord>();
        for (var entry : derivedByIdentity.entrySet()) {
            var target = entry.getValue();
            var wanted = new RoutingRecord(target.key(), target.lessonId(), target.disposition());
            var current = existing.get(entry.getKey());
            output.put(entry.getKey(), wanted);
            if (!wanted.equals(current)) {
                newly.add(wanted);
            }
        }
        var dropped = existing.entrySet().stream()
                .filter(entry -> !output.containsKey(entry.getKey()))
                .sorted(Map.Entry.comparingByKey(IDENTITY_ORDER))
                .map(Map.Entry::getValue)
                .toList();
        return new RoutingRun(List.copyOf(output.values()), List.copyOf(newly), dropped, List.of(), List.of());
    }

    private static PopulationDelta populationDelta(List<RoutingTarget> derived, List<RoutingTarget> action) {
        var derivedIds = idsOf(derived);
        var actionIds = idsOf(action);
        var added = action.stream().map(RoutingTarget::lessonId)
                .filter(id -> !derivedIds.contains(id)).toList();
        var removed = derived.stream().map(RoutingTarget::lessonId)
                .filter(id -> !actionIds.contains(id)).toList();
        return new PopulationDelta(List.copyOf(added), List.copyOf(removed));
    }

    private static Set<LessonId> idsOf(List<RoutingTarget> targets) {
        var ids = new HashSet<LessonId>();
        for (var target : targets) {
            ids.add(target.lessonId());
        }
        return ids;
    }

    private static void validateMergeRequest(List<LessonId> ids, LessonId into, String body, List<Source> evidence) {
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("A merge names at least one lesson");
        }
        if (ids.contains(into)) {
            throw new IllegalArgumentException("A lesson cannot be merged into itself: " + into);
        }
        if (ids.stream().distinct().count() != ids.size()) {
            throw new IllegalArgumentException("A merge names each merged lesson once");
        }
        if (body.isBlank()) {
            throw new IllegalArgumentException("A lesson body must not be blank");
        }
        if (evidence.isEmpty()) {
            throw new IllegalArgumentException("A revision carries at least one source");
        }
        LessonStore.requireLessonReferences(evidence);
    }

    private static Map<RoutingIdentity, RoutingTarget> byIdentity(List<RoutingTarget> targets, String side) {
        var map = new LinkedHashMap<RoutingIdentity, RoutingTarget>();
        var lessons = new HashSet<LessonId>();
        for (var target : Objects.requireNonNull(targets, side)) {
            Objects.requireNonNull(target, side);
            if (!lessons.add(target.lessonId())) {
                throw new IllegalArgumentException(
                        "The %s population names the lesson %s more than once".formatted(side, target.lessonId()));
            }
            map.put(new RoutingIdentity(target.key(), target.lessonId()), target);
        }
        return map;
    }

    private static Map<RoutingIdentity, RoutingRecord> recordedByIdentity(List<RoutingRecord> recorded) {
        var map = new LinkedHashMap<RoutingIdentity, RoutingRecord>();
        var lessons = new HashSet<LessonId>();
        for (var stored : recorded) {
            Objects.requireNonNull(stored, RECORDED);
            if (!lessons.add(stored.lessonId())) {
                throw new IllegalArgumentException(
                        "The recorded dispositions name the lesson %s more than once"
                                .formatted(stored.lessonId()));
            }
            map.put(new RoutingIdentity(stored.key(), stored.lessonId()), stored);
        }
        return map;
    }

    private static LessonResolution.Retired assertRetired(LessonResolution.Outcome outcome, LessonId lessonId) {
        if (outcome instanceof LessonResolution.Retired retired) {
            return retired;
        }
        var unavailable = (LessonResolution.Unavailable) outcome;
        throw new IllegalStateException("The validated lesson %s could not be retired: %s".formatted(lessonId,
                unavailable.refusal().wireName()));
    }

    private static Checked availability(LessonStore store, ScopeTransaction transaction, LessonId lessonId) {
        var resolution = store.get(transaction, lessonId);
        if (resolution instanceof LessonResolution.Found found) {
            var frontMatter = found.lesson().frontMatter();
            if (frontMatter.status() == Status.RETIRED) {
                return new Checked(null, LessonResolution.Refusal.RETIRED, null);
            }
            if (frontMatter.claim() != null) {
                return new Checked(null, LessonResolution.Refusal.CLAIMED, frontMatter.claim().planId());
            }
            return new Checked(found, null, null);
        }
        return new Checked(null, LessonResolution.Refusal.of(resolution.state()), null);
    }

    private static void requireActor(String by) {
        Objects.requireNonNull(by, "by");
        if (by.isBlank()) {
            throw new IllegalArgumentException("The retiring principal must not be blank");
        }
    }

    /** The availability check of one lesson: the found lesson, or the refusal with its claiming plan. */
    private record Checked(LessonResolution.@Nullable Found found, LessonResolution.@Nullable Refusal refusal,
    @Nullable String claimingPlan) {
    }

    private static final Comparator<RoutingIdentity> IDENTITY_ORDER =
            Comparator.comparing(RoutingIdentity::key).thenComparing(identity -> identity.lessonId().value());

    /** The identity of one recorded disposition: the lesson's duplicate key and its id, so duplicate keys stay distinct. */
    private record RoutingIdentity(DuplicateKey key, LessonId lessonId) {
    }

    /** The ids each population holds without the other. */
    private record PopulationDelta(List<LessonId> added, List<LessonId> removed) {

        boolean differs() {
            return !added.isEmpty() || !removed.isEmpty();
        }
    }
}
