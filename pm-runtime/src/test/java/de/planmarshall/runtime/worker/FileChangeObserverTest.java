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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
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
    @DisplayName("a git that cannot start is logged and takes no observation")
    void gitFailureIsLogged(@TempDir Path base) throws Exception {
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
    @DisplayName("a directory, an absent path, a large file and an outside path digest distinctly")
    void digestKinds(@TempDir Path base) throws Exception {
        var worktree = Files.createDirectories(base.resolve("tree"));
        Files.createDirectories(worktree.resolve(".git"));
        Files.createDirectories(worktree.resolve("sub"));
        var large = worktree.resolve("large.bin");
        Files.write(large, new byte[4 * 1024 * 1024 + 1]);
        var status = GitWorkTreeStatus.forWorkingDirectory(worktree, () -> true).orElseThrow();

        assertAll(
                () -> assertEquals(Optional.of("directory"), status.digest("sub"),
                        "a directory has the directory marker"),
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

        assertTrue(observer.afterToolResult().isEmpty(), "a forgotten baseline observes nothing");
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
