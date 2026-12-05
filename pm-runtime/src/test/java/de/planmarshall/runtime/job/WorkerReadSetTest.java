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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The listed read set of a worker (PM-SEC-5, Worker Read Set): the compiled system locations, the installation prefix of
 * an enrolled executable, the bundle-managed files, the profile's readable paths and a cross-project grant, with the
 * credential rule applied last.
 * <p>
 * Contract literals that stay: the credential locations {@code .ssh} and {@code .gradle} and the system location
 * {@code /usr}; the file names below them are generated. The executable's directory and the home are {@link TempDir}
 * paths.
 */
@EnableGeneratorController
@DisplayName("Worker read set")
class WorkerReadSetTest {

    @TempDir
    Path home;

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("the compiled locations that exist are granted and the absent ones are left out")
    void systemLocationsThatExist() {
        var expected = WorkerReadSet.LINUX_SYSTEM_LOCATIONS.stream().map(Path::of).filter(Files::exists).sorted()
                .toList();

        var composition = WorkerReadSet.of(home).compose();

        assertAll(
                () -> assertEquals(expected, composition.readPaths(),
                        "the granted locations are the existing compiled ones"),
                () -> assertTrue(composition.refused().isEmpty(), "no system location is refused"));
    }

    @Test
    @DisplayName("an executable in a directory below the home grants that directory and never the home")
    void prefixOfTheHomeIsReduced() throws Exception {
        var directory = Files.createDirectories(home.resolve("bin"));
        var executable = Files.createFile(directory.resolve(words().next()));

        var composition = WorkerReadSet.builder().home(home).executables(List.of(executable)).build().compose();

        assertAll(
                () -> assertTrue(composition.readPaths().contains(directory.toRealPath()),
                        "the executable's directory is granted"),
                () -> assertFalse(composition.readPaths().contains(home.toRealPath()), "the home is never granted"));
    }

    @Test
    @DisplayName("a prefix that contains the home is reduced to the executable's directory")
    void prefixContainingTheHomeIsReduced() throws Exception {
        var nestedHome = Files.createDirectories(home.resolve("user").resolve("home"));
        var directory = Files.createDirectories(home.resolve("bin"));
        var executable = Files.createFile(directory.resolve(words().next()));

        var composition = WorkerReadSet.builder().home(nestedHome).executables(List.of(executable)).build().compose();

        assertAll(
                () -> assertTrue(composition.readPaths().contains(directory.toRealPath()),
                        "the executable's directory is granted"),
                () -> assertFalse(composition.readPaths().contains(home.toRealPath()),
                        "the prefix that contains the home is not granted"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a prefix that is a link into a credential location is refused, not granted")
    void symlinkedPrefixIntoCredentialLocationRefused() throws Exception {
        var ssh = Files.createDirectories(home.resolve(".ssh"));
        var executable = Files.createFile(ssh.resolve(words().next()));
        var link = Files.createSymbolicLink(home.resolve("bin"), ssh);

        var composition = WorkerReadSet.builder().home(home)
                .executables(List.of(link.resolve(executable.getFileName()))).build().compose();

        assertAll(
                () -> assertFalse(composition.readPaths().contains(ssh.toRealPath()),
                        "the ssh directory is never granted"),
                () -> assertFalse(composition.readPaths().contains(home.toRealPath()), "the home is never granted"),
                () -> assertTrue(composition.refused().contains(ssh.toRealPath()),
                        "the ssh directory is reported as refused"));
    }

    @Test
    @DisplayName("a profile's readable cache is granted and its gradle credentials are refused")
    void profileReadablePathsFollowTheCredentialRule() throws Exception {
        var cache = Files.createDirectories(home.resolve(".cache").resolve(words().next()));
        var gradle = home.resolve(".gradle");

        var composition = WorkerReadSet.builder().home(home)
                .profileReadablePaths(List.of(cache, gradle)).build().compose();

        assertAll(
                () -> assertTrue(composition.readPaths().contains(cache), "an ordinary cache is granted"),
                () -> assertFalse(composition.readPaths().contains(gradle), "the gradle location is not granted"),
                () -> assertTrue(composition.refused().contains(gradle), "the gradle location is refused"));
    }

    @Test
    @DisplayName("a grant that is the home itself is refused")
    void homeGrantRefused() {
        var composition = WorkerReadSet.builder().home(home).crossProjectGrants(List.of(home)).build().compose();

        assertAll(
                () -> assertFalse(composition.readPaths().contains(home), "the home is never granted"),
                () -> assertTrue(composition.refused().contains(home), "the home is reported as refused"));
    }

    @Nested
    @DisplayName("the platform list")
    class Platform {

        @Test
        @DisplayName("macOS names its own compiled locations")
        void macos() {
            var readSet = WorkerReadSet.builder().home(home).operatingSystem("Mac OS X").build();

            assertEquals(WorkerReadSet.MACOS_SYSTEM_LOCATIONS, readSet.systemLocations(),
                    "macOS uses the macOS list");
        }

        @Test
        @DisplayName("Linux and an unknown platform use the Linux list")
        void linux() {
            var linux = WorkerReadSet.builder().home(home).operatingSystem("Linux").build();
            var unknown = WorkerReadSet.builder().home(home).operatingSystem("Plan9").build();

            assertAll(
                    () -> assertEquals(WorkerReadSet.LINUX_SYSTEM_LOCATIONS, linux.systemLocations(),
                            "Linux uses the Linux list"),
                    () -> assertEquals(WorkerReadSet.LINUX_SYSTEM_LOCATIONS, unknown.systemLocations(),
                            "an unknown platform uses the Linux list"));
        }
    }
}
