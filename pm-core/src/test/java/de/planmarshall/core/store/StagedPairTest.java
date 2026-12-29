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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.StagedPair.Settled;
import de.planmarshall.core.store.StagedPair.Step;

/**
 * A store file and its sidecar replaced as one staged pair: what a write leaves and what the settling of a stopped
 * write does with each staging. The file names and the HMAC of 64 zeros are fixtures; the pair checks no HMAC.
 */
@EnableGeneratorController
@DisplayName("Staged pair")
class StagedPairTest {

    private static final int BOUND = 4096;

    private static final String HMAC = "0".repeat(64);
    /** Contract: the content of a companion that says the new state has no sidecar. */
    private static final byte[] NO_SIDECAR = "no-sidecar\n".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path directory;

    private Path file;
    private Path sidecar;
    private LockKey lockKey;
    private StagedPair pair;
    private RecordingLockManager locks;
    private LockTransaction transaction;
    private byte[] content;

    @BeforeEach
    void setUp() {
        file = directory.resolve("level.json");
        sidecar = directory.resolve("level.json.hmac");
        lockKey = LockKey.catalogues(directory);
        pair = new StagedPair(file, sidecar, lockKey, BOUND);
        locks = new RecordingLockManager();
        transaction = locks.openTransaction();
        transaction.acquire(lockKey);
        content = Generators.letterStrings(10, 40).next().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] sidecarOf(byte[] document) {
        return new EnrolmentSidecar(StoreDigest.of(document), HMAC).write();
    }

    private static TransactionId id() {
        return TransactionId.generate(Clock.systemUTC());
    }

    private Path staged(Path target, TransactionId id) {
        return target.resolveSibling(target.getFileName() + ".tmp." + id.value());
    }

