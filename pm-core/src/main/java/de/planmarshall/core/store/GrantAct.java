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
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;

import de.planmarshall.core.log.CoreLogMessages.INFO;
import de.planmarshall.core.log.CoreLogMessages.WARN;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditEvent.GrantScope;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.ProjectTarget;
import de.planmarshall.core.store.GrantRecord.Target;
import de.planmarshall.core.store.ScopeTransaction.StepHook;
import de.planmarshall.core.store.WaiverRecord.Operator;

/**
 * The operator's act {@code grant-access} (PM-SEC-2, PM-SEC-6; Store Schemas § Access Grant Record; CLI &amp; Security
 * § Cross-Project Access): it appends one {@link GrantRecord} to the grant store the act belongs to and mirrors the
 * line into the audit log as the {@code operator} record {@code access_granted}.
 * <p>
 * The act is the operator channel's alone. Nothing here is reachable from a workflow link or a primitive: the runtime
 * that executes the operator's request calls one of the three methods, {@link #grantToPlan} for a plan,
 * {@link #grantToStart} for a grant given once for a start, and {@link #grantToProject} for a grant given for the
 * project. Each refuses, writing nothing, a grant for the project of the store itself, for a project that is not
 * enrolled, for an organisation or a repository with another access than {@code read}, for a plan, a plan that
 * ended, and, for the project, a store that names no enrolment in force ({@link Refusal}).
 * <p>
 * The line and its audit record are one transaction of the scope: the record is owed by the transaction that appends
 * the line ({@link ScopeTransaction#owe}), so it is written into the journal before the store is touched. A journal
 * that cannot be written leaves no line, and a record the audit sink refuses stays owed in the journal until the
 * recovery of the scope hands it over, so no line exists without its record being durable.
 * <p>
 * The act is idempotent: a second act with the same target, access, reason and operator finds its line and appends
 * nothing. A plan's grant is stamped after the instant the plan was created, which is how the plan's store tells it
 * from the lines a start left there ({@link GrantLog.Lines#grantedSince(Instant)}).
 * <p>
 * The caller holds the lock of the scope the grant is written to (the plan's, or the workspace's for a start and for
 * the project) and has run its recovery; whether the plan ended is read from its status under that lock, and for a
 * plan without a live status from the project's archive, into which an ended plan is moved under the same lock.
 *
 * @since 0.1
 */
public final class GrantAct {

    private static final CuiLogger LOGGER = new CuiLogger(GrantAct.class);

    private static final String REQUEST = "request";

    private final Path base;
    private final String projectId;
    private final EnrolmentStore enrolments;
    private final Clock clock;
    private final StepHook hook;

    /**
     * Why a grant is refused. Nothing is written for a refused act.
     *
     * @since 0.1
     */
    public enum Refusal {
        /** The target is the project the grant store belongs to: a plan needs no grant for its own project. */
        OWN_PROJECT("own_project"),
        /** The target project is not enrolled on this machine. */
        PROJECT_NOT_ENROLLED("project_not_enrolled"),
        /**
         * The project has no enrolment in force its store can name, so a grant for it would count for nothing.
         * Enrolling the project records the instant only where the store has an identity record
         * ({@link ProjectStore#startEnrolment}); a store without one gets the instant at its creation.
         */
        ENROLMENT_NOT_IN_FORCE("enrolment_not_in_force"),
        /** The plan ended; a grant holds until the plan ends, so none is given after it. */
        PLAN_ENDED("plan_ended"),
        /** An organisation or a repository is granted for reading alone. */
        ACCESS_NOT_READ("access_not_read");

        private final String code;

        Refusal(String code) {
            this.code = code;
        }

        /** @return the code of the refusal in the answer of the act */
        public String code() {
            return code;
        }
    }

