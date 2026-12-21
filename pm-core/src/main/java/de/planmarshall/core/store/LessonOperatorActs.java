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

import de.cuioss.tools.logging.CuiLogger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.log.CoreLogMessages.INFO;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.LessonFrontMatter.Audience;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Remedy;
import de.planmarshall.core.store.LessonFrontMatter.Retired;
import de.planmarshall.core.store.LessonFrontMatter.Retired.LessonState;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Revision;
import de.planmarshall.core.store.LessonFrontMatter.Source;
import de.planmarshall.core.store.LessonFrontMatter.Status;

/**
 * The operator's acts on a lesson (Store Schemas § Lesson Record, Lesson-Store Digest, Claim and Retirement; PM-WF-31,
 * PM-IMPL-7): the acts the lesson store cannot decide alone and only the operator takes.
 * <ul>
 * <li>{@link #acceptEdit}: accepts an out-of-band edit of a lesson whose file differs from its sidecar entry, showing
 * the path and the recorded and current size and SHA-256, re-baselining that lesson's entry through
 * {@link ScopeIntegrity#rebaseline} and recording the action in the audit log. The breach of a lesson ends only by this
 * act.</li>
 * <li>{@link #retireUnreadable}: retires a {@code present_unreadable} lesson by an explicit act, replacing the
 * unparseable front matter by a minimal valid one whose {@code lesson_id} is the file name's id, whose {@code title} and
 * {@code component} are {@code unknown} and whose {@code retired.lesson_state} is {@code present_unreadable}, and keeps
 * the original bytes as the body. A retirement of a lesson that is not unreadable refuses and changes nothing.</li>
 * <li>{@link #releaseStaleClaim}: releases the stale claim of a lesson once the repaired file resolves
 * {@code found}; before the repair, and whenever the lesson does not resolve found, the release is refused.</li>
 * </ul>
 * <p>
 * Each act returns a {@link Refused} value for a state of the lesson it cannot act on; an unreadable store, a
 * malformed path or non-UTF-8 bytes that cannot be kept verbatim as a body is refused with an exception. The acts
 * write through the caller's transaction of the lesson scope under its lock; the re-baseline of {@link #acceptEdit} is
 * its own journaled transaction through {@link ScopeIntegrity#rebaseline}, owing its audit record in the same
 * transaction, so the caller holds the lock and need not commit the transaction it passed.
 *
 * @since 0.1
 */
@UtilityClass
public class LessonOperatorActs {

    private static final CuiLogger LOGGER = new CuiLogger(LessonOperatorActs.class);
    private static final String UNKNOWN = "unknown";
    private static final String MINIMAL_REMEDY = "unknown: the original front matter was unreadable";

    /**
     * The outcome of an operator act: the accepted result or a refusal with the state the lesson is in.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The act took effect.
     *
     * @param lessonId the lesson the act was about
     * @param state    the resolution state of the lesson after the act
     * @param lesson   the lesson as recorded after the act; {@code null} where the lesson does not decode
     * @param edit     the path and the recorded and current digest the operator was shown; {@code null} for every act
     *                 but {@link #acceptEdit}
     * @since 0.1
     */
    @Builder
    public record Accepted(LessonId lessonId, LessonResolution.State state, @Nullable Lesson lesson,
    @Nullable EditPreview edit) implements Outcome {

        /** @throws NullPointerException if a required component is {@code null} */
        public Accepted {
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(state, "state");
        }
    }

    /**
     * The act refused and changed nothing.
     *
     * @param lessonId     the lesson the act was about
     * @param state        the resolution state of the lesson
     * @param reason       why the act refused, a reason code or a short statement
     * @param claimingPlan the plan that holds the claim for a refusal naming one; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Refused(LessonId lessonId, LessonResolution.State state, String reason,
    @Nullable String claimingPlan) implements Outcome {

        /** @throws NullPointerException if a required component is {@code null} */
        public Refused {
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * What the operator is shown before confirming {@code accept-edit}: the path of the lesson file and the digest
     * its sidecar records beside the digest of the file as it is.
     *
     * @param lessonId  the lesson
     * @param path      the lesson file
     * @param recorded  the size and SHA-256 the sidecar records
     * @param current   the size and SHA-256 of the file as it is; {@code null} if the file does not exist
     * @since 0.1
     */
    @Builder
    public record EditPreview(LessonId lessonId, Path path, StoreDigest recorded, @Nullable StoreDigest current) {

        /** @throws NullPointerException if a required component is {@code null} */
        public EditPreview {
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(recorded, "recorded");
        }
    }

    /**
     * The preview of {@code accept-edit} for a lesson, read without a lock: the path and the recorded and the current
     * size and SHA-256; empty when the sidecar records no entry for the lesson.
     *
     * @param store    the lesson store
     * @param lessonId the lesson
     * @return the preview, or empty when the sidecar has no entry
     */
    public static Optional<EditPreview> preview(LessonStore store, LessonId lessonId) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
        var recorded = DigestSidecar.load(store.scope().sidecarFile()).digest(LessonStore.storePath(lessonId));
        if (recorded.isEmpty()) {
            return Optional.empty();
        }
        var path = store.store(lessonId);
        var current = StoreSnapshot.read(path).content().map(StoreDigest::of).orElse(null);
        return Optional.of(new EditPreview(lessonId, path, recorded.get(), current));
    }

