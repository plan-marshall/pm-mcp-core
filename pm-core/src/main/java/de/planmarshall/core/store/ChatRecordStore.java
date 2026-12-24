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
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.store.ChatRecord.Scope;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.State;
import de.planmarshall.core.store.ChatRecord.Subject;

/**
 * The chat record store: one record {@code chat-<subject_kind>-<subject_id>.json} per subject at the subject's stated
 * chat directory (state-catalogue.adoc § Transcript; Store Schemas § Chat Records).
 * <p>
 * The subject-to-directory mapping is stated once here and the transcript location resolver of the later chat plans
 * reuses it: a plan's chat is {@code plans/<plan_id>/chat/}, an epic's (and its decomposition's and its register's)
 * {@code epics/<epic_id>/chat/}, a decision's with the decision's scope (a plan's, an epic's, an entry's
 * {@code pending/<entry_id>/chat/}, or the setup's {@code workspace/chat/}), an entry's
 * {@code pending/<entry_id>/chat/}, an ended plan's {@code archive/<plan_id>/chat/} and an ended epic's
 * {@code epics/<epic_id>/chat/}. The machine scope has no chat directory: it takes no operator decision, so no scope
 * type names it and a record cannot express it.
 * <p>
 * A subject has one open chat at a time: opening a subject that already has an open chat answers that chat, and only a
 * closed chat lets the next open mint a new id. The read-check-write of open, close and write is serialized per record
 * through an in-process lock shared by every store instance that addresses the same record and the record's sibling
 * {@code .lock} file, and the record is written to a synced temporary file, atomically renamed and its directory
 * forced to disk. A close whose directory force failed is remembered with the id of the chat it closed, so the retry
 * of that close answers its record, and a later close of a chat opened since closes that chat.
 *
 * @since 0.1
 */
public final class ChatRecordStore {

    /** The chat directory's name below a scope directory. */
    public static final String DIRECTORY = "chat";

    /** The prefix of a record's file name inside the chat directory. */
    public static final String FILE_PREFIX = "chat-";

    /** The suffix of a record's file name inside the chat directory. */
    public static final String FILE_SUFFIX = ".json";

    private static final String SUBJECT = "subject";
    private static final String SCOPE = "scope";
    private static final String EPICS = "epics/";
    private static final String PENDING = "pending/";

    private static final ConcurrentHashMap<Path, ReentrantLock> LOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Path, ChatRecord> UNFORCED_CLOSES = new ConcurrentHashMap<>();

    private final Path root;
    private final DirectoryForce directoryForce;

    /**
     * @param projectStoreRoot the per-project machine store root, {@code projects/<project_id>/}
     * @throws IllegalArgumentException if the root lies inside the git-tracked tree of the ledgers, where no chat
     *                                  record is kept
     */
    public ChatRecordStore(Path projectStoreRoot) {
        this(projectStoreRoot, SyncedFiles::forceDirectory);
    }

    /**
     * @param projectStoreRoot the per-project machine store root
     * @param directoryForce   what forces a chat directory to disk after a record was replaced
     */
    ChatRecordStore(Path projectStoreRoot, DirectoryForce directoryForce) {
        this.root = ChatTranscriptLocation.outsideLedgerTree(
                Objects.requireNonNull(projectStoreRoot, "projectStoreRoot"));
        this.directoryForce = Objects.requireNonNull(directoryForce, "directoryForce");
    }

    /** Forces a directory to disk; the seam through which a test makes the force fail. */
    @FunctionalInterface
    interface DirectoryForce {

        /**
         * @param directory the directory to force
         * @throws IOException if the directory cannot be forced
         */
        void force(Path directory) throws IOException;
    }

    /**
     * @param subject a chat subject
     * @param scope   the subject's scope
     * @return the chat directory relative to the project store root
     * @throws IllegalArgumentException if the subject and scope are not a valid pair of the mapping
     */
    public static String relativeDirectory(Subject subject, Scope scope) {
        Objects.requireNonNull(subject, SUBJECT);
        Objects.requireNonNull(scope, SCOPE);
        return switch (subject.kind()) {
            case PLAN -> sameNamed(scope, ScopeType.PLAN, subject.id(), "plans/" + subject.id() + "/" + DIRECTORY);
            case EPIC -> sameNamed(scope, ScopeType.EPIC, subject.id(), EPICS + subject.id() + "/" + DIRECTORY);
            case DECOMPOSITION_DRAFT, REGISTER, REGISTER_ITEM -> scope.requireType(ScopeType.EPIC,
                    EPICS + scope.id() + "/" + DIRECTORY);
            case DECISION -> switch (scope.type()) {
                case PLAN -> "plans/" + scope.id() + "/" + DIRECTORY;
                case EPIC -> EPICS + scope.id() + "/" + DIRECTORY;
                case ENTRY -> PENDING + scope.id() + "/" + DIRECTORY;
                case WORKSPACE -> "workspace/" + DIRECTORY;
            };
            case START_PLAN, START_EPIC -> scope.requireType(ScopeType.WORKSPACE,
                    PENDING + subject.id() + "/" + DIRECTORY);
            case ENDED_PLAN -> scope.requireType(ScopeType.WORKSPACE,
                    "archive/" + subject.id() + "/" + DIRECTORY);
            case ENDED_EPIC -> scope.requireType(ScopeType.WORKSPACE,
                    EPICS + subject.id() + "/" + DIRECTORY);
        };
    }

