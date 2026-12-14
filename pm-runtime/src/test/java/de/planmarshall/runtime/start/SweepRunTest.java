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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.metrics.MachineStoreSize;

/**
 * The run surface of the periodic sweep (Runtime Lifecycle § Periodic Sweep): the listing names what the next pass would
 * remove and removes nothing, the run at once calls the quiet-window retirement exactly once and measures the machine
 * store with the instant of the pass, and each step reports its count with the instant of the run.
 */
@EnableGeneratorController
@DisplayName("Sweep run")
class SweepRunTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z");

    @TempDir
    Path base;

    private final List<AuditEvent> events = new ArrayList<>();
    private String projectId;

    @BeforeEach
    void create() {
        projectId = CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private SweepRun run(QuietWindowRetirement retirement, MachineStoreSize diskUse) {
        var locks = new FileLockManager(events::add);
        var retention = new SweepRetention(90, 5, 0, 90);
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var steps = List.<SweepStep>of(new StoreResidueSweep(SweepStep.Name.WORKSPACE_ROWS, base, locks,
                        events::add, clock, retention),
                new StoreResidueSweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS, base, locks, events::add, clock,
                        retention),
                new FilesystemResidueSweep(SweepStep.Name.FILESYSTEM_RESIDUE, base, events::add, clock, 365,
                        Set::of, FilesystemResidueSweep.DaemonProcesses.NONE),
                new FilesystemResidueSweep(SweepStep.Name.ROTATED_AUDIT_FILES, base, events::add, clock, 365,
                        Set::of, FilesystemResidueSweep.DaemonProcesses.NONE));
        return new SweepRun(steps, diskUse, retirement);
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
                () -> assertFalse(listing.steps().isEmpty(), "the listing names its steps"),
                () -> assertTrue(listing.steps().stream().allMatch(step -> step.candidates().isEmpty()),
                        "an empty base has no candidate"));
    }

    @Test
    @DisplayName("the run at once calls the retirement once and measures the machine store")
    void applyCallsRetirementOnceAndMeasures() {
        var measured = new MachineStoreSize.Size(42, NOW);
        QuietWindowRetirement retirement = createMock(QuietWindowRetirement.class);
        MachineStoreSize diskUse = createMock(MachineStoreSize.class);
        expect(retirement.retire(NOW)).andReturn(2);
        expect(diskUse.measure()).andReturn(Optional.of(measured));
        replay(retirement, diskUse);

        var applied = run(retirement, diskUse).apply(projectId, NOW, true);

        verify(retirement, diskUse);
        assertAll(
                () -> assertEquals(NOW, applied.at(), "the pass carries its instant"),
                () -> assertEquals(2, applied.retiredLessons(), "the retirement is called once"),
                () -> assertEquals(Optional.of(measured), applied.diskUse(), "the size is recorded with its instant"),
                () -> assertEquals(4, applied.steps().size(), "every step reports its count"),
                () -> assertTrue(applied.steps().stream().allMatch(step -> "none".equals(step.report())
                        || step.report().endsWith(": none")), "an empty pass reports none"));
    }

    @Test
    @DisplayName("a size that cannot be measured is unavailable, never zero")
    void unmeasuredSizeIsUnavailable() {
        QuietWindowRetirement retirement = createMock(QuietWindowRetirement.class);
        MachineStoreSize diskUse = createMock(MachineStoreSize.class);
        expect(retirement.retire(NOW)).andReturn(0);
        expect(diskUse.measure()).andReturn(Optional.empty());
        replay(retirement, diskUse);

        var applied = run(retirement, diskUse).apply(projectId, NOW, false);

        assertTrue(applied.diskUse().isEmpty(), "an unmeasured size is unavailable");
    }
}