    /**
     * Accepts an out-of-band edit of a lesson: checks that the file still has the current size and SHA-256 the
     * operator confirmed, re-baselines that lesson's entry through {@link ScopeIntegrity#rebaseline} with the
     * {@code lesson_rebaselined} audit record describing the staged bytes, and records the action in the audit log. A
     * lesson whose file matches its entry, whose state is no tampered file with a current digest, or whose file changed
     * since the confirmed digest, is refused and nothing is written.
     *
     * @param transaction      the open transaction of the lesson store, which holds the lesson store lock
     * @param store            the lesson store
     * @param lessonId         the lesson whose edit is accepted
     * @param confirmedCurrent the current digest the operator confirmed, as the preview showed it; {@code null} when
     *                         the preview showed no file
     * @return the accepted preview and the resolution after the re-baseline, or the refusal
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public static Outcome acceptEdit(ScopeTransaction transaction, LessonStore store, LessonId lessonId,
            @Nullable StoreDigest confirmedCurrent) {
        Objects.requireNonNull(store, "store");
        store.requireOwnScope(transaction);
        Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
        var resolution = store.get(transaction, lessonId);
        if (!(resolution instanceof LessonResolution.StoreTampered tampered) || tampered.current() == null) {
            return new Refused(lessonId, resolution.state(),
                    "the lesson file matches its sidecar entry or has no recorded digest", null);
        }
        if (!tampered.current().equals(confirmedCurrent)) {
            return new Refused(lessonId, resolution.state(), "the lesson file changed since the preview", null);
        }
        var preview = new EditPreview(lessonId, tampered.path(), tampered.recorded(), tampered.current());
        var rebaselined = ScopeIntegrity.rebaseline(transaction.lockTransaction(), store.scope(),
                LessonStore.storePath(lessonId), transaction.auditSink(), confirmedCurrent,
                (write, current) -> AuditEvent.lessonRebaselined(lessonId.value(), store.store(lessonId).toString(),
                        tampered.recorded(), current, write.recordId().value()));
        if (rebaselined.isEmpty()) {
            return new Refused(lessonId, resolution.state(), "the lesson file changed before the re-baseline", null);
        }
        var verifications = rebaselined.get();
        if (verifications.stream().anyMatch(JournalRecovery.InvariantViolation.class::isInstance)) {
            return new Refused(lessonId, resolution.state(), "the journal of the lesson store could not be rolled forward",
                    null);
        }
        LOGGER.info(INFO.LESSON_EDIT_ACCEPTED, lessonId.value());
        var after = store.get(transaction, lessonId);
        return new Accepted(lessonId, after.state(), lessonOf(after), preview);
    }

    /**
     * Retires a {@code present_unreadable} lesson by an explicit operator act: replaces the unparseable front matter
     * by a minimal valid one ({@code lesson_id} from the file name, {@code title} and {@code component} {@code unknown},
     * {@code retired.lesson_state: present_unreadable}) and keeps the original bytes as the body. A lesson that is not
     * {@code present_unreadable} is refused and nothing is written.
     *
     * @param transaction    the open transaction of the lesson store, which holds the lesson store lock
     * @param store          the lesson store
     * @param lessonId       the lesson to retire
     * @param verdict        the verdict of the retirement; {@code merged} and {@code superseded} are refused
     * @param reason         the reason of the retirement
     * @param coveringClause the clause that covers the lesson for {@code completely_covered}; {@code null} otherwise
     * @param coveringInput  the concrete input that clause's worked example resolves; {@code null} otherwise
     * @param by             the operator principal or task that retires the lesson
     * @param now            the instant of the retirement
     * @return the retired lesson, or the refusal with its state
     * @throws IllegalArgumentException if the transaction belongs to another scope, the verdict is {@code merged} or
     *                                  {@code superseded}, the actor is blank, the verdict's required members are
     *                                  missing, or the original bytes are not UTF-8 and cannot be kept as a body
     */
    public static Outcome retireUnreadable(ScopeTransaction transaction, LessonStore store, LessonId lessonId,
            Verdict verdict, String reason, @Nullable String coveringClause, @Nullable String coveringInput, String by,
            Instant now) {
        Objects.requireNonNull(store, "store");
        store.requireOwnScope(transaction);
        Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(by, "by");
        Objects.requireNonNull(now, "now");
        if (by.isBlank()) {
            throw new IllegalArgumentException("The retiring principal must not be blank");
        }
        if (verdict == Verdict.MERGED || verdict == Verdict.SUPERSEDED) {
            throw new IllegalArgumentException(
                    "The verdict '%s' is issued by its own submit with the lesson it names".formatted(
                            verdict.wireName()));
        }
        var retirement = Retired.builder()
                .at(now)
                .by(by)
                .verdict(verdict)
                .into(null)
                .reason(reason)
                .coveringClause(coveringClause)
                .coveringInput(coveringInput)
                .lessonState(LessonState.PRESENT_UNREADABLE)
                .build();
        var resolution = store.get(transaction, lessonId);
        if (!(resolution instanceof LessonResolution.PresentUnreadable present)) {
            var claimingPlan = resolution instanceof LessonResolution.Found found
                    && found.lesson().frontMatter().claim() != null
                    ? found.lesson().frontMatter().claim().planId()
                    : null;
            return new Refused(lessonId, resolution.state(), "the lesson is not present_unreadable", claimingPlan);
        }
        var content = StoreSnapshot.read(present.path()).content();
        if (content.isEmpty()) {
            return new Refused(lessonId, LessonResolution.State.DELETED_OUT_OF_BAND, "the lesson file is gone", null);
        }
        var body = decodeUtf8(content.get(), lessonId);
        var sources = List.of(new Source(Source.Kind.OPERATOR_ACTION, by, null));
        var frontMatter = LessonFrontMatter.builder()
                .formatVersion(LessonFrontMatter.FORMAT_VERSION)
                .lessonId(lessonId)
                .title(UNKNOWN)
                .component(UNKNOWN)
                .category(Category.BUG)
                .bundle(null)
                .rule(null)
                .remedy(new Remedy(Remedy.Kind.POINTER, MINIMAL_REMEDY, null))
                .recurrenceCount(null)
                .lastSeen(null)
                .status(Status.RETIRED)
                .provenance(Provenance.OPERATOR_ACTION)
                .derivedFromUntrusted(true)
                .audience(Audience.LOCAL)
                .lastFilingFailure(null)
                .createdAt(now)
                .toolVersion(UNKNOWN)
                .promotions(List.of())
                .revision(LessonFrontMatter.MIN_REVISION)
                .sources(sources)
                .revisions(List.of(Revision.builder().n(LessonFrontMatter.MIN_REVISION).at(now).sources(sources)
                        .bodySha256(StoreSnapshot.sha256(body.getBytes(StandardCharsets.UTF_8))).build()))
                .mergedFrom(List.of())
                .claim(null)
                .retired(retirement)
                .build();
        var lesson = new Lesson(frontMatter, body);
        transaction.replace(LessonStore.storePath(lessonId), LessonCodec.encode(lesson));
        LOGGER.info(INFO.LESSON_UNREADABLE_RETIRED, lessonId.value());
        var state = body.isBlank() ? LessonResolution.State.EMPTY_SHELL : LessonResolution.State.FOUND;
        return new Accepted(lessonId, state, lesson, null);
    }

