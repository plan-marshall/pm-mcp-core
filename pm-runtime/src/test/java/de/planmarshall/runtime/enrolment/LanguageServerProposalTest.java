/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.enrolment;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.enrolment.LanguageServerProposal.Found;
import de.planmarshall.runtime.enrolment.LanguageServerProposal.NotFound;
import de.planmarshall.runtime.enrolment.LanguageServerProposal.Proposal;
import de.planmarshall.runtime.lsp.LanguageServerRecord;
import de.planmarshall.runtime.lsp.LanguageServerRecords;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The pure proposal of a language-server executable from the login {@code PATH} as values (Domain Extensions §
 * Catalogues as Data, Language Servers; Job Runtime § Verify-Not-Resolve Launch): it finds the executable inside a
 * {@code PATH} entry, never outside one, answers the install hint when it is not found and fits the enrolment binding.
 */
@EnableGeneratorController
@DisplayName("Language-server proposal")
class LanguageServerProposalTest {

    private static Path executable(Path directory, String name) throws IOException {
        Files.createDirectories(directory);
        var file = directory.resolve(name);
        Files.writeString(file, "#!/bin/sh\nexit 0\n");
        assertTrue(file.toFile().setExecutable(true), "The fixture executable is marked executable");
        return file;
    }

    @Test
    @DisplayName("the executable is found in the first PATH entry that holds it")
    void executableFoundInTheFirstPathEntry(@TempDir Path root) throws Exception {
        var empty = Files.createDirectory(root.resolve("empty"));
        var second = root.resolve("second");
        var third = root.resolve("third");
        executable(second, "jdtls");
        executable(third, "jdtls");
        var records = LanguageServerRecords.compiled();

        var proposals = LanguageServerProposal.propose(records, Set.of("java"),
                List.of(empty.toString(), second.toString(), third.toString()));

        assertAll(
                () -> assertEquals(1, proposals.size(), "One proposal is made for the active language"),
                () -> assertInstanceOf(Found.class, proposals.getFirst(), "The executable is found"),
                () -> assertEquals(second.resolve("jdtls").normalize(),
                        ((Found) proposals.getFirst()).executablePath(),
                        "The first PATH entry that holds the executable wins"),
                () -> assertEquals(List.of(), ((Found) proposals.getFirst()).args(),
                        "The Java record's default arguments are carried"));
    }

    @Test
    @DisplayName("a missing executable answers the record's install hint")
    void missingExecutableAnswersTheInstallHint(@TempDir Path root) {
        var records = LanguageServerRecords.compiled();
        var languageServer = records.find("javascript").orElseThrow();

        var proposal = LanguageServerProposal.propose(languageServer, List.of(root.toString()));

        assertAll(
                () -> assertInstanceOf(NotFound.class, proposal, "A missing executable is not found"),
                () -> assertEquals(languageServer.installHint(), ((NotFound) proposal).installHint(),
                        "The record's install hint is answered"));
    }

    @Test
    @DisplayName("never a path outside a PATH entry")
    void neverAPathOutsideAPathEntry(@TempDir Path root) throws Exception {
        executable(root, "jdtls");
        var bin = Files.createDirectory(root.resolve("bin"));
        var outside = LanguageServerRecord.builder()
                .languageId("java")
                .executable("../jdtls")
                .args(List.of())
                .installHint(Generators.letterStrings(8, 32).next())
                .fileGlobs(List.of("**/*.java"))
                .enabled(true)
                .build();

        var languageServer = LanguageServerRecords.compiled().find("java").orElseThrow();
        var fromPathEntry = LanguageServerProposal.propose(languageServer, List.of(bin.toString()));
        var fromTraversal = LanguageServerProposal.propose(outside, List.of(bin.toString()));

        assertAll(
                () -> assertInstanceOf(NotFound.class, fromPathEntry, "A file beside the PATH entry is not found"),
                () -> assertInstanceOf(NotFound.class, fromTraversal, "A traversal executable name is refused"));
    }

    @Test
    @DisplayName("the proposal covers only the active language ids")
    void onlyActiveLanguageIdsAreProposed(@TempDir Path root) throws Exception {
        executable(root.resolve("bin"), "jdtls");
        executable(root.resolve("bin"), "typescript-language-server");

        var proposals = LanguageServerProposal.propose(LanguageServerRecords.compiled(), Set.of("java"),
                List.of(root.resolve("bin").toString()));

        assertEquals(1, proposals.size(), "Only the active language is proposed");
    }

