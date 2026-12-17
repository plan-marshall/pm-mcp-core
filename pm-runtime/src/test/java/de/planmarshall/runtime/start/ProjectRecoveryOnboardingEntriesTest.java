/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.start.ProjectRecovery.Result;
import de.planmarshall.runtime.start.RecoveryStep.Name;
import de.planmarshall.runtime.test.AuditSinkDoubles;

/**
 * The recovery of onboarding entries ({@code onboardings/<entry_id>/}, Runtime Lifecycle § Per-Project Recovery): its
 * journal is rolled forward, its unsettled jobs are settled and the job-private directories of its ended jobs are
 * removed, while an entry with no interrupted work is left untouched and the directory of a running job of another
 * scope is kept.
 */
@EnableGeneratorController
@EnableTestLogger
@Timeout(value = 60)
@DisplayName("Onboarding entry recovery")
class ProjectRecoveryOnboardingEntriesTest {

    /** Contract literal: an entry id is {@code ent-} and 16 lower-case hexadecimal digits. */
    private static final String ENTRY_PREFIX = "ent-";

    @TempDir
    Path base;

    private Instant boot;
    private Instant now;
    private FileLockManager lockManager;
    private AuditSink auditSink;
    private ProcessGroupSignals signals;
    private JobRecoveryStep.Signalling signalling;
    private Clock clock;

    @BeforeEach
    void setUp() {
        boot = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        now = boot.plus(Duration.ofSeconds(Generators.integers(1, 3_600).next()));
        auditSink = AuditSinkDoubles.capturing();
        lockManager = new FileLockManager(auditSink);
        signals = createMock(ProcessGroupSignals.class);
        replay(signals);
        signalling = new JobRecoveryStep.Signalling(signals, new TerminationProtocol(signals));
        clock = Clock.fixed(now, ZoneOffset.UTC);
    }

    private String entryId() {
        return ENTRY_PREFIX + Generators.strings("0123456789abcdef", 16, 16).next();
    }

    private void mkdirs(String relative) throws IOException {
        Files.createDirectories(base.resolve(relative));
    }

    private ProjectRecovery recovery() {
        return ProjectRecovery.withOnboardingEntries(base, lockManager, auditSink, signalling, boot,
                JobRecoveryStep.Slots.NONE, clock, Runnable::run);
    }

    private static String hex(int length) {
        return Generators.strings("0123456789abcdef", length, length).next();
    }

    /**
     * The entry scope of the specification's layout, written for the test: home {@code onboardings/<entry_id>/}, the
     * journal at {@code mcp/transaction-journal.json}, the sidecar at {@code mcp/digests.json} and the entry lock.
     */
    private JournalScope entryScope(String entryId) {
        var home = base.toAbsolutePath().normalize().resolve("onboardings").resolve(entryId);
        return new JournalScope(JournalScopeType.WORKSPACE, null, home,
                home.resolve("mcp/transaction-journal.json"), home.resolve("mcp/digests.json"), List.of(home),
                LockKey.onboardingEntry(base, entryId));
    }

    private JobRecord writeQueuedProbe(String entryId) {
        var store = JobRecordStore.ofEntry(base, entryId);
        var scope = new Scope(Scope.Type.ENTRY, entryId);
        try (var transaction = lockManager.openTransaction()) {
            var jobId = store.allocate(transaction, JobId.Kind.PROBE, scope);
            var job = JobRecord.builder().jobId(jobId).execution(Execution.PROCESS).scope(scope)
                    .budgetKey("probe:version").budgetSeconds(Generators.integers(1, 300).next())
                    .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                    .status(Status.QUEUED).argvDigest(hex(64)).confinement(Confinement.UNAVAILABLE)
                    .createdAt(boot.minusSeconds(Generators.integers(1, 120).next())).clampedValues(List.of())
                    .build();
            store.writeQueued(transaction, job);
            return job;
        }
    }