    /**
     * What the operator asks for: the target, the access, the reason, and who acts.
     *
     * @param target   the one target of the grant
     * @param access   the access to give
     * @param reason   the operator's reason, 1 to 2000 characters
     * @param operator who acts, and through which channel
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Request(Target target, Access access, String reason, Operator operator) {

        /** @throws NullPointerException if a component is {@code null} */
        public Request {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(access, "access");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(operator, "operator");
        }
    }

    /**
     * The answer of the act.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Granted, Refused {
    }

    /**
     * The grant holds.
     *
     * @param grant     the line of the store: the appended one, or the one an earlier identical act appended
     * @param appended  whether this act appended the line; {@code false} for a repeated act, which wrote nothing
     * @param effective whether the line grants already; {@code false} while its audit record is still owed, when the
     *                  journal of the scope stays open and the store is not verified: the recovery of the scope has
     *                  to hand the record over first, and neither another act nor a retry of the access helps
     * @since 0.1
     */
    public record Granted(GrantRecord grant, boolean appended, boolean effective) implements Outcome {

        /** @throws NullPointerException if the grant is {@code null} */
        public Granted {
            Objects.requireNonNull(grant, "grant");
        }
    }

    /**
     * The act was refused and wrote nothing.
     *
     * @param refusal why
     * @since 0.1
     */
    public record Refused(Refusal refusal) implements Outcome {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * @param base       the base directory of the runtime
     * @param projectId  the project whose grant stores the act writes
     * @param enrolments the enrolment store, which says whether a target project is enrolled
     * @param clock      the clock of the grant's instant and of the transaction
     */
    public GrantAct(Path base, String projectId, EnrolmentStore enrolments, Clock clock) {
        this(base, projectId, enrolments, clock, StepHook.NONE);
    }

    /**
     * An act whose transaction calls a hook between its steps, so a test can stop the write at a boundary as a killed
     * process stops it.
     */
    GrantAct(Path base, String projectId, EnrolmentStore enrolments, Clock clock, StepHook hook) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.enrolments = Objects.requireNonNull(enrolments, "enrolments");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.hook = Objects.requireNonNull(hook, "hook");
    }

    /**
     * Grants a plan an access outside its project, until the plan ends.
     *
     * @param transaction a transaction that holds the key of the plan's scope
     * @param auditSink   where the audit record of the grant is handed over
     * @param planId      the plan
     * @param request     what is granted
     * @return the grant, or the refusal; {@code plan_ended} also for a plan that lies in the project's archive
     * @throws IllegalArgumentException if the plan is neither live nor in the project's archive, or the reason
     *                                  breaks its length
     * @throws IllegalStateException    if the plan's status or the grant store does not match the digest sidecar of
     *                                  its scope: the phase and the creation instant decide the act, so nothing is
     *                                  written on a status no transaction wrote
     * @throws InternalFaultException   if the transaction does not hold the key of the plan's scope
     * @throws StoreRefusal             if the plan's status is unreadable
     * @throws UncheckedIOException     if a store cannot be read or written
     */
    public Outcome grantToPlan(LockTransaction transaction, AuditSink auditSink, String planId, Request request) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(request, REQUEST);
        var scope = JournalScope.plan(base, projectId, planId);
        var live = new WorkflowStatusStore(scope).readVerified();
        if (live.isEmpty()) {
            if (archived(planId)) {
                return refused(request, Refusal.PLAN_ENDED);
            }
            throw new IllegalArgumentException("The plan %s does not exist".formatted(planId));
        }
        var status = live.get();
        if (WorkflowStatus.TERMINAL_PHASES.contains(status.phase())) {
            return refused(request, Refusal.PLAN_ENDED);
        }
        var refusal = refusalOf(request).orElse(null);
        if (refusal != null) {
            return refused(request, refusal);
        }
        var createdAt = status.createdAt();
        var log = GrantLog.ofPlan(scope);
        return append(new Writing(transaction, auditSink, log), new GrantScope(projectId, planId, null), request,
                after(createdAt), lines -> lines.grantedSince(createdAt));
    }

    /**
     * Grants a start an access to a source outside the project, once: the line goes to the pending entry's store and
     * ends with the start.
     *
     * @param transaction a transaction that holds the key of the workspace scope
     * @param auditSink   where the audit record of the grant is handed over
     * @param entryId     the pending entry of the start
     * @param request     what is granted
     * @return the grant, or the refusal
     * @throws IllegalArgumentException if the entry does not exist, or the reason breaks its length
     * @throws IllegalStateException    if the grant store does not match the digest sidecar of its scope
     * @throws InternalFaultException   if the transaction does not hold the key of the workspace scope
     * @throws UncheckedIOException     if a store cannot be read or written
     */
    public Outcome grantToStart(LockTransaction transaction, AuditSink auditSink, EntryId entryId, Request request) {
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(request, REQUEST);
        var workspace = JournalScope.workspace(base, projectId);
        if (!Files.exists(new PendingEntryStore(workspace).store(entryId), LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("The pending entry %s does not exist".formatted(entryId));
        }
        var refusal = refusalOf(request).orElse(null);
        if (refusal != null) {
            return refused(request, refusal);
        }
        return append(new Writing(transaction, auditSink, GrantLog.ofEntry(workspace, entryId)),
                new GrantScope(projectId, null, entryId.value()), request, clock.instant(), GrantLog.Lines::records);
    }

    /**
     * Grants the project an access to a source outside it, for every later start: the line goes to the workspace's
     * store. The grant counts until the enrolment in force ends, so it is stamped after the instant that enrolment
     * began, and a line of an ended enrolment is no earlier act of it.
     *
     * @param transaction a transaction that holds the key of the workspace scope
     * @param auditSink   where the audit record of the grant is handed over
     * @param request     what is granted
     * @return the grant, or the refusal
     * @throws IllegalArgumentException if the reason breaks its length
     * @throws IllegalStateException    if the grant store does not match the digest sidecar of its scope
     * @throws InternalFaultException   if the transaction does not hold the key of the workspace scope
     * @throws UncheckedIOException     if a store cannot be read or written
     */
    public Outcome grantToProject(LockTransaction transaction, AuditSink auditSink, Request request) {
        Objects.requireNonNull(request, REQUEST);
        var refusal = refusalOf(request).orElse(null);
        if (refusal != null) {
            return refused(request, refusal);
        }
        var enrolledAt = new ProjectStore(base, projectId).enrolmentInForce().orElse(null);
        if (enrolledAt == null) {
            return refused(request, Refusal.ENROLMENT_NOT_IN_FORCE);
        }
        var log = GrantLog.ofWorkspace(JournalScope.workspace(base, projectId));
        return append(new Writing(transaction, auditSink, log), new GrantScope(projectId, null, null), request,
                after(enrolledAt), lines -> lines.grantedSince(enrolledAt));
    }

    /**
     * Whether the plan lies in the project's archive, where {@link PlanArchive} moves an ended plan under the lock of
     * its scope: such a plan ended, and its directory is read no further. The plan id was checked as an identifier
     * when its scope was named, so the path stays below the archive; a link of that name is no archived plan.
     */
    private boolean archived(String planId) {
        var directory = new ProjectStore(base, projectId).directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
        return Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS);
    }

    /** Now, or the first instant after the given one where the clock has not passed it. */
    private Instant after(Instant cut) {
        var now = clock.instant();
        return now.isAfter(cut) ? now : cut.plusMillis(1);
    }

    /** The refusals every store shares, decided before anything is written. */
    private Optional<Refusal> refusalOf(Request request) {
        if (request.target().provider() && request.access() != Access.READ) {
            return Optional.of(Refusal.ACCESS_NOT_READ);
        }
        if (request.target() instanceof ProjectTarget(var target)) {
            if (target.equals(projectId)) {
                return Optional.of(Refusal.OWN_PROJECT);
            }
            if (!enrolments.projectIds().contains(target)) {
                return Optional.of(Refusal.PROJECT_NOT_ENROLLED);
            }
        }
        return Optional.empty();
    }

    private static Refused refused(Request request, Refusal refusal) {
        LOGGER.warn(WARN.ACCESS_GRANT_REFUSED, request.target().name(), refusal.code());
        return new Refused(refusal);
    }

    /** Where one act writes: the caller's lock transaction and sink, and the store. */
    private record Writing(LockTransaction transaction, AuditSink auditSink, GrantLog log) {

        private Writing {
            Objects.requireNonNull(transaction, "transaction");
            Objects.requireNonNull(auditSink, "auditSink");
        }
    }

    /**
     * Appends the line unless the store holds the same act already. The store is read as the digest sidecar of its
     * scope verifies it: a line no transaction wrote is neither taken for an earlier act nor carried under a new
     * digest by this append.
     */
    private Outcome append(Writing writing, GrantScope scope, Request request, Instant at,
            Function<GrantLog.Lines, List<GrantRecord>> held) {
        var log = writing.log();
        var lines = log.readIfVerified().orElseThrow(() -> new IllegalStateException(
                "The grant store %s cannot be decided on: it does not match the digest sidecar of its scope"
                        .formatted(log.storePath())));
        var grant = GrantRecord.builder().target(request.target()).access(request.access()).reason(request.reason())
                .operator(request.operator()).at(at).build();
        var earlier = held.apply(lines).stream().filter(line -> sameAct(line, grant)).findFirst().orElse(null);
        if (earlier != null) {
            return new Granted(earlier, false, true);
        }
        var write = ScopeTransaction.open(writing.transaction(), log.scope(), writing.auditSink(), clock, hook);
        log.append(write, grant);
        var operator = grant.operator();
        write.owe(AuditEvent.accessGranted(scope,
                new AuditEvent.ActingOperator(operator.channel().wireName(), operator.deviceId(),
                        operator.osPrincipal()),
                AuditEvent.GrantedAccess.builder().target(grant.target().name()).access(grant.access().wireName())
                        .reason(grant.reason()).transactionId(write.recordId().value()).build()));
        write.commit();
        LOGGER.info(INFO.ACCESS_GRANTED, grant.access().wireName(), grant.target().name(), log.store());
        return new Granted(grant, true, log.readIfVerified().isPresent());
    }

    /** Two lines are the same act when they differ in their instant alone. */
    private static boolean sameAct(GrantRecord line, GrantRecord grant) {
        return line.toBuilder().at(grant.at()).build().equals(grant);
    }
}
