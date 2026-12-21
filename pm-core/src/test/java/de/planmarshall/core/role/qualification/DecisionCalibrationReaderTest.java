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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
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
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The reader of a decision calibration record (Store Schemas § Decision Calibration Record; Model Work § Quorum
 * Calibration): the project role set first, else the shipped set under {@code classpath:/roles/qualification/decisions/}
 * that the assembly supplies, else absence. A shipped record that is refused when read is a fault of the release,
 * named with its file and member, never skipped.
 */
@EnableGeneratorController
@DisplayName("Decision calibration reader")
class DecisionCalibrationReaderTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    @TempDir
    Path base;

    @Test
    @DisplayName("the project record wins over a record of the shipped set")
    void projectRecordWinsOverShipped() throws Exception {
        var digest = digest();
        var project = calibration(digest);
        var shipped = withItemsGraded(project, project.itemsGraded() + 1);
        var store = store();
        store.write(project);

        try (var loader = loader(shipped)) {
            var reader = DecisionCalibrationReader.of(store, loader);

            assertEquals(Optional.of(project), reader.lookup(digest),
                    "the project record is the one read");
        }
    }

    @Test
    @DisplayName("a shipped record is read when the project set holds none")
    void shippedRecordReadWhenProjectHasNone() throws Exception {
        var digest = digest();
        var shipped = calibration(digest);

        try (var loader = loader(shipped)) {
            var reader = DecisionCalibrationReader.of(store(), loader);

            assertEquals(Optional.of(shipped), reader.lookup(digest),
                    "the shipped record is read when the project has none");
        }
    }

    @Test
    @DisplayName("a declaration without a record in either set answers absence")
    void absent() throws Exception {
        try (var loader = loader()) {
            var reader = DecisionCalibrationReader.of(store(), loader);

            assertEquals(Optional.empty(), reader.lookup(digest()),
                    "a declaration without a record answers empty");
        }
    }

    @Test
    @DisplayName("a refused shipped record names its file and member, never being skipped")
    void refusedShippedRecordNamed() throws Exception {
        var digest = digest();
        var shipped = calibration(digest);
        var json = new String(DecisionCalibrationRecordCodec.write(shipped), UTF_8)
                .replace("\"corpus_revision\"", "\"corpus_revision_typo\"");
        var classpath = Files.createTempDirectory(base, "shipped-");
        var decisions = Files.createDirectories(classpath.resolve("roles/qualification/decisions"));
        Files.writeString(decisions.resolve(digest + ".json"), json, UTF_8);

        try (var loader = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null)) {
            var reader = DecisionCalibrationReader.shipped(loader);

            var refusal = assertThrows(IllegalStateException.class, () -> reader.lookup(digest),
                    "a refused shipped record is a release fault");

            assertAll("the release fault names the file and the member",
                    () -> assertTrue(refusal.getMessage().contains(digest + ".json"),
                            "the refusal names the shipped record file"),
                    () -> assertTrue(refusal.getMessage().contains("corpus_revision_typo"),
                            "the refusal names the member"));
        }
    }

    @Test
    @DisplayName("a shipped record whose own digest is not its file name is refused")
    void shippedDigestMismatchRefused() throws Exception {
        var digest = digest();
        var entry = calibration(digest);
        var other = otherDigest(digest);
        var classpath = Files.createTempDirectory(base, "shipped-");
        var decisions = Files.createDirectories(classpath.resolve("roles/qualification/decisions"));
        Files.write(decisions.resolve(other + ".json"), DecisionCalibrationRecordCodec.write(entry));

        try (var loader = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null)) {
            var reader = DecisionCalibrationReader.shipped(loader);

            var refusal = assertThrows(IllegalStateException.class, () -> reader.lookup(other),
                    "a shipped record is named by its own declaration digest");

            assertAll("the release fault names the file and member",
                    () -> assertTrue(refusal.getMessage().contains(other + ".json"),
                            "the refusal names the shipped record file"),
                    () -> assertTrue(refusal.getMessage().contains("declaration_digest"),
                            "the refusal names the declaration digest member"));
        }
    }

    @Test
    @DisplayName("a digest outside its grammar is refused before it reaches a path")
    void digestGrammar() throws Exception {
        try (var loader = loader()) {
            var reader = DecisionCalibrationReader.of(store(), loader);
            var shippedReader = DecisionCalibrationReader.shipped(loader);

            assertAll("an invalid digest is refused",
                    () -> assertThrows(IllegalArgumentException.class, () -> reader.lookup("../escape"),
                            "an invalid digest is refused by the project lookup"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> shippedReader.lookup("../escape"),
                            "an invalid digest is refused by the shipped lookup"));
        }
    }

    private DecisionCalibrationStore store() {
        return new DecisionCalibrationStore(base.resolve("projects/pm-mcp-core/roles/qualification"),
                LockKey.workspace(base, "pm-mcp-core"), QualificationFixtures.locks());
    }

    private URLClassLoader loader(DecisionCalibrationRecord... records) throws Exception {
        var classpath = Files.createTempDirectory(base, "shipped-");
        var decisions = Files.createDirectories(classpath.resolve("roles/qualification/decisions"));
        for (var entry : records) {
            Files.write(decisions.resolve(entry.declarationDigest() + ".json"),
                    DecisionCalibrationRecordCodec.write(entry));
        }
        return new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null);
    }

    private static DecisionCalibrationRecord calibration(String digest) {
        var role = new RoleConfig("role-" + CoreGenerators.lowerCaseWords(2, 8).next(), RoleForm.FRESH, digest(),
                "harness-" + CoreGenerators.lowerCaseWords(2, 8).next(),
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
