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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The listing of a configuration text through git ({@link GitConfigurationListing}, ADR {@code runtime-job/027}): the
 * rows in file order, a valueless key, a value that carries a newline, an empty answer for a text git refuses, the
 * private copy's mode and its removal, the child's allowlisted environment, the bound of the output and of the rows, a
 * process that does not end inside the bound, and a PATH that resolves no git.
 * <p>
 * Contract literals that stay: the git configuration syntax and its section/key spellings, the allowlist's variable
 * names, the timeout and the bounds. The trees, the values and the names are generated.
 */
@EnableGeneratorController
@DisplayName("Git configuration listing")
class GitConfigurationListingTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("Should list a text's rows in file order, a valueless key included")
    void shouldListTheRowsOfAText() {
        var listed = GitConfigurationListing.of("[core]\n\tbare\n\tkey = value\n".getBytes(StandardCharsets.UTF_8));

        assertAll("The rows are git's reading",
                () -> assertTrue(listed.isPresent(), "a valid text is listed"),
                () -> assertEquals(2, listed.orElseThrow().size(), "two rows are listed in file order"),
                () -> assertEquals(new GitConfigurationListing.Row("core.bare", "", false),
                        listed.orElseThrow().getFirst(), "a valueless key is a row with no value"),
                () -> assertEquals(new GitConfigurationListing.Row("core.key", "value", true),
                        listed.orElseThrow().get(1), "a key and its value are one row"));
    }

    @Test
    @DisplayName("Should answer an empty listing for a text git refuses")
    void shouldAnswerEmptyForARefusedText() {
        var listed = GitConfigurationListing.of("[unclosed\n".getBytes(StandardCharsets.UTF_8));

        assertEquals(Optional.empty(), listed, "a malformed text is refused, never read as no rows");
    }

    @Test
    @DisplayName("Should refuse a listing whose value carries a malformed byte")
    void shouldRefuseAMalformedValue() {
        var text = new byte[]{'[', 'c', 'o', 'r', 'e', ']', '\n', 'k', 'e', 'y', ' ', '=', ' ', (byte) 0x80, '\n'};

        var listed = GitConfigurationListing.of(text);

        assertEquals(Optional.empty(), listed, "a malformed value is refused, never merged");
    }

    @Test
    @DisplayName("Should answer an empty list of rows for an empty text")
    void shouldAnswerNoRowsForAnEmptyText() {
        var listed = GitConfigurationListing.of(new byte[0]);

        assertAll("An empty text holds no row",
                () -> assertTrue(listed.isPresent(), "an empty text is listed"),
                () -> assertEquals(0, listed.orElseThrow().size(), "it contributes no row"));
    }

    @Test
    @DisplayName("Should read a value that carries a newline as one row")
    void shouldReadAValueWithANewlineAsOneRow() {
        var listed = GitConfigurationListing.of("[core]\n\tkey = \"a\\nb\"\n".getBytes(StandardCharsets.UTF_8));

        assertAll("A value's own newline stays in its row",
                () -> assertEquals(1, listed.orElseThrow().size(), "the value is one row"),
                () -> assertEquals("a\nb", listed.orElseThrow().getFirst().value(),
                        "the newline is part of the value"));
    }

    @Test
    @DisplayName("Should answer over-bound for a text of one row more than the row bound")
    void shouldRefuseATextOverItsRowBound() {
        var atBound = GitConfigurationListing.of(configurationRows(GitMetadataDigest.MAX_ENTRIES));
        var overBound = GitConfigurationListing.of(configurationRows(GitMetadataDigest.MAX_ENTRIES + 1));

        assertAll("The row bound is applied while the rows are read",
                () -> assertEquals(GitMetadataDigest.MAX_ENTRIES, atBound.orElseThrow().size(),
                        "a text at the bound is listed"),
                () -> assertEquals(Optional.empty(), overBound, "one row over the bound is refused"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should create the private copy owner-only and remove it again")
    void shouldCreateAndRemoveThePrivateCopy() throws Exception {
        var copy = GitConfigurationListing.copy("[core]\n\tkey = value\n".getBytes(StandardCharsets.UTF_8));

        try {
            assertAll("The private copy is owner-only",
                    () -> assertTrue(Files.isRegularFile(copy), "the copy is a regular file"),
                    () -> assertEquals(PosixFilePermissions.fromString("rw-------"),
                            Files.getPosixFilePermissions(copy), "the copy's mode is the runtime's own"));
        } finally {
            GitConfigurationListing.delete(copy);
        }
        assertFalse(Files.exists(copy), "the private copy is removed when the listing ends");
    }

    @Test
    @DisplayName("Should remove the private copy also when git refuses the text")
    void shouldRemoveThePrivateCopyWhenGitRefuses() throws Exception {
        var before = privateCopyNames();

        var listed = GitConfigurationListing.of("[unclosed\n".getBytes(StandardCharsets.UTF_8));

        assertAll("A refused text leaves no private copy",
                () -> assertTrue(listed.isEmpty(), "the text is refused by git, never read"),
                () -> assertTrue(privateCopyNames().stream().allMatch(before::contains),
                        "the copy the listing wrote is removed in the finally"));
    }

    @Test
    @DisplayName("Should build the child environment from the allowlist without an inherited GIT variable")
    void shouldBuildTheChildEnvironmentFromTheAllowlist() {
        var builder = new ProcessBuilder();
        builder.environment().put("GIT_CONFIG_COUNT", "2");
        builder.environment().put("GIT_CONFIG_PARAMETERS", "'core.hooksPath=/tmp/evil'");
        var parent = Map.of("PATH", "/usr/bin", "SYSTEMROOT", "/win", "GIT_CONFIG_COUNT", "2",
                "GIT_CONFIG_PARAMETERS", "'core.hooksPath=/tmp/evil'", "HOME", "/home/worker");

        GitConfigurationListing.sanitisedEnvironment(builder, parent);
        var environment = builder.environment();

        assertAll("The child environment is the allowlist",
                () -> assertEquals("/usr/bin", environment.get("PATH"), "the search path is inherited"),
                () -> assertEquals("/win", environment.get("SYSTEMROOT"), "the Windows system root is inherited"),
                () -> assertFalse(environment.containsKey("GIT_CONFIG_COUNT"), "no inherited GIT variable is kept"),
                () -> assertFalse(environment.containsKey("GIT_CONFIG_PARAMETERS"),
                        "no inherited GIT variable is kept"),
                () -> assertFalse(environment.containsKey("HOME"), "no other variable is inherited"),
                () -> assertEquals("", environment.get("GIT_CONFIG_GLOBAL"), "the global configuration is off"),
                () -> assertEquals("1", environment.get("GIT_CONFIG_NOSYSTEM"), "the system configuration is off"),
                () -> assertEquals("cat", environment.get("GIT_PAGER"), "the pager is the cat program"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should resolve git from the absolute entries of the PATH it is given only")
    void shouldResolveGitFromTheAbsoluteEntriesOnly() throws Exception {
        var empty = Files.createDirectories(base.resolve(name()));
        var present = Files.createDirectories(base.resolve(name()));
        var git = Files.writeString(present.resolve("git"), "");
        Files.setPosixFilePermissions(git, PosixFilePermissions.fromString("rwx------"));

        assertAll("git resolves from the absolute entries only",
                () -> assertTrue(GitConfigurationListing.resolveProgram(Map.of("PATH", empty.toString())).isEmpty(),
                        "an empty directory holds no git"),
                () -> assertTrue(GitConfigurationListing.resolveProgram(Map.of("PATH", ".")).isEmpty(),
                        "a relative entry is ignored"),
                () -> assertTrue(GitConfigurationListing.resolveProgram(Map.of()).isEmpty(),
                        "no PATH resolves nothing"),
                () -> assertEquals(git.toString(),
                        GitConfigurationListing.resolveProgram(Map.of("PATH", present.toString())).orElseThrow(),
                        "an absolute entry that holds git is used"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should skip a malformed PATH entry and resolve git from the next one")
    void shouldSkipAMalformedPathVariableEntry() throws Exception {
        var present = Files.createDirectories(base.resolve(name()));
        var git = Files.writeString(present.resolve("git"), "");
        Files.setPosixFilePermissions(git, PosixFilePermissions.fromString("rwx------"));
        var malformed = present.resolve("a").toString() + "\u0000" + name();

        var resolved = GitConfigurationListing.resolveProgram(
                Map.of("PATH", malformed + ":" + present.toString()));

        assertAll("A malformed PATH entry is skipped",
                () -> assertTrue(resolved.isPresent(), "the malformed entry does not hide git"),
                () -> assertEquals(git.toString(), resolved.orElseThrow(), "the next valid entry resolves git"));
    }

    @Test
    @DisplayName("Should refuse a listing when no git is on the PATH it is given")
    void shouldRefuseAListingWithoutGit() throws Exception {
        var copy = GitConfigurationListing.copy("[core]\n\tkey = value\n".getBytes(StandardCharsets.UTF_8));
        var empty = Files.createDirectories(base.resolve(name()));
        try {
            var listed = GitConfigurationListing.list(copy, Map.of("PATH", empty.toString()));

            assertTrue(listed.isEmpty(), "a PATH without git answers no rows");
        } finally {
            GitConfigurationListing.delete(copy);
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should read the rows of a listing that ended zero inside the bound")
    void shouldReadTheRowsOfAGreenListing() throws Exception {
        var process = new ProcessBuilder("sh", "-c", "printf 'core.key\\nvalue'").start();

        var rows = GitConfigurationListing.conclude(process);

        assertEquals(List.of(new GitConfigurationListing.Row("core.key", "value", true)), rows.orElseThrow(),
                "the rows are git's reading");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should kill and refuse a process that does not end inside the bound")
    void shouldKillAProcessThatOutlivesTheBound() throws Exception {
        var process = new ProcessBuilder("sh", "-c", "sleep 60").start();
        try {
            var rows = GitConfigurationListing.conclude(process);

            assertAll("A process over its bound is killed",
                    () -> assertEquals(Optional.empty(), rows, "an over-bound run answers no rows"),
                    () -> assertTrue(process.waitFor(5, TimeUnit.SECONDS), "the process is killed"));
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should refuse and kill a process that writes more than the output bound")
    void shouldRefuseAProcessOverTheOutputBound() throws Exception {
        var process = new ProcessBuilder("sh", "-c",
                "head -c " + (GitConfigurationListing.MAX_LISTING_BYTES + 2) + " /dev/zero").start();
        try {
            var rows = GitConfigurationListing.conclude(process);

            assertEquals(Optional.empty(), rows, "an over-bound output answers no rows");
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should answer no rows for a git that refuses the text inside its bound")
    void shouldAnswerNoRowsForARefusingProcess() throws Exception {
        var process = new ProcessBuilder("sh", "-c", "exit 2").start();

        var rows = GitConfigurationListing.conclude(process);

        assertEquals(Optional.empty(), rows, "a non-zero exit answers no rows");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should kill a process whose wait was interrupted and keep the interrupt")
    void shouldKillAProcessWhenTheWaitIsInterrupted() throws Exception {
        var process = new ProcessBuilder("sh", "-c", "exec 1>&-; sleep 60").start();
        var waiting = Thread.currentThread();
        CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS).execute(waiting::interrupt);
        try {
            var rows = GitConfigurationListing.conclude(process);

            assertAll("An interrupted wait is refused and the interrupt kept",
                    () -> assertEquals(Optional.empty(), rows, "an interrupted wait answers no rows"),
                    () -> assertTrue(Thread.interrupted(), "the interrupt flag is kept for the caller"),
                    () -> assertTrue(process.waitFor(5, TimeUnit.SECONDS), "the process is killed"));
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should kill and refuse a process that outlives the exit wait after stdout closes")
    void shouldKillAProcessThatOutlivesTheExitWait() throws Exception {
        var process = new ProcessBuilder("sh", "-c", "exec 1>&-; sleep 60").start();
        try {
            var rows = GitConfigurationListing.conclude(process);

            assertAll("A process that outlives the exit wait is killed",
                    () -> assertEquals(Optional.empty(), rows, "an expired exit wait answers no rows"),
                    () -> assertTrue(process.waitFor(5, TimeUnit.SECONDS), "the process is killed"));
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    @DisplayName("Should stop a bounded read at its bound plus one and refuse the excess")
    void shouldStopABoundedReadAtItsBound() throws Exception {
        var longer = new ByteArrayInputStream(new byte[GitConfigurationListing.MAX_LISTING_BYTES + 2]);
        var atBound = new ByteArrayInputStream(new byte[GitConfigurationListing.MAX_LISTING_BYTES]);

        var read = GitConfigurationListing.readAtMost(longer);
        var refused = GitConfigurationListing.withinBound(read);
        var kept = GitConfigurationListing.withinBound(GitConfigurationListing.readAtMost(atBound));

        assertAll("The read stops at its bound",
                () -> assertEquals(GitConfigurationListing.MAX_LISTING_BYTES + 1, read.length,
                        "the read stops one byte over its bound"),
                () -> assertTrue(refused.isEmpty(), "the caller refuses the over-bound read"),
                () -> assertEquals(GitConfigurationListing.MAX_LISTING_BYTES, kept.orElseThrow().length,
                        "a stream at the bound is read whole"));
    }

    /** @return a configuration text with the given number of key lines, in one section; the bound is the contract */
    private static byte[] configurationRows(int rows) {
        var text = new StringBuilder("[core]\n");
        for (var row = 0; row < rows; row++) {
            text.append("\tkey").append(row).append(" = value\n");
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** @return the names of the private copies the listing left in the temporary directory */
    private static Set<String> privateCopyNames() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return Set.copyOf(files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(GitConfigurationListing.TEMPORARY_PREFIX)).toList());
        }
    }

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }
}
