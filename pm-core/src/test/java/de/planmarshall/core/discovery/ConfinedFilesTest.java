/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static java.nio.file.Files.readAllBytes;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.AsynchronousFileChannel;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The confined, size-bounded read every read of the discovery package uses (Domain Extensions § Per-Descriptor Failure
 * Isolation): a file is read only when its canonical path lies inside the project root and its size is within the
 * bound, and no class of the package reads a file around it. The fixture trees are the contract.
 */
@DisplayName("Confined files")
class ConfinedFilesTest {

    private static final long LIMIT = 1024;

    @Test
    @DisplayName("reads a regular file inside the root")
    void readsAConfinedFile(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", "the descriptor");

        var content = ConfinedFiles.readBounded(root, root.resolve("pom.xml"), LIMIT);

        assertEquals("the descriptor", new String(content.orElseThrow(), StandardCharsets.UTF_8),
                "The confined read returns the file content");
    }

    @Test
    @DisplayName("refuses a file larger than the bound")
    void refusesAnOversizedFile(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", "a".repeat((int) LIMIT + 1));

        assertTrue(ConfinedFiles.readBounded(root, root.resolve("pom.xml"), LIMIT).isEmpty(),
                "A file larger than the bound is not read");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("refuses a symbolic link that escapes the root")
    void refusesAnEscapingLink(@TempDir Path root, @TempDir Path outside) throws Exception {
        var target = DiscoveryFixtures.file(outside, "pom.xml", "outside content");
        DiscoveryFixtures.symlink(root, "pom.xml", target);

        assertTrue(ConfinedFiles.readBounded(root, root.resolve("pom.xml"), LIMIT).isEmpty(),
                "A link whose target lies outside the root is not read");
    }

    @Test
    @DisplayName("refuses a directory")
    void refusesADirectory(@TempDir Path root) throws Exception {
        DiscoveryFixtures.directory(root, "module");

        assertTrue(ConfinedFiles.readBounded(root, root.resolve("module"), LIMIT).isEmpty(),
                "A directory is not read as a confined file");
    }

    /**
     * The guard reads the compiled calls of the package, not its source text: a read through a statically imported
     * method, a channel or a random-access file has no text a pattern would find. A read through reflection or a
     * library of another package is not seen; the three planted readers below prove what is.
     */
    @Nested
    @DisplayName("the read guard of the package")
    class ReadGuard {

        private static final String PACKAGE = "de.planmarshall.core.discovery";

        /** The methods of {@code java.nio.file.Files} that read the content of a file. */
        private static final Set<String> READING_FILES_METHODS = Set.of("readAllBytes", "readString", "readAllLines",
                "lines", "newInputStream", "newBufferedReader", "newByteChannel", "copy");

        /** The types whose {@code open} method opens a file for reading. */
        private static final Set<String> CHANNELS = Set.of(FileChannel.class.getName(),
                AsynchronousFileChannel.class.getName());

        /** The types whose construction opens a file for reading. */
        private static final Set<String> READERS = Set.of(FileInputStream.class.getName(),
                FileReader.class.getName(), RandomAccessFile.class.getName(), Scanner.class.getName());

        private static final ArchCondition<JavaClass> READ_THROUGH_CONFINED_FILES =
                new ArchCondition<>("read a file only through ConfinedFiles") {
                    @Override
                    public void check(JavaClass javaClass, ConditionEvents events) {
                        javaClass.getMethodCallsFromSelf().stream()
                                .filter(call -> opensAFile(call.getTargetOwner().getName(), call.getName()))
                                .forEach(call -> events.add(SimpleConditionEvent.violated(call,
                                        call.getDescription())));
                        javaClass.getMethodReferencesFromSelf().stream()
                                .filter(reference -> opensAFile(reference.getTargetOwner().getName(),
                                        reference.getName()))
                                .forEach(reference -> events.add(SimpleConditionEvent.violated(reference,
                                        reference.getDescription())));
                        javaClass.getConstructorCallsFromSelf().stream()
                                .filter(call -> READERS.contains(call.getTargetOwner().getName()))
                                .forEach(call -> events.add(SimpleConditionEvent.violated(call,
                                        call.getDescription())));
                        javaClass.getConstructorReferencesFromSelf().stream()
                                .filter(reference -> READERS.contains(reference.getTargetOwner().getName()))
                                .forEach(reference -> events.add(SimpleConditionEvent.violated(reference,
                                        reference.getDescription())));
                    }
                };

        private static boolean opensAFile(String owner, String method) {
            return Files.class.getName().equals(owner) && READING_FILES_METHODS.contains(method)
                    || CHANNELS.contains(owner) && "open".equals(method);
        }

        private static ArchRule rule() {
            return classes().that().doNotHaveFullyQualifiedName(ConfinedFiles.class.getName())
                    .should(READ_THROUGH_CONFINED_FILES).allowEmptyShould(true);
        }

        private static List<String> violations(Class<?> planted) {
            return rule().evaluate(new ClassFileImporter().importClasses(planted)).getFailureReport().getDetails();
        }

        @Test
        @DisplayName("every file read of the compiled package goes through the confined read")
        void everyReadGoesThroughTheConfinedRead() {
            var main = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                    .importPackages(PACKAGE);
            var onlyTheReader = classes().that().haveFullyQualifiedName(ConfinedFiles.class.getName())
                    .should(READ_THROUGH_CONFINED_FILES).evaluate(main);

            assertAll("the compiled classes of the package",
                    () -> assertTrue(main.contain(ModuleDiscovery.class), "The import holds the crawl"),
                    () -> assertTrue(main.contain(ModuleFiles.class), "The import holds the file lookup"),
                    () -> assertEquals(List.of(), rule().evaluate(main).getFailureReport().getDetails(),
                            "Only ConfinedFiles reads files directly"),
                    () -> assertTrue(onlyTheReader.hasViolation(), "The guard sees the read of ConfinedFiles"));
        }

        @Test
        @DisplayName("a planted read through a statically imported Files method is reported")
        void reportsAStaticallyImportedRead() {
            var details = violations(StaticImportReader.class);

            assertAll("the planted static import",
                    () -> assertEquals(1, details.size(), "The one read is reported once"),
                    () -> assertTrue(details.getFirst().contains("Files.readAllBytes"),
                            "The report names the Files method"));
        }

        @Test
        @DisplayName("a planted FileChannel.open is reported, as a call and as a method reference")
        void reportsAChannel() {
            var details = violations(ChannelReader.class);

            assertAll("the planted channel",
                    () -> assertEquals(2, details.size(), "The call and the reference are both reported"),
                    () -> assertTrue(details.stream().allMatch(detail -> detail.contains("FileChannel.open")),
                            "The report names the channel"));
        }

        @Test
        @DisplayName("a planted RandomAccessFile is reported")
        void reportsARandomAccessFile() {
            var details = violations(RandomAccessReader.class);

            assertAll("the planted random-access file",
                    () -> assertEquals(1, details.size(), "The one construction is reported once"),
                    () -> assertTrue(details.getFirst().contains("RandomAccessFile"),
                            "The report names the random-access file"));
        }

        @Test
        @DisplayName("a class that lists, walks and stats files without reading one passes")
        void passesAClassThatReadsNoContent() {
            assertEquals(List.of(), violations(NoContentReader.class), "Listing and stat calls are no read");
        }
    }

    /** Planted for the read guard: reads through a statically imported method, which no source pattern names. */
    static final class StaticImportReader {

        static byte[] read(Path file) throws IOException {
            return readAllBytes(file);
        }
    }

    /** Planted for the read guard: opens a channel, as a call and as a method reference. */
    static final class ChannelReader {

        static long size(Path file) throws IOException {
            try (var channel = FileChannel.open(file)) {
                return channel.size();
            }
        }

        static FileChannel throughAReference(Path file) throws IOException {
            Opener opener = FileChannel::open;
            return opener.open(file);
        }

        /** The shape of {@code FileChannel.open}, so that a method reference to it compiles. */
        @FunctionalInterface
        interface Opener {

            FileChannel open(Path file, OpenOption... options) throws IOException;
        }
    }

    /** Planted for the read guard: opens a random-access file. */
    static final class RandomAccessReader {

        static int first(Path file) throws IOException {
            try (var access = new RandomAccessFile(file.toFile(), "r")) {
                return access.read();
            }
        }
    }

    /** Planted for the read guard as its control: asks the file system about files and reads none. */
    static final class NoContentReader {

        static boolean small(Path file) throws IOException {
            return Files.isRegularFile(file) && Files.size(file) < LIMIT && Files.exists(file.toRealPath());
        }
    }
}