    @Test
    @DisplayName("an interrupted entry's journal is rolled forward")
    void interruptedEntryJournalRolledForward() throws Exception {
        var entryId = entryId();
        var scope = entryScope(entryId);
        var content = Generators.letterStrings(5, 24).next().getBytes(StandardCharsets.UTF_8);
        RecoveryStepFixtures.interruptedReplace(scope, content);

        var recovery = recovery();
        recovery.startBackgroundPass();
        var result = assertInstanceOf(Result.Recovered.class, recovery.awaitRecovered(entryId),
                "the entry must be recovered");

        var outcome = result.outcome();
        assertAll("the entry's journal",
                () -> assertFalse(outcome.failed(), "the entry recovery must not fail"),
                () -> assertEquals(List.of(Name.JOBS_AND_WORKERS, Name.JOURNAL_ROLL_FORWARD),
                        outcome.steps().stream().map(ProjectRecovery.StepResult::name).toList(),
                        "an entry recovers its jobs and its journal"),
                () -> assertArrayEquals(content, Files.readAllBytes(scope.resolve(RecoveryStepFixtures.STORE)),
                        "the journaled target must be applied"),
                () -> assertFalse(Files.exists(scope.journalFile()),
                        "the rolled-forward journal must be gone"));
    }

    @Test
    @DisplayName("an entry's unsettled probe is settled killed and its job-private directory removed")
    void entryJobSettledAndDirectoryRemoved() throws Exception {
        var entryId = entryId();
        var job = writeQueuedProbe(entryId);
        var jobPrivate = base.resolve("run/jobs").resolve(job.jobId().value());
        Files.createDirectories(jobPrivate.resolve("cwd"));
        Files.createDirectories(jobPrivate.resolve("data"));
        Files.writeString(jobPrivate.resolve("data/login"), Generators.letterStrings(4, 16).next());

        var recovery = recovery();
        recovery.startBackgroundPass();
        var outcome = assertInstanceOf(Result.Recovered.class, recovery.awaitRecovered(entryId),
                "the entry must be recovered").outcome();

        var store = JobRecordStore.ofEntry(base, entryId);
        var settled = store.read(job.jobId()).orElseThrow();
        assertAll("the entry's unsettled job",
                () -> assertFalse(outcome.failed(), "the entry recovery must not fail"),
                () -> assertEquals(Status.ENDED, settled.status(), "the queued probe must be settled"),
                () -> assertEquals(Fate.KILLED, settled.fate(), "the probe must be killed by the recovery"),
                () -> assertEquals(now, settled.endedAt(), "the probe ends at the recovery instant"),
                () -> assertFalse(Files.exists(jobPrivate),
                        "the ended probe's job-private directory must be removed"));
    }

    @Test
    @DisplayName("the directory of a job already ended before the recovery is removed")
    void endedJobDirectoryIsRemoved() throws Exception {
        var entryId = entryId();
        var queued = writeQueuedProbe(entryId);
        var store = JobRecordStore.ofEntry(base, entryId);
        try (var transaction = lockManager.openTransaction()) {
            store.writeFate(transaction, queued.toBuilder().status(Status.ENDED).fate(Fate.KILLED)
                    .outcomeRow(4).endedAt(now.minusSeconds(1)).build());
        }
        var jobPrivate = base.resolve("run/jobs").resolve(queued.jobId().value());
        Files.createDirectories(jobPrivate.resolve("cwd"));

        var recovery = recovery();
        recovery.startBackgroundPass();
        var outcome = assertInstanceOf(Result.Recovered.class, recovery.awaitRecovered(entryId),
                "the entry must be recovered").outcome();

        assertAll("the already ended job",
                () -> assertFalse(outcome.failed(), "the entry recovery must not fail"),
                () -> assertEquals(Status.ENDED, store.read(queued.jobId()).orElseThrow().status(),
                        "the ended job stays ended"),
                () -> assertFalse(Files.exists(jobPrivate),
                        "the ended job's directory must be removed"));
    }

