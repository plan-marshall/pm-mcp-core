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
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectStore;

/**
 * The project's decision logs read from the per-project machine store (Filesystem Layout § Per-Project Machine Store):
 * the workspace log, the logs of every live plan under {@code plans/}, of every archived plan under {@code archive/}
 * (including a tombstoned archive entry, which holds no decision log) and of every epic under {@code epics/}. Each
 * log is read through {@link DecisionLog} without a lock, so the store's own decoder and confinement apply; a
 * directory that does not exist holds no log; a log counts once per plan id across {@code plans/} and {@code archive/},
 * and a log with refused lines, a torn tail or an unreadable file is marked incomplete.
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
        readIfPresent(WORKSPACE, new DecisionLog(JournalScope.workspace(base, projectId))).ifPresent(logs::add);
        var seenPlans = new HashSet<String>();
        readDirectory(logs, store.directory(ProjectStore.Directory.PLANS), "plan",
                planId -> JournalScope.plan(base, projectId, planId), seenPlans);
        readDirectory(logs, store.directory(ProjectStore.Directory.ARCHIVE), "archive",
                planId -> archivedScope(store, planId), seenPlans);
        readDirectory(logs, store.directory(ProjectStore.Directory.EPICS), "epic",
                epicId -> JournalScope.epic(base, projectId, epicId), new HashSet<>());
        return List.copyOf(logs);
    }

    /**
     * The revision is the size, the modification time and the file key of every decision-log file below the
     * workspace, {@code plans/}, {@code archive/} and {@code epics/}, read from the file attributes alone: a log is
     * only appended to, so its size differs after every write. A directory that cannot be listed answers empty.
     */
    @Override
    public Optional<String> revision() {
        var store = new ProjectStore(base, projectId);
        var revision = new StringBuilder();
        stamp(revision, WORKSPACE, new DecisionLog(JournalScope.workspace(base, projectId)));
        var listed = stampDirectory(revision, store.directory(ProjectStore.Directory.PLANS), "plan",
                planId -> JournalScope.plan(base, projectId, planId))
                && stampDirectory(revision, store.directory(ProjectStore.Directory.ARCHIVE), "archive",
                        planId -> archivedScope(store, planId))
                && stampDirectory(revision, store.directory(ProjectStore.Directory.EPICS), "epic",
                        epicId -> JournalScope.epic(base, projectId, epicId));
        return listed ? Optional.of(revision.toString()) : Optional.empty();
    }

    private static boolean stampDirectory(StringBuilder revision, Path root, String prefix,
            Function<String, JournalScope> scopes) {
        try (var entries = Files.list(root)) {
            var children = entries.map(path -> path.getFileName().toString()).sorted().toList();
            for (var id : children) {
                if (Files.isDirectory(root.resolve(id))) {
                    stamp(revision, prefix + ":" + id, new DecisionLog(scopes.apply(id)));
                }
            }
            return true;
        } catch (NoSuchFileException | NotDirectoryException _) {
            return true;
        } catch (IOException _) {
            return false;
        }
    }

    private static void stamp(StringBuilder revision, String scope, DecisionLog decisionLog) {
        revision.append(scope).append('=');
        try {
            var attributes = Files.readAttributes(decisionLog.store(), BasicFileAttributes.class);
            revision.append(attributes.size()).append('@').append(attributes.lastModifiedTime()).append('#')
                    .append(attributes.fileKey());
        } catch (IOException _) {
            revision.append("none");
        }
        revision.append(';');
    }

    private static Optional<Log> readIfPresent(String scope, DecisionLog decisionLog) {
        try {
            var lines = decisionLog.read();
            if (!Files.exists(decisionLog.store())) {
                return Optional.empty();
            }
            var incomplete = !lines.refused().isEmpty() || lines.tornTailOffset() != null;
            return Optional.of(new Log(scope, incomplete, lines.records()));
        } catch (UncheckedIOException _) {
            return Optional.of(new Log(scope, true, List.of()));
        }
    }

    private static void readDirectory(List<Log> logs, Path root, String prefix,
            Function<String, JournalScope> scopes, Set<String> seen) {
        try {
            if (!Files.readAttributes(root, BasicFileAttributes.class).isDirectory()) {
                return;
            }
        } catch (NoSuchFileException _) {
            return;
        } catch (IOException _) {
            logs.add(new Log(prefix + ":<unreadable>", true, List.of()));
            return;
        }
        try (var entries = Files.list(root)) {
            var children = entries.sorted(Comparator.comparing(path -> path.getFileName().toString())).toList();
            for (var child : children) {
                readChild(logs, child, child.getFileName().toString(), prefix, scopes, seen);
            }
        } catch (IOException _) {
            logs.add(new Log(prefix + ":<unreadable>", true, List.of()));
        }
    }

    private static void readChild(List<Log> logs, Path child, String id, String prefix,
            Function<String, JournalScope> scopes, Set<String> seen) {
        try {
            if (!Files.readAttributes(child, BasicFileAttributes.class).isDirectory()) {
                return;
            }
        } catch (NoSuchFileException _) {
            return;
        } catch (IOException _) {
            logs.add(new Log(prefix + ":" + id, true, List.of()));
            return;
        }
        if (seen.contains(id)) {
            return;
        }
        var log = readIfPresent(prefix + ":" + id, new DecisionLog(scopes.apply(id)));
        if (log.isPresent()) {
            logs.add(log.get());
            seen.add(id);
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