    /**
     * Releases the stale claim of a lesson once the repaired file resolves {@code found}; before the repair, and for
     * every state other than found, the release is refused and nothing is written. The release is authorized by the
     * durable {@code claim.plan_id} alone.
     *
     * @param transaction the open transaction of the lesson store, which holds the lesson store lock
     * @param store       the lesson store
     * @param lessonId    the lesson whose stale claim is released
     * @param planId      the plan whose claim is released
     * @return the released lesson, or the refusal with its state
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public static Outcome releaseStaleClaim(ScopeTransaction transaction, LessonStore store, LessonId lessonId,
            String planId) {
        Objects.requireNonNull(store, "store");
        store.requireOwnScope(transaction);
        Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
        Objects.requireNonNull(planId, "planId");
        var resolution = store.get(transaction, lessonId);
        if (!(resolution instanceof LessonResolution.Found)) {
            return new Refused(lessonId, resolution.state(), "the lesson does not resolve found", null);
        }
        return switch (store.release(transaction, lessonId, planId)) {
            case LessonResolution.Released released -> {
                LOGGER.info(INFO.LESSON_STALE_CLAIM_RELEASED, planId, lessonId.value());
                yield new Accepted(lessonId, LessonResolution.State.FOUND, released.lesson(), null);
            }
            case LessonResolution.Unavailable unavailable -> new Refused(lessonId, LessonResolution.State.FOUND,
                    unavailable.refusal().wireName(), unavailable.claimingPlan());
            case LessonResolution.Claimed _, LessonResolution.Retired _, LessonResolution.Revised _ ->
                new Refused(lessonId, LessonResolution.State.FOUND, "the release did not act", null);
        };
    }

    @Nullable
    private static Lesson lessonOf(LessonResolution resolution) {
        return switch (resolution) {
            case LessonResolution.Found found -> found.lesson();
            case LessonResolution.EmptyShell shell -> shell.lesson();
            case LessonResolution.Absent _, LessonResolution.PresentUnreadable _, LessonResolution.StoreTampered _,
                LessonResolution.DeletedOutOfBand _, LessonResolution.Untracked _ -> null;
        };
    }

    private static String decodeUtf8(byte[] bytes, LessonId lessonId) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException(
                    "The unreadable lesson %s is not UTF-8; its bytes cannot be kept verbatim as a body"
                            .formatted(lessonId),
                    e);
        }
    }
}
