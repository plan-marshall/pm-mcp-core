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
import java.util.Objects;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;

/**
 * The location of one chat subject's transcript in the per-project machine store (State Catalogue § Chatting with the
 * Planning Role, Transcript; Store Schemas § Chat Records).
 * <p>
 * The subject-to-directory mapping is the one {@link ChatRecordStore#relativeDirectory(ChatRecord.Subject,
 * ChatRecord.Scope)} states and is delegated rather than restated: a plan's transcript lies in
 * {@code plans/<plan_id>/chat/}, an epic's (and its decomposition draft's, its register's and its item's) in
 * {@code epics/<epic_id>/chat/}, a decision's with the decision's scope ({@link #ofDecision}), a start's entry in
 * {@code pending/<entry_id>/chat/}, an ended plan's in {@code archive/<plan_id>/chat/} and an ended epic's in
 * {@code epics/<epic_id>/chat/}. The chat record of the same subject lies in the same directory.
 * <p>
 * A transcript is kept in the machine store alone and is sent nowhere else:
 * <ul>
 * <li>never in a ledger: {@link #directory(Path)} refuses a store root inside the git-tracked tree
 * {@value #LEDGER_TREE}, and {@link #directoryOutside(Path, Path)} refuses a location at or below a ledger directory
 * the caller resolved, so an epic's {@code epics/<epic_id>/chat/} is the machine store's and never the ledger's
 * {@code .marshall/epics/<epic_id>/};</li>
 * <li>never a source and never a task input: no location of the mapping lies in a source directory, a source file
 * is named relative to its source directory and a task input relative to its checkout, neither of which a path can
 * leave, and the store that moves an entry copies the transcript into the new scope's {@code chat/} and never into
 * its sources; the transcript window reaches the chat's own worker only;</li>
 * <li>a decision of the machine scope has no location: the machine scope takes no operator decision and offers no
 * chat ({@link #ofDecision}).</li>
 * </ul>
 *
 * @param subject the chat subject
 * @param scope   the subject's scope, which locates the transcript
 * @since 0.1
 */
public record ChatTranscriptLocation(ChatRecord.Subject subject, ChatRecord.Scope scope) {

    /** The prefix of a transcript file name. */
    public static final String FILE_PREFIX = "turns-";

    /** The suffix of a transcript file name. */
    public static final String FILE_SUFFIX = ".jsonl";

    /** The git-tracked tree of a checkout that holds the ledgers; no transcript lies in it. */
    public static final String LEDGER_TREE = ".marshall";

    private static final String IN_LEDGER = "a transcript is never kept in a ledger: ";

    private static final String NO_MACHINE_CHAT =
            "the %s scope takes no operator decision, so it offers no chat and keeps no transcript";

    /**
     * @throws NullPointerException     if the subject or the scope is {@code null}
     * @throws IllegalArgumentException if the subject and scope are not a valid pair of the mapping
     */
    public ChatTranscriptLocation {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(scope, "scope");
        ChatRecordStore.relativeDirectory(subject, scope);
    }

    /**
     * @param subject a chat subject
     * @param scope   the subject's scope
     * @return the location of that subject's transcript
     */
    public static ChatTranscriptLocation of(ChatRecord.Subject subject, ChatRecord.Scope scope) {
        return new ChatTranscriptLocation(subject, scope);
    }

