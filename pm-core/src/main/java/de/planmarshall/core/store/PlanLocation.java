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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The location of a plan or an epic by its identifier (Filesystem Layout § Plan &amp; Worktree Resolution,
 * Deterministic Location; § Plan &amp; Epic Archives): plans and epics share one project-wide namespace. A plan has
 * exactly one directory, so the answer is one of {@code live}, {@code archived}, {@code deleted} or {@code absent},
 * decided in that order, and a presence under both the live and the archived directory is a fault that is reported,
 * never arbitrated. An epic is located over the project's machine store ({@code epics/<epic_id>/}: the tombstone of
 * the cleanup, or the status) and the shared epic worktree's two ledger roots ({@code .marshall/epics/} and
 * {@code .marshall/archived-epics/}, whose readable header {@code epic.json} is the authority for a live or archived
 * epic); a plan that does not exist is looked up in the epic places and the same rules apply.
 * <ul>
 * <li>{@code live}: {@code plans/<plan_id>/mcp/status.json} exists and is readable; the plan's directory is the one it
 * lives in.</li>
 * <li>{@code archived}: {@code archive/<plan_id>/} holds the archived status, and the status is readable; the plan
 * ended, and the archive is read only for its callers.</li>
 * <li>{@code deleted}: {@code archive/<plan_id>/} holds the tombstone {@code deleted.json} the cleanup left
 * ({@link ArchiveTombstone}); the id stays taken and the caller reads the tombstone for its date.</li>
 * <li>{@code absent}: neither directory exists — the error code {@link #SCOPE_NOT_FOUND}.</li>
 * </ul>
 * An absent path is never an unreadable one (Missing Is Not Empty): a status that exists and cannot be read — the live
 * one and the archived one alike, whether its content is refused or the filesystem cannot deliver it — is
 * {@code unreadable} with its refusal, and so is a live directory that holds no status and an archive entry that holds
 * neither its status nor a tombstone; none of them is ever {@code absent} and an empty archive is never {@code archived}.
 * <p>
 * The same rule governs the two presence probes: a path is {@code absent} only when it is determined to be missing. The
 * probe treats every failure to read the path's attributes other than a missing file — a permission that hides an
 * ancestor, a link whose target is missing — as an undetermined presence, which is {@code unreadable}, never
 * {@code absent}; and because the parent is judged by the same probe, a parent that is a regular file or cannot be
 * judged keeps the answer undetermined.
 * <p>
 * A plan present under both directories is a fault, and the answer is that fault whether the live directory holds its
 * status or not: the fault is the two directories, which the resolver never arbitrates.
 * <p>
 * The resolver only reads. It writes nothing and rejects nothing itself: the refusal of a mutating call on an ended plan
 * belongs to that call's caller. An id outside the plan identifier grammar is refused before any path is read.
 *
 * @since 0.1
 */
public final class PlanLocation {

    /** The error code of an absent plan (MCP Tools Specification, closed error codes). */
    public static final String SCOPE_NOT_FOUND = "scope_not_found";

    private static final String STATUS = "mcp/status.json";
    private static final String TOMBSTONE = "deleted.json";
    private static final String DIRECTORY = "directory";
    private static final String ARCHIVED_LEDGER_UNREADABLE = "the archived epic ledger is unreadable: ";

    private final ProjectStore store;

    /**
     * @param store the project store the plans are looked up in
     */
    public PlanLocation(ProjectStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    /**
     * Locates a plan or an epic by its identifier: the two share one project-wide namespace, so the answer names
     * which kind holds the identifier.
     *
     * @param identifier the candidate plan or epic identifier
     * @return which of the locations the plan or epic has, a fault of a double presence, or the refusal of an
     *         unreadable status or of an existence that cannot be determined
     * @throws IllegalArgumentException if the identifier is not an identifier, or is the entry form; no path is read
     *                                  then
     */
    public Answer locate(String identifier) {
        var plan = locatePlan(identifier);
        return plan instanceof Absent ? locateEpic(identifier) : plan;
    }

    private Answer locatePlan(String planId) {
        var scope = store.planScope(planId);
        var liveDirectory = scope.pathBase();
        var archiveDirectory = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
        // The archive is probed first: a move that lands between the two probes then reads as archived, not as a fault
        // the plan never had.
        var archived = presence(archiveDirectory);
        var live = presence(liveDirectory);
        if (live == Presence.PRESENT && archived == Presence.PRESENT) {
            return new Fault(liveDirectory, archiveDirectory);
        }
        if (live == Presence.UNDETERMINED) {
            return unreadable(liveDirectory, "the plan directory's existence cannot be determined");
        }
        if (archived == Presence.UNDETERMINED) {
            return unreadable(archiveDirectory, "the archive entry's existence cannot be determined");
        }
        return statusAnswer(scope, archiveDirectory);
    }

    /**
     * Locates an epic by its identifier over the project's machine store ({@code epics/<epic_id>/}: the tombstone of
     * the cleanup, or the status that tells a created epic apart from no epic) and the shared epic worktree's two
     * ledger roots ({@code .marshall/epics/} and {@code .marshall/archived-epics/}, where a readable header
     * {@code epic.json} is the authority for a live or an archived epic). A machine tombstone is answered
     * {@link EpicDeleted} before any ledger is read; a readable header in the active root is {@link EpicLive}, one in
     * the archived root {@link EpicArchived}, and a status that has no readable header beside it answers by its
     * terminal reason. Anything that cannot be read or contradicts itself is {@link EpicUnreadable}.
     */
    private Answer locateEpic(String epicId) {
        var directory = store.directory(ProjectStore.Directory.EPICS).resolve(epicId);
        var machine = epicMachineState(directory, epicId);
        var answered = machine.answer();
        if (answered != null) {
            return answered;
        }
        return locateEpicLedger(epicId, directory, machine);
    }

    private EpicMachineState epicMachineState(Path directory, String epicId) {
        var directoryPresence = presence(directory);
        if (directoryPresence == Presence.UNDETERMINED) {
            return EpicMachineState.answered(
                    epicUnreadable(directory, "the epic directory's existence cannot be determined"));
        }
        if (directoryPresence == Presence.ABSENT) {
            return EpicMachineState.none();
        }
        var tombstone = directory.resolve(TOMBSTONE);
        var tombstonePresence = presence(tombstone);
        if (tombstonePresence == Presence.UNDETERMINED) {
            return EpicMachineState.answered(
                    epicUnreadable(tombstone, "the epic tombstone's existence cannot be determined"));
        }
        if (tombstonePresence == Presence.PRESENT) {
            return EpicMachineState.answered(new EpicDeleted(tombstone));
        }
        return epicStatusState(directory, epicId);
    }

    private EpicMachineState epicStatusState(Path directory, String epicId) {
        var statusFile = directory.resolve("status.json");
        var statusPresence = presence(statusFile);
        if (statusPresence == Presence.UNDETERMINED) {
            return EpicMachineState.answered(
                    epicUnreadable(statusFile, "the epic status's existence cannot be determined"));
        }
        if (statusPresence == Presence.ABSENT) {
            return EpicMachineState.answered(epicUnreadable(directory, "the epic directory holds no status.json"));
        }
        try {
            var scope = JournalScope.epic(store.base(), store.projectId(), epicId);
            var status = new WorkflowStatusStore(scope).read();
            if (status.isEmpty()) {
                return EpicMachineState.answered(
                        epicUnreadable(statusFile, "the epic status is absent or unreadable"));
            }
            return EpicMachineState.status(status.get().terminalReason());
        } catch (StoreRefusal refusal) {
            return EpicMachineState.answered(new EpicUnreadable(refusal));
        } catch (UncheckedIOException e) {
            return EpicMachineState.answered(epicUnreadable(statusFile, "the epic status cannot be read", e));
        }
    }

    private Answer locateEpicLedger(String epicId, Path machineDirectory, EpicMachineState machine) {
        final ProjectStore.IdentityRead identity;
        try {
            identity = store.readIdentity();
        } catch (UncheckedIOException e) {
            return epicUnreadable(store.identityFile(), "the project identity record cannot be read", e);
        }
        return switch (identity) {
            case ProjectStore.Unreadable(var refusal) -> new EpicUnreadable(refusal);
            case ProjectStore.Absent _ -> fallbackEpic(machineDirectory, machine);
            case ProjectStore.Present(var present) -> locateEpicLedger(present.projectRoot(), epicId,
                    machineDirectory, machine);
        };
    }

    private Answer locateEpicLedger(String projectRoot, String epicId, Path machineDirectory,
            EpicMachineState machine) {
        var sharedWorktree = Path.of(projectRoot).resolve(".marshall").resolve("local").resolve("worktrees")
                .resolve("_epics");
        var sharedPresence = presence(sharedWorktree);
        if (sharedPresence == Presence.UNDETERMINED) {
            return epicUnreadable(sharedWorktree, "the shared epic worktree cannot be read");
        }
        if (sharedPresence == Presence.ABSENT) {
            return fallbackEpic(machineDirectory, machine);
        }
        final EpicLedgerResolver resolver;
        final Path activeDirectory;
        try {
            resolver = new EpicLedgerResolver(sharedWorktree);
            activeDirectory = resolver.ledgerDirectory(epicId);
        } catch (IllegalArgumentException e) {
            return epicUnreadable(sharedWorktree, "the epic ledger location is unreadable: " + e.getMessage(), e);
        }
        var activePresence = presence(activeDirectory);
        if (activePresence == Presence.UNDETERMINED) {
            return epicUnreadable(activeDirectory, "the active epic directory's existence cannot be determined");
        }
        if (activePresence == Presence.PRESENT) {
            var activeAnswer = locateActiveEpic(activeDirectory, epicId);
            return activeAnswer instanceof EpicLive
                    ? checkArchivedContradiction(resolver, epicId, activeAnswer) : activeAnswer;
        }
        return locateArchivedEpic(resolver, epicId, machineDirectory, machine);
    }

    private static Answer locateActiveEpic(Path activeDirectory, String epicId) {
        var activeHeader = activeDirectory.resolve(EpicHeaderStore.FILE_NAME);
        var headerPresence = presence(activeHeader);
        if (headerPresence == Presence.UNDETERMINED) {
            return epicUnreadable(activeHeader, "the epic header's existence cannot be determined");
        }
        if (headerPresence == Presence.ABSENT) {
            return epicUnreadable(activeDirectory, "the active epic directory holds no header");
        }
        try {
            var content = StoreSnapshot.read(activeHeader).content();
            if (content.isEmpty()) {
                return epicUnreadable(activeHeader, "the epic header is absent or unreadable");
            }
            var header = EpicHeaderCodec.read(activeHeader, content.get());
            return header.epicId().equals(epicId) ? new EpicLive(activeDirectory)
                    : epicUnreadable(activeHeader, "the active epic directory holds another epic's header");
        } catch (StoreRefusal refusal) {
            return new EpicUnreadable(refusal);
        } catch (UncheckedIOException e) {
            return epicUnreadable(activeHeader, "the epic header cannot be read", e);
        }
    }

    private static Answer checkArchivedContradiction(EpicLedgerResolver resolver, String epicId,
            Answer activeAnswer) {
        var archivedRoot = archivedLedgerPath(resolver);
        try {
            return switch (resolver.lookupArchivedDirectory(epicId)) {
                case EpicLedgerResolver.ArchivedDirectory.Found(var directory) ->
                    epicUnreadable(directory, "the epic is readable in both the active and archived ledger roots");
                case EpicLedgerResolver.ArchivedDirectory.Indeterminate(var directory, var reason) ->
                    epicUnreadable(archivedRoot.resolve(directory),
                            ARCHIVED_LEDGER_UNREADABLE + reason);
                case EpicLedgerResolver.ArchivedDirectory.Absent _ -> activeAnswer;
            };
        } catch (IllegalArgumentException e) {
            return epicUnreadable(archivedRoot, ARCHIVED_LEDGER_UNREADABLE + e.getMessage(), e);
        } catch (UncheckedIOException e) {
            return epicUnreadable(archivedRoot, "the archived epic ledger cannot be listed", e);
        }
    }

    private static Answer locateArchivedEpic(EpicLedgerResolver resolver, String epicId, Path machineDirectory,
            EpicMachineState machine) {
        var archivedRoot = archivedLedgerPath(resolver);
        try {
            return switch (resolver.lookupArchivedDirectory(epicId)) {
                case EpicLedgerResolver.ArchivedDirectory.Found(var directory) -> new EpicArchived(directory);
                case EpicLedgerResolver.ArchivedDirectory.Absent _ -> fallbackEpic(machineDirectory, machine);
                case EpicLedgerResolver.ArchivedDirectory.Indeterminate(var directory, var reason) ->
                    epicUnreadable(archivedRoot.resolve(directory),
                            ARCHIVED_LEDGER_UNREADABLE + reason);
            };
        } catch (IllegalArgumentException e) {
            return epicUnreadable(archivedRoot, ARCHIVED_LEDGER_UNREADABLE + e.getMessage(), e);
        } catch (UncheckedIOException e) {
            return epicUnreadable(archivedRoot, "the archived epic ledger cannot be listed", e);
        }
    }

    private static Path archivedLedgerPath(EpicLedgerResolver resolver) {
        return resolver.worktreeRoot().resolve(LedgerPaths.ARCHIVED_DIRECTORY);
    }

    private static EpicUnreadable epicUnreadable(Path path, String detail) {
        return new EpicUnreadable(StoreRefusal.unreadable(path, WorkflowStatusCodec.FORMAT_VERSION, detail, null));
    }

    private static EpicUnreadable epicUnreadable(Path path, String detail, Throwable cause) {
        return new EpicUnreadable(StoreRefusal.unreadable(path, WorkflowStatusCodec.FORMAT_VERSION, detail, cause));
    }

    private static Answer fallbackEpic(Path machineDirectory, EpicMachineState machine) {
        if (!machine.statusPresent()) {
            return new Absent();
        }
        return machine.statusTerminal() == null ? new EpicLive(machineDirectory) : new EpicArchived(machineDirectory);
    }

    private record EpicMachineState(boolean statusPresent, @Nullable String statusTerminal,
    @Nullable Answer answer) {

        private static EpicMachineState answered(Answer answer) {
            return new EpicMachineState(false, null, answer);
        }

        private static EpicMachineState none() {
            return new EpicMachineState(false, null, null);
        }

        private static EpicMachineState status(@Nullable String terminal) {
            return new EpicMachineState(true, terminal, null);
        }
    }

    /**
     * The status decides, read through the snapshot so that a status that is a link with a missing target is a
     * failure and never a missing status: a plan whose status reads is live; for one whose status is absent the archive
     * is probed afresh — a move may have landed since the caller's first probe — and answers archived or deleted; when
     * the archive has none either, a live directory that is still there is unreadable (Missing Is Not Empty), and only
     * two determined-missing directories are {@code absent}. A status the filesystem refuses to deliver is unreadable
     * with its refusal, never an exception that escapes.
     */
    private static Answer statusAnswer(JournalScope scope, Path archiveDirectory) {
        var statusStore = new WorkflowStatusStore(scope);
        try {
            if (statusStore.read().isPresent()) {
                return new Live(scope.pathBase());
            }
        } catch (StoreRefusal e) {
            return new Unreadable(e);
        } catch (UncheckedIOException e) {
            return new Unreadable(StoreRefusal.unreadable(statusStore.store(), WorkflowStatusCodec.FORMAT_VERSION,
                    "the status exists and cannot be read", e));
        }
        var archived = presence(archiveDirectory);
        if (archived == Presence.UNDETERMINED) {
            return unreadable(archiveDirectory, "the archive entry's existence cannot be determined");
        }
        if (archived == Presence.PRESENT) {
            return archivedAnswer(archiveDirectory);
        }
        var live = presence(scope.pathBase());
        if (live == Presence.UNDETERMINED) {
            return unreadable(scope.pathBase(), "the plan directory's existence cannot be determined");
        }
        if (live == Presence.PRESENT) {
            return new Unreadable(StoreRefusal.unreadable(scope.pathBase(), WorkflowStatusCodec.FORMAT_VERSION,
                    "the plan directory holds no " + STATUS, null));
        }
        return new Absent();
    }

    private static Answer archivedAnswer(Path archiveDirectory) {
        var statusFile = archiveDirectory.resolve(STATUS);
        var status = presence(statusFile);
        if (status == Presence.UNDETERMINED) {
            return unreadable(statusFile, "the archived status's existence cannot be determined");
        }
        if (status == Presence.PRESENT) {
            try {
                var content = StoreSnapshot.read(statusFile).content();
                if (content.isPresent()) {
                    WorkflowStatusCodec.read(statusFile, content.get());
                    return new Archived(archiveDirectory);
                }
            } catch (StoreRefusal e) {
                return new Unreadable(e);
            } catch (UncheckedIOException e) {
                return new Unreadable(StoreRefusal.unreadable(statusFile, WorkflowStatusCodec.FORMAT_VERSION,
                        "the archived status exists and cannot be read", e));
            }
        }
        var tombstone = archiveDirectory.resolve(TOMBSTONE);
        var tombstonePresence = presence(tombstone);
        if (tombstonePresence == Presence.UNDETERMINED) {
            return unreadable(tombstone, "the tombstone's existence cannot be determined");
        }
        if (tombstonePresence == Presence.PRESENT) {
            return new Deleted(tombstone);
        }
        return new Unreadable(StoreRefusal.unreadable(archiveDirectory, WorkflowStatusCodec.FORMAT_VERSION,
                "the archive entry holds neither " + STATUS + " nor " + TOMBSTONE, null));
    }

    /**
     * Whether a path is present, determined to be missing, or undeterminable. Only a missing file whose parent chain is
     * intact decides absence: a failure the filesystem cannot judge — a permission that hides an ancestor — and a link
     * whose target is missing leave the answer undetermined, as does a parent that exists and is not a directory (a
     * filesystem can answer "no such file" for a path below a regular file, yet that says nothing about the entry). No
     * false {@code Files.exists} decides {@link Presence#ABSENT}: the parent is judged by the same probe, so an
     * undeterminable ancestor keeps the answer undetermined.
     */
    private static Presence presence(Path path) {
        try {
            Files.readAttributes(path, BasicFileAttributes.class);
            return Presence.PRESENT;
        } catch (NoSuchFileException _) {
            return determinedAbsent(path) ? Presence.ABSENT : Presence.UNDETERMINED;
        } catch (IOException _) {
            return Presence.UNDETERMINED;
        }
    }

    /**
     * A missing path is a determined absence unless it is a link, or a parent of it cannot be judged: the parent is put
     * to the same probe, so a determined-missing or a present directory keeps the absence, and a parent that is a
     * regular file or an undeterminable path makes the answer undeterminable.
     */
    private static boolean determinedAbsent(Path path) {
        if (Files.isSymbolicLink(path)) {
            return false;
        }
        var parent = path.getParent();
        if (parent == null) {
            return true;
        }
        return switch (presence(parent)) {
            case ABSENT -> true;
            case PRESENT -> Files.isDirectory(parent);
            case UNDETERMINED -> false;
        };
    }

    private static Unreadable unreadable(Path path, String detail) {
        return new Unreadable(StoreRefusal.unreadable(path, WorkflowStatusCodec.FORMAT_VERSION, detail, null));
    }

    /** The three answers a presence probe can give. */
    private enum Presence {
        PRESENT,
        ABSENT,
        UNDETERMINED
    }

    /**
     * Which of the locations a plan has, or why the question could not be answered.
     *
     * @since 0.1
     */
    public sealed interface Answer
            permits Live, Archived, Deleted, Absent, Unreadable, Fault, EpicLive, EpicArchived, EpicDeleted,
            EpicUnreadable {
    }

    /**
     * The plan is live; its directory lies under {@code plans/}.
     *
     * @param directory the plan's directory {@code plans/<plan_id>/}, absolute and normalized
     * @since 0.1
     */
    public record Live(Path directory) implements Answer {

        /** @throws NullPointerException if the directory is {@code null} */
        public Live {
            Objects.requireNonNull(directory, DIRECTORY);
        }
    }

    /**
     * The plan ended and is archived; its directory lies under {@code archive/} and is read only.
     *
     * @param directory the archived directory {@code archive/<plan_id>/}, absolute and normalized
     * @since 0.1
     */
    public record Archived(Path directory) implements Answer {

        /** @throws NullPointerException if the directory is {@code null} */
        public Archived {
            Objects.requireNonNull(directory, DIRECTORY);
        }
    }

    /**
     * The plan was deleted by the cleanup; only its tombstone remains.
     *
     * @param tombstone the tombstone {@code archive/<plan_id>/deleted.json}, whose date the caller reads
     * @since 0.1
     */
    public record Deleted(Path tombstone) implements Answer {

        /** @throws NullPointerException if the tombstone is {@code null} */
        public Deleted {
            Objects.requireNonNull(tombstone, "tombstone");
        }
    }

    /**
     * The plan does not exist: {@link PlanLocation#SCOPE_NOT_FOUND}.
     *
     * @since 0.1
     */
    public record Absent() implements Answer {
    }

    /**
     * The plan cannot be located as one of the four answers: a status that exists and cannot be read — from the store or
     * from the filesystem — a path whose existence cannot be determined, a live directory that holds no status, or an
     * archive entry that holds neither its status nor its tombstone.
     *
     * @param refusal the refusal, naming the file and why
     * @since 0.1
     */
    public record Unreadable(StoreRefusal refusal) implements Answer {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Unreadable {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * The plan is present under both {@code plans/} and {@code archive/}: a fault naming the id in both paths, never
     * arbitrated and never resolved to one of the two.
     *
     * @param liveDirectory    the directory under {@code plans/}
     * @param archiveDirectory the directory under {@code archive/}
     * @since 0.1
     */
    public record Fault(Path liveDirectory, Path archiveDirectory) implements Answer {

        /**
         * @throws NullPointerException if a directory is {@code null}
         * @throws IllegalArgumentException if the two directories name one path
         */
        public Fault {
            Objects.requireNonNull(liveDirectory, "liveDirectory");
            Objects.requireNonNull(archiveDirectory, "archiveDirectory");
            if (liveDirectory.equals(archiveDirectory)) {
                throw new IllegalArgumentException("A double presence names two directories: " + liveDirectory);
            }
        }
    }

    /**
     * The live epic is in the active epic ledger root; its machine store holds a non-terminal status.
     *
     * @param directory the epic's ledger directory {@code .marshall/epics/<epic_id>/}
     * @since 0.1
     */
    public record EpicLive(Path directory) implements Answer {

        /** @throws NullPointerException if the directory is {@code null} */
        public EpicLive {
            Objects.requireNonNull(directory, DIRECTORY);
        }
    }

    /**
     * The epic is archived, its ledger in the archived root or its machine store holding a terminal status.
     *
     * @param directory the epic's ledger directory or its machine store directory
     * @since 0.1
     */
    public record EpicArchived(Path directory) implements Answer {

        /** @throws NullPointerException if the directory is {@code null} */
        public EpicArchived {
            Objects.requireNonNull(directory, DIRECTORY);
        }
    }

    /**
     * The cleanup deleted the epic's machine store and left its tombstone.
     *
     * @param tombstone the tombstone {@code epics/<epic_id>/deleted.json}
     * @since 0.1
     */
    public record EpicDeleted(Path tombstone) implements Answer {

        /** @throws NullPointerException if the tombstone is {@code null} */
        public EpicDeleted {
            Objects.requireNonNull(tombstone, "tombstone");
        }
    }

    /**
     * The epic place cannot be read: an unreadable machine store, an unreadable ledger header or an unreadable root.
     *
     * @param refusal the refusal, naming the file and why
     * @since 0.1
     */
    public record EpicUnreadable(StoreRefusal refusal) implements Answer {

        /** @throws NullPointerException if the refusal is {@code null} */
        public EpicUnreadable {
            Objects.requireNonNull(refusal, "refusal");
        }
    }
}
