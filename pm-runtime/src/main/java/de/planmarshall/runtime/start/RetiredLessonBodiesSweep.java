/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonCodec;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreIntegrity;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;

/**
 * The step {@link SweepStep.Name#RETIRED_LESSON_BODIES} of the periodic sweep: the body of a retired lesson is
 * removed after {@code retention.retired_lesson_bodies_days}, whatever the verdict, the front matter and the file
 * staying (doc/specification/store-schemas/10-job-and-lesson-records.adoc, Retirement; Store Schemas § Evidence-Based
 * Removal Sweeps; Timeouts &amp; Budgets § Retention &amp; Rotation).
 * <p>
 * The step is of the retention kind of {@link SweepStep.Selection#RETENTION}: it selects by the recorded retirement —
 * the positive end evidence of the lesson — and never by a file's age. Only a retired lesson whose recorded
 * {@code retired.at} lies before the step's run instant less {@code retention.retired_lesson_bodies_days} is
 * selected. An active, claimed or unreadable lesson, a lesson whose digest is unverified, and a retired lesson at or
 * inside the boundary is kept. A retired lesson whose body was removed once resolves {@code empty_shell} with a blank
 * body and is not selected again, so a second run reports it as done.
 * <p>
 * The step follows PLAN-CL-29's evidence and list-apply contract (ADR runtime-start/028): {@link #list} and
 * {@link #run} share one selection function, the listing names each removal with the evidence of its recorded
 * retirement, and the run removes exactly what the listing named over the same evidence. Each removal is its own
 * journaled transaction under the lesson store lock with one {@code technical_residue_removed} audit record and one
 * {@code PM_RUNTIME-44} log message; the front matter and the file stay in place and the sidecar entry covers the
 * rewritten file.
 *
 * @since 0.1
 */
public final class RetiredLessonBodiesSweep implements SweepStep, ResidueLister {

    /** The kind the listing of a removed retired lesson body carries. */
    public static final String RETIRED_LESSON_BODY = "retired_lesson_body";

    private static final CuiLogger LOGGER = new CuiLogger(RetiredLessonBodiesSweep.class);

    private final Path base;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;
    private final SweepRetention retention;

    /**
     * @param base        the base directory of the runtime
     * @param lockManager the lock manager the lesson store transactions are opened on
     * @param auditSink   where the removal records are handed over
     * @param clock       the clock of the transaction ids
     * @param retention   the retention periods the step reads
     */
    public RetiredLessonBodiesSweep(Path base, LockManager lockManager, AuditSink auditSink, Clock clock,
            SweepRetention retention) {
        this.base = Objects.requireNonNull(base, "base");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.retention = Objects.requireNonNull(retention, "retention");
    }

    @Override
    public Name name() {
        return Name.RETIRED_LESSON_BODIES;
    }

    @Override
    public Selection selection() {
        return Selection.RETENTION;
    }

    /**
     * Lists what the next pass would remove, without removing anything: the retired lessons whose recorded retirement
     * is older than the retention window, with the evidence of that retirement. The removal re-judges every candidate
     * through the same selection under the lesson store lock before it removes the body.
     */
    @Override
    public List<Candidate> list(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        var store = new LessonStore(JournalScope.lessons(base, projectId));
        try {
            return candidates(store, cutoff(at));
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException _) {
            return List.of();
        }
    }

    private List<Candidate> candidates(LessonStore store, Instant cutoff) {
        var candidates = new ArrayList<Candidate>();
        for (var resolution : store.list()) {
            select(resolution, cutoff)
                    .ifPresent(selected -> candidates.add(new Candidate(RETIRED_LESSON_BODY,
                            selected.lessonId().value(), evidence(selected))));
        }
        return List.copyOf(candidates);
    }