    @Test
    @DisplayName("an active language id without a record is named as a missing record")
    void unknownLanguageIdIsNamed(@TempDir Path root) {
        var proposals = LanguageServerProposal.propose(LanguageServerRecords.compiled(), Set.of("cobol"),
                List.of(root.toString()));

        assertAll(
                () -> assertEquals(1, proposals.size(), "The active id without a record is named"),
                () -> assertEquals("cobol", proposals.getFirst().languageId(), "The proposal names the language"),
                () -> assertInstanceOf(LanguageServerProposal.MissingRecord.class, proposals.getFirst(),
                        "The proposal is the missing-record kind"));
    }

    @Test
    @DisplayName("a relative PATH entry is ignored, never resolved against the working directory")
    void relativePathEntryIsIgnored(@TempDir Path root) throws Exception {
        var bin = Files.createDirectory(root.resolve("bin"));
        executable(bin, "jdtls");
        var relative = Path.of("").toAbsolutePath().relativize(bin.toAbsolutePath()).toString();
        var languageServer = LanguageServerRecords.compiled().find("java").orElseThrow();

        var proposal = LanguageServerProposal.propose(languageServer, List.of(relative));

        assertInstanceOf(NotFound.class, proposal, "A relative PATH entry is not searched");
    }

    @Test
    @DisplayName("a symlink in a PATH entry is followed and the in-entry path is returned")
    void symlinkInPathEntryIsFollowed(@TempDir Path root) throws Exception {
        var target = executable(root.resolve("outside"), "jdtls");
        var bin = Files.createDirectories(root.resolve("bin"));
        var link = bin.resolve("jdtls");
        Files.createSymbolicLink(link, target);

        var proposals = LanguageServerProposal.propose(LanguageServerRecords.compiled(), Set.of("java"),
                List.of(bin.toString()));

        assertAll(
                () -> assertInstanceOf(Found.class, proposals.getFirst(), "The linked executable is found"),
                () -> assertEquals(link.normalize(), ((Found) proposals.getFirst()).executablePath(),
                        "The in-entry path is returned, not the link target"));
    }

    // Invalid executable names are contract values of the bare-name rule: empty, separators, dot and dot-dot.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"", "jdtls/sub", "jdtls\\sub", ".", ".."})
    @DisplayName("an executable name that is not a bare name is never found")
    void invalidExecutableNameIsNotFound(String executableName, @TempDir Path root) throws Exception {
        executable(root, "jdtls");
        var invalidRecord = LanguageServerRecord.builder()
                .languageId("java")
                .executable(executableName)
                .args(List.of())
                .installHint(Generators.letterStrings(8, 32).next())
                .fileGlobs(List.of())
                .enabled(true)
                .build();

        var proposal = LanguageServerProposal.propose(invalidRecord, List.of(root.toString()));

        assertInstanceOf(NotFound.class, proposal, "An invalid executable name is not found");
    }

    @Test
    @DisplayName("empty, non-executable and directory PATH entries are skipped")
    void nonExecutableAndDirectoryEntriesAreSkipped(@TempDir Path root) throws Exception {
        var directory = root.resolve("directory");
        Files.createDirectories(directory.resolve("jdtls"));
        var plain = root.resolve("plain");
        Files.createDirectories(plain);
        Files.writeString(plain.resolve("jdtls"), "#!/bin/sh\nexit 0\n");
        var bin = root.resolve("bin");
        var found = executable(bin, "jdtls");

        var proposals = LanguageServerProposal.propose(LanguageServerRecords.compiled(), Set.of("java"),
                List.of("", directory.toString(), plain.toString(), bin.toString()));

        assertAll(
                () -> assertInstanceOf(Found.class, proposals.getFirst(), "The executable entry is proposed"),
                () -> assertEquals(found.normalize(), ((Found) proposals.getFirst()).executablePath(),
                        "The first executable entry wins over skipped ones"));
    }

