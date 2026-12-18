/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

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

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The credential-location rule of the Job Runtime Specification (Worker Read Set, <em>Credential locations are never
 * granted</em>): the home itself and every entry that equals, contains or lies inside one of the compiled locations is
 * refused, by the absolute paths, by the profile's {@code ~}-relative form and with symlinks resolved.
 * <p>
 * The list of locations is the specification's closed list, a contract literal; the file and directory names below a
 * location are generated.
 */
@EnableGeneratorController
@DisplayName("Credential locations")
class CredentialLocationsTest {

    /** The list the specification names, in its order: a contract literal, not a derivation of the code. */
    private static final List<String> SPECIFICATION = List.of(
            ".ssh", ".gnupg", ".aws", ".azure", ".config/gcloud", ".kube", ".docker", ".netrc",
            ".git-credentials", ".npmrc", ".pypirc", ".config/pip/pip.conf", ".pip/pip.conf", ".m2/settings.xml",
            ".m2/settings-security.xml", ".gradle/gradle.properties", ".config/gh", ".config/glab-cli",
            "Library/Keychains", "Library/Application Support/pip/pip.conf");

    /** The pip configuration files of every platform: a contract literal of the specification. */
    private static final List<String> PIP_FILES = List.of(
            ".config/pip/pip.conf", ".pip/pip.conf", "Library/Application Support/pip/pip.conf");

    @Test
    @DisplayName("the compiled list is the specification's list")
    void compiledListIsTheSpecification() {
        assertEquals(SPECIFICATION, CredentialLocations.HOME_RELATIVE, "the compiled list is the specification's");
    }

    @Test
    @DisplayName("each platform's pip configuration file is compiled and refused as a worker grant")
    void pipFilesAreCompiledAndRefused() {
        assertAll("every pip configuration file is compiled and refused",
                () -> assertTrue(PIP_FILES.stream().allMatch(CredentialLocations.HOME_RELATIVE::contains),
                        "every pip path is in the compiled list"),
                () -> assertTrue(PIP_FILES.stream().allMatch(path -> CredentialLocations.refusesHomeRelative(
                                "~/" + path)),
                        "a grant naming a pip path is refused"),
                () -> assertTrue(PIP_FILES.stream().allMatch(path -> CredentialLocations.refuses(
                                Path.of("/home/dev").resolve(path).toAbsolutePath(), Path.of("/home/dev"))),
                        "an absolute pip path is refused"),
                () -> assertTrue(PIP_FILES.stream().allMatch(path -> CredentialLocations.isCompiledFile(
                                "~/" + path, Path.of("/home/dev"))),
                        "every pip path is a compiled credential file"),
                () -> assertFalse(CredentialLocations.isCompiledFile("~/.ssh", Path.of("/home/dev")),
                        "a credential directory is not a compiled file"),
                () -> assertFalse(CredentialLocations.isCompiledFile(".m2/settings.xml", Path.of("/home/dev")),
                        "a bare relative credential entry is refused"));
    }

    @Nested
    @DisplayName("by absolute path")
    class AbsolutePath {

        @TempDir
        Path home;

        @Test
        @DisplayName("the home itself is refused")
        void homeRefused() {
            assertTrue(CredentialLocations.refuses(home, home), "the home is never granted");
        }

        @Test
        @DisplayName("a location and a path inside it are refused")
        void locationAndInsideRefused() {
            assertAll(
                    () -> assertTrue(CredentialLocations.refuses(home.resolve(".ssh"), home),
                            "the ssh directory is refused"),
                    () -> assertTrue(CredentialLocations.refuses(
                                    home.resolve(".ssh").resolve(CoreGenerators.lowerCaseWords(3, 8).next()), home),
                            "a file inside the ssh directory is refused"),
                    () -> assertTrue(CredentialLocations.refuses(home.resolve(".gradle/gradle.properties"), home),
                            "the gradle credentials file is refused"));
        }

        @Test
        @DisplayName("a parent of a location is refused")
        void parentRefused() {
            assertTrue(CredentialLocations.refuses(home.resolve(".config"), home),
                    "a parent of the gh configuration is refused");
        }

        @Test
        @DisplayName("an ordinary cache is accepted")
        void controlAccepted() {
            assertAll(
                    () -> assertFalse(CredentialLocations.refuses(
                                    home.resolve(".cache").resolve(CoreGenerators.lowerCaseWords(3, 8).next()), home),
                            "a cache below the home is accepted"),
                    () -> assertFalse(CredentialLocations.refuses(
                                    home.resolve(".config").resolve(CoreGenerators.lowerCaseWords(3, 8).next()), home),
                            "a configuration directory beside gh is accepted"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link into a location is refused like the location")
        void linkRefused() throws Exception {
            var ssh = Files.createDirectories(home.resolve(".ssh"));
            var target = Files.createDirectories(ssh.resolve(CoreGenerators.lowerCaseWords(3, 8).next()));
            var link = Files.createSymbolicLink(home.resolve(CoreGenerators.lowerCaseWords(3, 8).next()), ssh);
            var linked = Files.createSymbolicLink(
                    home.resolve(CoreGenerators.lowerCaseWords(3, 8).next() + "-dir"), target);

            assertAll(
                    () -> assertTrue(CredentialLocations.refuses(
                                    link.resolve(CoreGenerators.lowerCaseWords(3, 8).next()), home),
                            "a path through a link into the ssh directory is refused"),
                    () -> assertTrue(CredentialLocations.refuses(
                                    linked.resolve(CoreGenerators.lowerCaseWords(3, 8).next()), home),
                            "a path below a link into the ssh directory is refused"));
        }
    }

    @Nested
    @DisplayName("by the profile's home-relative form")
    class HomeRelative {

        @Test
        @DisplayName("the home and every credential entry are refused")
        void refused() {
            assertAll(
                    () -> assertTrue(CredentialLocations.refusesHomeRelative("~"), "the home itself is refused"),
                    () -> assertTrue(CredentialLocations.refusesHomeRelative("~/"), "the home itself is refused"),
                    () -> assertTrue(CredentialLocations.refusesHomeRelative("~/.ssh"), "the ssh directory is refused"),
                    () -> assertTrue(CredentialLocations.refusesHomeRelative(
                                    "~/.ssh/" + CoreGenerators.lowerCaseWords(3, 8).next()),
                            "a file inside the ssh directory is refused"),
                    () -> assertTrue(CredentialLocations.refusesHomeRelative("~/.config"),
                            "a parent of the gh configuration is refused"),
                    () -> assertTrue(CredentialLocations.refusesHomeRelative("~/.gradle/gradle.properties"),
                            "the gradle credentials file is refused"));
        }

        @Test
        @DisplayName("a cache beside the locations and a name with their prefix are accepted")
        void accepted() {
            assertAll(
                    () -> assertFalse(CredentialLocations.refusesHomeRelative(
                                    "~/.cache/" + CoreGenerators.lowerCaseWords(3, 8).next()),
                            "an ordinary cache is accepted"),
                    () -> assertFalse(CredentialLocations.refusesHomeRelative("~/.sshx"),
                            "a name sharing the prefix is no location"));
        }
    }
}