    /**
     * Removes the body of every selected retired lesson, each removal in a transaction of its own under the lesson
     * store lock, with its audit record and its log message.
     *
     * @param projectId the id of the enrolled project, whose recovery has finished
     * @param at        the instant of the sweep's run, which the selection window and the records carry
     * @return what the step removed and kept, or the failure with what it had removed before the fault
     */
    @Override
    public RecoveryStep.Outcome run(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        var scope = JournalScope.lessons(base, projectId);
        var store = new LessonStore(scope);
        var cutoff = cutoff(at);
        var swept = new ArrayList<String>();
        var skipped = new ArrayList<String>();
        try {
            for (var candidate : candidates(store, cutoff)) {
                sweepCandidate(store, scope, candidate, cutoff, at, swept, skipped);
            }
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            return new RecoveryStep.Outcome.Failed("retired lesson bodies not swept: "
                    + e.getClass().getSimpleName() + ": " + e.getMessage() + "; removed before the fault: "
                    + swept);
        }
        return new RecoveryStep.Outcome.Done(report(swept, skipped));
    }

    private void sweepCandidate(LessonStore store, JournalScope scope, Candidate candidate, Instant cutoff, Instant at,
            List<String> swept, List<String> skipped) {
        var lessonId = LessonId.parse(candidate.id()).orElseThrow();
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, auditSink, clock);
            var locked = store.get(transaction, lessonId);
            var selected = select(locked, cutoff);
            if (selected.isEmpty() || !evidence(selected.get()).equals(candidate.evidence())) {
                skipped.add(candidate.id() + " (kept: evidence changed)");
                return;
            }
            var current = (LessonResolution.Found) locked;
            var frontMatter = current.lesson().frontMatter();
            transaction.replace(LessonStore.storePath(lessonId),
                    LessonCodec.encode(new Lesson(frontMatter, "")));
            transaction.owe(AuditEvent.technicalResidueRemoved(RETIRED_LESSON_BODY, candidate.id(),
                    candidate.evidence(), at, transaction.recordId().value()));
            transaction.commit();
            LOGGER.info(INFO.RETIRED_LESSON_BODY_REMOVED, candidate.id(), candidate.evidence());
            swept.add("lesson " + candidate.id());
        }
    }

    private Instant cutoff(Instant at) {
        return at.minus(retention.retiredLessonBodiesDays(), ChronoUnit.DAYS);
    }

    /**
     * The one selection function: a retired lesson resolved found with a verified digest, carrying no claim, whose
     * recorded retirement lies before the cutoff and whose body is not blank.
     */
    private static Optional<Selected> select(LessonResolution resolution, Instant cutoff) {
        if (!(resolution instanceof LessonResolution.Found found)
                || found.integrity() != StoreIntegrity.VERIFIED) {
            return Optional.empty();
        }
        var frontMatter = found.lesson().frontMatter();
        if (frontMatter.status() != Status.RETIRED || frontMatter.retired() == null
                || frontMatter.claim() != null || found.lesson().body().isBlank()) {
            return Optional.empty();
        }
        if (!frontMatter.retired().at().isBefore(cutoff)) {
            return Optional.empty();
        }
        return Optional.of(new Selected(found.lessonId(), frontMatter.retired().at(), frontMatter.retired().verdict()));
    }

    private static String evidence(Selected selected) {
        return "retired at " + selected.retiredAt() + " (" + selected.verdict().wireName() + ")";
    }

    private static String report(List<String> swept, List<String> skipped) {
        if (swept.isEmpty() && skipped.isEmpty()) {
            return "retired lesson bodies: none";
        }
        if (swept.isEmpty()) {
            return "retired lesson bodies: all kept, skipped no evidence: " + String.join(", ", skipped);
        }
        var report = new StringBuilder("retired lesson bodies: removed ").append(swept.size()).append(" (")
                .append(String.join(", ", swept)).append(')');
        if (!skipped.isEmpty()) {
            report.append("; skipped no evidence: ").append(String.join(", ", skipped));
        }
        return report.toString();
    }

    /** One selected retired lesson with the evidence of its recorded retirement. */
    private record Selected(LessonId lessonId, Instant retiredAt, Verdict verdict) {
    }
}