    @Test
    @DisplayName("matched control: a running job of another scope keeps its job-private directory")
    void runningJobOfAnotherScopeKeepsItsDirectory() throws Exception {
        var entryId = entryId();
        mkdirs("onboardings/" + entryId);
        var machine = JobRecordStore.ofMachine(base);
        var scope = new Scope(Scope.Type.MACHINE, null);
        JobId jobId;
        try (var transaction = lockManager.openTransaction()) {
            jobId = machine.allocate(transaction, JobId.Kind.PROBE, scope);
            var job = JobRecord.builder().jobId(jobId).execution(Execution.PROCESS).scope(scope)
                    .budgetKey("probe:version").budgetSeconds(Generators.integers(1, 300).next())
                    .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                    .status(Status.RUNNING).argvDigest(hex(64)).confinement(Confinement.UNAVAILABLE)
                    .createdAt(boot).clampedValues(List.of()).build();
            machine.writeAhead(transaction, job);
        }
        var jobPrivate = base.resolve("run/jobs").resolve(jobId.value());
        Files.createDirectories(jobPrivate.resolve("cwd"));

        var recovery = recovery();
        recovery.startBackgroundPass();
        var outcome = assertInstanceOf(Result.Recovered.class, recovery.awaitRecovered(entryId),
                "the entry must be recovered").outcome();

        assertAll("the running job of another scope",
                () -> assertFalse(outcome.failed(), "the entry recovery must not fail"),
                () -> assertEquals(Status.RUNNING, machine.read(jobId).orElseThrow().status(),
                        "the machine job must not be settled by an entry's recovery"),
                () -> assertTrue(Files.isDirectory(jobPrivate),
                        "the running job's directory must be kept"));
    }

    @Test
    @DisplayName("a directory whose name is no entry id is not an onboarding entry")
    void nonEntryIdDirectoryIsSkipped() throws Exception {
        var entryId = entryId();
        mkdirs("onboardings/" + entryId);
        mkdirs("onboardings/project-" + hex(8));

        var ids = OnboardingEntries.of(base).entryIds();

        assertEquals(List.of(entryId), ids, "only an EntryId directory is an onboarding entry");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a symbolic-link base is followed when listing onboarding entries")
    void symbolicLinkBaseIsFollowed() throws Exception {
        var real = base.resolve("real");
        var linked = base.resolve("linked");
        var entryId = entryId();
        Files.createDirectories(real.resolve("onboardings").resolve(entryId));
        Files.createSymbolicLink(linked, real);

        var ids = OnboardingEntries.of(linked).entryIds();

        assertEquals(List.of(entryId), ids, "the linked base's entries are listed");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a symbolic link in place of a job-private directory keeps its target")
    void symlinkedJobPrivateDirectoryIsKept() throws Exception {
        var entryId = entryId();
        var job = writeQueuedProbe(entryId);
        var target = base.resolve("kept-target");
        var marker = target.resolve("login");
        Files.createDirectories(target);
        Files.writeString(marker, Generators.letterStrings(4, 16).next());
        var jobPrivate = base.resolve("run/jobs").resolve(job.jobId().value());
        Files.createDirectories(jobPrivate.getParent());
        Files.createSymbolicLink(jobPrivate, target);

        var recovery = recovery();
        recovery.startBackgroundPass();
        var outcome = assertInstanceOf(Result.Recovered.class, recovery.awaitRecovered(entryId),
                "the entry must be recovered").outcome();

        assertAll("the symlinked job-private directory",
                () -> assertFalse(outcome.failed(), "the entry recovery must not fail"),
                () -> assertTrue(Files.isSymbolicLink(jobPrivate), "the symbolic link is kept"),
                () -> assertTrue(Files.exists(marker), "the link's target directory is untouched"));
    }

    @Test
    @DisplayName("an entry with no interrupted work is left untouched")
    void entryWithNoInterruptedWorkIsLeftUntouched() throws Exception {
        var entryId = entryId();
        var home = base.resolve("onboardings").resolve(entryId);
        Files.createDirectories(home);
        var entryFile = home.resolve("entry.json");
        var state = "{\"state\":\"" + Generators.letterStrings(3, 12).next() + "\"}";
        Files.writeString(entryFile, state);
        var before = names(home);

        var recovery = recovery();
        recovery.startBackgroundPass();
        var outcome = assertInstanceOf(Result.Recovered.class, recovery.awaitRecovered(entryId),
                "the entry must be recovered").outcome();

        var after = names(home);
        assertAll("the entry without interrupted work",
                () -> assertFalse(outcome.failed(), "the entry recovery must not fail"),
                () -> assertEquals(state, Files.readString(entryFile), "the entry record must be unchanged"),
                () -> assertEquals(before, after, "no file must be added to the entry's home"));
    }

    private static List<String> names(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            return entries.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }
}