    /**
     * The location of a decision's transcript: with the decision, in the chat directory of the scope that asked it.
     * A plan's decision lies in the plan, an epic's in the epic, a decision of a start's pending entry in the entry
     * ({@code pending/<entry_id>/chat/}) and a decision of the project's setup in {@code workspace/chat/}.
     *
     * @param decisionId the decision
     * @param scopeType  the journal scope the decision is asked in
     * @param scopeId    the plan or epic id; {@code null} for the workspace scope
     * @param entryId    the pending entry of a start whose decision it is; {@code null} for every other decision
     * @return the location of the decision's transcript
     * @throws NullPointerException     if the decision or the scope type is {@code null}
     * @throws IllegalArgumentException if the scope is the machine scope or the lesson store, which take no operator
     *                                  decision and offer no chat, if an entry is named outside the workspace scope,
     *                                  or if the scope id does not fit the scope type
     */
    public static ChatTranscriptLocation ofDecision(String decisionId, JournalScopeType scopeType,
            @Nullable String scopeId, @Nullable EntryId entryId) {
        Objects.requireNonNull(decisionId, "decisionId");
        Objects.requireNonNull(scopeType, "scopeType");
        if (entryId != null && scopeType != JournalScopeType.WORKSPACE) {
            throw new IllegalArgumentException("a pending entry belongs to the workspace scope, not to "
                    + scopeType.wireName());
        }
        var scope = switch (scopeType) {
            case PLAN -> new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, scopeId);
            case EPIC -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, scopeId);
            case WORKSPACE -> entryId == null
                    ? new ChatRecord.Scope(ChatRecord.ScopeType.WORKSPACE, scopeId)
                    : new ChatRecord.Scope(ChatRecord.ScopeType.ENTRY, entryId.value());
            case MACHINE, LESSONS -> throw new IllegalArgumentException(NO_MACHINE_CHAT.formatted(
                    scopeType.wireName()));
        };
        return new ChatTranscriptLocation(new ChatRecord.Subject(ChatRecord.SubjectKind.DECISION, decisionId), scope);
    }

    /**
     * @param chatId a chat id
     * @return the transcript file name of that chat inside its subject's chat directory
     */
    public static String transcriptFileName(ChatId chatId) {
        Objects.requireNonNull(chatId, "chatId");
        return FILE_PREFIX + chatId.value() + FILE_SUFFIX;
    }

    /**
     * @return the chat directory relative to the project store root
     */
    public String relativeDirectory() {
        return ChatRecordStore.relativeDirectory(subject, scope);
    }

    /**
     * @param projectStoreRoot the per-project machine store root
     * @return the chat directory, absolute and normalized
     * @throws IllegalArgumentException if the directory lies inside the git-tracked tree {@value #LEDGER_TREE}, where
     *                                  the ledgers are kept, by its name or through a link
     */
    public Path directory(Path projectStoreRoot) {
        Objects.requireNonNull(projectStoreRoot, "projectStoreRoot");
        return outsideLedgerTree(projectStoreRoot.resolve(relativeDirectory()));
    }

    /**
     * The check every store of a chat applies to its root and to a chat's directory: the record's as the
     * transcript's. The path is judged by its name and by where it really lies, so no link leads into the tree.
     *
     * @param path the per-project machine store root, or a chat directory below it
     * @return the path, absolute and normalized
     * @throws IllegalArgumentException if the path lies inside the git-tracked tree {@value #LEDGER_TREE}
     * @throws UncheckedIOException     if the path exists and its real location cannot be read
     */
    static Path outsideLedgerTree(Path path) {
        var absolute = path.toAbsolutePath().normalize();
        if (inLedgerTree(absolute) || inLedgerTree(realLocation(absolute))) {
            throw new IllegalArgumentException(IN_LEDGER + absolute);
        }
        return absolute;
    }

    private static boolean inLedgerTree(Path path) {
        return StreamSupport.stream(path.spliterator(), false).anyMatch(name -> LEDGER_TREE.equals(name.toString()));
    }

    /** @return where the path really lies: the real path of its nearest existing ancestor, and the rest below it */
    private static Path realLocation(Path path) {
        var existing = path;
        while (existing.getParent() != null && !Files.exists(existing)) {
            existing = existing.getParent();
        }
        try {
            return existing.toRealPath().resolve(existing.relativize(path)).normalize();
        } catch (IOException e) {
            throw new UncheckedIOException("The real location of the store cannot be read: " + path, e);
        }
    }

    /**
     * Resolves the chat directory and refuses it where it lies in a ledger.
     *
     * @param projectStoreRoot the per-project machine store root
     * @param ledgerDirectory  a ledger directory, as its resolver answered it: an epic's active or archived ledger
     * @return the chat directory, absolute and normalized
     * @throws IllegalArgumentException if the chat directory is the ledger directory or lies below it, by its name or
     *                                  through a link
     */
    public Path directoryOutside(Path projectStoreRoot, Path ledgerDirectory) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        var directory = directory(projectStoreRoot);
        var ledger = ledgerDirectory.toAbsolutePath().normalize();
        if (directory.startsWith(ledger) || realLocation(directory).startsWith(realLocation(ledger))) {
            throw new IllegalArgumentException(IN_LEDGER + directory);
        }
        return directory;
    }

    /**
     * @param projectStoreRoot the per-project machine store root
     * @param chatId           a chat id
     * @return the transcript file of the chat, absolute and normalized
     */
    public Path transcriptPath(Path projectStoreRoot, ChatId chatId) {
        return directory(projectStoreRoot).resolve(transcriptFileName(chatId)).normalize();
    }
}