    private List<String> names() throws Exception {
        try (var entries = Files.list(directory)) {
            return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }

    @Nested
    @DisplayName("A write")
    class Write {

        @Test
        @DisplayName("puts the file and its sidecar in place and leaves no staged name")
        void writesFileAndSidecar() {
            pair.write(transaction, content, sidecarOf(content), id(), StagedPair.StepHook.NONE);

            assertAll(
                    () -> assertArrayEquals(content, Files.readAllBytes(file), "the file has the new content"),
                    () -> assertArrayEquals(sidecarOf(content), Files.readAllBytes(sidecar),
                            "the sidecar is the one of the write"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(),
                            "no staged name is left behind"));
        }

        @Test
        @DisplayName("without a sidecar removes the one in place")
        void removesTheSidecar() {
            pair.write(transaction, content, sidecarOf(content), id(), StagedPair.StepHook.NONE);
            var next = Generators.letterStrings(41, 60).next().getBytes(StandardCharsets.UTF_8);

            pair.write(transaction, next, null, id(), StagedPair.StepHook.NONE);

            assertAll(
                    () -> assertArrayEquals(next, Files.readAllBytes(file), "the file has the new content"),
                    () -> assertEquals(List.of("level.json"), names(), "the sidecar and the staging are gone"));
        }

        @Test
        @DisplayName("reports its steps in order")
        void reportsItsSteps() {
            var steps = new ArrayList<Step>();

            pair.write(transaction, content, null, id(), steps::add);

            assertEquals(List.of(Step.values()), steps, "every step is reported, in its order");
        }

        @ParameterizedTest(name = "the sidecar is the directory: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("to a path that holds a directory is refused before anything is staged")
        void refusesADirectoryAsTarget(boolean asSidecar) throws Exception {
            var occupied = asSidecar ? sidecar : file;
            Files.createDirectories(occupied);
            var id = id();

            var refused = assertThrows(UncheckedIOException.class,
                    () -> pair.write(transaction, content, null, id, StagedPair.StepHook.NONE),
                    "a directory is not replaced by the write");

            assertAll(
                    () -> assertTrue(refused.getCause().getMessage().contains(occupied.toString()),
                            "the refusal names the path"),
                    () -> assertEquals(List.of(occupied.getFileName().toString()), names(), "nothing is staged by it"));
        }

        @Test
        @DisplayName("needs the lock, a sibling sidecar and a sidecar that is not empty")
        void refusesWhatItCannotGuard() {
            var unlocked = locks.openTransaction();
            var elsewhere = directory.resolve("other").resolve("level.json.hmac");
            var id = id();

            assertAll(
                    () -> assertThrows(InternalFaultException.class,
                            () -> pair.write(unlocked, content, null, id, StagedPair.StepHook.NONE),
                            "a write without the lock is a fault"),
                    () -> assertThrows(InternalFaultException.class, () -> pair.settle(unlocked),
                            "a settling without the lock is a fault"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> pair.write(transaction, content, new byte[0], id, StagedPair.StepHook.NONE),
                            "an empty sidecar is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> pair.write(transaction, content, NO_SIDECAR, id, StagedPair.StepHook.NONE),
                            "the marker is no sidecar to write"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StagedPair(file, elsewhere, lockKey, BOUND), "a sidecar elsewhere is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StagedPair(file, file, lockKey, BOUND), "the file is not its own sidecar"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StagedPair(file, sidecar, lockKey, 0), "a bound of zero is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> pair.write(transaction, new byte[BOUND + 1], null, id, StagedPair.StepHook.NONE),
                            "content above the bound is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> pair.write(transaction, content, new byte[BOUND + 1], id,
                                    StagedPair.StepHook.NONE),
                            "a sidecar above the bound is refused"),
                    () -> assertFalse(Files.exists(file), "nothing was written by any of them"));
        }
    }

    @Nested
    @DisplayName("The settling of a stopped write")
    class Settle {

        private byte[] old;

        @BeforeEach
        void writeTheOldState() {
            old = Generators.letterStrings(61, 80).next().getBytes(StandardCharsets.UTF_8);
            pair.write(transaction, old, sidecarOf(old), id(), StagedPair.StepHook.NONE);
        }

        @Test
        @DisplayName("rolls a completely staged pair forward")
        void rollsACompletePairForward() throws Exception {
            var id = id();
            Files.write(staged(file, id), content);
            Files.write(staged(sidecar, id), sidecarOf(content));

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, true)), settled, "the write is completed"),
                    () -> assertArrayEquals(content, Files.readAllBytes(file), "the file has the new content"),
                    () -> assertArrayEquals(sidecarOf(content), Files.readAllBytes(sidecar),
                            "the sidecar is the one of the write"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        @DisplayName("rolls a pair whose companion says no sidecar forward by removing the sidecar")
        void rollsAPairWithoutSidecarForward() throws Exception {
            var id = id();
            Files.write(staged(file, id), content);
            Files.write(staged(sidecar, id), NO_SIDECAR);

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, true)), settled, "the write is completed"),
                    () -> assertArrayEquals(content, Files.readAllBytes(file), "the file has the new content"),
                    () -> assertEquals(List.of("level.json"), names(), "the sidecar and the staging are gone"));
        }

        @Test
        @DisplayName("discards a staged file without its companion, one with a foreign and one with a torn companion")
        void discardsAnIncompleteStaging() throws Exception {
            var alone = id();
            Files.write(staged(file, alone), content);
            var foreign = id();
            Files.write(staged(file, foreign), content);
            Files.write(staged(sidecar, foreign), sidecarOf(old));
            var torn = id();
            Files.write(staged(file, torn), content);
            Files.writeString(staged(sidecar, torn), "{\"format_version\":1,");

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(3, settled.size(), "each stopped write is settled"),
                    () -> assertTrue(settled.stream().noneMatch(Settled::completed), "none of them is completed"),
                    () -> assertArrayEquals(old, Files.readAllBytes(file), "the file is as it was"),
                    () -> assertArrayEquals(sidecarOf(old), Files.readAllBytes(sidecar), "the sidecar is as it was"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        @DisplayName("discards a staged file above the bound of the pair, also with a companion that matches it")
        void stagedFileAboveTheBoundIsDiscarded() throws Exception {
            // no write of this pair staged it: a write refuses such content
            var large = new byte[BOUND + 1];
            var id = id();
            Files.write(staged(file, id), large);
            Files.write(staged(sidecar, id), sidecarOf(large));

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, false)), settled, "the write is not completed"),
                    () -> assertArrayEquals(old, Files.readAllBytes(file), "the file is as it was"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        @DisplayName("discards a companion that matches a file in place above the bound, which no write put there")
        void companionOfAFileAboveTheBoundIsDiscarded() throws Exception {
            var large = new byte[BOUND + 1];
            Files.write(file, large);
            var id = id();
            Files.write(staged(sidecar, id), sidecarOf(large));

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, false)), settled, "the write is not completed"),
                    () -> assertArrayEquals(sidecarOf(old), Files.readAllBytes(sidecar), "the sidecar is as it was"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        // control: a companion of that size was no sidecar before the bound either; the bound keeps it from being read
        @DisplayName("discards a companion above the bound, with its staged file and when it is left alone")
        void companionAboveTheBoundIsDiscarded() throws Exception {
            var first = id();
            Files.write(staged(file, first), content);
            Files.write(staged(sidecar, first), new byte[BOUND + 1]);
            var afterFirst = pair.settle(transaction);
            var second = id();
            Files.write(staged(sidecar, second), new byte[BOUND + 1]);

            var afterSecond = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(first, false)), afterFirst, "the pair is discarded"),
                    () -> assertEquals(List.of(new Settled(second, false)), afterSecond, "the companion is discarded"),
                    () -> assertArrayEquals(old, Files.readAllBytes(file), "the file is as it was"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        @DisplayName("discards a pair whose companion is empty, which a write leaves that stopped before writing it")
        void emptyCompanionIsTorn() throws Exception {
            // read as "no sidecar", it would remove the sidecar of a file that needs one
            var id = id();
            Files.write(staged(file, id), content);
            Files.write(staged(sidecar, id), new byte[0]);

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, false)), settled, "the write is not completed"),
                    () -> assertArrayEquals(old, Files.readAllBytes(file), "the file is as it was"),
                    () -> assertArrayEquals(sidecarOf(old), Files.readAllBytes(sidecar), "the sidecar is as it was"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        @DisplayName("discards an empty companion that is left alone beside a replaced file")
        void emptyCompanionOfAReplacedFileIsDiscarded() throws Exception {
            var id = id();
            Files.write(staged(sidecar, id), new byte[0]);

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, false)), settled, "the write is not completed"),
                    () -> assertArrayEquals(sidecarOf(old), Files.readAllBytes(sidecar),
                            "the sidecar in place is kept"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        @DisplayName("applies a companion that is left alone when it matches the file in place")
        void appliesACompanionOfAReplacedFile() throws Exception {
            var id = id();
            Files.write(file, content);
            Files.write(staged(sidecar, id), sidecarOf(content));

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, true)), settled, "the write is completed"),
                    () -> assertArrayEquals(sidecarOf(content), Files.readAllBytes(sidecar),
                            "the sidecar follows the file"));
        }

        @Test
        @DisplayName("removes the sidecar for the marker of no sidecar that is left behind the replaced file")
        void appliesTheMarkerBehindAReplacedFile() throws Exception {
            var id = id();
            Files.write(file, content);
            Files.write(staged(sidecar, id), NO_SIDECAR);

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, true)), settled, "the write is completed"),
                    () -> assertArrayEquals(content, Files.readAllBytes(file), "the file is the replaced one"),
                    () -> assertEquals(List.of("level.json"), names(), "the sidecar and the marker are gone"));
        }

        @ParameterizedTest(name = "the sidecar is the directory: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("keeps a complete pair while its target holds a directory, and completes it when that is gone")
        void waitsForAFreeTarget(boolean asSidecar) throws Exception {
            var occupied = asSidecar ? sidecar : file;
            Files.delete(occupied);
            Files.createDirectories(occupied);
            var kept = Files.writeString(occupied.resolve("kept"), "content");
            var id = id();
            Files.write(staged(file, id), content);
            Files.write(staged(sidecar, id), sidecarOf(content));

            var first = pair.settle(transaction);
            var second = pair.settle(transaction);
            var stillThere = Files.exists(kept);
            Files.delete(kept);
            Files.delete(occupied);
            var third = pair.settle(transaction);

            assertAll(
                    () -> assertTrue(first.isEmpty() && second.isEmpty(), "nothing is settled meanwhile"),
                    () -> assertTrue(stillThere, "the directory is left as it is"),
                    () -> assertEquals(List.of(new Settled(id, true)), third, "the write is completed then"),
                    () -> assertArrayEquals(content, Files.readAllBytes(file), "the file has the new content"),
                    () -> assertArrayEquals(sidecarOf(content), Files.readAllBytes(sidecar),
                            "the sidecar is the one of the write"));
        }

        @Test
        @DisplayName("names the companion that waits only for a file in place and an occupied path")
        void namesTheWaitingCompanion() throws Exception {
            Files.write(file, content);
            var id = id();
            var companion = Files.write(staged(sidecar, id), sidecarOf(content));
            var free = pair.waitingCompanion();
            Files.delete(sidecar);
            Files.createDirectories(sidecar);
            var waiting = pair.waitingCompanion();
            Files.write(staged(file, id), content);
            var notReplaced = pair.waitingCompanion();
            Files.delete(staged(file, id));
            Files.write(file, sidecarOf(content));
            var ofAnotherContent = pair.waitingCompanion();

            assertAll(
                    () -> assertTrue(free.isEmpty(), "a free path waits for nothing"),
                    () -> assertEquals(Optional.of(new StagedPair.Companion(companion, false)), waiting,
                            "the companion of the file in place waits"),
                    () -> assertTrue(notReplaced.isEmpty(), "a file still staged has replaced nothing"),
                    () -> assertTrue(ofAnotherContent.isEmpty(), "a companion of another content is none"));
        }

        @ParameterizedTest(name = "the companion says no sidecar: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("keeps the companion of a replaced file while the sidecar's path holds a directory")
        void waitsForTheSidecarOfAReplacedFile(boolean marker) throws Exception {
            Files.write(file, content);
            Files.delete(sidecar);
            Files.createDirectories(sidecar);
            var id = id();
            Files.write(staged(sidecar, id), marker ? NO_SIDECAR : sidecarOf(content));

            var blocked = pair.settle(transaction);
            var directoryKept = Files.isDirectory(sidecar);
            Files.delete(sidecar);
            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertTrue(blocked.isEmpty(), "nothing is settled meanwhile"),
                    () -> assertTrue(directoryKept, "the directory is left as it is"),
                    () -> assertEquals(List.of(new Settled(id, true)), settled, "the write is completed then"),
                    () -> assertEquals(!marker, Files.exists(sidecar), "the sidecar is the one of the write"));
        }

        @Test
        @DisplayName("leaves a directory with a staged name, which no write made, and settles the file beside it")
        void leavesADirectoryWithAStagedName() throws Exception {
            var id = id();
            Files.write(staged(file, id), content);
            var companion = Files.createDirectories(staged(sidecar, id));
            Files.writeString(companion.resolve("kept"), "content");
            var alone = Files.createDirectories(staged(file, id()));

            var first = pair.settle(transaction);
            var second = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, false)), first, "the staged file is discarded"),
                    () -> assertTrue(second.isEmpty(), "a directory is no stopped write"),
                    () -> assertTrue(Files.exists(companion.resolve("kept")), "the directory keeps its content"),
                    () -> assertTrue(Files.isDirectory(alone), "the other directory is left as well"),
                    () -> assertArrayEquals(old, Files.readAllBytes(file), "the file is as it was"));
        }

        @Test
        @DisplayName("answers nothing where a file stands in the place of the directory")
        void answersNothingWithoutADirectory() throws Exception {
            var occupied = Files.writeString(directory.resolve("occupied"), "content");
            var below = new StagedPair(occupied.resolve("level.json"), occupied.resolve("level.json.hmac"), lockKey,
                    BOUND);

            assertTrue(below.settle(transaction).isEmpty(), "a file holds no staged write");
        }

        @Test
        @DisplayName("discards a companion that is left alone when it does not match the file in place")
        void discardsACompanionOfAnotherFile() throws Exception {
            var id = id();
            Files.write(staged(sidecar, id), sidecarOf(content));

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertEquals(List.of(new Settled(id, false)), settled, "the staging is discarded"),
                    () -> assertArrayEquals(sidecarOf(old), Files.readAllBytes(sidecar), "the sidecar is as it was"),
                    () -> assertEquals(List.of("level.json", "level.json.hmac"), names(), "no staged name is left"));
        }

        @Test
        @DisplayName("leaves a name that carries no transaction id, and answers nothing for a missing directory")
        void leavesForeignNames() throws Exception {
            Files.write(directory.resolve("level.json.tmp.notes"), content);
            Files.write(directory.resolve("level.json.tmp.x." + id().value()), content);
            var missing = directory.resolve("gone");
            var absent = new StagedPair(missing.resolve("level.json"), missing.resolve("level.json.hmac"), lockKey,
                    BOUND);

            var settled = pair.settle(transaction);

            assertAll(
                    () -> assertTrue(settled.isEmpty(), "a foreign name is no stopped write"),
                    () -> assertEquals(4, names().size(), "the foreign names are left alone"),
                    () -> assertTrue(absent.settle(transaction).isEmpty(), "a missing directory holds nothing"));
        }
    }
}
