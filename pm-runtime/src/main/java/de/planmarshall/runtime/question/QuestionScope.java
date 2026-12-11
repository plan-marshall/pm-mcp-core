/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionLog;

/**
 * The scope a scope-qualified request of the question side addresses: the workspace scope of the project, a plan, an
 * epic, or the pending entry of a start. The entry's log belongs to the workspace scope and lies in
 * {@code pending/<entry_id>/questions.jsonl} ({@link QuestionLog#ofEntry}).
 * <p>
 * The resolution applies the rule the {@link QuestionLogRecordReader} reads with — an empty id is the workspace, an entry
 * id is a pending entry, else the id names a plan or an epic by the directory its store lies in — and resolves the plan
 * or the epic for the endpoint itself: an id that names both is refused rather than guessed. Unlike the reader, a blank
 * id is the workspace here, because a client that names no scope answers the workspace's decisions.
 *
 * @param scope   the journal scope whose stores the request writes
 * @param entryId the pending entry whose log the request addresses; {@code null} for the scope's own log
 * @since 0.1
 */
public record QuestionScope(JournalScope scope, @Nullable EntryId entryId) {

    /** The scope id the workspace scope is recorded and addressed with. */
    public static final String WORKSPACE = "workspace";

    /** @throws NullPointerException if the scope is {@code null} */
    public QuestionScope {
        Objects.requireNonNull(scope, "scope");
    }

    /** @return the question log of the addressed scope or entry */
    public QuestionLog log() {
        return entryId == null ? new QuestionLog(scope) : QuestionLog.ofEntry(scope, entryId);
    }

    /** @return the id of the scope as the record of a decision names it; {@code workspace} for the workspace scope */
    public String scopeId() {
        if (entryId != null) {
            return entryId.value();
        }
        return Optional.ofNullable(scope.scopeId()).orElse(WORKSPACE);
    }

    /**
     * Resolves the scope a request addresses.
     *
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param scopeId   the scope the request names; {@code null} or empty for the workspace
     * @return the scope; empty when the id names no scope, names a plan and an epic, or is no identifier
     */
    public static Optional<QuestionScope> resolve(Path base, String projectId, @Nullable String scopeId) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(projectId, "projectId");
        var workspace = JournalScope.workspace(base, projectId);
        if (scopeId == null || scopeId.isBlank()) {
            return Optional.of(new QuestionScope(workspace, null));
        }
        if (WORKSPACE.equals(scopeId)) {
            return Optional.of(new QuestionScope(workspace, null));
        }
        var entryId = EntryId.parse(scopeId);
        if (entryId.isPresent()) {
            return Optional.of(new QuestionScope(workspace, entryId.get()));
        }
        try {
            var plan = JournalScope.plan(base, projectId, scopeId);
            var epic = JournalScope.epic(base, projectId, scopeId);
            var planExists = Files.isDirectory(plan.pathBase());
            var epicExists = Files.isDirectory(epic.pathBase());
            if (planExists == epicExists) {
                return Optional.empty();
            }
            return Optional.of(new QuestionScope(planExists ? plan : epic, null));
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }
}
