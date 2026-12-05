/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.ActivityEventMapping;
import de.planmarshall.core.queue.ActivityJournal;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The guard scenarios of {@code PM-WATCH-DISP-68} over the observer, the journal and the signal together on a fixture
 * worker (Model Work § A Worker Off Track): a shell write made eight times with no harness line raises
 * {@code edit_churn}; a harness line of the same path dedups the runtime entry and the write stays one entry; an
 * ignored path is never observed; and an attempt with no write raises nothing.
 */
@EnableGeneratorController
@DisplayName("Edit churn guard scenarios")
class EditChurnGuardScenarioTest {

    private static final Instant AT = Instant.parse("2026-10-26T10:00:00Z");

    private static final String EVENTS = """
            {
              "kind_pointer": "/type",
              "kinds": {
                "text": { "match": ["assistant"], "text": "/message/content" },
                "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": "/failed" },
                "file_changed": { "match": ["file"], "path": "/path" }
              }
            }
            """;

    @TempDir
    Path base;

    private String path;

    private String task;

    private String generation;

    private ActivityJournal journal;

    private Path log;

    private final List<WorkerProtocol.OffTrackReport> reports = new ArrayList<>();

    private AtomicInteger digestCalls;

    private AtomicReference<Optional<List<String>>> porcelain;

    private WorkerActivityPump pump;

