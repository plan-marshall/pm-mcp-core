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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.NeedsOperatorSource.Kind;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.DiskSpace;
import de.planmarshall.runtime.job.DiskSpace.Measured;
import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The sweep's step for the short disks: it reads before it admits, and it is the source of the need {@code disk_short}.
 * The kind, the address and the reports are contract literals.
 */
@EnableGeneratorController
@DisplayName("Short disk step")
class ShortDiskStepTest {

    private static final long GIB = 1L << 30;

    @TempDir
    Path base;

    private final AtomicLong free = new AtomicLong(GIB);
    private final List<Boolean> shortAtAdmission = new ArrayList<>();
    private final String project = CoreGenerators.lowerCaseWords(3, 12).next();
    private Instant now;
    private DiskSpace space;
    private ShortDiskStep step;

    @BeforeEach
    void create() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        expect(reader.read(anyObject(Path.class)))
                .andAnswer(() -> new DiskSpace.Reading("disk", free.get(), 1000 * GIB)).anyTimes();
        replay(reader);
        space = new DiskSpace(base, () -> now, reader, FreeDiskSpaceSink.NONE);
        // the project has no store of its own: it is enrolled but its root is not known yet
        step = new ShortDiskStep(base, () -> List.of(project), space, () -> {
            var enough = space.shortDisks().isEmpty();
            shortAtAdmission.add(!enough);
            return enough ? List.of(new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next())) : List.of();
        });
    }

    @Test
    @DisplayName("reads the disks before it admits, and reports what it found")
    void readsBeforeItAdmits() {
        var whileShort = step.run("machine", now);
        free.set(500 * GIB);
        var withSpace = step.run("machine", now);

        assertAll(
                () -> assertEquals(List.of(true, false), shortAtAdmission, "each admission sees the new reading"),
                () -> assertEquals(new RecoveryStep.Outcome.Done("short disks: 1, admitted jobs: 0"), whileShort,
                        "the report counts the short disk"),
                () -> assertEquals(new RecoveryStep.Outcome.Done("short disks: 0, admitted jobs: 1"), withSpace,
                        "the report counts the admitted job"));
    }

    @Test
    @DisplayName("contributes the need disk_short since the first short reading, and none with space again")
    void contributesTheNeed() {
        var since = now;
        step.run("machine", now);
        now = now.plusSeconds(Generators.integers(1, 600).next());
        step.run("machine", now);

        var entry = step.contributions().getFirst();
        free.set(500 * GIB);
        step.run("machine", now);

        assertAll(
                () -> assertEquals(List.of(Kind.DISK_SHORT), step.ownedKinds(), "the step owns the one kind"),
                () -> assertEquals(Kind.DISK_SHORT, entry.kind(), "the entry names the need"),
                () -> assertEquals(1, entry.count(), "one short disk is one item"),
                () -> assertEquals("/api/v1/system/metrics", entry.address(), "the item leads to the figures"),
                () -> assertEquals(Optional.of(since), entry.waitsSince(), "it waits since the first short reading"),
                () -> assertTrue(step.contributions().isEmpty(), "the need goes away with the space"));
    }

    @Test
    @DisplayName("a project whose store cannot be read keeps neither the disks from their reading nor the held jobs")
    void unreadableStore() throws IOException {
        space.isShort(project, base.resolve("checkout"));
        Files.createDirectories(LockKey.projectStore(base, project).resolve(ProjectStore.IDENTITY_FILE));
        free.set(500 * GIB);

        var outcome = step.run("machine", now);

        assertEquals(new RecoveryStep.Outcome.Done("short disks: 0, admitted jobs: 1, unread projects: 1"), outcome,
                "the pass goes on and names the project's failure");
        assertEquals(List.of(project), space.last().stream().map(Measured::projectId).filter(Objects::nonNull).toList(),
                "the last reading of the project is kept");
    }
}
