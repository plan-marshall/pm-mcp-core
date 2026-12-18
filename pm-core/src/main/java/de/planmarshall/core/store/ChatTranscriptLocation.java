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
import java.util.Objects;

import de.planmarshall.core.id.ChatId;

/**
 * The location of one chat subject's transcript in the per-project machine store (State Catalogue § Chatting with the
 * Planning Role, Transcript; Store Schemas § Chat Records).
 * <p>
 * The subject-to-directory mapping is the one {@link ChatRecordStore#relativeDirectory(ChatRecord.Subject,
 * ChatRecord.Scope)} states and is delegated rather than restated: a plan's transcript lies in
 * {@code plans/<plan_id>/chat/}, an epic's (and its decomposition draft's, its register's and its item's) in
 * {@code epics/<epic_id>/chat/}, a decision's with the decision's scope, a start's entry in
 * {@code pending/<entry_id>/chat/}, an ended plan's in {@code archive/<plan_id>/chat/} and an ended epic's in
 * {@code epics/<epic_id>/chat/}. The chat record of the same subject lies in the same directory.
 * <p>
 * The rules and refusals of the mapping beyond the pair's own validity belong to the transcript-location tests of
 * the later chat plan that builds on this class.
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
     */
    public Path directory(Path projectStoreRoot) {
        Objects.requireNonNull(projectStoreRoot, "projectStoreRoot");
        return projectStoreRoot.toAbsolutePath().normalize().resolve(relativeDirectory()).normalize();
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
