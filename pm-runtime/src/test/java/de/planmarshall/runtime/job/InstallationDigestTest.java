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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The digest of what a server-template pin names (Domain Extensions § Local MCP Server Templates, What the pin covers):
 * an executable is the file behind {@code argv[0]} with links resolved; a package is the listing of every regular file
 * and symbolic link below its installation prefix, in the byte order of the relative paths; a shared prefix is refused
 * before a file is read, and an unreadable file is refused.
 */
@EnableGeneratorController
@DisplayName("Installation digest")
class InstallationDigestTest {

    @TempDir
    Path temp;

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String digest(Supplier<InstallationDigest.Result> result) {
        return assertInstanceOf(InstallationDigest.Result.Digest.class, result.get(), "the digest is computed")
                .sha256();
    }

    private static String refusal(Supplier<InstallationDigest.Result> result) {
        return assertInstanceOf(InstallationDigest.Result.Refused.class, result.get(), "the digest is refused").reason();
    }

    @Test
    @DisplayName("an executable is the file behind its path with a symbolic link resolved")
    void executable() throws Exception {
        var target = Files.writeString(temp.resolve("server"), "#!/bin/sh\necho hello\n");
        var link = Files.createSymbolicLink(temp.resolve("server-link"), target);

        var direct = digest(() -> InstallationDigest.executable(target));
        var viaLink = digest(() -> InstallationDigest.executable(link));

        assertAll(
                () -> assertEquals(sha256(Files.readAllBytes(target)), direct, "the digest is the file's content"),
                () -> assertEquals(direct, viaLink, "a link resolves to the file"));
    }

    @Test
    @DisplayName("a package is the listing of every file and link in the byte order of its relative paths")
    void packageListing() throws Exception {
        var prefix = Files.createDirectories(temp.resolve("pkg"));
        Files.writeString(prefix.resolve("a.txt"), "alpha");
        Files.createDirectories(prefix.resolve("bin"));
        Files.writeString(prefix.resolve("bin/run"), "run");
        Files.createSymbolicLink(prefix.resolve("latest"), Path.of("bin/run"));

        var digest = digest(() -> InstallationDigest.packageInstallation(prefix));

        var expected = sha256(("a.txt\0" + sha256("alpha".getBytes(UTF_8)) + "\n" + "bin/run\0"
                + sha256("run".getBytes(UTF_8)) + "\n" + "latest\0"
                + sha256("bin/run".getBytes(UTF_8)) + "\n").getBytes(UTF_8));
        assertEquals(expected, digest, "the listing has the specified format and byte order");
    }

    @Test
    @DisplayName("a changed dependency, an added file and a retargeted link each change the digest")
    void packageChanges() throws Exception {
        var prefix = Files.createDirectories(temp.resolve("pkg"));
        Files.createDirectories(prefix.resolve("lib"));
        Files.writeString(prefix.resolve("lib/dep.txt"), "one");
        Files.writeString(prefix.resolve("lib/two.txt"), "two");

        var before = digest(() -> InstallationDigest.packageInstallation(prefix));
        Files.writeString(prefix.resolve("lib/dep.txt"), "one changed");
        var changed = digest(() -> InstallationDigest.packageInstallation(prefix));
        Files.writeString(prefix.resolve("lib/dep.txt"), "one");
        Files.writeString(prefix.resolve("lib/added.txt"), "added");
        var added = digest(() -> InstallationDigest.packageInstallation(prefix));
        Files.delete(prefix.resolve("lib/added.txt"));
        var link = Files.createSymbolicLink(prefix.resolve("lib/link"), Path.of("dep.txt"));
        var linked = digest(() -> InstallationDigest.packageInstallation(prefix));
        Files.delete(link);
        Files.createSymbolicLink(prefix.resolve("lib/link"), Path.of("two.txt"));
        var retargeted = digest(() -> InstallationDigest.packageInstallation(prefix));

        assertAll(
                () -> assertNotEquals(before, changed, "a changed dependency changes the digest"),
                () -> assertNotEquals(before, added, "an added file changes the digest"),
                () -> assertNotEquals(linked, retargeted, "a retargeted link changes the digest"));
    }

