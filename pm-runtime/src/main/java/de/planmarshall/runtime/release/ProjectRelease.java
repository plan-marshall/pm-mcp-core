/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.release;

import de.cuioss.tools.logging.CuiLogger;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.Builder;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.InFlightLandingStatePort;
import de.planmarshall.core.spi.InFlightLandingStatePort.InFlightLanding;
import de.planmarshall.core.store.LifecycleGate;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.ReleaseRecord.Ending;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.enrolment.EnrolmentCheck;
import de.planmarshall.runtime.enrolment.Enrolments;
import de.planmarshall.runtime.enrolment.Enrolments.ReleaseAct;
import de.planmarshall.runtime.job.TerminationProtocol.Pause;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The release of a project (PM-MIG-5; Credentials &amp; Enrolment § Releasing Ends Work as the Operator Ends It): the
 * operator's switch-off, which ends the project's work and closes its lifecycle until the project is enrolled again.
 * <p>
 * The act closes the lifecycle first ({@link LifecycleGate#startReleasing}), so no start and no short landing is
 * admitted any more, and lets a running short landing finish within {@link #LANDING_WAIT}. It observes the landing
 * and never performs one. A landing that outlasts the bound refuses the release {@link #LANDING_PENDING}; nothing was
 * ended or recorded then, and the project admits starts again. Otherwise the release is recorded
 * ({@link Enrolments#release}), the plans and epics end ({@link ReleaseEnds}), then the entries and runs
 * ({@link ReleaseEntries}), and the report {@code project.released} is handed over once.
 * <p>
 * <b>Resume.</b> The releasing state lives in memory alone: a stop before the record leaves an ordinary project, and
 * the operator asks again. After the record, the open release in the project store
 * ({@link ProjectStore#openRelease()}) says that ends are owed; it is removed last, after the report. It names each
 * item before the end of that item begins and drops it once it has ended, so {@link #resume()} at a start, or a second
 * {@link #release}, asks again for what lives and for what was ending when the process stopped: the engine then repeats
 * what follows such an end. The same holds for an item that could not be ended: the release stays open and unreported
 * until it is gone.
 * <p>
 * <b>A release a new enrolment ended</b> ends nothing that lives any more. What it still owes to a plan or epic that
 * had ended is made up all the same, by {@link #resume()} or the next {@link #release}: the engine's end of such a
 * scope changes nothing but what follows it. What cannot be made up stays in the record, and the next release takes it
 * along.
 * <p>
 * One instance serves one project for the life of the runtime; its acts exclude each other, so a second call waits for
 * the first, and that time counts toward its own {@link #LANDING_WAIT}: the call is refused beside the first when a
 * landing runs at that bound, and waits on when none does. An enrolment does not wait: written while the ends run, it
 * opens the lifecycle and ends the release, which stops before its next item ({@link #ENROLLED_AGAIN}).
 *
 * @since 0.1
 */
public final class ProjectRelease {

    /** The compiled bound of the wait for a running short landing (Timeouts § Release Landing Wait). */
    public static final Duration LANDING_WAIT = Duration.ofSeconds(600);

    /** The refusal of a release whose project has a short landing that did not finish within the bound. */
    public static final String LANDING_PENDING = "release_landing_pending";

    /** Why a release stops ending: the project was enrolled again meanwhile, which ends the release. */
    public static final String ENROLLED_AGAIN = "enrolled_again";

    /** How often the wait looks at the landings. */
    static final Duration LANDING_POLL = Duration.ofSeconds(1);

    private static final CuiLogger LOGGER = new CuiLogger(ProjectRelease.class);

    private static final String PROJECT = "project";

    private static final String LIVE_WORK = "live_work";

    private final Semaphore turn = new Semaphore(1);
    private final ProjectStore projectStore;
    private final Parts parts;

    /**
     * @param projectStore the store of the project the instance releases
     * @param parts        what the release works with
     */
    public ProjectRelease(ProjectStore projectStore, Parts parts) {
        this.projectStore = Objects.requireNonNull(projectStore, "projectStore");
        this.parts = Objects.requireNonNull(parts, "parts");
    }

    /**
     * Releases the project. A project that is released already keeps its instant and its record; only ends that are
     * still owed are made, with the reason the release was recorded with.
     *
     * @param act the operator's reason and channel
     * @return what was released, or the refusal that names the landing
     * @throws StoreRefusal as {@link Enrolments#release}: the enrolment does not verify or does not exist
     */
    public Outcome release(ReleaseAct act) {
        Objects.requireNonNull(act, "act");
        var deadline = parts.nanoTime().getAsLong() + LANDING_WAIT.toNanos();
        var outlasted = awaitTurn(deadline);
        if (outlasted.isPresent()) {
            return new LandingPending(outlasted.get());
        }
        try {
            var earlier = releasedAt();
            if (earlier.isPresent()) {
                return goOn(earlier.get());
            }
            var owed = overtaken();
            final Enrolments.Release release;
            try (var _ = parts.gate().startReleasing(projectId())) {
                var pending = awaitLandings(deadline);
                if (pending.isPresent()) {
                    return new LandingPending(pending.get());
                }
                release = parts.enrolments().release(parts.check(), projectId(), act, owed);
            }
            // From here on the recorded instant closes the lifecycle, so an enrolment opens it beside an end that waits
            return release.recorded()
                    ? end(act.at(release.releasedAt()).toBuilder().ending(owed).build(), true)
                    : goOn(release.releasedAt());
        } finally {
            turn.release();
        }
    }

    /**
     * Goes on with a release a stop of the runtime cut off, before the runtime drives a plan of the project and after
     * the recovery of the project has rolled its journals forward. A record that belongs to no release in force is
     * discarded, once what it owes to the scopes that had ended is made up.
     *
     * @return the release that went on; empty when none was open
     * @throws StoreRefusal as {@link Enrolments#releasedAt}, or if the record of the release cannot be read
     */
    public Optional<Released> resume() {
        turn.acquireUninterruptibly();
        try {
            return resumeOpen();
        } finally {
            turn.release();
        }
    }

    private Optional<Released> resumeOpen() {
        var open = projectStore.openRelease();
        if (open.isEmpty()) {
            return Optional.empty();
        }
        var releasedAt = releasedAt();
        if (releasedAt.isEmpty() || !releasedAt.get().equals(open.get().releasedAt())) {
            settle(open.get());
            return Optional.empty();
        }
        return Optional.of(end(open.get(), false));
    }

    /**
     * Makes up what a release that a new enrolment ended still owes, before the next one replaces its record.
     *
     * @return what is still owed; a record that cannot be read names nothing and is logged
     */
    private List<Ending> overtaken() {
        var owed = new LinkedHashSet<Ending>();
        var left = new LinkedHashSet<NotEnded>();
        list("release_record", () -> projectStore.openRelease().map(this::settle).orElse(List.of()), owed, left);
        incomplete(left);
        return List.copyOf(owed);
    }

    /**
     * Asks once more for the plans and epics the release was ending and that live no more, and discards its record. The
     * engine repeats what follows an end it made, and refuses a scope that ended otherwise. An item that lives belongs
     * to the new enrolment, and so does every entry. What fails stays in the record.
     *
     * @return what stays in the record
     */
    private List<Ending> settle(ReleaseRecord overtaken) {
        var owed = new LinkedHashSet<>(overtaken.ending());
        owed.removeIf(item -> item.kind() == ReleaseRecord.Kind.ENTRY);
        var living = new LinkedHashSet<Ending>();
        var left = new LinkedHashSet<NotEnded>();
        if (!owed.isEmpty()) {
            list(LIVE_WORK, () -> parts.ends().live(projectId()), living, left);
        }
        if (left.isEmpty()) {
            owed.removeAll(living);
            for (var item : List.copyOf(owed)) {
                end(item, overtaken).ifPresentOrElse(left::add, () -> owed.remove(item));
            }
        }
        if (owed.isEmpty()) {
            closeRelease();
        } else {
            note(overtaken.toBuilder().ending(List.copyOf(owed)).build());
        }
        incomplete(left);
        return List.copyOf(owed);
    }

    private Released goOn(Instant releasedAt) {
        return resumeOpen().orElseGet(() -> new Released(releasedAt, false, List.of()));
    }

    private Optional<Instant> releasedAt() {
        return parts.enrolments().releasedAt(parts.check(), projectId());
    }

    private Released end(ReleaseRecord release, boolean recorded) {
        var left = endAll(release);
        if (left.isEmpty()) {
            if (recorded || !reported(release)) {
                parts.reports().report(ReportKind.PROJECT_RELEASED, ReportFrom.project(projectId()),
                        Map.of("project_id", projectId()), Map.of("reason", release.reason()),
                        ReportKind.PROJECT_RELEASED.detailPath(null));
            }
            closeRelease();
        } else {
            incomplete(left);
        }
        return new Released(release.releasedAt(), recorded, left);
    }

    private void incomplete(Collection<NotEnded> left) {
        if (!left.isEmpty()) {
            LOGGER.warn(WARN.RELEASE_INCOMPLETE, projectId(),
                    left.stream().map(NotEnded::toString).collect(Collectors.joining(", ")));
        }
    }

    /**
     * Ends everything of the project. The onboarding or setup that runs is ended behind the entries, and what it left
     * behind is looked for once more.
     *
     * @return what did not end
     */
    private List<NotEnded> endAll(ReleaseRecord release) {
        var asked = new LinkedHashSet<Ending>();
        var unfinished = new LinkedHashSet<Ending>();
        var left = new LinkedHashSet<NotEnded>();
        if (endPasses(release, asked, unfinished, left)) {
            parts.entries().endRun(projectId(), release).ifPresent(left::add);
            if (endPasses(release, asked, unfinished, left)) {
                return List.copyOf(left);
            }
        }
        left.add(new NotEnded(PROJECT, projectId(), ENROLLED_AGAIN));
        return List.copyOf(left);
    }

    /**
     * Ends the plans, epics and entries of the project, pass after pass, until a listing names nothing that was not
     * asked for. A creation that was admitted before the lifecycle closed is met this way: while its entry is listed
     * another pass follows, a creation that finds its entry deleted is refused, and one that came first has left a plan
     * or an epic that the next pass lists.
     * <p>
     * The record names what is unfinished alone. An item that ended has its report, and a release that stays open for
     * another one would ask for it again after the cleanup of the reports, when nothing tells that it was reported.
     *
     * @return whether the release is still in force; {@code false} ends nothing further
     */
    private boolean endPasses(ReleaseRecord release, Set<Ending> asked, Set<Ending> unfinished,
            Set<NotEnded> left) {
        for (var pass = pass(release, asked, left); !pass.isEmpty(); pass = pass(release, asked, left)) {
            asked.addAll(pass);
            unfinished.addAll(pass);
            note(release.toBuilder().ending(List.copyOf(unfinished)).build());
            for (var item : pass) {
                if (!inForce(release)) {
                    note(release.toBuilder().ending(List.copyOf(unfinished)).build());
                    return false;
                }
                end(item, release).ifPresentOrElse(left::add, () -> unfinished.remove(item));
            }
            note(release.toBuilder().ending(List.copyOf(unfinished)).build());
        }
        return inForce(release);
    }

    /**
     * What is to be ended now: what an earlier run of this release began to end, and what lives. The entries are read
     * before the plans and epics, because a creation commits its plan before its entry goes.
     */
    private List<Ending> pass(ReleaseRecord release, Set<Ending> asked, Set<NotEnded> left) {
        var found = new LinkedHashSet<>(release.ending());
        list("entries", parts.entries()::pending, found, left);
        list(LIVE_WORK, () -> parts.ends().live(projectId()), found, left);
        found.removeAll(asked);
        return found.stream().sorted(Comparator.comparing(Ending::kind)).toList();
    }

    /** Adds what a listing names; one that fails is left itself and keeps nothing the other listing names. */
    private void list(String subject, Supplier<List<Ending>> listing, Set<Ending> found, Set<NotEnded> left) {
        NotEnded.after(subject, projectId(), () -> {
            found.addAll(listing.get());
            return Optional.empty();
        }).ifPresent(left::add);
    }

    private Optional<NotEnded> end(Ending item, ReleaseRecord release) {
        return switch (item.kind()) {
            case PLAN -> parts.ends().endPlan(item.id(), release);
            case EPIC -> parts.ends().endEpic(item.id(), release);
            case ENTRY -> parts.entries().endEntry(item.id());
        };
    }

    /** Writes what the release is ending, before a pass and behind it; the release goes on from there after a stop. */
    private void note(ReleaseRecord release) {
        try (var transaction = parts.locks().openTransaction()) {
            transaction.acquire(projectStore.lockKey());
            projectStore.openRelease(transaction, release);
        }
    }

    /** Whether no enrolment since has ended this release: what was started under a new one is not ended. */
    private boolean inForce(ReleaseRecord release) {
        return releasedAt().filter(release.releasedAt()::equals).isPresent();
    }

    /**
     * Whether the report of this release is in the journal, from a run that stopped before it closed the release. The
     * instant alone does not tell: a clock set back dates the report of an earlier release behind this one.
     */
    private boolean reported(ReleaseRecord release) {
        try (var transaction = parts.locks().openTransaction()) {
            transaction.acquire(parts.journal().lockKey());
            return parts.journal().recorded(transaction, parts.audit(), ReportKind.PROJECT_RELEASED,
                    ReportFrom.project(projectId())).stream()
                    .anyMatch(report -> !report.createdAt().isBefore(release.releasedAt())
                            && release.reason().equals(report.body().args().get("reason")));
        }
    }

    private void closeRelease() {
        try (var transaction = parts.locks().openTransaction()) {
            transaction.acquire(projectStore.lockKey());
            projectStore.closeRelease(transaction);
        }
    }

    /**
     * Waits for the turn behind another act on the project, whose ends may take longer than the bound. Behind the bound,
     * or an interrupt, a landing that runs refuses the call without its turn; without one the wait goes on, because the
     * bound is that of a landing.
     *
     * @param deadline when the wait for a landing ends
     * @return the landing that refuses the call; empty when the caller has the turn and gives it back
     */
    private Optional<InFlightLanding> awaitTurn(long deadline) {
        var interrupted = false;
        try {
            while (!turn.tryAcquire()) {
                // Cleared for the next pause, which would not sleep, and set again for the caller
                interrupted |= Thread.interrupted();
                if (interrupted || !before(deadline)) {
                    var landing = landing();
                    if (landing.isPresent()) {
                        return landing;
                    }
                }
                paused();
            }
            return Optional.empty();
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Waits until no short landing of the project is in flight. The lifecycle is closed before the first look, so no
     * landing can start behind it. An interrupt ends the wait like the bound does.
     *
     * @param deadline when the wait ends, counted from the call of the release and not from its turn
     * @return a landing that is still in flight at the end of the wait; empty when none is
     */
    private Optional<InFlightLanding> awaitLandings(long deadline) {
        var landing = landing();
        while (landing.isPresent() && before(deadline) && paused()) {
            landing = landing();
        }
        return landing;
    }

    private boolean before(long deadline) {
        return parts.nanoTime().getAsLong() - deadline < 0;
    }

    /** Sleeps until the next look; {@code false} after an interrupt, which stays set. */
    private boolean paused() {
        try {
            parts.pause().sleep(LANDING_POLL);
            return true;
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Optional<InFlightLanding> landing() {
        return parts.landings().inFlight().stream()
                .filter(landing -> projectId().equals(landing.projectId())).findFirst();
    }

    private String projectId() {
        return projectStore.projectId();
    }

    /**
     * What the release works with.
     *
     * @param enrolments the enrolment writes, the release record among them
     * @param check      the check of the enrolment
     * @param gate       the lifecycle gate the starts and the short landings ask
     * @param landings   the short landings in flight, only read
     * @param ends       the ends of the plans and epics
     * @param entries    the ends of the entries and runs
     * @param locks      the lock manager of the runtime
     * @param reports    where {@code project.released} is handed over
     * @param journal    the journal those reports are written to, read by a resume
     * @param audit      where the record of a repair of that journal is handed over
     * @param nanoTime   the monotonic clock of the wait, {@code System::nanoTime}
     * @param pause      how the wait sleeps, {@code Thread::sleep}
     * @since 0.1
     */
    @Builder
    public record Parts(Enrolments enrolments, EnrolmentCheck check, LifecycleGate gate,
    InFlightLandingStatePort landings, ReleaseEnds ends, ReleaseEntries entries, LockManager locks,
    ReportSink reports, ReportJournal journal, AuditSink audit, LongSupplier nanoTime, Pause pause) {

        /** @throws NullPointerException if a component is {@code null} */
        public Parts {
            Objects.requireNonNull(enrolments, "enrolments");
            Objects.requireNonNull(check, "check");
            Objects.requireNonNull(gate, "gate");
            Objects.requireNonNull(landings, "landings");
            Objects.requireNonNull(ends, "ends");
            Objects.requireNonNull(entries, "entries");
            Objects.requireNonNull(locks, "locks");
            Objects.requireNonNull(reports, "reports");
            Objects.requireNonNull(journal, "journal");
            Objects.requireNonNull(audit, "audit");
            Objects.requireNonNull(nanoTime, "nanoTime");
            Objects.requireNonNull(pause, "pause");
        }
    }

    /**
     * What a release did.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Released, LandingPending {
    }

    /**
     * The project is released.
     *
     * @param releasedAt the instant in the enrolment
     * @param recorded   whether this call recorded it; {@code false} for a project that was released already
     * @param left       what did not end; the release stays open for it and is not reported yet
     * @since 0.1
     */
    public record Released(Instant releasedAt, boolean recorded, List<NotEnded> left) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Released {
            Objects.requireNonNull(releasedAt, "releasedAt");
            left = List.copyOf(Objects.requireNonNull(left, "left"));
        }
    }

    /**
     * The release is refused {@link #LANDING_PENDING}: nothing was ended or recorded.
     *
     * @param landing the short landing that did not finish
     * @since 0.1
     */
    public record LandingPending(InFlightLanding landing) implements Outcome {

        /** @throws NullPointerException if the landing is {@code null} */
        public LandingPending {
            Objects.requireNonNull(landing, "landing");
        }

        /** @return the code of the refusal, {@link #LANDING_PENDING} */
        public String refusal() {
            return LANDING_PENDING;
        }
    }
}