    private static String sameNamed(Scope scope, ScopeType type, String id, String relative) {
        if (scope.type() != type || !id.equals(scope.id())) {
            throw new IllegalArgumentException(
                    "A subject of scope '%s' needs the scope of that id: %s".formatted(type.wireName(), id));
        }
        return relative;
    }

    /**
     * @param subject a chat subject
     * @param scope   the subject's scope
     * @return the chat directory, absolute and normalized
     */
    public Path chatDirectory(Subject subject, Scope scope) {
        return root.resolve(relativeDirectory(subject, scope));
    }

    /**
     * The record file name of one subject in its chat directory: {@code chat-<kind>-<id>.json}, so two subjects
     * sharing one chat directory keep one record each.
     *
     * @param subject a chat subject
     * @return the record file name
     */
    public static String recordFileName(Subject subject) {
        Objects.requireNonNull(subject, SUBJECT);
        return FILE_PREFIX + subject.kind().wireName() + "-" + subject.id() + FILE_SUFFIX;
    }

    /**
     * @param subject a chat subject
     * @param scope   the subject's scope
     * @return the chat record file, absolute and normalized
     */
    public Path recordPath(Subject subject, Scope scope) {
        return chatDirectory(subject, scope).resolve(recordFileName(subject));
    }

    /**
     * @param subject a chat subject
     * @param scope   the subject's scope
     * @return the current record of the subject; empty when none was written, and when the record is the closed
     *         chat of a pending entry that moved here with the entry: that chat is history of the entry, and the
     *         subject has had no chat in this scope yet
     * @throws StoreRefusal     if the record exists and cannot be read or names another subject or scope
     * @throws UncheckedIOException if the record exists and cannot be read, including a link whose target is missing
     */
    public Optional<ChatRecord> current(Subject subject, Scope scope) {
        Objects.requireNonNull(subject, SUBJECT);
        Objects.requireNonNull(scope, SCOPE);
        var path = recordPath(subject, scope);
        var content = StoreSnapshot.read(path).content();
        if (content.isEmpty()) {
            return Optional.empty();
        }
        var stored = ChatRecordCodec.read(path, content.get());
        if (stored.subject().equals(subject) && !stored.scope().equals(scope)
                && stored.scope().type() == ScopeType.ENTRY && !stored.isOpen()) {
            return Optional.empty();
        }
        if (!stored.subject().equals(subject) || !stored.scope().equals(scope)) {
            throw StoreRefusal.unreadable(path, ChatRecord.FORMAT_VERSION,
                    "the chat record names another subject or scope: " + subject.id(), null);
        }
        return Optional.of(stored);
    }

    /**
     * The open chats kept with a pending entry: the chat about its start and the chats inside its decisions, which
     * all lie in {@code pending/<entry_id>/chat/} and move or go with the entry.
     *
     * @param entryId a pending entry
     * @return the open chat records of the entry's chat directory, ordered by their file names; empty when the
     *         directory does not exist
     * @throws StoreRefusal         if a record cannot be read
     * @throws UncheckedIOException if the directory or a record cannot be read
     */
    public List<ChatRecord> openOfEntry(String entryId) {
        Objects.requireNonNull(entryId, "entryId");
        var directory = root.resolve(PENDING + new Scope(ScopeType.ENTRY, entryId).id() + "/" + DIRECTORY);
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        List<Path> files;
        try (var listing = Files.list(directory)) {
            files = listing.filter(ChatRecordStore::isRecordFile).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The chat directory cannot be read: " + directory, e);
        }
        var open = new ArrayList<ChatRecord>();
        for (var file : files) {
            StoreSnapshot.read(file).content().map(content -> ChatRecordCodec.read(file, content))
                    .filter(ChatRecord::isOpen).ifPresent(open::add);
        }
        return List.copyOf(open);
    }