    @Test
    @DisplayName("a link is never followed and a changing target file leaves the digest")
    void linkIsNeverFollowed() throws Exception {
        var prefix = Files.createDirectories(temp.resolve("pkg"));
        var outside = Files.writeString(temp.resolve("outside.txt"), "one");
        Files.createSymbolicLink(prefix.resolve("link"), outside);
        var before = digest(() -> InstallationDigest.packageInstallation(prefix));
        Files.writeString(outside, "two changed");

        assertEquals(before, digest(() -> InstallationDigest.packageInstallation(prefix)),
                "the link's target text is hashed, not its target");
    }

    @Test
    @DisplayName("a shared installation prefix is refused before a file is read")
    void sharedPrefix() {
        var home = Path.of(System.getProperty("user.home"));
        var parent = home.getParent();

        assertAll(
                () -> assertEquals(InstallationDigest.SHARED_PREFIX,
                        refusal(() -> InstallationDigest.packageInstallation(Path.of("/usr"))),
                        "a system directory is shared"),
                () -> assertEquals(InstallationDigest.SHARED_PREFIX,
                        refusal(() -> InstallationDigest.packageInstallation(home)),
                        "the home directory is shared"),
                () -> assertEquals(InstallationDigest.SHARED_PREFIX,
                        refusal(() -> InstallationDigest.packageInstallation(home.resolve(".local"))),
                        "a shared directory of the home is shared"),
                () -> assertTrue(parent == null || InstallationDigest.SHARED_PREFIX.equals(
                        refusal(() -> InstallationDigest.packageInstallation(parent))),
                        "a directory above the home is shared"));
    }

    @Test
    @DisplayName("a directory where a file is expected is not a regular file")
    void directoryIsNotRegular() throws Exception {
        var directory = Files.createDirectories(temp.resolve("directory"));
        var file = Files.writeString(temp.resolve("file"), "content");

        assertAll(
                () -> assertEquals(InstallationDigest.NOT_REGULAR,
                        refusal(() -> InstallationDigest.executable(directory)),
                        "an executable path to a directory is refused"),
                () -> assertEquals(InstallationDigest.NOT_REGULAR,
                        refusal(() -> InstallationDigest.packageInstallation(file)),
                        "a package prefix that is a file is refused"));
    }

    @Test
    @DisplayName("an unreadable file and a missing file are refused")
    void unreadableFile() throws Exception {
        var prefix = Files.createDirectories(temp.resolve("pkg"));
        var file = Files.writeString(prefix.resolve("dep.txt"), "secret");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
        try {
            assertAll(
                    () -> assertEquals(InstallationDigest.UNREADABLE,
                            refusal(() -> InstallationDigest.packageInstallation(prefix)),
                            "an unreadable file refuses the package"),
                    () -> assertEquals(InstallationDigest.UNREADABLE,
                            refusal(() -> InstallationDigest.executable(temp.resolve("absent"))),
                            "a missing executable is refused"));
        } finally {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a special file below the prefix is refused")
    void specialFileRefused() throws Exception {
        var prefix = Files.createDirectories(temp.resolve("pkg"));
        var fifo = prefix.resolve("fifo");
        // Contract: mkfifo creates a FIFO special file on Linux and macOS
        Process mkfifo;
        try {
            mkfifo = new ProcessBuilder("mkfifo", fifo.toString()).inheritIO().start();
        } catch (IOException e) {
            Assumptions.assumeTrue(false, "mkfifo is not available");
            return;
        }
        Assumptions.assumeTrue(mkfifo.waitFor() == 0, "mkfifo creates the special file");

        assertEquals(InstallationDigest.SPECIAL_FILE,
                refusal(() -> InstallationDigest.packageInstallation(prefix)),
                "a special file refuses the package");
    }

    @Test
    @DisplayName("a walk above its entry bound is refused")
    void boundsExceeded() throws Exception {
        var prefix = Files.createDirectories(temp.resolve("pkg"));
        Files.writeString(prefix.resolve("a.txt"), "a");
        Files.writeString(prefix.resolve("b.txt"), "b");

        assertEquals(InstallationDigest.BOUNDS_EXCEEDED,
                refusal(() -> InstallationDigest.packageInstallation(prefix, 1)),
                "a walk above its bound is refused");
    }

    @Test
    @DisplayName("an unreadable directory is refused")
    void unreadableDirectory() throws Exception {
        var prefix = Files.createDirectories(temp.resolve("pkg"));
        var directory = Files.createDirectories(prefix.resolve("sub"));
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("---------"));
        try {
            assertEquals(InstallationDigest.UNREADABLE,
                    refusal(() -> InstallationDigest.packageInstallation(prefix)),
                    "an unreadable directory refuses the package");
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }
    }
}
