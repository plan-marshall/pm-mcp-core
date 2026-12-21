/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectStore;

/**
 * The project's decision logs read from the per-project machine store (Filesystem Layout § Per-Project Machine Store):
 * the workspace log, the logs of every live plan under {@code plans/}, of every archived plan under {@code archive/}
 * (including a tombstoned archive entry, which holds no decision log) and of every epic under {@code epics/}. Each
 * log is read through {@link DecisionLog} without a lock, so the store's own decoder and confinement apply; a
 * directory that does not exist holds no log.
 *
 * @since 0.1
 */
final class ProjectDecisionLogs implements DecisionLogs {

    private static final String WORKSPACE = "workspace";
    private static final String MCP = "mcp";

    private final Path base;
    private final String projectId;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose logs are read
     */
    ProjectDecisionLogs(Path base, String projectId) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.projectId = Objects.requireNonNull(projectId, "projectId");
    }

    @Override
    public List<Log> logs() {
        var store = new ProjectStore(base, projectId);
        var logs = new ArrayList<Log>();
        add(logs, WORKSPACE, new DecisionLog(JournalScope.workspace(base, projectId)).read().records());
        readDirectory(logs, store.directory(ProjectStore.Directory.PLANS), "plan",
                planId -> JournalScope.plan(base, projectId, planId));
        readDirectory(logs, store.directory(ProjectStore.Directory.ARCHIVE), "archive",
                planId -> archivedScope(store, planId));
        readDirectory(logs, store.directory(ProjectStore.Directory.EPICS), "epic",
                epicId -> JournalScope.epic(base, projectId, epicId));
        return List.copyOf(logs);
    }

    private static void add(List<Log> logs, String scope, List<DecisionRecord> records) {
        if (!records.isEmpty()) {
            logs.add(new Log(scope, records));
        }
    }

    private static void readDirectory(List<Log> logs, Path root, String prefix,
            Function<String, JournalScope> scopes) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var entries = Files.list(root)) {
            var directories = entries.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(path -> path.getFileName().toString())).toList();
            for (var directory : directories) {
                var id = directory.getFileName().toString();
                add(logs, prefix + ":" + id, new DecisionLog(scopes.apply(id)).read().records());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The decision-log directory '%s' cannot be listed".formatted(root), e);
        }
    }

    private JournalScope archivedScope(ProjectStore store, String planId) {
        var directory = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId).toAbsolutePath().normalize();
        return JournalScope.builder().type(JournalScopeType.PLAN).scopeId(planId).pathBase(directory)
                .journalFile(directory.resolve(MCP).resolve("transaction-journal.json"))
                .sidecarFile(directory.resolve(MCP).resolve("digests.json")).ownedDirectories(List.of(directory))
                .lockKey(LockKey.plan(base, projectId, planId)).build();
    }
}