    private static boolean isRecordFile(Path file) {
        var name = String.valueOf(file.getFileName());
        return name.startsWith(FILE_PREFIX) && name.endsWith(FILE_SUFFIX);
    }

    /**
     * Opens the subject's chat, or answers the chat that is already open for the subject. The chat id is minted
     * randomly at the first open and never reused.
     *
     * @param subject the subject the chat is about
     * @param scope   the subject's scope
     * @param role    the routed planning role
     * @return the open chat record
     */
    public ChatRecord open(Subject subject, Scope scope, String role) {
        Objects.requireNonNull(subject, SUBJECT);
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(role, "role");
        var path = recordPath(subject, scope);
        return locked(path, () -> {
            var existing = current(subject, scope);
            if (existing.isPresent() && existing.get().isOpen()) {
                return existing.get();
            }
            var opened = ChatRecord.builder()
                    .chatId(ChatId.random())
                    .subject(subject)
                    .role(role)
                    .scope(scope)
                    .state(State.OPEN)
                    .build();
            UNFORCED_CLOSES.remove(path);
            writeLocked(path, opened, false);
            return opened;
        });
    }

    /**
     * Closes the subject's open chat as ended or proposed under the same lock as {@link #open}, so a concurrent open
     * never races the read-check-write of the close.
     *
     * @param subject the subject the chat is about
     * @param scope   the subject's scope
     * @param state   the closed state, {@code ended} or {@code proposed}
     * @return the closed chat record
     * @throws IllegalArgumentException if the state is {@code open}
     * @throws IllegalStateException    if the subject has no open chat
     */
    public ChatRecord close(Subject subject, Scope scope, State state) {
        Objects.requireNonNull(subject, SUBJECT);
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(state, "state");
        if (state == State.OPEN) {
            throw new IllegalArgumentException("A chat closes as ended or proposed, not open");
        }
        var path = recordPath(subject, scope);
        return locked(path, () -> {
            var current = current(subject, scope)
                    .orElseThrow(() -> new IllegalStateException("the chat is not open: " + subject.id()));
            if (current.state() == state) {
                UNFORCED_CLOSES.remove(path);
                return current;
            }
            var unforced = UNFORCED_CLOSES.remove(path);
            if (unforced != null && unforced.chatId().equals(current.chatId())) {
                return unforced;
            }
            if (!current.isOpen()) {
                throw new IllegalStateException("the chat is not open: " + subject.id());
            }
            var closed = current.toBuilder().state(state).build();
            writeLocked(path, closed, true);
            return closed;
        });
    }

    /**
     * Replaces the record at its subject's location by a synced temporary file and an atomic rename, then forces the
     * directory to disk.
     *
     * @param chatRecord the record to write
     */
    public void write(ChatRecord chatRecord) {
        Objects.requireNonNull(chatRecord, "chatRecord");
        var path = recordPath(chatRecord.subject(), chatRecord.scope());
        locked(path, () -> {
            writeLocked(path, chatRecord, false);
            return null;
        });
    }

    private void writeLocked(Path path, ChatRecord chatRecord, boolean trackUnforcedClose) {
        var directory = path.getParent();
        var temporary = directory.resolve(path.getFileName() + ".tmp." + UUID.randomUUID());
        try {
            Files.createDirectories(directory);
            try {
                SyncedFiles.writeNew(temporary, ChatRecordCodec.write(chatRecord));
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Chat record cannot be written: " + path, e);
        }
        try {
            directoryForce.force(directory);
        } catch (IOException e) {
            if (trackUnforcedClose) {
                UNFORCED_CLOSES.put(path, chatRecord);
            }
            throw new UncheckedIOException(
                    "Chat record was replaced, but its directory cannot be forced to disk: " + path, e);
        }
    }

    private static <T> T locked(Path path, Supplier<T> action) {
        var inProcess = lock(path);
        inProcess.lock();
        try {
            requireScopeDirectory(path);
            Files.createDirectories(path.getParent());
            try (var channel = FileChannel.open(lockFile(path), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                var fileLock = channel.lock();
                try {
                    return action.get();
                } finally {
                    fileLock.release();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Chat record cannot be locked: " + path, e);
        } finally {
            inProcess.unlock();
        }
    }

    private static void requireScopeDirectory(Path path) {
        var scopeDirectory = path.getParent().getParent();
        if (!Files.isDirectory(scopeDirectory)) {
            throw new IllegalStateException("the chat scope directory does not exist: " + scopeDirectory);
        }
    }

    private static Path lockFile(Path path) {
        return path.resolveSibling(path.getFileName() + ".lock");
    }

    private static ReentrantLock lock(Path path) {
        return LOCKS.computeIfAbsent(path, key -> new ReentrantLock());
    }
}
