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

import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The canonical key of one transaction lock (PM-IMPL-7): its level in the total lock order, the file the lock
 * guards, and the id that orders keys within a level. The OS lock of a leaf key is taken on the sidecar
 * {@code <lockFile>.lock}, so a write of the guarded file does not release it (ADR 068). One factory exists per lock
 * of the runtime; each takes the
 * instance directory of the runtime (its base directory) and the identifiers of the lock and returns the fixed lock
 * path.
 * <p>
 * A store that is replaced by atomic rename is never locked itself, because the rename replaces the inode and a lock
 * on the old file excludes nobody; its key names a sibling lock file. The locks of a project lie below
 * {@code projects/<project_id>/locks/} and those of the machine stores below {@code locks/}, outside the directories
 * they protect, so archiving a plan directory or working on an epic in a worktree never splits a lock. The queue lock
 * of the machine scope lies below {@code machine/locks/} and the lock of an onboarding entry below
 * {@code onboardings/locks/}. Only the leaf keys name the guarded file (the audit log, a plan's mailbox, a task's
 * activity journal): a leaf file may be renamed (a rotation, the rewrite of a bounded journal), which is why its OS
 * lock is on the sidecar beside it.
 * <p>
 * Keys are ordered by level, then by {@link #id()}, then by lock path. The id is the plan id of a plan lock and the
 * epic id of an epic lock, so several of them sort lexicographically by that id. The id of a machine store lock is
 * its lock name below {@code locks/} without the extension, which sorts the machine store locks alphabetically by
 * lock path and the enrolment locks lexicographically by project id; comparing the paths themselves would sort
 * {@code ab.lock} after {@code ab-c.lock}. The lock path as last criterion makes the order total across projects and
 * consistent with {@link #equals(Object)}.
 *
 * @param level    the level of the lock in the total order
 * @param lockFile the absolute, normalized path of the file the lock guards; the OS lock of a leaf key is taken on
 *                 the sidecar {@code <lockFile>.lock}
 * @param id       what orders this key among the keys of its level
 * @since 0.1
 */
public record LockKey(LockLevel level, Path lockFile, String id) implements Comparable<LockKey> {

    /** The grammar of a project, plan and epic identifier. */
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z0-9][a-z0-9-]{1,62}[a-z0-9]");

    private static final Comparator<LockKey> TOTAL_ORDER = Comparator.comparing(LockKey::level)
            .thenComparing(LockKey::id)
            .thenComparing(key -> key.lockFile().toString());

    private static final String LOCK_DIRECTORY = "locks";
    private static final String LOCK_SUFFIX = ".lock";
    private static final String ENROLMENTS = "enrolments";
    private static final String MACHINE = "machine";
    private static final String ONBOARDINGS = "onboardings";
    private static final String STATE = "state";
    private static final String PLAN_ID_PARAM = "planId";

    /** The id of the machine queue lock; it orders the key among the queue locks of the projects. */
    private static final String MACHINE_QUEUE_ID = "machine/queue";

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the lock file is not an absolute, normalized path
     */
    public LockKey {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(lockFile, "lockFile");
        Objects.requireNonNull(id, "id");
        if (!lockFile.isAbsolute() || !lockFile.equals(lockFile.normalize())) {
            throw new IllegalArgumentException("Lock file must be an absolute, normalized path: " + lockFile);
        }
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the project's workspace scope
     */
    public static LockKey workspace(Path base, String projectId) {
        return ofProject(LockLevel.WORKSPACE, base, projectId, "workspace");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param planId    the plan
     * @return the key of the lock of the plan
     * @throws IllegalArgumentException if the project or plan id is not an identifier, or the plan id is the entry form
     */
    public static LockKey plan(Path base, String projectId, String planId) {
        return new LockKey(LockLevel.PLAN,
                projectLocks(base, projectId).resolve("plan-" + scopeIdentifier(planId, PLAN_ID_PARAM) + LOCK_SUFFIX),
                planId);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param epicId    the epic
     * @return the key of the lock of the epic
     * @throws IllegalArgumentException if the project or epic id is not an identifier, or the epic id is the entry form
     */
    public static LockKey epic(Path base, String projectId, String epicId) {
        return new LockKey(LockLevel.EPIC,
                projectLocks(base, projectId).resolve("epic-" + scopeIdentifier(epicId, "epicId") + LOCK_SUFFIX),
                epicId);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the git operations on the project's shared epic worktree
     */
    public static LockKey epicsWorktree(Path base, String projectId) {
        return ofProject(LockLevel.EPICS_WORKTREE, base, projectId, "epics-worktree");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the project's lesson store
     */
    public static LockKey lessonStore(Path base, String projectId) {
        return ofProject(LockLevel.LESSON_STORE, base, projectId, "lessons");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the project's local configuration
     */
    public static LockKey localConfiguration(Path base, String projectId) {
        return ofProject(LockLevel.LOCAL_CONFIGURATION, base, projectId, "local-config");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the project's derived facts
     */
    public static LockKey derivedFacts(Path base, String projectId) {
        return ofProject(LockLevel.DERIVED_FACTS, base, projectId, "derived-facts");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the project's build timings
     */
    public static LockKey buildTimings(Path base, String projectId) {
        return ofProject(LockLevel.BUILD_TIMINGS, base, projectId, "build-timings");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the project's task queue and its worker job records
     */
    public static LockKey queue(Path base, String projectId) {
        return ofProject(LockLevel.QUEUE, base, projectId, "queue");
    }

    /**
     * The scope lock of an onboarding entry of a project before its enrolment, which also guards the records of the
     * entry's probe jobs. It stands at the level of the workspace scope it becomes at the enrolment; entry locks are
     * ordered by their entry id.
     *
     * @param base    the base directory of the runtime
     * @param entryId the onboarding entry
     * @return the key of the lock {@code onboardings/locks/<entry_id>.lock}
     * @throws IllegalArgumentException if the entry id is not a valid identifier
     */
    public static LockKey onboardingEntry(Path base, String entryId) {
        return new LockKey(LockLevel.WORKSPACE, canonical(base).resolve(ONBOARDINGS).resolve(LOCK_DIRECTORY)
                .resolve(identifier(entryId, "entryId") + LOCK_SUFFIX), entryId);
    }

    /**
     * The queue lock of the machine scope, which guards the machine's task queue and the records of the jobs of the
     * machine scope (its probes, the steward's workers). It stands at the level of the queue lock of a project.
     *
     * @param base the base directory of the runtime
     * @return the key of the lock {@code machine/locks/queue.lock}
     */
    public static LockKey machineQueue(Path base) {
        return new LockKey(LockLevel.QUEUE, canonical(base).resolve(MACHINE).resolve(LOCK_DIRECTORY)
                .resolve("queue" + LOCK_SUFFIX), MACHINE_QUEUE_ID);
    }

    /**
     * The scope lock of the one machine scope, which guards its workflow state store and the stores written in the
     * same transaction. It stands at the level of the workspace scope lock, the other top-level scope.
     *
     * @param base the base directory of the runtime
     * @return the key of the lock {@code machine/locks/machine.lock}
     */
    public static LockKey machineScope(Path base) {
        return new LockKey(LockLevel.WORKSPACE, canonical(base).resolve(MACHINE).resolve(LOCK_DIRECTORY)
                .resolve(MACHINE + LOCK_SUFFIX), MACHINE);
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the build slot leases
     */
    public static LockKey buildSlots(Path base) {
        return ofMachineStore(base, "build-slots");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the fallback credential files
     */
    public static LockKey credentials(Path base) {
        return ofMachineStore(base, "credentials");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the key of the lock of the project's enrolment file and its sidecar
     */
    public static LockKey enrolment(Path base, String projectId) {
        var id = ENROLMENTS + "/" + identifier(projectId, "projectId");
        return new LockKey(LockLevel.MACHINE_STORE,
                machineLocks(base).resolve(ENROLMENTS).resolve(projectId + LOCK_SUFFIX), id);
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the harness enrolments and their sidecar
     */
    public static LockKey harnesses(Path base) {
        return ofMachineStore(base, "harnesses");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the client install records
     */
    public static LockKey installRecords(Path base) {
        return ofMachineStore(base, "install-records");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the harness icon store and its index, {@code locks/icons.lock}
     */
    public static LockKey icons(Path base) {
        return ofMachineStore(base, "icons");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the kit's registry, its vocabulary and the machine skill directory,
     *         {@code locks/kit.lock}
     */
    public static LockKey kit(Path base) {
        return ofMachineStore(base, "kit");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the machine configuration
     */
    public static LockKey machineConfiguration(Path base) {
        return ofMachineStore(base, "machine-config");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the merge queue
     */
    public static LockKey mergeQueue(Path base) {
        return ofMachineStore(base, "merge");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the machine's remembered consents
     */
    public static LockKey consents(Path base) {
        return ofMachineStore(base, "consents");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the operator's projects, {@code explorer.json}
     */
    public static LockKey explorer(Path base) {
        return ofMachineStore(base, "explorer");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the model catalogues of the machine and its projects
     */
    public static LockKey modelCatalogue(Path base) {
        return ofMachineStore(base, "model-catalogue");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the catalogue level files of the machine and of every project, with their
     *         sidecars, {@code locks/catalogues.lock}
     */
    public static LockKey catalogues(Path base) {
        return ofMachineStore(base, "catalogues");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the role assignments of the machine and its projects
     */
    public static LockKey roleAssignments(Path base) {
        return ofMachineStore(base, "role-assignments");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the model slot leases
     */
    public static LockKey modelSlots(Path base) {
        return ofMachineStore(base, "model-slots");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the review-bot rate windows
     */
    public static LockKey reviewBotWindows(Path base) {
        return ofMachineStore(base, "review-bot");
    }

    /**
     * @param base the base directory of the runtime
     * @return the key of the lock of the paired web devices
     */
    public static LockKey webDevices(Path base) {
        return ofMachineStore(base, "web-devices");
    }

    /**
     * @param base the base directory of the runtime
     * @return the leaf key of the audit log; its OS lock is taken on the sidecar beside the append-only log, so a
     *         write of the log does not release it
     */
    public static LockKey auditLog(Path base) {
        return new LockKey(LockLevel.LEAF, canonical(base).resolve("logs").resolve("audit.jsonl"), "audit");
    }

    /**
     * @param base the base directory of the runtime
     * @return the leaf key of the report journal {@code state/reports.jsonl}; its OS lock is taken on the sidecar
     *         beside the append-only journal, so a write of the journal does not release it
     */
    public static LockKey reports(Path base) {
        return new LockKey(LockLevel.LEAF, canonical(base).resolve(STATE).resolve("reports.jsonl"), "reports");
    }

    /**
     * @param base the base directory of the runtime
     * @return the leaf key of the cleanup journal {@code state/cleanup.jsonl}; its OS lock is taken on the sidecar
     *         beside the append-only journal, so a write of the journal does not release it
     */
    public static LockKey cleanup(Path base) {
        return new LockKey(LockLevel.LEAF, canonical(base).resolve(STATE).resolve("cleanup.jsonl"), "cleanup");
    }

    /**
     * @param base the base directory of the runtime
     * @return the leaf key of the usage-aggregate journal {@code state/usage-aggregate.jsonl}; its OS lock is taken on
     *         the sidecar beside the append-only journal, so a write of the journal does not release it
     */
    public static LockKey usageAggregate(Path base) {
        return new LockKey(LockLevel.LEAF, canonical(base).resolve(STATE).resolve("usage-aggregate.jsonl"),
                "usage-aggregate");
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param planId    the plan
     * @return the leaf key of the plan's mailbox; its OS lock is taken on the sidecar beside the append-only mailbox,
     *         so a write of the mailbox does not release it
     * @throws IllegalArgumentException if the project or plan id is not an identifier, or the plan id is the entry form
     */
    public static LockKey mailbox(Path base, String projectId, String planId) {
        var mailbox = projectStore(base, projectId).resolve("plans").resolve(scopeIdentifier(planId, PLAN_ID_PARAM))
                .resolve("mcp").resolve("mailbox.jsonl");
        return new LockKey(LockLevel.LEAF, mailbox, planId);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param planId    the plan
     * @return the leaf key of the plan's evidence failure ledger {@code evidence/failures.jsonl}; its OS lock is taken
     *         on the sidecar beside the append-only ledger
     * @throws IllegalArgumentException if the project or plan id is not an identifier, or the plan id is the entry form
     */
    public static LockKey evidenceFailures(Path base, String projectId, String planId) {
        var failures = projectStore(base, projectId).resolve("plans").resolve(scopeIdentifier(planId, PLAN_ID_PARAM))
                .resolve("evidence").resolve("failures.jsonl");
        return new LockKey(LockLevel.LEAF, failures, "evidence-failures/" + planId);
    }

    /**
     * Compares in the total lock order: the level first, then the id, then the lock path.
     */
    @Override
    public int compareTo(LockKey other) {
        return TOTAL_ORDER.compare(this, other);
    }

    private static LockKey ofProject(LockLevel level, Path base, String projectId, String name) {
        return new LockKey(level, projectLocks(base, projectId).resolve(name + LOCK_SUFFIX), projectId);
    }

    private static LockKey ofMachineStore(Path base, String name) {
        return new LockKey(LockLevel.MACHINE_STORE, machineLocks(base).resolve(name + LOCK_SUFFIX), name);
    }

    private static Path projectLocks(Path base, String projectId) {
        return projectStore(base, projectId).resolve(LOCK_DIRECTORY);
    }

    /**
     * The per-project machine store, the directory every lock key of a project and every store of a project lie
     * below. It is public so a store of another package resolves its directory with the one path grammar of this type.
     *
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the per-project machine store {@code projects/<project_id>/}, absolute and normalized
     * @throws IllegalArgumentException if the project id is not a valid identifier
     */
    public static Path projectStore(Path base, String projectId) {
        return canonical(base).resolve("projects").resolve(identifier(projectId, "projectId"));
    }

    private static Path machineLocks(Path base) {
        return canonical(base).resolve(LOCK_DIRECTORY);
    }

    private static Path canonical(Path base) {
        return Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
    }

    /**
     * An identifier becomes a path segment, so one outside the grammar is refused before it reaches a path. The
     * records of this package that carry an identifier validate it here, so the grammar has one definition.
     */
    static String identifier(String value, String name) {
        Objects.requireNonNull(value, name);
        if (!IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a valid identifier for " + name + ": " + value);
        }
        return value;
    }

    /**
     * The identifier of a plan, an epic or a plan's mailbox. The entry form is refused: a pending entry owns that id
     * (ADR {@code core-store/092}), so a plan, an epic or a mailbox carrying it would shadow the entry in the question
     * reader. The entry lock keeps the shared {@link #identifier} and accepts the entry form.
     */
    private static String scopeIdentifier(String value, String name) {
        var checked = identifier(value, name);
        if (EntryId.parse(checked).isPresent()) {
            throw new IllegalArgumentException(
                    "The entry form is reserved for a pending entry, so it is no " + name + ": " + value);
        }
        return checked;
    }

    /**
     * Whether a value is an identifier in the one grammar of a project and an entry, without building a lock key for
     * it. The grammar alone does not tell a plan, an epic or a mailbox from an entry: those three refuse the entry form
     * in their factories (ADR {@code core-store/092}), so this predicate answers {@code true} for an id they refuse.
     *
     * @param value a candidate; may be {@code null}
     * @return whether the value is an identifier of the closed grammar
     * @since 0.1
     */
    public static boolean isIdentifier(@Nullable String value) {
        return value != null && IDENTIFIER.matcher(value).matches();
    }
}
