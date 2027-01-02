/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.ScopeIntegrity;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.store.SourceManifestCodec;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.screening.PullRequestFlags.Flag;

/**
 * The hold of a pull request the operator did not author once its plan exists (Model Work § A Pull Request That Changes
 * a Protected Path; PM-SEC-1). The creation deletes the entry, so from then on a head is compared with what the plan
 * holds: the manifest and the {@code flagged-changes.json} of its {@code sources/}, and the acceptances the operator gave
 * since ({@link AcceptedChanges}). Before the creation {@link SourceScreening#recheck} answers from the entry, by the
 * same rule {@link PullRequestFlags}.
 * <p>
 * It fails closed: a plan that is gone, a store that is missing where the plan's digests or its manifest name it, or
 * that differs from its digest, releases nothing, and every flagged file waits for the operator.
 * <p>
 * Every method opens its own transaction of the plan scope, so none is called inside one.
 *
 * @since 0.1
 */
public final class PlanSourceScreening {

    private static final CuiLogger LOGGER = new CuiLogger(PlanSourceScreening.class);

    private static final String MANIFEST = PendingEntryStore.SOURCES + "/" + SourceManifestCodec.FILE_NAME;
    private static final String PARAM_PLAN_ID = "planId";
    private static final String PARAM_SOURCE_ID = "sourceId";

    private final ProjectStore store;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;

    /**
     * What became of the operator's word on a later head.
     *
     * @since 0.1
     */
    public enum Outcome {
        /** The shown diffs are accepted, recorded with the plan and audited. */
        ACCEPTED,
        /** Every shown diff was accepted before; nothing was written and nothing audited. */
        ALREADY_ACCEPTED,
        /** The digest is not the one of the changes given: the operator saw others, so the caller shows these. */
        NOT_SHOWN,
        /** No flag has a diff that could be accepted. */
        NOTHING_TO_ACCEPT,
        /** The plan holds no released pull request source of that id. */
        UNKNOWN_SOURCE,
        /** The plan is archived, deleted or was never there. */
        NOT_LIVE,
        /** A store of the plan is not what its last transaction wrote, so no word is added to it. */
        PLAN_CHANGED
    }

    /** What a plan holds of its sources, each store verified. */
    private record Held(JournalScope scope, SourceManifest manifest, AcceptedChanges later) {

        /** A pull request a model may read; only its later heads are compared. */
        Optional<Source> pullRequest(String sourceId) {
            return manifest.source(sourceId).filter(source -> source.kind() == Kind.PR
                    && source.trust() == Trust.UNTRUSTED
                    && (source.verdict() == Verdict.ACCEPTED || source.verdict() == Verdict.CLEAN));
        }

        /** What the operator accepted of the source; empty where the file of the shown changes is not the stored one. */
        Optional<List<ProtectedDiffAcceptance>> accepted(Source source) {
            var since = later.of(source.sourceId());
            if (source.verdict() != Verdict.ACCEPTED || !FlaggedChanges.heldBack(source)) {
                return Optional.of(since);
            }
            return FlaggedChanges.stored(scope.resolve(PendingEntryStore.SOURCES), source).map(shown ->
                    Stream.concat(shown.acceptances().stream(), since.stream()).toList());
        }
    }

