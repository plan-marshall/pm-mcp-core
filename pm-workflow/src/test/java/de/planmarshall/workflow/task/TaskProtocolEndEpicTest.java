/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EntryTaskEndPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord.LostReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.Status;

/**
 * The task protocol withdraws the open tasks of an epic scope at the epic's cancel (Model Work § An Epic's Actions).
 */
@EnableGeneratorController
@DisplayName("Task protocol epic end")
class TaskProtocolEndEpicTest {

    private String projectId;
    private String epicId;

    @BeforeEach
    void reseed() {
        TaskFixtures.reseed();
        projectId = "project-" + Generators.integers(1000, 9999).next();
        epicId = "epic-" + Generators.integers(1000, 9999).next();
    }

    @Test
    @DisplayName("endEpic withdraws only the epic's open tasks and leaves the plan's task untouched")
    void endEpicWithdrawsOnlyEpicTasks(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, projectId, locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE)
                .scope(new Scope(ScopeType.EPIC, epicId))
                .build());
        queue.create(TaskFixtures.queued("qt-0000000000000002", TaskFixtures.ROLE).build());
        var protocol = TaskProtocol.builder(queue, locks).build();

        var closed = protocol.endEpic(epicId, TaskFixtures.AT.plusSeconds(2));

        var epicTask = queue.read("qt-0000000000000001").orElseThrow();
        var planTask = queue.read("qt-0000000000000002").orElseThrow();
        assertAll("the epic task withdrawal",
                () -> assertEquals(1, closed, "one epic task is withdrawn"),
                () -> assertEquals(Status.CLOSED, epicTask.status(), "the epic task is closed"),
                () -> assertEquals(Outcome.LOST, epicTask.outcome(), "the epic task ends lost"),
                () -> assertEquals(LostReason.WITHDRAWN, epicTask.reason(), "the epic task is withdrawn"),
                () -> assertEquals(Status.QUEUED, planTask.status(), "the plan task stays queued"));
    }

    @Test
    @DisplayName("endEpic accepts the generated epic id and returns zero when the epic has no open task")
    void endEpicWithoutTasks(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, projectId, locks);
        var protocol = TaskProtocol.builder(queue, locks).build();

        assertEquals(0, protocol.endEpic(epicId, TaskFixtures.AT), "an epic with no task closes none");
    }

    @Test
    @DisplayName("endEntry withdraws the entry's open tasks and leaves another entry's and a scope's of its name")
    void endEntryWithdrawsOnlyItsTasks(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, projectId, locks);
        var entryId = EntryId.random();
        var workspace = new Scope(ScopeType.WORKSPACE, null);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).scope(workspace)
                .entity(entryId.value()).build());
        queue.create(TaskFixtures.queued("qt-0000000000000002", TaskFixtures.ROLE).scope(workspace)
                .entity(EntryId.random().value()).build());
        queue.create(TaskFixtures.queued("qt-0000000000000003", TaskFixtures.ROLE)
                .scope(new Scope(ScopeType.EPIC, epicId)).entity(entryId.value()).build());
        EntryTaskEndPort tasks = TaskProtocol.builder(queue, locks).build();

        var closed = tasks.endEntry(entryId, TaskFixtures.AT.plusSeconds(2));
        var again = tasks.endEntry(entryId, TaskFixtures.AT.plusSeconds(3));

        var ended = queue.read("qt-0000000000000001").orElseThrow();
        assertAll("the withdrawal of an entry's tasks",
                () -> assertEquals(1, closed, "the entry has one task to end"),
                () -> assertEquals(0, again, "a second end finds nothing open"),
                () -> assertEquals(LostReason.WITHDRAWN, ended.reason(), "the entry's task is withdrawn"),
                () -> assertEquals(Status.QUEUED, queue.read("qt-0000000000000002").orElseThrow().status(),
                        "another entry's task stays queued"),
                () -> assertEquals(Status.QUEUED, queue.read("qt-0000000000000003").orElseThrow().status(),
                        "a task of an epic stays queued"));
    }
}