    // The NUL character is the contract-literal probe of an invalid path name, not test data.
    @Test
    @DisplayName("an executable name that is not a valid path is answered as not found")
    void invalidExecutablePathIsNotFound(@TempDir Path root) throws Exception {
        executable(root, "jdtls");
        var invalid = LanguageServerRecord.builder()
                .languageId("java")
                .executable("jdtls\u0000")
                .args(List.of())
                .installHint(Generators.letterStrings(8, 32).next())
                .fileGlobs(List.of())
                .enabled(true)
                .build();

        var proposal = LanguageServerProposal.propose(invalid, List.of(root.toString()));

        assertInstanceOf(NotFound.class, proposal, "An invalid executable path is not found");
    }

    @Test
    @DisplayName("a PATH entry that is not a valid path is skipped")
    void invalidPathEntryIsSkipped(@TempDir Path root) throws Exception {
        var bin = root.resolve("bin");
        executable(bin, "jdtls");
        var invalid = root.toString() + "\u0000";

        var proposals = LanguageServerProposal.propose(LanguageServerRecords.compiled(), Set.of("java"),
                List.of(invalid, bin.toString()));

        assertAll(
                () -> assertInstanceOf(Found.class, proposals.getFirst(), "The valid PATH entry is proposed"),
                () -> assertEquals(bin.resolve("jdtls").normalize(),
                        ((Found) proposals.getFirst()).executablePath(),
                        "The executable is found in the valid entry"));
    }

    @Test
    @DisplayName("a found proposal becomes the enrolment binding without a new member")
    void foundProposalBecomesTheEnrolmentBinding(@TempDir Path root) throws Exception {
        var executable = executable(root.resolve("bin"), "jdtls");
        var sha256 = RuntimeGenerators.sha256Digests().next();
        var proposal = (Found) LanguageServerProposal.propose(LanguageServerRecords.compiled(), Set.of("java"),
                List.of(root.resolve("bin").toString())).getFirst();

        var binding = proposal.binding(sha256);
        var expected = new ProjectEnrolment.LanguageServer(executable.toString(), sha256, List.of());
        var enrolment = CoreGenerators.projectEnrolments().next().toBuilder()
                .languageServers(new TreeMap<>(Map.of(proposal.languageId(), binding)))
                .build();

        assertAll(
                () -> assertEquals(expected, binding, "The proposal becomes the existing binding"),
                () -> assertEquals(binding, enrolment.languageServers().get("java"),
                        "The binding is keyed by the language id in the enrolment"));
    }

    @Test
    @DisplayName("a disabled record answers its install hint without searching the PATH")
    void disabledRecordIsNotProposed(@TempDir Path root) throws Exception {
        executable(root.resolve("bin"), "jdtls");
        var disabled = LanguageServerRecord.builder()
                .languageId("java")
                .executable("jdtls")
                .args(List.of())
                .installHint(Generators.letterStrings(8, 32).next())
                .fileGlobs(List.of())
                .enabled(false)
                .build();

        Proposal proposal = LanguageServerProposal.propose(disabled, List.of(root.resolve("bin").toString()));

        assertInstanceOf(LanguageServerProposal.Disabled.class, proposal,
                "A disabled record is answered as disabled, not install-it");
    }

    @Test
    @DisplayName("a disabled record in the catalogue is still answered as disabled")
    void disabledCatalogueRecordIsDisabledNotMissing() {
        var disabled = """
                {"language_id":"java","executable":"jdtls","args":[],
                 "install_hint":"Install jdtls on PATH.","file_globs":["**/*.java"],"enabled":false}
                """;
        var catalogue = "{\"format_version\":1,\"records\":[" + disabled + "]}";
        var records = LanguageServerRecords.parse(catalogue.getBytes(StandardCharsets.UTF_8),
                "language-servers.json");

        var proposals = LanguageServerProposal.propose(records, Set.of("java"), List.of());

        assertInstanceOf(LanguageServerProposal.Disabled.class, proposals.getFirst(),
                "The catalogue overload distinguishes disabled from missing");
    }

    @Test
    @DisplayName("the startsWith guard refuses an executable path escaping its PATH entry")
    void startsWithGuardRefusesEscapingPath(@TempDir Path root) throws Exception {
        executable(root, "jdtls");
        var bin = Files.createDirectories(root.resolve("bin"));

        assertAll(
                () -> assertFalse(LanguageServerProposal.resolveWithin(bin, "../jdtls").isPresent(),
                        "A path escaping the entry is refused by the guard"),
                () -> assertTrue(LanguageServerProposal.resolveWithin(bin.resolveSibling("outside"), "jdtls")
                        .isEmpty(), "A missing executable is not found"));
    }
}
