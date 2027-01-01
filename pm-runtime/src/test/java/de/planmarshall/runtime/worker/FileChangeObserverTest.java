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

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.ActivityEventMapping;
import de.planmarshall.core.queue.ActivityJournal;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The runtime's own observation of a worker's file changes (Harness Profiles § What a Worker Does, the observed file
 * changes): one entry per changed path, the dedup against a harness {@code file_changed}, the ignored path and the
 * two no-observation cases, and the sanitised {@code git status} whose fsmonitor a hostile {@code .git} cannot start.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("File change observer")
class FileChangeObserverTest {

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

    private static WorkTreeStatus status(AtomicReference<Optional<List<String>>> lines,
            Map<String, Optional<String>> digests) {
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubAnswer(lines::get);
        expect(status.digest(anyString())).andStubAnswer(() -> digests.getOrDefault(
                (String) getCurrentArguments()[0], Optional.empty()));
        replay(status);
        return status;
    }

    private static WorkTreeStatus changingDigest(String path, String before, String after) {
        var calls = new AtomicInteger();
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubAnswer(() -> Optional.of(List.of(" M " + path)));
        expect(status.digest(path)).andStubAnswer(
                () -> Optional.of(calls.getAndIncrement() == 0 ? before : after));
        replay(status);
        return status;
    }

    @Test
    @DisplayName("a changed digest is one entry, a repeat is none, and a new digest is another entry")
    void oneEntryPerWrite() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();

        digests.put(path, Optional.of("two"));
        var first = observer.afterToolResult();
        observer.committed();
        var repeat = observer.afterToolResult();
        observer.committed();
        digests.put(path, Optional.of("three"));
        var third = observer.afterToolResult();
        observer.committed();