    @BeforeEach
    void setUp() {
        path = Generators.letterStrings(1, 12).next() + ".java";
        task = RuntimeGenerators.queueTaskIds().next();
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        journal = ActivityJournal.ofScope(base, RuntimeGenerators.projectIds().next(),
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, RuntimeGenerators.planIds().next()),
                new FileLockManager(_ -> {
                }));
        log = base.resolve("worker.log");
        digestCalls = new AtomicInteger();
        porcelain = new AtomicReference<>(Optional.of(List.of(" M " + path)));
        pump = pump(porcelain, digestCalls);
    }

    private WorkerActivityPump pump(AtomicReference<Optional<List<String>>> lines, AtomicInteger digests) {
        WorkerProtocol protocol = createNiceMock(WorkerProtocol.class);
        protocol.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andAnswer(() -> {
            reports.add((WorkerProtocol.OffTrackReport) getCurrentArguments()[0]);
            return null;
        }).anyTimes();
        replay(protocol);
        return pump(lines, digests, protocol);
    }

    private WorkerActivityPump pump(AtomicReference<Optional<List<String>>> lines, AtomicInteger digests,
            WorkerProtocol protocol) {
        var mapping = ActivityEventMapping.of(
                JsonDocument.parse(EVENTS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        var mapper = new ActivityEventMapper(mapping, Map.of());
        var role = OffTrackDetectorTest.role(Map.of(RoleArtifact.OffTrackSignal.EDIT_CHURN,
                new RoleArtifact.OffTrackSetting(8.0, RoleArtifact.OffTrackAction.SHOW)));
        WorkerTaskActivity tasks = createNiceMock(WorkerTaskActivity.class);
        expect(tasks.facts(anyString())).andStubReturn(Optional.of(
                new WorkerTaskActivity.TaskActivity(1, role, Set.of(), List.of())));
        replay(tasks);
        var recorder = new ActivityRecorder(journal, tasks, protocol, new OffTrackDetector(), InstantSource.fixed(AT));
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubAnswer(lines::get);
        expect(status.digest(anyString())).andStubAnswer(() -> Optional.of("digest-" + digests.incrementAndGet()));
        replay(status);
        return new WorkerActivityPump(mapper, recorder, ServedModelWatch.recordingNothing(),
                new FileChangeObserver(status));
    }

    private void append(String line) {
        try {
            Files.writeString(log, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("the fixture log cannot be written", e);
        }
    }

    private void write(String line) {
        append(line);
        pump.pump(task, generation, 1, new JobLog(log));
    }

    private static String toolResult() {
        return "{\"type\":\"tool_result\",\"size\":10,\"failed\":false}";
    }

    private void shellWrite() {
        write(toolResult());
    }

    private long fileChanges(ActivityEntry.Source source) {
        return journal.entries(task).stream()
                .filter(entry -> entry.kind() == ActivityEntry.Kind.FILE_CHANGED && entry.source() == source)
                .count();
    }

    @Test
    @DisplayName("eight shell writes with no harness line raise edit_churn")
    void eightShellWritesRaiseEditChurn() {
        for (var index = 0; index < 8; index++) {
            shellWrite();
        }

        var churn = reports.stream().filter(report -> "edit_churn".equals(report.signal())).toList();
        assertAll(
                () -> assertEquals(8, fileChanges(ActivityEntry.Source.RUNTIME),
                        "eight writes append eight runtime entries"),
                () -> assertEquals(1, churn.size(), "the eighth write raises one edit_churn"),
                () -> assertEquals(8.0, churn.getFirst().measurement(), "the measurement is eight writes"));
    }

    @Test
    @DisplayName("a harness line of the same path dedups the runtime entry, so the write counts once")
    void harnessLineDedups() {
        for (var index = 0; index < 8; index++) {
            write("{\"type\":\"file\",\"path\":\"" + path + "\"}");
            shellWrite();
        }

        var churn = reports.stream().filter(report -> "edit_churn".equals(report.signal())).toList();
        assertAll(
                () -> assertEquals(0, fileChanges(ActivityEntry.Source.RUNTIME),
                        "no runtime entry is appended for a reported path"),
                () -> assertEquals(8, fileChanges(ActivityEntry.Source.HARNESS),
                        "the harness entries are the eight writes"),
                () -> assertEquals(1, churn.size(), "the eight writes raise one edit_churn"),
                () -> assertEquals(8.0, churn.getFirst().measurement(), "no write is counted twice"));
    }

    @Test
    @DisplayName("a batched read whose harness line follows the result counts the write once")
    void batchedHarnessLineAfterTheResultCountsOnce() {
        append(toolResult());
        append("{\"type\":\"file\",\"path\":\"" + path + "\"}");
        pump.pump(task, generation, 1, new JobLog(log));

        assertAll(
                () -> assertEquals(0, fileChanges(ActivityEntry.Source.RUNTIME),
                        "the batched write is not observed as well"),
                () -> assertEquals(1, fileChanges(ActivityEntry.Source.HARNESS),
                        "the harness line is the one entry"));
    }

    @Test
    @DisplayName("a closed tail records its harness line and observes nothing after the lease")
    void closedTailCountsOneEntry() {
        write("{\"type\":\"unknown\"}");
        append(toolResult());
        append("{\"type\":\"file\",\"path\":\"" + path + "\"}");
        pump.close(generation, new JobLog(log));

        assertAll(
                () -> assertEquals(0, fileChanges(ActivityEntry.Source.RUNTIME),
                        "no runtime entry is appended after the lease"),
                () -> assertEquals(1, fileChanges(ActivityEntry.Source.HARNESS),
                        "the harness line of the tail is the one entry"));
    }

    @Test
    @DisplayName("a retry after the observed write's report threw appends the write once")
    void retryAfterTheReportThrewAppendsOnce() {
        for (var index = 0; index < 7; index++) {
            journal.appendNext(task, seq -> ActivityEntry.builder().seq(seq).attempt(1)
                    .source(ActivityEntry.Source.RUNTIME).kind(ActivityEntry.Kind.FILE_CHANGED).path(path)
                    .at(AT).build());
        }
        WorkerProtocol failing = createNiceMock(WorkerProtocol.class);
        failing.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andThrow(new IllegalStateException("the report fails")).once();
        failing.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().anyTimes();
        replay(failing);
        pump = pump(porcelain, digestCalls, failing);
        write("{\"type\":\"unknown\"}");
        append(toolResult());
        var retryLog = new JobLog(log);

        assertThrows(IllegalStateException.class,
                () -> pump.pump(task, generation, 1, retryLog), "the eighth write's report fails");
        pump.pump(task, generation, 1, retryLog);

        assertAll(
                () -> assertEquals(8, fileChanges(ActivityEntry.Source.RUNTIME),
                        "the retried observation appends the write once"),
                () -> assertEquals(1, journal.entries(task).stream()
                                .filter(entry -> entry.kind() == ActivityEntry.Kind.TOOL_RESULT).count(),
                        "the committed tool result is not appended again"));
    }

    @Test
    @DisplayName("an ignored path is not observed and raises nothing")
    void ignoredPathIsNotObserved() {
        porcelain.set(Optional.empty());
        for (var index = 0; index < 8; index++) {
            shellWrite();
        }

        assertAll(
                () -> assertEquals(0, fileChanges(ActivityEntry.Source.RUNTIME),
                        "the ignored path appends no runtime entry"),
                () -> assertTrue(reports.isEmpty(), "no edit_churn is raised for an ignored path"));
    }

    @Test
    @DisplayName("an attempt with no write raises nothing")
    void noWriteRaisesNothing() {
        porcelain.set(Optional.of(List.of()));
        for (var index = 0; index < 8; index++) {
            shellWrite();
        }

        assertAll(
                () -> assertTrue(journal.entries(task).stream()
                                .noneMatch(entry -> entry.kind() == ActivityEntry.Kind.FILE_CHANGED),
                        "no file_changed entry is appended"),
                () -> assertTrue(reports.isEmpty(), "no edit_churn is raised without a write"));
    }
}
