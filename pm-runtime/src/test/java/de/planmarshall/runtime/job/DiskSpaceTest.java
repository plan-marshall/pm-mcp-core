/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.DiskSpace.Measured;
import de.planmarshall.runtime.job.DiskSpace.Reading;
import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;

/**
 * The free space of the disks (PM-EXEC-4). The bounds are the contract: short below the smaller of 5 GiB and 5 %, no
 * longer short from the smaller of 8 GiB and 8 %.
 */
@EnableGeneratorController
@DisplayName("Free space of the disks")
class DiskSpaceTest {

    private static final long GIB = 1L << 30;
    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    private final String project = CoreGenerators.lowerCaseWords(3, 12).next();
    private final Path root = Path.of("/projects", project);

    private static DiskSpace.Reader reader(Path directory, Reading... readings) throws IOException {
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        for (var reading : readings) {
            expect(reader.read(directory)).andReturn(reading).once();
        }
        expect(reader.read(anyObject(Path.class))).andStubReturn(new Reading("machine", 500 * GIB, 1000 * GIB));
        replay(reader);
        return reader;
    }

    private static DiskSpace space(DiskSpace.Reader reader) {
        return new DiskSpace(Path.of("/base"), () -> NOW, reader, FreeDiskSpaceSink.NONE);
    }

    @ParameterizedTest(name = "{1} bytes free of {0} GiB: short {2}")
    @CsvSource({"1000, 5368709119, true", "1000, 5368709120, false", "50, 2684354549, true", "50, 2684354560, false"})
    @DisplayName("a disk is short below the smaller of 5 GiB and 5 %")
    void shortBelow(long sizeGib, long free, boolean expected) throws Exception {
        var space = space(reader(root, new Reading("d", free, sizeGib * GIB)));

        assertEquals(expected, space.isShort(project, root), "the bound decides about the disk");
    }

    @ParameterizedTest(name = "of {0} GiB: still short with {1}, enough with {2}")
    @CsvSource({"1000, 8589934591, 8589934592", "50, 4294967200, 4294967296"})
    @DisplayName("a short disk stays short until the smaller of 8 GiB and 8 % is free")
    void enoughFrom(long sizeGib, long stillShort, long enough) throws Exception {
        var size = sizeGib * GIB;
        var space = space(reader(root, new Reading("d", GIB, size), new Reading("d", stillShort, size),
                new Reading("d", enough, size), new Reading("d", stillShort, size)));

        var answers = List.of(space.isShort(project, root), space.isShort(project, root),
                space.isShort(project, root), space.isShort(project, root));

        assertEquals(List.of(true, true, false, false), answers, "between the bounds the state stays what it was");
    }

    @Test
    @DisplayName("a space that cannot be read is not short, also on a disk that was short, and is no last reading")
    void unreadable() throws Exception {
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        expect(reader.read(root)).andReturn(new Reading("d", GIB, 1000 * GIB)).once();
        expect(reader.read(root)).andThrow(new IOException("not mounted")).once();
        expect(reader.read(root)).andReturn(new Reading("d", 0, 0)).once();
        expect(reader.read(Path.of("/base"))).andStubReturn(new Reading("m", 500 * GIB, 1000 * GIB));
        replay(reader);
        var sink = new ArrayList<Long>();
        var space = new DiskSpace(Path.of("/base"), () -> NOW, reader, (projectId, free, readAt) -> {
            if (projectId != null) {
                sink.add(free);
            }
        });

        var before = space.isShort(project, root);
        var failed = space.isShort(project, root);
        var withoutSize = space.isShort(project, root);

        assertAll(
                () -> assertTrue(before, "the readable disk is short"),
                () -> assertFalse(failed, "a failed reading holds nothing"),
                () -> assertFalse(withoutSize, "a disk without a size is no reading"),
                () -> assertEquals(GIB, sink.getFirst(), "the sink gets the free space"),
                () -> assertNull(sink.get(1), "the sink learns that the reading failed"),
                () -> assertEquals(1, space.last().size(), "only the machine store has a reading"));
    }

    @Test
    @DisplayName("the disk of the machine store holds a project whose own disk has space, and is named once")
    void machineStoreIsShort() throws Exception {
        DiskSpace.Reader reader = EasyMock.createNiceMock(DiskSpace.Reader.class);
        expect(reader.read(anyObject(Path.class))).andReturn(new Reading("one", GIB, 1000 * GIB)).anyTimes();
        replay(reader);
        var space = space(reader);

        var held = space.isShort(project, root);

        var shortDisks = space.shortDisks();
        assertAll(
                () -> assertTrue(held, "the shared disk holds the project"),
                () -> assertEquals(2, space.last().size(), "both directories have a reading"),
                () -> assertEquals(1, shortDisks.size(), "one disk is one short disk"),
                () -> assertNull(shortDisks.getFirst().projectId(), "it is named by the machine store"),
                () -> assertEquals(NOW, shortDisks.getFirst().shortSince(), "it tells since when it is short"));
    }

    @Test
    @DisplayName("reading every disk forgets a project that is gone")
    void forgetsAProject() throws Exception {
        var space = space(reader(root, new Reading("d", GIB, 1000 * GIB)));
        space.readAll(List.of(project), Map.of(project, root));
        var before = space.last().stream().map(Measured::isShort).toList();

        space.readAll(List.of(), Map.of());

        assertAll(
                () -> assertEquals(List.of(false, true), before, "the machine store's reading comes first"),
                () -> assertEquals(1, space.last().size(), "the project that is gone has no reading"),
                () -> assertTrue(space.shortDisks().isEmpty(), "its short disk is gone with it"));
    }

    @Test
    @DisplayName("the system reader answers one disk for two directories on it")
    void systemReader(@TempDir Path directory) throws Exception {
        var first = DiskSpace.Reader.SYSTEM.read(directory);
        var second = DiskSpace.Reader.SYSTEM.read(Files.createDirectory(directory.resolve("below")));

        assertAll(
                () -> assertEquals(first.disk(), second.disk(), "both directories lie on one disk"),
                () -> assertTrue(first.totalBytes() > 0, "the system names the size"),
                () -> assertTrue(first.freeBytes() <= first.totalBytes(), "no more is free than there is"));
    }

    @Test
    @DisplayName("a disk that has space again for one project is short for no other project on it")
    void spaceIsBackForAll() throws Exception {
        var other = root.resolveSibling(project + "-other");
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        expect(reader.read(root)).andReturn(new Reading("shared", GIB, 1000 * GIB));
        expect(reader.read(other)).andReturn(new Reading("shared", 500 * GIB, 1000 * GIB));
        expect(reader.read(anyObject(Path.class))).andStubReturn(new Reading("machine", 500 * GIB, 1000 * GIB));
        replay(reader);
        var space = space(reader);

        var before = space.isShort(project, root);
        space.isShort(project + "-other", other);

        assertAll(
                () -> assertTrue(before, "the shared disk was short of space"),
                () -> assertTrue(space.shortDisks().isEmpty(), "the disk is short for nobody any more"));
    }
}