    /**
     * @param store the project store the plans lie in
     * @param locks the locks
     * @param audit the audit log
     * @param clock the clock of the transactions
     */
    public PlanSourceScreening(ProjectStore store, LockManager locks, AuditSink audit, Clock clock) {
        this.store = Objects.requireNonNull(store, "store");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Compares a head of a plan's pull request source with what the operator accepted: before a worker runs on the head
     * and before the plan adopts it, once the plan exists. It is asked of an archived plan like of a live one.
     *
     * @param planId   the plan
     * @param sourceId the pull request source
     * @param change   the changed files of the head to use
     * @param diffs    the diffs of {@link PullRequestFlags#pathsToShow} at that head, by path
     * @return the changed files that wait for the operator; empty for a head whose flagged files all have exactly an
     *         accepted diff
     * @throws IllegalArgumentException if the plan id is not an identifier
     */
    public List<Flag> recheck(String planId, String sourceId, PullRequestChange change, Map<String, String> diffs) {
        Objects.requireNonNull(planId, PARAM_PLAN_ID);
        Objects.requireNonNull(sourceId, PARAM_SOURCE_ID);
        return PullRequestFlags.flags(change, diffs, accepted(planId, sourceId));
    }

    private List<ProtectedDiffAcceptance> accepted(String planId, String sourceId) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(store.planScope(planId).lockKey());
            return scope(planId).flatMap(scope -> held(lock, scope))
                    .flatMap(held -> held.pullRequest(sourceId).flatMap(held::accepted)).orElse(List.of());
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal e) {
            LOGGER.debug(e, "The sources of the plan %s cannot be read, so nothing of them is accepted", planId);
            return List.of();
        }
    }

    /**
     * Records the operator's word on the flagged files of a later head, beside the sources of the live plan and tied to
     * the diffs that were shown. It covers the files that have a diff: one without a diff and a cut list of changed files
     * are covered by none, so {@link #recheck} keeps answering them. The acceptance is audited with its reason like the
     * first one.
     *
     * @param planId   the plan
     * @param sourceId the pull request source
     * @param changes  the head with what {@link #recheck} answered for it
     * @param digest   the {@link FlaggedChanges#digest() digest} of the changes the operator was shown
     * @param reason   the operator's reason, 1 to {@link SourceManifest#MAX_VERDICT_REASON} characters
     * @param operator who accepts it: the channel, the paired device of the web app, and the principal
     * @return what became of it; everything was left as it is unless it is {@link Outcome#ACCEPTED}
     * @throws IllegalArgumentException         if the reason is blank or too long, the device does not fit the channel, or
     *                                          the plan id is not an identifier
     * @throws StoreRefusal                     if a store of the plan has its recorded digest and cannot be read
     * @throws JournalScope.SymbolicLinkRefusal if a store of the plan became a link
     * @throws UncheckedIOException             if a file of the plan cannot be read or written
     */
    public Outcome accept(String planId, String sourceId, FlaggedChanges changes, String digest, String reason,
            AuditEvent.ActingOperator operator) {
        Objects.requireNonNull(planId, PARAM_PLAN_ID);
        Objects.requireNonNull(sourceId, PARAM_SOURCE_ID);
        Objects.requireNonNull(changes, "changes");
        Objects.requireNonNull(digest, "digest");
        PlanPauseRecord.requireSource(Objects.requireNonNull(operator, "operator").channel(), operator.deviceId());
        requireReason(reason);
        if (!digest.equals(changes.digest())) {
            return Outcome.NOT_SHOWN;
        }
        if (changes.acceptances().isEmpty()) {
            return Outcome.NOTHING_TO_ACCEPT;
        }
        try (var lock = locks.openTransaction()) {
            lock.acquire(store.planScope(planId).lockKey());
            return switch (new PlanLocation(store).locate(planId)) {
                case PlanLocation.Live _ -> add(lock, sourceId, changes, new Word(planId, reason, operator));
                case PlanLocation.Unreadable _, PlanLocation.Fault _, PlanLocation.EpicUnreadable _ ->
                    Outcome.PLAN_CHANGED;
                case PlanLocation.Archived _, PlanLocation.Deleted _, PlanLocation.Absent _,
                    PlanLocation.EpicLive _, PlanLocation.EpicArchived _, PlanLocation.EpicDeleted _ ->
                    Outcome.NOT_LIVE;
            };
        }
    }

    /** The operator's word on a plan. */
    private record Word(String planId, String reason, AuditEvent.ActingOperator operator) {
    }

