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
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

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
 * {@code epics/<epic_id>/chat/}, a decision's with the decision's scope, an entry's {@code pending/<entry_id>/chat/},
 * an ended plan's {@code archive/<plan_id>/chat/} and an ended epic's {@code epics/<epic_id>/chat/}.
 * <p>
 * A subject has one open chat at a time: opening a subject that already has an open chat answers that chat, and only a
 * closed chat lets the next open mint a new id. The record is replaced by atomic rename.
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

    private final Path root;

    /**
     * @param projectStoreRoot the per-project machine store root, {@code projects/<project_id>/}
     */
    public ChatRecordStore(Path projectStoreRoot) {
        this.root = Objects.requireNonNull(projectStoreRoot, "projectStoreRoot").toAbsolutePath().normalize();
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
                case WORKSPACE -> "workspace/" + DIRECTORY;
            };
            case START_PLAN, START_EPIC -> scope.requireType(ScopeType.WORKSPACE,
                    "pending/" + subject.id() + "/" + DIRECTORY);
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
     * @return the current record of the subject; empty when none was written
     * @throws StoreRefusal if the record exists and cannot be read or names another subject
     */
    public Optional<ChatRecord> current(Subject subject, Scope scope) {
        Objects.requireNonNull(subject, SUBJECT);
        Objects.requireNonNull(scope, SCOPE);
        var path = recordPath(subject, scope);
        if (!Files.exists(path)) {
            return Optional.empty();
        }
        try {
            var stored = ChatRecordCodec.read(path, Files.readAllBytes(path));
            if (!stored.subject().equals(subject)) {
                throw StoreRefusal.unreadable(path, ChatRecord.FORMAT_VERSION,
                        "the chat record names another subject: " + subject.id(), null);
            }
            return Optional.of(stored);
        } catch (IOException e) {
            throw new UncheckedIOException("Chat record cannot be read: " + path, e);
        }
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
    public synchronized ChatRecord open(Subject subject, Scope scope, String role) {
        Objects.requireNonNull(subject, SUBJECT);
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(role, "role");
        relativeDirectory(subject, scope);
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
        write(opened);
        return opened;
    }

    /**
     * Replaces the record at its subject's location by an atomic rename.
     *
     * @param chatRecord the record to write
     */
    public void write(ChatRecord chatRecord) {
        Objects.requireNonNull(chatRecord, "chatRecord");
        var path = recordPath(chatRecord.subject(), chatRecord.scope());
        var directory = path.getParent();
        var temporary = directory.resolve(path.getFileName() + ".tmp." + UUID.randomUUID());
        try {
            Files.createDirectories(directory);
            Files.write(temporary, ChatRecordCodec.write(chatRecord));
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Chat record cannot be written: " + path, e);
        } finally {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException _) {
                // The temporary file is beside the record and never read as the record; cleanup is best effort.
            }
        }
    }
}
