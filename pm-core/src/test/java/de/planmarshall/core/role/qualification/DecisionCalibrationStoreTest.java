/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Declaration;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The decision calibration records of the project role set (Store Schemas § Decision Calibration Record; Filesystem
 * Layout § Role Sets): one file per declaration digest below {@code qualification/decisions/}, written by atomic
 * write-and-rename under the store's lock, with a lookup that answers empty for a set that holds none, refuses a record
 * that does not parse, and refuses a file whose name is not its record's declaration digest.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Decision calibration store")
class DecisionCalibrationStoreTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    @TempDir
    Path base;

    @Test
    @DisplayName("a written record is read back from the project set")
    void writeAndRead() {
        var store = store();
        var entry = calibration(digest());

        store.write(entry);

        assertAll(
                () -> assertTrue(Files.exists(expectedFile(entry.declarationDigest())),
                        "the record file is written under decisions"),
                () -> assertEquals(Optional.of(entry), store.lookup(entry.declarationDigest()),
                        "the written record is read back"));
    }

    @Test
    @DisplayName("a set without the declaration's record answers empty")
    void absent() {
        assertEquals(Optional.empty(), store().lookup(digest()), "a set without the record answers empty");
    }

    @Test
    @DisplayName("a write failure the test causes leaves the old record byte-identical")
    void writeFailureLeavesTheOldRecord() throws Exception {
        var store = store();
        var entry = calibration(digest());
        store.write(entry);
        var before = Files.readAllBytes(expectedFile(entry.declarationDigest()));
        var changed = withItemsGraded(entry, entry.itemsGraded() + 1);
        Files.setPosixFilePermissions(store.directory(), PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(store.directory()), "this user writes the directory without the permission");

            assertThrows(UncheckedIOException.class, () -> store.write(changed),
                    "a write into a directory that cannot be written fails");
        } finally {
            Files.setPosixFilePermissions(store.directory(), PosixFilePermissions.fromString("rwx------"));
        }

        assertAll("a failed write",
                () -> assertArrayEquals(before, Files.readAllBytes(expectedFile(entry.declarationDigest())),
                        "the old record is byte-identical"),
                () -> assertEquals(Optional.of(entry), store.lookup(entry.declarationDigest()),
                        "the old record is the one read"),
                () -> assertEquals(List.of(expectedFile(entry.declarationDigest())), files(),
                        "no temporary file is left behind"));
    }

    @Test
    @DisplayName("a torn write that left its staged file keeps the old record")
    void tornWriteLeavesTheOldRecord() throws Exception {
        var store = store();
        var entry = calibration(digest());
        store.write(entry);
        var before = Files.readAllBytes(expectedFile(entry.declarationDigest()));
        var staged = expectedFile(entry.declarationDigest())
                .resolveSibling(entry.declarationDigest() + ".json.tmp."
                        + CoreGenerators.lowerCaseWords(3, 10).next());
        Files.writeString(staged, "{\"format_version\":1,\"decision_kind\":", UTF_8);

        assertAll("a torn write",
                () -> assertEquals(Optional.of(entry), store.lookup(entry.declarationDigest()),
                        "the old record is the one read"),
                () -> assertArrayEquals(before, Files.readAllBytes(expectedFile(entry.declarationDigest())),
                        "the old record is byte-identical"));
    }

    @Test
    @DisplayName("an unreadable record is refused, never answered as an absent one")
    void unreadableRecordRefused() throws Exception {
        var store = store();
        var digest = digest();
        Files.createDirectories(store.directory());
        Files.writeString(expectedFile(digest), "{\"format_version\":1}", UTF_8);

        var refused = assertThrows(StoreRefusal.class, () -> store.lookup(digest),
                "an unreadable record is refused");

        assertAll(
                () -> assertEquals(expectedFile(digest), refused.file(), "the refusal names the record file"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refused.outcome(),
                        "the refusal names the unreadable content"));
    }

    @Test
    @DisplayName("a file whose name is not its record's declaration digest is refused")
    void renamedFileRefused() throws Exception {
        var store = store();
        var entry = calibration(digest());
        var other = otherDigest(entry.declarationDigest());
        Files.createDirectories(store.directory());
        Files.write(expectedFile(other), DecisionCalibrationRecordCodec.write(entry));

        var refused = assertThrows(StoreRefusal.class, () -> store.lookup(other),
                "a renamed record is refused");

        assertAll(
                () -> assertEquals(expectedFile(other), refused.file(), "the refusal names the record file"),
                () -> assertTrue(refused.getMessage().contains("declaration_digest"),
                        "the refusal names the declaration digest"));
    }

    @Test
    @DisplayName("a second write of the same digest replaces the record whole")
    void replacement() {
        var store = store();
        var first = calibration(digest());
        var second = withItemsGraded(first, first.itemsGraded() + 1);
        store.write(first);

        store.write(second);

        assertAll(
                () -> assertEquals(Optional.of(second), store.lookup(first.declarationDigest()),
                        "the second record replaces the first"),
                () -> assertEquals(List.of(expectedFile(first.declarationDigest())), files(),
                        "the digest holds one record file"));
    }

    @Test
    @DisplayName("a link in place of the record is refused as the other stores refuse it")
    void danglingLinkRefused() throws Exception {
        var store = store();
        var entry = calibration(digest());
        Files.createDirectories(store.directory());
        Files.createSymbolicLink(expectedFile(entry.declarationDigest()),
                base.resolve("nowhere-" + CoreGenerators.lowerCaseWords(3, 10).next()));

        assertThrows(UncheckedIOException.class, () -> store.lookup(entry.declarationDigest()),
                "a dangling link fails the read");
    }

    @Test
    @DisplayName("a digest outside its grammar is refused before it reaches a path")
    void digestGrammar() {
        assertThrows(IllegalArgumentException.class, () -> store().file("../escape"),
                "a digest outside its grammar is refused");
    }

    private DecisionCalibrationStore store() {
        return new DecisionCalibrationStore(directory(), LockKey.workspace(base, "pm-mcp-core"),
                QualificationFixtures.locks());
    }

    private Path directory() {
        return base.resolve("projects/pm-mcp-core/roles/qualification");
    }

    /** The expected location, derived from the production layout, never from the store under test. */
    private Path expectedFile(String digest) {
        return directory().resolve("decisions").resolve(digest + ".json");
    }

    private List<Path> files() {
        try (var files = Files.list(directory().resolve("decisions"))) {
            return files.toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static DecisionCalibrationRecord calibration(String digest) {
        var role = new RoleConfig("review-code", RoleForm.FRESH, digest(), "opencode",
                "model-" + Generators.integers(1_000, 999_999).next());
        return new DecisionCalibrationRecord(DecisionKind.APPROACH, digest,
                new Declaration(List.of(role.role()), Generators.integers(50, 100).next()), List.of(role),
                "corpus-" + Generators.integers(1, 99).next(), Generators.integers(0, 1_000).next(), share(), share(),
                share(), Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()), List.of());
    }

    private static DecisionCalibrationRecord withItemsGraded(DecisionCalibrationRecord base, int graded) {
        return new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(), base.declaration(),
                base.roles(), base.corpusRevision(), graded, base.autoShare(), base.falseAutoShare(),
                base.constantBaseline(), base.gradedAt(), base.items());
    }

    private static String digest() {
        return "%064x".formatted(Generators.longs().next());
    }

    private static String otherDigest(String digest) {
        return (digest.charAt(0) == 'a' ? "b" : "a") + digest.substring(1);
    }

    private static BigDecimal share() {
        return BigDecimal.valueOf(Generators.integers(0, 100).next());
    }
}