    private static void requireReason(String reason) {
        if (Objects.requireNonNull(reason, "reason").isBlank()
                || reason.length() > SourceManifest.MAX_VERDICT_REASON) {
            throw new IllegalArgumentException("The reason of an acceptance has 1 to %d characters".formatted(
                    SourceManifest.MAX_VERDICT_REASON));
        }
    }

    private Outcome add(LockTransaction lock, String sourceId, FlaggedChanges changes, Word word) {
        var held = held(lock, store.planScope(word.planId()));
        if (held.isEmpty()) {
            return Outcome.PLAN_CHANGED;
        }
        var source = held.get().pullRequest(sourceId);
        if (source.isEmpty()) {
            return Outcome.UNKNOWN_SOURCE;
        }
        var before = held.get().accepted(source.get());
        if (before.isEmpty()) {
            return Outcome.PLAN_CHANGED;
        }
        if (before.get().containsAll(changes.acceptances())) {
            return Outcome.ALREADY_ACCEPTED;
        }
        var write = ScopeTransaction.open(lock, held.get().scope(), audit, clock);
        write.replace(AcceptedChanges.FILE_NAME, held.get().later().with(AcceptedChanges.Acceptance.builder()
                .sourceId(sourceId).headSha(changes.headSha()).reason(word.reason()).acceptedAt(clock.instant())
                .diffs(changes.acceptances()).build()).write());
        write.owe(AuditEvent.screenAccepted(AuditEvent.AcceptedHead.builder().planId(word.planId()).sourceId(sourceId)
                        .headSha(changes.headSha()).sha256(changes.digest()).build(), word.reason(), word.operator(),
                write.recordId().value()));
        write.commit();
        return Outcome.ACCEPTED;
    }

    /** The scope whose directory holds the plan's sources; empty for a plan that has none to read. */
    private Optional<JournalScope> scope(String planId) {
        return switch (new PlanLocation(store).locate(planId)) {
            case PlanLocation.Live _ -> Optional.of(store.planScope(planId));
            case PlanLocation.Archived(Path directory) -> Optional.of(archived(planId, directory));
            case PlanLocation.Deleted _, PlanLocation.Absent _, PlanLocation.Unreadable _, PlanLocation.Fault _,
                PlanLocation.EpicLive _, PlanLocation.EpicArchived _, PlanLocation.EpicDeleted _,
                PlanLocation.EpicUnreadable _ -> Optional.empty();
        };
    }

    /** The archive moved the directory whole, so its digests lie where they lay below the plan. */
    private JournalScope archived(String planId, Path directory) {
        var live = store.planScope(planId);
        return new JournalScope(JournalScopeType.PLAN, planId, directory,
                directory.resolve(live.pathBase().relativize(live.journalFile())),
                directory.resolve(live.pathBase().relativize(live.sidecarFile())), List.of(directory), live.lockKey());
    }

    /** The manifest and the later acceptances; empty if the one or the other is not what the plan's digests record. */
    private Optional<Held> held(LockTransaction lock, JournalScope scope) {
        if (!(ScopeIntegrity.verify(lock, scope, MANIFEST, audit) instanceof ScopeIntegrity.Verified verified)) {
            return Optional.empty();
        }
        var manifest = verified.content(scope)
                .map(content -> SourceManifestCodec.read(scope.resolve(MANIFEST), content));
        return switch (ScopeIntegrity.verify(lock, scope, AcceptedChanges.FILE_NAME, audit)) {
            case ScopeIntegrity.Absent _ -> manifest.map(found -> new Held(scope, found,
                    new AcceptedChanges(List.of())));
            case ScopeIntegrity.Verified later -> manifest.flatMap(found -> later.content(scope)
                    .map(content -> new Held(scope, found,
                            AcceptedChanges.read(scope.resolve(AcceptedChanges.FILE_NAME), content))));
            case ScopeIntegrity.Mismatch _, ScopeIntegrity.Untracked _, JournalRecovery.InvariantViolation _ ->
                Optional.empty();
        };
    }
}
