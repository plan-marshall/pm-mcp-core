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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.DiskSpace;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.lock.StaleLeaseSweep.EmptyPopulation;
import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;
import de.planmarshall.runtime.metrics.MachineStoreSize;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.workspace.WorktreeRemovals;

/**
 * The run surface of the periodic sweep (Runtime Lifecycle § Periodic Sweep): the listing names what the next pass would
 * remove and removes nothing, the run at once calls the quiet-window retirement exactly once and measures the machine
 * store with a real {@link DiskUse}, every step reports its count with the instant of the run, and a pass over a filled
 * store and filesystem removes exactly the ids the listing named while the job record whose private directory remained
 * is reported as skipped.
 */
@EnableGeneratorController
@DisplayName("Sweep run")
class SweepRunTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z");
    /** The codes of an empty population (Store Schemas § Evidence-Based Removal Sweeps). */
    private static final Set<String> EMPTY_CODES = Arrays.stream(EmptyPopulation.values()).map(EmptyPopulation::code)
            .collect(Collectors.toUnmodifiableSet());

    @TempDir
    Path base;

    private final List<AuditEvent> events = new ArrayList<>();
    private String projectId;
    private FileLockManager locks;
    private Clock clock;
    private DiskSpace.Reader disk;

    @BeforeEach
    void create() throws IOException {
        // the space of the machine the test runs on decides nothing
        disk = createMock(DiskSpace.Reader.class);
        expect(disk.read(anyObject(Path.class))).andStubReturn(new DiskSpace.Reading("disk", 500L << 30, 1000L << 30));
        replay(disk);
        projectId = CoreGenerators.lowerCaseWords(3, 12).next();
        locks = new FileLockManager(events::add);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
    }

    private SweepRun run(QuietWindowRetirement retirement, MachineStoreSize diskUse) {
        return new SweepRun(Arrays.stream(SweepStep.Name.values()).map(this::stepFor).toList(), diskUse, retirement);
    }

    private SweepStep stepFor(SweepStep.Name name) {
        var retention = new SweepRetention(90, 5, 0, 90);
        return switch (name) {
            case WORKSPACE_ROWS -> new StoreResidueSweep(SweepStep.Name.WORKSPACE_ROWS, base, locks, events::add,
                    clock, retention);
            case ENDED_TASK_AND_JOB_RECORDS -> new StoreResidueSweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS,
                    base, locks, events::add, clock, retention);
            case PENDING_ENTRY_RECORDS -> new PendingEntryRecordsSweep(base, locks, events::add, clock);
            case FILESYSTEM_RESIDUE -> new FilesystemResidueSweep(SweepStep.Name.FILESYSTEM_RESIDUE, base,
                    events::add, clock, 365, Set::of, FilesystemResidueSweep.DaemonProcesses.NONE);
            case ROTATED_AUDIT_FILES -> new FilesystemResidueSweep(SweepStep.Name.ROTATED_AUDIT_FILES, base,
                    events::add, clock, 365, Set::of, FilesystemResidueSweep.DaemonProcesses.NONE);
            case RETIRED_LESSON_BODIES -> new RetiredLessonBodiesSweep(base, locks, events::add, clock, retention);
            case PLANNING_TREES -> new PlanningTreeSweep(base, _ -> createMock(PlanWorktrees.class),
                    WorktreeRemovals.none(), events::add, clock);
            case CLEANUP_CHECK -> new CleanupCheck(base, locks, events::add, clock,
                    (kind, from, subject, body, detail) -> null);
            case SHORT_DISK -> new ShortDiskStep(base, EnrolledProjects.NONE,
                    new DiskSpace(base, clock, disk, FreeDiskSpaceSink.NONE), List::of);
        };
    }

    private DiskUse diskUse() {
        return new DiskUse(base, clock);
    }

    private static String payload() {
        return Generators.letterStrings(3, 40).next();
    }

    @Test
    @DisplayName("a listing removes nothing and calls neither the retirement nor the disk-use port")
    void listingRemovesNothing() {
        QuietWindowRetirement retirement = createMock(QuietWindowRetirement.class);
        MachineStoreSize diskUse = createMock(MachineStoreSize.class);
        replay(retirement, diskUse);

        var listing = run(retirement, diskUse).list(projectId, NOW, true);

        verify(retirement, diskUse);
        assertAll(
                () -> assertEquals(NOW, listing.at(), "the listing carries the instant it would run at"),
                () -> assertEquals(Arrays.stream(SweepStep.Name.values())
                                .filter(name -> !name.ofTheMachine())
                                .map(Enum::name).toList(),
                        listing.steps().stream().map(step -> step.step().name()).toList(),
                        "the listing names every residue-lister step"),
                () -> assertTrue(listing.steps().stream().allMatch(step -> step.candidates().isEmpty()),
                        "an empty base has no candidate"));
    }

    @Test
    @DisplayName("the run at once calls the retirement once and measures the machine store")
    void applyCallsRetirementOnceAndMeasures() throws Exception {
        var machine = Files.createDirectories(base.resolve("machine"));
        var payload = payload();
        Files.writeString(machine.resolve("state.json"), payload);
        var expectedSize = (long) payload.getBytes(StandardCharsets.UTF_8).length;
        var diskUse = diskUse();
        QuietWindowRetirement retirement = createMock(QuietWindowRetirement.class);
        expect(retirement.retire(NOW)).andReturn(2);
        replay(retirement);

        var applied = run(retirement, diskUse).apply(projectId, NOW, true);

        verify(retirement);
        assertAll(
                () -> assertEquals(NOW, applied.at(), "the pass carries its instant"),
                () -> assertEquals(2, applied.retiredLessons(), "the retirement is called once"),
                () -> assertTrue(applied.diskUse().isPresent(), "the size is measured by the pass"),
                () -> assertEquals(expectedSize, applied.diskUse().orElseThrow().bytes(),
                        "the size sums the machine store's files"),
                () -> assertEquals(NOW, applied.diskUse().orElseThrow().measuredAt(),
                        "the measurement carries its instant"),
                () -> assertEquals(applied.diskUse(), diskUse.last(),
                        "the port answers the last measurement without walking"),
                () -> assertEquals(Arrays.stream(SweepStep.Name.values()).map(Enum::name).toList(),
                        applied.steps().stream().map(step -> step.step().name()).toList(),
                        "the run reports every sweep step"),
                () -> assertTrue(applied.steps().stream()
                                .filter(step -> step.step() != SweepStep.Name.PENDING_ENTRY_RECORDS)
                                .allMatch(step -> EMPTY_CODES.contains(step.report())
                                        || step.report().endsWith(": none")),
                        "an empty pass reports an empty population"),
                () -> assertEquals("removed 0 pending entry directories",
                        applied.steps().stream()
                                .filter(step -> step.step() == SweepStep.Name.PENDING_ENTRY_RECORDS)
                                .findFirst().orElseThrow().report(),
                        "the pending step reports its zero count"),
                () -> assertEquals(0, applied.removed(), "an empty pass removes nothing"));
    }

    @Test
    @DisplayName("a size that cannot be measured is unavailable, never zero")
    void unmeasuredSizeIsUnavailable() throws Exception {
        Files.writeString(base.resolve("machine"), payload());
        var diskUse = diskUse();
        QuietWindowRetirement retirement = createMock(QuietWindowRetirement.class);
        expect(retirement.retire(NOW)).andReturn(0);
        replay(retirement);

        var applied = run(retirement, diskUse).apply(projectId, NOW, false);

        assertAll("the unmeasured size",
                () -> assertTrue(applied.diskUse().isEmpty(), "an unmeasured size is unavailable"),
                () -> assertTrue(diskUse.last().isEmpty(), "no zero measurement is recorded"));
    }

    @Test
    @DisplayName("apply removes exactly the ids the listing names and reports the skipped job record")
    void applyRemovesExactlyListedItems() throws Exception {
        var workspace = JournalScope.workspace(base, projectId);
        Files.createDirectories(workspace.journalFile().getParent());
        var pending = Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        var entryId = new EntryId("ent-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var entryDirectory = Files.createDirectories(pending.resolve(entryId.value()));
        var jobId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        var jobDirectory = Files.createDirectories(base.resolve("run/jobs").resolve(jobId.value()));
        Files.writeString(jobDirectory.resolve("prompt.md"), payload());
        var endedAt = NOW.minus(Generators.longs(91, 365).next(), ChronoUnit.DAYS);
        var createdAt = endedAt.minus(Generators.longs(1, 3600).next(), ChronoUnit.SECONDS);
        var budgetKey = RuntimeGenerators.shortWords().next() + ":" + RuntimeGenerators.shortWords().next();
        var job = JobRecord.builder().jobId(jobId).execution(JobRecord.Execution.IN_PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.MACHINE, null))
                .status(JobRecord.Status.ENDED).fate(JobRecord.Fate.SUCCEEDED)
                .confinement(JobRecord.Confinement.NOT_APPLICABLE).egress(JobRecord.Egress.UNENFORCED)
                .budgetKey(budgetKey).budgetSeconds(Generators.longs(1, 3600).next())
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .createdAt(createdAt).endedAt(endedAt)
                .outcomeRow(Generators.integers(1, 13).next()).clampedValues(List.of()).build();
        var store = JobRecordStore.ofMachine(base);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey(job.scope()));
            store.writeFate(transaction, job);
        }
        QuietWindowRetirement retirement = createMock(QuietWindowRetirement.class);
        expect(retirement.retire(NOW)).andReturn(0);
        replay(retirement);
        var sweepRun = run(retirement, diskUse());

        var listing = sweepRun.list(projectId, NOW, true);
        var listedIds = listing.steps().stream().flatMap(step -> step.candidates().stream())
                .map(ResidueLister.Candidate::id).collect(Collectors.toSet());
        var before = events.size();
        var applied = sweepRun.apply(projectId, NOW, true);
        var removedIds = events.subList(before, events.size()).stream()
                .filter(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())
                        || AuditEvent.PENDING_ENTRY_REMOVED.equals(event.event()))
                .map(event -> event.details().containsKey(AuditEvent.DETAIL_ID)
                        ? String.valueOf(event.details().get(AuditEvent.DETAIL_ID))
                        : String.valueOf(event.details().get(AuditEvent.DETAIL_ENTRY_ID)))
                .collect(Collectors.toSet());
        var endedReport = applied.steps().stream()
                .filter(step -> step.step() == SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).findFirst().orElseThrow()
                .report();

        assertAll("the one selection pass",
                () -> assertEquals(Set.of(entryId.value(), jobId.value()), listedIds,
                        "the listing names the pending and job directories"),
                () -> assertEquals(listedIds, removedIds, "apply removes exactly the listed ids"),
                () -> assertTrue(endedReport.contains(jobId.value()) && endedReport.contains("job-private directory"),
                        "the skipped job record is reported by its directory"),
                () -> assertTrue(Files.exists(store.recordPath(jobId)),
                        "the job record stays while its private directory remained"),
                () -> assertFalse(Files.exists(jobDirectory), "the job-private directory is removed"),
                () -> assertFalse(Files.exists(entryDirectory), "the pending-entry directory is removed"));
    }
}
