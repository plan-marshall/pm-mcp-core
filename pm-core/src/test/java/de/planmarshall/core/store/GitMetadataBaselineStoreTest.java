/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The persisted git-metadata baseline (Store Schemas § Git Metadata Baseline, ADR {@code runtime-job/026}): the codec
 * round-trips the parts and the withheld marking and refuses every other shape, and the store tells an absent baseline
 * from a refused one, writes in one atomic replace and reports a store it cannot write.
 * <p>
 * Contract literals that stay: the document members, the {@code unreadable} outcome of a refusal and the document
 * shapes a reader refuses. Part names and digests are generated.
 */
@EnableGeneratorController
@DisplayName("Git metadata baseline store")
class GitMetadataBaselineStoreTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("Should refuse a second lock of the same store in one runtime")
    void shouldRefuseAConcurrentLockInOneRuntime() throws Exception {
        var store = new GitMetadataBaselineStore(base.resolve("git-metadata"));
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            channel.lock();
            assertThrows(UncheckedIOException.class, () -> store.locked(() -> {
                // the same JVM already holds the file lock, which the store reports as a fault
            }), "the overlapping lock is a storage fault");
        }
    }

    @Test
    @DisplayName("Should take the lock file around an action and release it on failure")
    void shouldTakeAndReleaseTheLock() {
        var store = new GitMetadataBaselineStore(base.resolve("git-metadata"));

        assertThrows(IllegalStateException.class, () -> store.locked(() -> {
            throw new IllegalStateException("the action failed");
        }), "the action's failure is not swallowed");
        store.locked(() -> store.write(GitMetadataBaseline.withholding()));

        assertAll("The store's lock",
                () -> assertTrue(Files.exists(store.lockFile()), "the lock file is created"),
                () -> assertTrue(store.read().orElseThrow().withheld(), "the locked action ran"));
    }

    @Test
    @DisplayName("Should round-trip the parts of a readable baseline")
    void shouldRoundTripTheParts() {
        var parts = new TreeMap<String, String>();
        parts.put(name(), digest());
        parts.put(".git/config", digest());

        var read = GitMetadataBaselineCodec.read(file(), GitMetadataBaselineCodec.write(GitMetadataBaseline.of(parts)));

        assertAll("The parts survive the codec",
                () -> assertFalse(read.withheld(), "a readable baseline is not withheld"),
                () -> assertEquals(parts, read.parts(), "the parts are the written ones"));
    }

    @Test
    @DisplayName("Should round-trip the withheld marking")
    void shouldRoundTripTheWithheldMarking() {
        var read = GitMetadataBaselineCodec.read(file(),
                GitMetadataBaselineCodec.write(GitMetadataBaseline.withholding()));

        assertAll("The withheld marking survives the codec",
                () -> assertTrue(read.withheld(), "the baseline stays withheld"),
                () -> assertTrue(read.parts().isEmpty(), "a withheld baseline names no part"));
    }

    @ParameterizedTest(name = "{0} is refused")
    @ValueSource(strings = {
            "{\"format_version\": 1, \"withheld\": false, \"parts\": {}, \"extra\": true}",
            "{\"format_version\": 1, \"withheld\": false}",
            "{\"format_version\": 2, \"withheld\": false, \"parts\": {}}",
            "{\"format_version\": 1, \"withheld\": true, \"parts\": {\"a\": \"b\"}}",
            "{\"format_version\": 1, \"withheld\": false, \"parts\": {\"\": \"b\"}}",
            "{\"format_version\": 1, \"withheld\": false, \"parts\": {\"a\": \"\"}}",
            "{\"format_version\": 1, \"withheld\": false, \"parts\": {\"a\": \"not-a-sha\"}}"})
    @DisplayName("a document of another shape is refused")
    void shouldRefuseAnotherShape(String document) {
        var bytes = document.getBytes(StandardCharsets.UTF_8);
        var file = file();

        assertThrows(StoreRefusal.class, () -> GitMetadataBaselineCodec.read(file, bytes),
                "another shape is refused, never read as an empty baseline");
    }

    @Test
    @DisplayName("Should tell an absent baseline from a stored and a refused one")
    void shouldTellAbsentFromStored() throws Exception {
        var store = new GitMetadataBaselineStore(directory());
        var absent = store.read();
        store.write(GitMetadataBaseline.of(new TreeMap<>(Map.of(".git/config", "a".repeat(64)))));
        var stored = store.read();
        Files.writeString(store.file(), "{\"format_version\": 1, \"withheld\": false, \"parts\": {");

        assertAll("The store tells the three states",
                () -> assertTrue(absent.isEmpty(), "an absent baseline is empty, not a refusal"),
                () -> assertTrue(stored.isPresent(), "a written baseline is read"),
                () -> assertThrows(StoreRefusal.class, store::read, "a torn document is refused"));
    }

    @Test
    @DisplayName("Should replace the file in one write and leave no temporary file")
    void shouldReplaceTheFile() {
        var store = new GitMetadataBaselineStore(directory());
        var first = GitMetadataBaseline.of(new TreeMap<>(Map.of(".git/config", "a".repeat(64))));
        var second = GitMetadataBaseline.withholding();

        store.write(first);
        store.write(second);

        assertAll("The last write is the stored one",
                () -> assertEquals(second, store.read().orElseThrow(), "the second write replaced the first"),
                () -> assertEquals(List.of("baseline.json"), storedNames(store),
                        "no temporary file of a write remains"));
    }

    @Test
    @DisplayName("Should report a store it cannot write and leave the file as it was")
    void shouldReportAStoreItCannotWrite() throws Exception {
        var directory = Files.createDirectories(directory());
        var store = new GitMetadataBaselineStore(directory);
        store.write(GitMetadataBaseline.of(new TreeMap<>(Map.of(".git/config", digest()))));
        var before = Files.readString(store.file());
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        var withholding = GitMetadataBaseline.withholding();
        try {
            assertThrows(UncheckedIOException.class, () -> store.write(withholding),
                    "an unwritable store is reported, never silent");
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }
        assertEquals(before, Files.readString(store.file()), "the stored baseline is left as it was");
    }

    @Test
    @DisplayName("Should name the git-metadata directory of the project store")
    void shouldNameTheStoreFile() {
        var store = new ProjectStore(base, name());
        var baseline = GitMetadataBaselineStore.of(store);

        assertEquals(store.directory(ProjectStore.Directory.GIT_METADATA).resolve("baseline.json"),
                baseline.file(), "the baseline lies below the project's git-metadata directory");
    }

    private Path file() {
        return base.resolve("baseline.json");
    }

    /** @return the names of the files below the store's directory, sorted */
    private static List<String> storedNames(GitMetadataBaselineStore store) {
        try (var entries = Files.list(store.file().getParent())) {
            return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("the store directory cannot be listed", e);
        }
    }

    private Path directory() {
        return base.resolve(name());
    }

    private static String name() {
        return Generators.letterStrings(4, 32).next().toLowerCase(Locale.ROOT);
    }

    /** @return a digest the schema's pattern admits: 64 lower-case hexadecimal characters */
    private static String digest() {
        return "a".repeat(64);
    }
}