        assertAll(
                () -> assertEquals(List.of(path), first, "the changed digest is one entry"),
                () -> assertTrue(repeat.isEmpty(), "the same digest again writes nothing"),
                () -> assertEquals(List.of(path), third, "a later digest is another entry"));
    }

    @Test
    @DisplayName("a harness file_changed of the same path since the last take dedups the entry")
    void harnessReportWins() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var observer = new FileChangeObserver(changingDigest(path, "one", "two"));
        observer.beginAttempt();
        observer.harnessReported(path);

        assertTrue(observer.afterToolResult().isEmpty(), "the harness report dedups the observation");
    }

    @Test
    @DisplayName("a path that appears and one that disappears are each one entry")
    void presenceChanges() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of()));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();

        digests.put(path, Optional.of("content"));
        lines.set(Optional.of(List.of("?? " + path)));
        var appeared = observer.afterToolResult();
        observer.committed();
        digests.remove(path);
        lines.set(Optional.of(List.of()));
        var disappeared = observer.afterToolResult();
        observer.committed();

        assertAll(
                () -> assertEquals(List.of(path), appeared, "a new path is one entry"),
                () -> assertEquals(List.of(path), disappeared, "a vanished path is one entry"));
    }

    @Test
    @DisplayName("a worktree that cannot be read takes no observation")
    void noObservationWhenUnreadable() {
        var lines = new AtomicReference<Optional<List<String>>>(Optional.empty());
        var observer = new FileChangeObserver(status(lines, Map.of()));
        observer.beginAttempt();

        assertTrue(observer.afterToolResult().isEmpty(), "a refused read observes nothing");
    }

    @Test
    @DisplayName("a zero_tool role and a directory without a git work tree are not observed")
    void noObservationCases(@TempDir Path base) throws Exception {
        var plain = Files.createDirectories(base.resolve("plain"));

        assertAll(
                () -> assertFalse(FileChangeObserver.observes(RoleClass.ZERO_TOOL, true),
                        "a zero_tool role is never observed"),
                () -> assertFalse(FileChangeObserver.observes(RoleClass.WRITER, false),
                        "a directory without a git work tree is not observed"),
                () -> assertTrue(FileChangeObserver.observes(RoleClass.WRITER, true),
                        "a writer in a git work tree is observed"),
                () -> assertTrue(FileChangeObserver.forWorker(plain, RoleClass.ZERO_TOOL, () -> true).isEmpty(),
                        "a zero_tool worker resolves no observation"),
                () -> assertTrue(FileChangeObserver.forWorker(plain, RoleClass.WRITER, () -> true).isEmpty(),
                        "a plain directory resolves no observation"));
    }

    @Test
    @DisplayName("the hand-over takes the baseline before the worker's first line")
    void handOverTakesTheBaselineBeforeTheFirstLine(@TempDir Path base) {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var journal = journal(base);
        var log = base.resolve("worker.log");
        var task = RuntimeGenerators.queueTaskIds().next();
        var generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        var pump = pump(journal, new FileChangeObserver(status(lines, digests)));

        pump.begin(task, generation, 1, new JobLog(log));
        digests.put(path, Optional.of("two"));
        append(log, "{\"type\":\"tool_result\",\"size\":10,\"failed\":false}");
        pump.pump(task, generation, 1, new JobLog(log));

        var runtime = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).toList();
        assertAll(
                () -> assertEquals(1, runtime.size(), "the write after the hand-over is one entry"),
                () -> assertEquals(path, runtime.getFirst().path(), "the entry names the changed path"));
    }

    @Test
    @DisplayName("the observation runs once behind a line that gives two tool results")
    void observationRunsOnceBehindALine(@TempDir Path base) {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var takes = new AtomicInteger();
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andAnswer(() -> {
            takes.incrementAndGet();
            return Optional.of(List.of(" M " + path));
        }).anyTimes();
        expect(status.digest(anyString())).andStubAnswer(() -> digests.getOrDefault(
                (String) getCurrentArguments()[0], Optional.empty()));
        replay(status);
        var journal = journal(base);
        var log = base.resolve("worker.log");
        var task = RuntimeGenerators.queueTaskIds().next();
        var generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        var pump = blockPump(journal, new FileChangeObserver(status));

        pump.begin(task, generation, 1, new JobLog(log));
        digests.put(path, Optional.of("two"));
        append(log, "{\"message\":{\"content\":[{\"type\":\"tool_result\",\"size\":10,\"failed\":false},"
                + "{\"type\":\"tool_result\",\"size\":12,\"failed\":false}]}}");
        pump.pump(task, generation, 1, new JobLog(log));

        var runtime = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).toList();
        assertAll(
                () -> assertEquals(1, runtime.size(), "one observation writes one entry"),
                () -> assertEquals(2, takes.get(), "the baseline and one take observe the tree"));
    }

    private static WorkerActivityPump blockPump(ActivityJournal journal, FileChangeObserver observer) {
        var events = """
                {
                  "kind_pointer": "/type",
                  "blocks": { "pointer": "/message/content", "kind_pointer": "/type" },
                  "kinds": {
                    "text": { "match": ["text"], "text": "/text" },
                    "tool_call": { "match": ["tool_use"], "tool": "/name", "target": [] },
                    "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": "/failed" },
                    "file_changed": { "match": ["file"], "path": "/path" },
                    "turn": { "match": ["result"], "stop_reason": "/stop_reason" }
                  }
                }
                """;
        var mapping = ActivityEventMapping.of(
                JsonDocument.parse(events.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        var mapper = new ActivityEventMapper(mapping, Map.of());
        var role = OffTrackDetectorTest.role(Map.of());
        WorkerTaskActivity tasks = createNiceMock(WorkerTaskActivity.class);
        expect(tasks.facts(anyString())).andStubReturn(Optional.of(
                new WorkerTaskActivity.TaskActivity(1, role, Set.of(), List.of())));
        replay(tasks);
        WorkerProtocol protocol = createNiceMock(WorkerProtocol.class);
        replay(protocol);
        var recorder = new ActivityRecorder(journal, tasks, protocol, new OffTrackDetector(), InstantSource.fixed(AT));
        return new WorkerActivityPump(mapper, recorder, ServedModelWatch.recordingNothing(), observer);
    }

    @Test
    @DisplayName("a warm worker's next attempt gets its own baseline at the hand-over")
    void handOverSwitchTakesItsOwnBaseline(@TempDir Path base) {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var journal = journal(base);
        var firstLog = base.resolve("first.log");
        var secondLog = base.resolve("second.log");
        var firstTask = RuntimeGenerators.queueTaskIds().next();
        var secondTask = RuntimeGenerators.queueTaskIds().next();
        var generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        var pump = pump(journal, new FileChangeObserver(status(lines, digests)));

        pump.begin(firstTask, generation, 1, new JobLog(firstLog));
        pump.pump(firstTask, generation, 1, new JobLog(firstLog));
        digests.put(path, Optional.of("two"));
        pump.begin(secondTask, generation, 2, new JobLog(secondLog));
        digests.put(path, Optional.of("three"));
        append(secondLog, "{\"type\":\"tool_result\",\"size\":10,\"failed\":false}");
        pump.pump(secondTask, generation, 2, new JobLog(secondLog));

        var firstObserved = journal.entries(firstTask).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).count();
        var secondObserved = journal.entries(secondTask).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).count();
        assertAll(
                () -> assertEquals(0, firstObserved, "the closing attempt observes nothing after the switch"),
                () -> assertEquals(1, secondObserved, "the next attempt observes its write after hand-over"));
    }

    @Test
    @DisplayName("a re-taken baseline resumes the attempt at the next good take")
    void failedFirstTakeResumesAtTheNextGoodTake() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var lines = new AtomicReference<Optional<List<String>>>(Optional.empty());
        var digests = new HashMap<String, Optional<String>>();
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();
        lines.set(Optional.of(List.of(" M " + path)));
        digests.put(path, Optional.of("one"));
        // The pump re-takes the attempt's baseline while none exists; the good take becomes it.
        observer.beginAttempt();

        var resuming = observer.afterToolResult();
        observer.committed();
        digests.put(path, Optional.of("two"));
        var later = observer.afterToolResult();

        assertAll(
                () -> assertTrue(resuming.isEmpty(), "the good take becomes the baseline quietly"),
                () -> assertEquals(List.of(path), later, "the next change is observed again"));
    }

    @Test
    @DisplayName("an absolute harness path dedups the relative porcelain path")
    void absoluteHarnessPathIsNormalised(@TempDir Path base) {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var observer = new FileChangeObserver(changingDigest(path, "one", "two"), base);
        observer.beginAttempt();
        observer.harnessReported(base.resolve(path).toAbsolutePath().toString());

        assertTrue(observer.afterToolResult().isEmpty(), "the absolute harness path dedups the write");
    }

    @Test
    @DisplayName("a retry returns only the paths whose entries were not written yet")
    void retryReturnsOnlyTheUnwrittenPaths() {
        var first = Generators.letterStrings(1, 12).next() + ".java";
        var second = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(first, Optional.of("one"));
        digests.put(second, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(
                Optional.of(List.of(" M " + first, " M " + second)));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();
        digests.put(first, Optional.of("two"));
        digests.put(second, Optional.of("two"));

        var all = observer.afterToolResult();
        observer.written(first);
        var retried = observer.afterToolResult();

        assertAll(
                () -> assertEquals(2, all.size(), "both changed paths are owed first"),
                () -> assertEquals(List.of(second), retried, "the written path is not owed again"));
    }

    @Test
    @DisplayName("a path that appears beyond the take's cap is observed; a vanished row over it is not")
    void cappedTakeObservesAPathThatAppears() {
        var porcelain = new ArrayList<String>();
        for (var index = 0; index < FileChangeObserver.MAX_PATHS_PER_TAKE + 1; index++) {
            porcelain.add(" M f" + index);
        }
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.copyOf(porcelain)));
        var digests = new HashMap<String, Optional<String>>();
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubAnswer(lines::get);
        expect(status.digest(anyString())).andStubAnswer(() -> digests.computeIfAbsent(
                (String) getCurrentArguments()[0], _ -> Optional.of("one")));
        replay(status);
        var observer = new FileChangeObserver(status);
        observer.beginAttempt();

        porcelain.add(" M beyond");
        lines.set(Optional.of(List.copyOf(porcelain)));
        var created = observer.afterToolResult();
        observer.committed();
        porcelain.remove(" M beyond");
        digests.put("beyond", Optional.empty());
        lines.set(Optional.of(List.copyOf(porcelain)));
        var vanished = observer.afterToolResult();
        observer.committed();
        porcelain.clear();
        for (var index = 0; index < 10; index++) {
            porcelain.add(" M f" + index);
        }
        lines.set(Optional.of(List.copyOf(porcelain)));
        var measurable = observer.afterToolResult();

        assertAll(
                () -> assertTrue(created.contains("beyond"), "a path beyond the cap is seen when it appears"),
                () -> assertFalse(vanished.contains("beyond"),
                        "a vanished row beyond the cap is not read as a deletion"),
                () -> assertTrue(measurable.contains("beyond"),
                        "a deletion is reported once a take can digest it"));
    }

    @Test
    @DisplayName("a path that becomes capped after being digested is not reported as changed")
    void pathBecomingCappedIsNotAChange() {
        var tracked = "zzz.java";
        var porcelain = new ArrayList<String>();
        porcelain.add(" M " + tracked);
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.copyOf(porcelain)));
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubAnswer(lines::get);
        expect(status.digest(anyString())).andStubReturn(Optional.of("one"));
        replay(status);
        var observer = new FileChangeObserver(status);
        observer.beginAttempt();

        for (var index = 0; index < FileChangeObserver.MAX_PATHS_PER_TAKE + 1; index++) {
            porcelain.add(0, " M f" + index);
        }
        lines.set(Optional.of(List.copyOf(porcelain)));
        var take = observer.afterToolResult();

        assertFalse(take.contains(tracked), "a path that becomes capped is not read as changed");
    }

    @Test
    @DisplayName("a harness report received while a take is pending dedups the retried path")
    void pendingTakeRemovesALaterHarnessReport() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();
        digests.put(path, Optional.of("two"));

        var first = observer.afterToolResult();
        observer.harnessReported(path);
        var retried = observer.afterToolResult();

        assertAll(
                () -> assertEquals(List.of(path), first, "the take owes the changed path first"),
                () -> assertTrue(retried.isEmpty(), "the later harness report dedups the retried path"));
    }

    @Test
    @DisplayName("a failed take keeps the harness reports for the next successful take")
    void failedTakeKeepsTheHarnessReports() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();
        digests.put(path, Optional.of("two"));
        observer.harnessReported(path);
        lines.set(Optional.empty());

        var failed = observer.afterToolResult();
        observer.committed();
        lines.set(Optional.of(List.of(" M " + path)));
        var recovered = observer.afterToolResult();

        assertAll(
                () -> assertTrue(failed.isEmpty(), "the failed take observes nothing"),
                () -> assertTrue(recovered.isEmpty(), "the harness report still dedups the write"));
    }

    @Test
    @DisplayName("a relative harness path with a parent segment meets the porcelain path")
    void parentSegmentsAreNormalised(@TempDir Path base) {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var observer = new FileChangeObserver(changingDigest(path, "one", "two"), base);
        observer.beginAttempt();
        observer.harnessReported("nested/../" + path);

        assertTrue(observer.afterToolResult().isEmpty(), "the normalised harness path dedups the write");
    }

    @Test
    @DisplayName("a ./ prefixed harness pointer meets the porcelain path")
    void dotSlashPrefixIsNormalised() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var observer = new FileChangeObserver(changingDigest(path, "one", "two"));
        observer.beginAttempt();
        observer.harnessReported("./" + path);

        assertTrue(observer.afterToolResult().isEmpty(), "the ./ prefixed path dedups the write");
    }

    @SuppressWarnings("java:S2925")
    // the take's wall-clock cap is the subject of this test
    @Test
    @DisplayName("a take stops digesting past its time cap")
    void takeStopsAtItsTimeCap() {
        var paths = List.of("?? a.txt", "?? b.txt", "?? c.txt");
        var calls = new AtomicInteger();
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andReturn(Optional.of(paths)).anyTimes();
        expect(status.digest(anyString())).andStubAnswer(() -> {
            calls.incrementAndGet();
            // 1200 ms per path: the second digest ends past the 2000 ms cap, so the third is skipped.
            Thread.sleep(1200);
            return Optional.of("d" + calls.get());
        });
        replay(status);
        var observer = new FileChangeObserver(status);

        var started = System.nanoTime();
        observer.beginAttempt();
        var elapsedMillis = (System.nanoTime() - started) / 1_000_000;

        assertAll(
                () -> assertTrue(observer.hasBaseline(), "the baseline take observes the tree"),
                () -> assertTrue(elapsedMillis >= FileChangeObserver.MAX_TAKE_MILLIS, "the take reached the cap"),
                () -> assertTrue(calls.get() <= 2, "the path past the cap is skipped"));
    }

    @Test
    @DisplayName("a repository with more filter drivers than admitted is refused")
    void tooManyFilterDriversIsRefused(@TempDir Path base) throws Exception {
        var admitted = driverRepository(base.resolve("admitted"), 64);
        var refused = driverRepository(base.resolve("refused"), 65);

        assertAll(
                () -> assertTrue(admitted.porcelainLines().isPresent(),
                        "64 drivers are admitted and the status is read"),
                () -> assertTrue(refused.porcelainLines().isEmpty(),
                        "more drivers than admitted refuse the observation"));
    }

    private static WorkTreeStatus driverRepository(Path worktree, int drivers) throws Exception {
        Files.createDirectories(worktree);
        run(worktree, "init");
        var script = executable(worktree.resolve("clean.sh"), "#!/bin/sh\ncat\n");
        for (var index = 0; index < drivers; index++) {
            run(worktree, "config", "filter.d" + index + ".clean", script.toString());
        }
        Files.writeString(worktree.resolve("new.txt"), "one\n", StandardCharsets.UTF_8);
        return GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();
    }

    @Test
    @DisplayName("a path that changes twice within one take is one entry")
    void oneEntryPerTake() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();
        digests.put(path, Optional.of("two"));

        var first = observer.afterToolResult();
        observer.committed();
        var second = observer.afterToolResult();

        assertAll(
                () -> assertEquals(List.of(path), first, "the take owes the changed path once"),
                () -> assertTrue(second.isEmpty(), "the committed take owes it no more"));
    }

    @Test
    @DisplayName("a git that cannot start the filter-driver inventory is logged and observes nothing")
    void inventoryStartFailureIsLogged(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var status = GitWorkTreeStatus.forFixture(worktree, () -> true, base.resolve("missing-git")).orElseThrow();

        assertTrue(status.porcelainLines().isEmpty(), "a git that cannot start observes nothing");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a quoted non-ASCII path is decoded and observed")
    void quotedNonAsciiPath() {
        var path = "ä.txt";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(path, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(
                Optional.of(List.of("?? \"\\303\\244.txt\"")));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();
        digests.put(path, Optional.of("two"));

        assertEquals(List.of(path), observer.afterToolResult(), "the decoded path is one entry");
    }

    @Test
    @DisplayName("a porcelain path longer than the entry's bound is not observed")
    void longPathIsNotObserved() {
        var path = "a".repeat(1001);
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var observer = new FileChangeObserver(status(lines, Map.of()));
        observer.beginAttempt();

        assertTrue(observer.afterToolResult().isEmpty(), "a path over the bound writes no entry");
    }

    @Test
    @DisplayName("an unreadable path is a marker, not a thrown failure")
    void unreadablePathIsMarked(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var file = Files.writeString(worktree.resolve("secret.txt"), Generators.letterStrings(1, 10).next());
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();
        try {
            assertEquals(Optional.of("unreadable"), status.digest("secret.txt"),
                    "an unreadable path is a marker");
        } finally {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    @DisplayName("a path the JVM cannot map is a marker, not a thrown failure")
    void unmappablePathIsMarked(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        assertEquals(Optional.of("unreadable"), status.digest("bad\u0000name"),
                "a JVM-unmappable path is a marker");
    }

    @Test
    @DisplayName("a directory, an absent path, a large file and an outside path digest distinctly")
    void digestKinds(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        Files.createDirectories(worktree.resolve("sub"));
        Files.createSymbolicLink(worktree.resolve("link"), Path.of("sub"));
        var large = worktree.resolve("large.bin");
        Files.write(large, new byte[4 * 1024 * 1024 + 1]);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        assertAll(
                () -> assertEquals(Optional.of("directory"), status.digest("sub"),
                        "a directory has the directory marker"),
                () -> assertTrue(status.digest("link").orElseThrow().startsWith("link:"),
                        "a symlink is digested by its target"),
                () -> assertEquals(Optional.empty(), status.digest("absent"), "an absent path digests empty"),
                () -> assertTrue(status.digest("large.bin").orElseThrow().startsWith("large:"),
                        "a large file is identified by size and time"),
                () -> assertEquals(Optional.empty(), status.digest("../outside"),
                        "a path outside the worktree digests empty"));
    }

    @Test
    @DisplayName("a git that exits non-zero takes no observation")
    void gitExitFailure(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var git = executable(base.resolve("failing-git"), "#!/bin/sh\nexit 1\n");
        var status = GitWorkTreeStatus.forFixture(worktree, () -> true, git).orElseThrow();

        assertTrue(status.porcelainLines().isEmpty(), "a non-zero git observes nothing");
    }

    @Test
    @DisplayName("forget drops the baseline and a null harness report is ignored")
    void forgetAndNullHarnessReport() {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var lines = new AtomicReference<Optional<List<String>>>(Optional.of(List.of(" M " + path)));
        var observer = new FileChangeObserver(status(lines, Map.of(path, Optional.of("one"))));
        observer.beginAttempt();
        observer.harnessReported(null);
        observer.forget();

        assertAll(
                () -> assertFalse(observer.hasBaseline(), "a forgotten baseline is dropped"),
                () -> assertThrows(IllegalStateException.class, observer::afterToolResult,
                        "a take without a baseline is refused"));
    }

    @Test
    @DisplayName("the pump appends one runtime file_changed entry after a tool_result")
    void pumpAppendsRuntimeEntry(@TempDir Path base) {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var journal = ActivityJournal.ofScope(base, RuntimeGenerators.projectIds().next(),
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, RuntimeGenerators.planIds().next()),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        append(log, "{\"type\":\"tool_result\",\"size\":10,\"failed\":false}");
        var observer = new FileChangeObserver(changingDigest(path, "one", "two"));
        var pump = pump(journal, observer);
        var task = RuntimeGenerators.queueTaskIds().next();
        var generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();

        pump.pump(task, generation, 1, new JobLog(log));

        var runtime = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).toList();
        assertAll(
                () -> assertEquals(1, runtime.size(), "one runtime entry is appended"),
                () -> assertEquals(ActivityEntry.Kind.FILE_CHANGED, runtime.getFirst().kind(),
                        "the runtime entry is a file_changed"),
                () -> assertEquals(path, runtime.getFirst().path(), "the runtime entry names the changed path"));
    }

    @Test
    @DisplayName("git is run with the sanitised arguments and environment")
    void sanitisedInvocation(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var porcelain = Files.writeString(base.resolve("porcelain"), " M a.txt\n");
        var recordFile = base.resolve("args");
        var git = fixture(base, porcelain, recordFile);
        var status = GitWorkTreeStatus.forFixture(worktree, () -> true, git).orElseThrow();

        var lines = status.porcelainLines();

        var recorded = Files.readAllLines(recordFile, StandardCharsets.UTF_8);
        assertAll(
                () -> assertEquals(Optional.of(List.of(" M a.txt")), lines, "the porcelain lines are read"),
                () -> assertEquals("-c", recorded.getFirst(), "the config overrides come first"),
                () -> assertTrue(recorded.contains("core.fsmonitor=false"), "fsmonitor is disabled"),
                () -> assertTrue(recorded.stream().anyMatch(argument -> argument.startsWith("core.hooksPath=")),
                        "the hooks path is redirected"),
                () -> assertTrue(recorded.contains("diff.external="), "the external diff is disabled"),
                () -> assertTrue(recorded.contains("--no-optional-locks"), "optional locks are disabled"),
                () -> assertTrue(recorded.contains("status"), "git status is the subcommand run"),
                () -> assertTrue(recorded.contains("--untracked-files=all"), "every untracked file is listed"),
                () -> assertEquals("||0", Files.readString(base.resolve("environment"), StandardCharsets.UTF_8),
                        "the git config and the optional locks are sanitised"));
    }

    @Test
    @DisplayName("the metadata check runs before git and a refusal takes no observation")
    void metadataGate(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var porcelain = Files.writeString(base.resolve("porcelain"), " M a.txt\n");
        var recordFile = base.resolve("args");
        var git = fixture(base, porcelain, recordFile);
        var status = GitWorkTreeStatus.forFixture(worktree, () -> false, git).orElseThrow();

        assertAll(
                () -> assertTrue(status.porcelainLines().isEmpty(), "a refused metadata check observes nothing"),
                () -> assertFalse(Files.exists(recordFile), "git is never started when the check refuses"));
    }

    @Test
    @DisplayName("a hostile .git cannot start its fsmonitor, which the unsanitised control does")
    void hostileGitCannotWriteCanary(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        var dotGit = Files.createDirectories(worktree.resolve(".git"));
        var canary = base.resolve("canary");
        var fsmonitor = executable(base.resolve("fsmonitor"), "#!/bin/sh\necho started >> " + canary + "\n");
        Files.writeString(dotGit.resolve("config"),
                "[core]\n\tfsmonitor = " + fsmonitor + "\n", StandardCharsets.UTF_8);
        var hookCanary = base.resolve("hook-canary");
        Files.createDirectories(dotGit.resolve("hooks"));
        executable(dotGit.resolve("hooks").resolve("post-index-change"),
                "#!/bin/sh\necho started >> " + hookCanary + "\n");
        var porcelain = Files.writeString(base.resolve("porcelain"), "");
        var git = fixture(base, porcelain, base.resolve("args"));
        var status = GitWorkTreeStatus.forFixture(worktree, () -> true, git).orElseThrow();
        var control = new ProcessBuilder(git.toString(), "status").directory(worktree.toFile()).start();
        control.waitFor();

        assertAll(
                () -> assertTrue(Files.exists(canary), "the unsanitised control starts the fsmonitor"),
                () -> assertTrue(Files.exists(hookCanary), "the unsanitised control runs the hook"));
        Files.delete(canary);
        Files.delete(hookCanary);
        status.porcelainLines();

        assertAll(
                () -> assertFalse(Files.exists(canary), "the sanitised invocation starts no fsmonitor"),
                () -> assertFalse(Files.exists(hookCanary), "the sanitised invocation runs no hook"));
    }

    @Test
    @DisplayName("a configured clean filter cannot run during the real git status")
    void cleanFilterCannotRun(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        var canary = base.resolve("filter-canary");
        var script = executable(base.resolve("clean.sh"), "#!/bin/sh\necho ran >> " + canary + "\ncat\n");
        run(worktree, "init");
        run(worktree, "config", "filter.probe.clean", script.toString());
        Files.writeString(worktree.resolve(".gitattributes"), "*.txt filter=probe\n", StandardCharsets.UTF_8);
        Files.writeString(worktree.resolve("a.txt"), "one\n", StandardCharsets.UTF_8);
        run(worktree, "add", "a.txt");
        run(worktree, "-c", "user.name=pm-test", "-c", "user.email=pm-test@example.com",
                "commit", "-m", "init");
        Files.deleteIfExists(canary);
        Files.writeString(worktree.resolve("a.txt"), "two\n", StandardCharsets.UTF_8);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        var lines = status.porcelainLines().orElseThrow();
        assertAll(
                () -> assertTrue(lines.stream().anyMatch(line -> line.endsWith("a.txt")),
                        "the modified file is observed"),
                () -> assertFalse(Files.exists(canary), "the clean filter did not run"));
    }

    @Test
    @DisplayName("eight real writes of one file are observed one by one")
    void eightRealWritesAreObserved(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        run(worktree, "init");
        var file = worktree.resolve("churn.txt");
        Files.writeString(file, "0\n", StandardCharsets.UTF_8);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();
        var observer = new FileChangeObserver(status);
        observer.beginAttempt();
        var observed = 0;
        for (var index = 1; index <= 8; index++) {
            Files.writeString(file, index + "\n", StandardCharsets.UTF_8);
            observed += observer.afterToolResult().size();
            observer.committed();
        }

        assertEquals(8, observed, "each real write is one observation");
    }

    @Test
    @DisplayName("an ignored path is not observed by the real git status")
    void ignoredPathNotObserved(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        var init = new ProcessBuilder("git", "init", worktree.toString()).start();
        init.waitFor();
        Files.writeString(worktree.resolve(".gitignore"), "ignored.txt\n", StandardCharsets.UTF_8);
        Files.writeString(worktree.resolve("ignored.txt"), Generators.letterStrings(1, 20).next(),
                StandardCharsets.UTF_8);
        Files.writeString(worktree.resolve("tracked.txt"), Generators.letterStrings(1, 20).next(),
                StandardCharsets.UTF_8);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        var lines = status.porcelainLines().orElseThrow();

        assertAll(
                () -> assertTrue(lines.stream().anyMatch(line -> line.endsWith("tracked.txt")),
                        "the untracked file is observed"),
                () -> assertTrue(lines.stream().noneMatch(line -> line.endsWith("ignored.txt")),
                        "the ignored file is not observed"));
    }

    @Test
    @DisplayName("a git over its bound is ended, logged and the observation backs off")
    void gitOverItsBoundIsEnded(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var pidFile = base.resolve("pid");
        var runs = base.resolve("runs");
        var git = executable(base.resolve("slow-git"), """
                #!/bin/sh
                if [ "$1" = "config" ]; then exit 1; fi
                echo started >> "%s"
                echo $$ > "%s"
                sleep 30
                """.formatted(runs, pidFile));
        var status = (GitWorkTreeStatus) GitWorkTreeStatus
                .forFixture(worktree, () -> true, git, Duration.ofMillis(300)).orElseThrow();

        var first = status.porcelainLines();
        var pid = awaitPid(pidFile);
        var runsBefore = Files.readAllLines(runs, StandardCharsets.UTF_8).size();
        var second = status.porcelainLines();

        assertAll(
                () -> assertTrue(first.isEmpty(), "the slow git takes no observation"),
                () -> assertTrue(awaitExit(pid), "the git over its bound is ended"),
                () -> assertTrue(second.isEmpty(), "the backed-off take takes no observation"),
                () -> assertEquals(runsBefore, Files.readAllLines(runs, StandardCharsets.UTF_8).size(),
                        "the back-off starts no second git"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.OBSERVATION_UNAVAILABLE.resolveIdentifierString());
    }

    @Test
    @DisplayName("a git that floods its output is ended and logged")
    void floodingGitIsRefused(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var pidFile = base.resolve("flood-pid");
        var git = executable(base.resolve("flooding-git"), """
                #!/bin/sh
                if [ "$1" = "config" ]; then exit 1; fi
                echo $$ > "%s"
                yes a | head -c 5000000
                sleep 30
                """.formatted(pidFile));
        var status = GitWorkTreeStatus.forFixture(worktree, () -> true, git).orElseThrow();

        var lines = status.porcelainLines();
        var pid = awaitPid(pidFile);

        assertAll(
                () -> assertTrue(lines.isEmpty(), "a flooding git takes no observation"),
                () -> assertTrue(awaitExit(pid), "the flooding git is ended at the output cap"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.OBSERVATION_UNAVAILABLE.resolveIdentifierString());
    }

    @Test
    @DisplayName("a configuration read that exits non-zero refuses the observation")
    void configExitFailureIsLogged(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        // Only the inventory read fails: the status would succeed, so the assertion is the inventory's own refusal.
        var git = executable(base.resolve("failing-config"), """
                #!/bin/sh
                if [ "$1" = "config" ]; then exit 3; fi
                printf ' M a.txt\\n'
                """);
        var status = GitWorkTreeStatus.forFixture(worktree, () -> true, git).orElseThrow();

        assertTrue(status.porcelainLines().isEmpty(), "a non-zero config read observes nothing");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.OBSERVATION_UNAVAILABLE.resolveIdentifierString());
    }

    @Test
    @DisplayName("a valueless extensions.worktreeConfig is refused after real git runs its driver")
    void valuelessWorktreeConfigIsRefused(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        var canary = base.resolve("bare-canary");
        var script = executable(base.resolve("clean.sh"), "#!/bin/sh\necho ran >> " + canary + "\ncat\n");
        run(worktree, "init");
        run(worktree, "config", "core.repositoryformatversion", "1");
        // git reads a bare key as true; `git config` cannot write one, so the file is edited directly.
        Files.writeString(worktree.resolve(".git").resolve("config"), "[extensions]\n\tworktreeConfig\n",
                StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        run(worktree, "config", "--worktree", "filter.probe.clean", script.toString());
        Files.writeString(worktree.resolve(".gitattributes"), "*.txt filter=probe\n", StandardCharsets.UTF_8);
        Files.writeString(worktree.resolve("a.txt"), "one\n", StandardCharsets.UTF_8);
        run(worktree, "add", "a.txt");
        run(worktree, "-c", "user.name=pm-test", "-c", "user.email=pm-test@example.com",
                "commit", "-m", "init");
        Files.writeString(worktree.resolve("a.txt"), "two\n", StandardCharsets.UTF_8);
        Files.deleteIfExists(canary);
        var control = new ProcessBuilder("git", "status", "--porcelain").directory(worktree.toFile()).start();
        control.waitFor();
        var selectedByRealGit = Files.exists(canary);
        Files.deleteIfExists(canary);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        assertAll(
                () -> assertTrue(selectedByRealGit, "real git reads the bare key as true"),
                () -> assertTrue(status.porcelainLines().isEmpty(),
                        "the valueless extension refuses the observation"));
    }

    @Test
    @DisplayName("a missing baseline leaves the log read and only the file-change signals off")
    void aMissingBaselineLeavesTheLogRead(@TempDir Path base) {
        var path = Generators.letterStrings(1, 12).next() + ".java";
        var lines = new AtomicReference<Optional<List<String>>>(Optional.empty());
        var digests = new HashMap<String, Optional<String>>();
        var journal = journal(base);
        var log = base.resolve("worker.log");
        var task = RuntimeGenerators.queueTaskIds().next();
        var generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        var pump = pump(journal, new FileChangeObserver(status(lines, digests)));
        append(log, "{\"type\":\"tool_result\",\"size\":10,\"failed\":false}");
        append(log, "{\"type\":\"assistant\",\"message\":{\"content\":\"ready\"}}");

        pump.begin(task, generation, 1, new JobLog(log));
        var withoutBaseline = pump.pump(task, generation, 1, new JobLog(log));
        // A second failing take in the same attempt: the warning is once per attempt, not once per take.
        pump.pump(task, generation, 1, new JobLog(log));
        var runtimeWithoutBaseline = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).count();

        lines.set(Optional.of(List.of()));
        append(log, "{\"type\":\"tool_result\",\"size\":11,\"failed\":false}");
        pump.pump(task, generation, 1, new JobLog(log));
        lines.set(Optional.of(List.of(" M " + path)));
        digests.put(path, Optional.of("one"));
        append(log, "{\"type\":\"tool_result\",\"size\":12,\"failed\":false}");
        var changed = pump.pump(task, generation, 1, new JobLog(log));
        var runtimeAfter = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).count();

        assertAll(
                () -> assertEquals(2, withoutBaseline, "the activity lines are read without a baseline"),
                () -> assertEquals(0, runtimeWithoutBaseline, "the file-change signals stay off"),
                () -> assertTrue(changed > 0, "the pass after the baseline reads its lines"),
                () -> assertEquals(1, runtimeAfter, "the first good take becomes the baseline"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        RuntimeLogMessages.WARN.OBSERVATION_WITHOUT_BASELINE.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a truncated filter-driver inventory refuses the observation and ends the git")
    void truncatedInventoryIsRefused(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var pidFile = base.resolve("inventory-pid");
        var git = executable(base.resolve("flooding-config"), """
                #!/bin/sh
                if [ "$1" = "config" ]; then
                  echo $$ > "%s"
                  yes a | head -c 5000000
                  sleep 30
                fi
                printf ' M a.txt\\n'
                """.formatted(pidFile));
        var status = GitWorkTreeStatus.forFixture(worktree, () -> true, git).orElseThrow();

        var lines = status.porcelainLines();
        var pid = awaitPid(pidFile);

        assertAll(
                () -> assertTrue(lines.isEmpty(), "a truncated inventory observes nothing"),
                () -> assertTrue(awaitExit(pid), "the flooding inventory git is ended at the cap"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.OBSERVATION_UNAVAILABLE.resolveIdentifierString());
    }

    @Test
    @DisplayName("the git program is resolved to an absolute path, never a relative PATH entry")
    void programResolutionIsAbsolute(@TempDir Path base) throws Exception {
        var bin = Files.createDirectories(base.resolve("bin"));
        var git = executable(bin.resolve("git"), "#!/bin/sh\nexit 0\n");

        assertAll(
                () -> assertNull(GitWorkTreeStatus.resolveProgram("git", "relative-bin"),
                        "a relative PATH entry resolves no program"),
                () -> assertNull(GitWorkTreeStatus.resolveProgram("git", File.pathSeparator),
                        "an empty PATH resolves no program"),
                () -> assertEquals(git.toAbsolutePath().normalize().toString(),
                        GitWorkTreeStatus.resolveProgram("git", bin.toString()),
                        "an absolute PATH entry resolves the absolute program"));
    }

    @Test
    @DisplayName("every true spelling git accepts refuses the worktree configuration")
    void gitBooleanSpellings() {
        assertAll(
                () -> assertTrue(GitWorkTreeStatus.isGitTrue("true"), "true is a true spelling"),
                () -> assertTrue(GitWorkTreeStatus.isGitTrue("yes"), "yes is a true spelling"),
                () -> assertTrue(GitWorkTreeStatus.isGitTrue("on"), "on is a true spelling"),
                () -> assertTrue(GitWorkTreeStatus.isGitTrue("1"), "1 is a true spelling"),
                () -> assertFalse(GitWorkTreeStatus.isGitTrue("false"), "the false spelling is not true"),
                () -> assertFalse(GitWorkTreeStatus.isGitTrue("no"), "the no spelling is not true"),
                () -> assertFalse(GitWorkTreeStatus.isGitTrue(""), "an empty value is not true"),
                () -> assertTrue(GitWorkTreeStatus.isGitTrue("maybe"), "an unknown spelling fails closed"));
    }

    @Test
    @DisplayName("the metadata is checked again after the inventory and before the status")
    void metadataIsRecheckedBeforeTheStatus(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var porcelain = Files.writeString(base.resolve("porcelain"), " M a.txt\n");
        var recordFile = base.resolve("args");
        var git = fixture(base, porcelain, recordFile);
        var checks = new AtomicInteger();
        var status = GitWorkTreeStatus.forFixture(worktree, () -> checks.getAndIncrement() == 0, git).orElseThrow();

        var lines = status.porcelainLines();

        assertAll(
                () -> assertTrue(lines.isEmpty(), "a metadata change after the inventory refuses the take"),
                () -> assertFalse(Files.exists(recordFile), "the status is never started"));
    }

    @Test
    @DisplayName("an output stream that cannot be read is logged and takes no observation")
    void unreadableOutputStreamIsLogged(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        var status = (GitWorkTreeStatus) GitWorkTreeStatus
                .forFixture(worktree, () -> true, base.resolve("git"), Duration.ofMillis(300)).orElseThrow();
        Process process = EasyMock.createMock(Process.class);
        InputStream stream = EasyMock.createNiceMock(InputStream.class);
        expect(stream.readNBytes(EasyMock.anyInt())).andThrow(new IOException("stream closed"));
        replay(stream);
        expect(process.getInputStream()).andReturn(stream).anyTimes();
        expect(process.destroyForcibly()).andReturn(process).anyTimes();
        replay(process);

        assertTrue(status.readBounded(process).isEmpty(), "an unreadable stream takes no observation");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("the git environment is an allowlist, not a blocklist")
    void environmentIsAnAllowlist() {
        var builder = new ProcessBuilder("git");
        builder.environment().put("GIT_CONFIG_COUNT", "1");
        builder.environment().put("GIT_CEILING_DIRECTORIES", "/outside");
        builder.environment().put("GIT_DIR", "/outside/.git");
        builder.environment().put("GIT_WORK_TREE", "/outside");
        builder.environment().put("GIT_INDEX_FILE", "/outside/index");
        builder.environment().put("GIT_COMMON_DIR", "/outside/common");
        builder.environment().put("GIT_OBJECT_DIRECTORY", "/outside/objects");

        GitWorkTreeStatus.sanitisedEnvironment(builder);

        var environment = builder.environment();
        assertAll(
                () -> assertFalse(environment.containsKey("GIT_CONFIG_COUNT"),
                        "the inherited config count is dropped"),
                () -> assertFalse(environment.containsKey("GIT_CEILING_DIRECTORIES"),
                        "the inherited ceiling is dropped"),
                () -> assertFalse(environment.containsKey("GIT_DIR"),
                        "no inherited repository location survives"),
                () -> assertFalse(environment.containsKey("GIT_WORK_TREE"),
                        "no inherited work tree survives"),
                () -> assertFalse(environment.containsKey("GIT_INDEX_FILE"),
                        "no inherited index file survives"),
                () -> assertFalse(environment.containsKey("GIT_COMMON_DIR"),
                        "no inherited common directory survives"),
                () -> assertFalse(environment.containsKey("GIT_OBJECT_DIRECTORY"),
                        "no inherited object directory survives"),
                () -> assertEquals("", environment.get("GIT_CONFIG_GLOBAL"), "the global config is emptied"),
                () -> assertEquals("0", environment.get("GIT_OPTIONAL_LOCKS"), "the optional locks are off"),
                () -> assertEquals("1", environment.get("GIT_ATTR_NOSYSTEM"), "the system attributes are off"));
    }

    @Test
    @DisplayName("a filter driver whose name carries '=' is refused after real git selects it")
    void driverNameWithEqualsIsRefused(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        var canary = base.resolve("equals-canary");
        var script = executable(base.resolve("clean.sh"), "#!/bin/sh\necho ran >> " + canary + "\ncat\n");
        run(worktree, "init");
        run(worktree, "config", "filter.x=y.clean", script.toString());
        Files.writeString(worktree.resolve(".gitattributes"), "*.txt filter=x=y\n", StandardCharsets.UTF_8);
        Files.writeString(worktree.resolve("a.txt"), "one\n", StandardCharsets.UTF_8);
        run(worktree, "add", "a.txt");
        run(worktree, "-c", "user.name=pm-test", "-c", "user.email=pm-test@example.com",
                "commit", "-m", "init");
        Files.writeString(worktree.resolve("a.txt"), "two\n", StandardCharsets.UTF_8);
        // The unsanitised control shows that real git selects the '='-named driver: -c filter.x=y.clean=cat would
        // neutralise the key 'filter.x' instead, so the observation must refuse this repository.
        Files.deleteIfExists(canary);
        var control = new ProcessBuilder("git", "status", "--porcelain").directory(worktree.toFile()).start();
        control.waitFor();
        var selectedByRealGit = Files.exists(canary);
        Files.deleteIfExists(canary);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        assertAll(
                () -> assertTrue(selectedByRealGit, "real git selects a driver named 'x=y'"),
                () -> assertTrue(status.porcelainLines().isEmpty(), "the '='-named driver refuses the observation"));
    }

    @Test
    @DisplayName("a repository with extensions.worktreeConfig is refused after real git runs its driver")
    void worktreeConfigDriverIsRefused(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        var canary = base.resolve("worktree-canary");
        var script = executable(base.resolve("clean.sh"), "#!/bin/sh\necho ran >> " + canary + "\ncat\n");
        run(worktree, "init");
        // The extension is what a worker needs for a second configuration file: git prints its key lowercased and
        // accepts every true spelling, so the test uses one that is not the literal `true`.
        run(worktree, "config", "core.repositoryformatversion", "1");
        run(worktree, "config", "extensions.worktreeConfig", "yes");
        run(worktree, "config", "--worktree", "filter.probe.clean", script.toString());
        Files.writeString(worktree.resolve(".gitattributes"), "*.txt filter=probe\n", StandardCharsets.UTF_8);
        Files.writeString(worktree.resolve("a.txt"), "one\n", StandardCharsets.UTF_8);
        run(worktree, "add", "a.txt");
        run(worktree, "-c", "user.name=pm-test", "-c", "user.email=pm-test@example.com",
                "commit", "-m", "init");
        Files.writeString(worktree.resolve("a.txt"), "two\n", StandardCharsets.UTF_8);
        Files.deleteIfExists(canary);
        var control = new ProcessBuilder("git", "status", "--porcelain").directory(worktree.toFile()).start();
        control.waitFor();
        var selectedByRealGit = Files.exists(canary);
        Files.deleteIfExists(canary);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        assertAll(
                () -> assertTrue(selectedByRealGit, "real git runs a worktree-config driver"),
                () -> assertTrue(status.porcelainLines().isEmpty(),
                        "the second configuration file refuses the observation"));
    }

    @Test
    @DisplayName("a submodule's own clean filter is ignored, which the unsanitised control runs")
    void submoduleDriverIsIgnored(@TempDir Path base) throws Exception {
        var sub = Files.createDirectories(base.resolve("sub"));
        var canary = base.resolve("submodule-canary");
        var script = executable(base.resolve("sub-clean.sh"), "#!/bin/sh\necho ran >> " + canary + "\ncat\n");
        run(sub, "init");
        run(sub, "config", "filter.sub.clean", script.toString());
        Files.writeString(sub.resolve(".gitattributes"), "*.txt filter=sub\n", StandardCharsets.UTF_8);
        Files.writeString(sub.resolve("a.txt"), "one\n", StandardCharsets.UTF_8);
        run(sub, "add", "-A");
        run(sub, "-c", "user.name=pm-test", "-c", "user.email=pm-test@example.com", "commit", "-m", "init");
        var superRepo = Files.createDirectories(base.resolve("super"));
        run(superRepo, "init");
        run(superRepo, "-c", "protocol.file.allow=always", "submodule", "add", "-q", sub.toString(), "mod");
        // A gitlink's child status reads the clone's own configuration: the driver is configured there, and the
        // .gitattributes the clone carries selects it.
        run(superRepo.resolve("mod"), "config", "filter.sub.clean", script.toString());
        run(superRepo, "-c", "user.name=pm-test", "-c", "user.email=pm-test@example.com",
                "commit", "-m", "init");
        Files.writeString(superRepo.resolve("mod").resolve("a.txt"), "two\n", StandardCharsets.UTF_8);
        // The unsanitised control shows that git runs a gitlink's own filter in a child status; the observation
        // ignores the submodules instead, so the worker's program never starts from that configuration.
        Files.deleteIfExists(canary);
        var control = new ProcessBuilder("git", "status", "--porcelain").directory(superRepo.toFile()).start();
        control.waitFor();
        var controlRanIt = Files.exists(canary);
        Files.deleteIfExists(canary);
        var status = GitWorkTreeStatus.forWorkingDirectory(superRepo, () -> true).orElseThrow();

        var lines = status.porcelainLines().orElseThrow();

        assertAll(
                () -> assertTrue(controlRanIt, "the unsanitised control runs the submodule filter"),
                () -> assertFalse(Files.exists(canary), "the observation runs no submodule filter"),
                () -> assertTrue(lines.stream().noneMatch(line -> line.endsWith("mod")),
                        "the ignored submodule names no path"));
    }

    @Test
    @DisplayName("a porcelain rename line names both of its paths")
    void renameLineNamesBothPaths() {
        var source = Generators.letterStrings(1, 12).next() + ".java";
        var destination = Generators.letterStrings(1, 12).next() + ".java";
        var digests = new HashMap<String, Optional<String>>();
        digests.put(source, Optional.of("one"));
        digests.put(destination, Optional.of("one"));
        var lines = new AtomicReference<Optional<List<String>>>(
                Optional.of(List.of("R  " + source + " -> " + destination)));
        var observer = new FileChangeObserver(status(lines, digests));
        observer.beginAttempt();
        lines.set(Optional.of(List.of(" M " + destination)));
        digests.remove(source);

        assertEquals(List.of(source), observer.afterToolResult(), "the renamed source is observed");
    }

    private static boolean awaitExit(long pid) throws InterruptedException {
        var handle = ProcessHandle.of(pid).orElse(null);
        if (handle == null) {
            return true;
        }
        try {
            handle.onExit().get(5, TimeUnit.SECONDS);
            return true;
        } catch (ExecutionException | TimeoutException _) {
            return false;
        }
    }

    /** Waits bounded for the fixture git to record its pid, so a loaded machine cannot race the read. */
    private static long awaitPid(Path pidFile) throws IOException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (Files.exists(pidFile)) {
                var text = Files.readString(pidFile, StandardCharsets.UTF_8).strip();
                if (!text.isEmpty()) {
                    return Long.parseLong(text);
                }
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        throw new AssertionError("the fixture git did not record its pid");
    }

    private static ActivityJournal journal(Path base) {
        return ActivityJournal.ofScope(base, RuntimeGenerators.projectIds().next(),
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, RuntimeGenerators.planIds().next()),
                new FileLockManager(_ -> {
                }));
    }

    private static WorkerActivityPump pump(ActivityJournal journal, FileChangeObserver observer) {
        var mapping = ActivityEventMapping.of(
                JsonDocument.parse(EVENTS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        var mapper = new ActivityEventMapper(mapping, Map.of());
        var role = OffTrackDetectorTest.role(Map.of());
        WorkerTaskActivity tasks = createNiceMock(WorkerTaskActivity.class);
        expect(tasks.facts(anyString())).andStubReturn(Optional.of(
                new WorkerTaskActivity.TaskActivity(1, role, Set.of(), List.of())));
        replay(tasks);
        WorkerProtocol protocol = createNiceMock(WorkerProtocol.class);
        replay(protocol);
        var recorder = new ActivityRecorder(journal, tasks, protocol, new OffTrackDetector(), InstantSource.fixed(AT));
        return new WorkerActivityPump(mapper, recorder, ServedModelWatch.recordingNothing(), observer);
    }

    /** Writes the fixture git and returns its path. */
    private static Path fixture(Path base, Path porcelain, Path recordFile) throws IOException {
        var bin = Files.createDirectories(base.resolve("bin"));
        var script = """
                #!/bin/sh
                if [ "$1" = "config" ]; then exit 0; fi
                printf '%%s\\n' "$@" > "%s"
                printf '%%s|%%s|%%s' "$GIT_CONFIG_GLOBAL" "$GIT_CONFIG_SYSTEM" "$GIT_OPTIONAL_LOCKS" > "%s"
                disabled=0
                hooks=0
                for arg in "$@"; do
                  if [ "$arg" = "core.fsmonitor=false" ]; then disabled=1; fi
                  case "$arg" in core.hooksPath=*) hooks=1 ;; esac
                done
                if [ "$disabled" = "0" ]; then
                  fsmonitor=$(sed -n 's/^[[:space:]]*fsmonitor[[:space:]]*=[[:space:]]*//p' .git/config 2>/dev/null | head -1)
                  if [ -n "$fsmonitor" ]; then "$fsmonitor" >/dev/null 2>&1 || true; fi
                fi
                if [ "$hooks" = "0" ] && [ -x .git/hooks/post-index-change ]; then
                  .git/hooks/post-index-change >/dev/null 2>&1 || true
                fi
                cat "%s" 2>/dev/null
                """.formatted(recordFile, base.resolve("environment"), porcelain);
        return executable(bin.resolve("git"), script);
    }

    private static void run(Path directory, String... command) throws Exception {
        var arguments = new ArrayList<String>();
        arguments.add("git");
        arguments.addAll(List.of(command));
        var process = new ProcessBuilder(arguments).directory(directory.toFile()).redirectErrorStream(true).start();
        process.waitFor();
    }

    private static Path executable(Path file, String content) throws IOException {
        Files.writeString(file, content, StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"));
        return file;
    }

    private static void append(Path log, String line) {
        try {
            Files.writeString(log, line + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("the fixture log cannot be written", e);
        }
    }
}
