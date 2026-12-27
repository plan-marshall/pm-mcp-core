/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.config.SharedSettings;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The machine configuration document (Store Schemas § Machine Configuration Store): one JSON object and nothing else,
 * with the two settings every document requires inside the bounds of the schema, and every member the codec does not own
 * copied through unchanged.
 * <p>
 * The settings bounds (1 to 16 build slots, 60 to 2147483647 seconds of LSP idle timeout), the member names and the format
 * version are the schema's contract. The revision and the unknown member's values are generated.
 */
@EnableGeneratorController
@DisplayName("Machine configuration codec")
class MachineConfigurationCodecTest {

    @TempDir
    Path base;

    private Path file;

    private long revision;
    private String harness;

    @BeforeEach
    void createFile() {
        revision = Generators.longs(1, 1_000_000).next();
        harness = CoreGenerators.lowerCaseWords(3, 12).next();
        file = base.resolve(MachineConfigurationStore.FILE_NAME);
    }

    /** @return the required document, with the two settings given as raw JSON values */
    private String document(String maxBuildSlots, String lspIdleTimeout) {
        return """
                {"format_version":1,"revision":%d,"max_build_slots":%s,"lsp_idle_timeout_seconds":%s}"""
                .formatted(revision, maxBuildSlots, lspIdleTimeout);
    }

    private byte[] bytes(String document) {
        return document.getBytes(UTF_8);
    }

    private StoreRefusal readRefused(String document) {
        var content = bytes(document);
        return assertThrows(StoreRefusal.class,
                () -> MachineConfigurationCodec.read(file, content),
                "an unreadable document must be refused on read");
    }

    private StoreRefusal writeRefused(String document) {
        var content = bytes(document);
        var defaults = ProviderDefaults.none();
        return assertThrows(StoreRefusal.class,
                () -> MachineConfigurationCodec.write(file, content, defaults, revision),
                "an unreadable document must be refused on write");
    }

    @Test
    @DisplayName("two objects after another are refused on read and on write")
    void trailingObject() {
        var document = document("2", "900") + document("2", "900");

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "trailing content makes the document unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "a write refuses trailing content before it writes"),
                () -> assertEquals(file, read.file(), "the refusal names the document"));
    }

    @Test
    @DisplayName("a number after the object is refused on read and on write")
    void trailingNumber() {
        var document = document("2", "900") + "42";

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "a trailing number makes the document unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "a write refuses a trailing number before it writes"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"2\"", "0", "17"})
    @DisplayName("a build slot limit outside an integer of 1 to 16 is refused on read and on write")
    void maxBuildSlotsRefused(String maxBuildSlots) {
        var document = document(maxBuildSlots, "900");

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "the build slot limit must be an integer in its bounds"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "a write refuses an out-of-bounds build slot limit"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"900\"", "59"})
    @DisplayName("an LSP idle timeout below the minimum integer of 60 is refused on read and on write")
    void lspIdleTimeoutRefused(String lspIdleTimeout) {
        var document = document("2", lspIdleTimeout);

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "the LSP idle timeout must be an integer of at least 60"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "a write refuses an out-of-bounds LSP idle timeout"));
    }

    @ParameterizedTest(name = "{0} build slots and an idle timeout of {1} seconds are accepted")
    @CsvSource({"1, 60", "16, 2147483647"})
    @DisplayName("the bounds of both settings are accepted at their lower and upper edges (the schema's bounds)")
    void boundsAccepted(String maxBuildSlots, String lspIdleTimeout) {
        var read = MachineConfigurationCodec.read(file, bytes(document(maxBuildSlots, lspIdleTimeout)));

        assertEquals(revision, read.revision(), "a document at the bounds must be read");
    }

    @Test
    @DisplayName("an LSP idle timeout above the integer maximum 2147483647 is refused naming the bound")
    void lspIdleTimeoutAboveMaximumRefused() {
        var document = document("2", "2147483648");

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "a timeout above the maximum is unreadable"),
                () -> assertTrue(read.getMessage().contains("60 to 2147483647"),
                        "the read refusal names the bounds of the timeout"),
                () -> assertTrue(written.getMessage().contains("60 to 2147483647"),
                        "the write refusal names the bounds of the timeout"));
    }

    @Test
    @DisplayName("a document that omits the variant of a provider with a cli variant is refused")
    void omittedVariant() {
        var document = """
                {"format_version":1,"revision":%d,"max_build_slots":2,"lsp_idle_timeout_seconds":900,
                 "providers":{"git":{"available":false}}}""".formatted(revision);

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "a provider without its variant makes the document unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "a write refuses a provider without its variant"),
                () -> assertEquals(file, read.file(), "the refusal names the document"));
    }

    @Test
    @DisplayName("a write of a pretty-printed document copies an unknown member with its value, compact, and replaces "
            + "providers alone (the expected bytes are the codec's wire form)")
    void keepsUnknownMember() {
        var document = """
                {
                  "format_version": 1,
                  "revision": %d,
                  "max_build_slots": 2,
                  "lsp_idle_timeout_seconds": 900,
                  "harnesses": {
                    "default": "%s"
                  }
                }
                """.formatted(revision, harness);
        var defaults = new ProviderDefaults(Map.of(Provider.SONAR,
                ProviderDefault.unavailable(null)));
        var expected = """
                {"format_version":1,"revision":%d,"max_build_slots":2,"lsp_idle_timeout_seconds":900,\
                "harnesses":{"default":"%s"},"providers":{"sonar":{"available":false}}}"""
                .formatted(revision + 1, harness);

        var bytes = MachineConfigurationCodec.write(file, bytes(document), defaults, revision + 1);
        var written = new String(bytes, UTF_8);

        assertAll(
                () -> assertArrayEquals(bytes(expected), bytes, "the written bytes are the compact document"),
                () -> assertEquals(revision + 1,
                        MachineConfigurationCodec.read(file, written.getBytes(UTF_8)).revision(),
                        "the write must carry the given revision"),
                () -> assertEquals(defaults,
                        MachineConfigurationCodec.read(file, written.getBytes(UTF_8)).providers(),
                        "the written defaults must be read back"));
    }

    /** @return a required document carrying the given raw member text after the required members */
    private String documentWithMember(String member) {
        return """
                {"format_version":1,"revision":%d,"max_build_slots":2,"lsp_idle_timeout_seconds":900,%s}"""
                .formatted(revision, member);
    }

    @Test
    @DisplayName("ecosystems holding general and one more round-trip through the codec")
    void ecosystemsRoundTrip() {
        var other = CoreGenerators.lowerCaseWords(2, 10).next();
        var created = MachineConfigurationCodec.createEcosystems(Set.of("general", other));

        var read = MachineConfigurationCodec.read(file, created);

        assertAll(
                () -> assertEquals(Set.of("general", other), read.ecosystems(),
                        "the created ecosystems are read back"),
                () -> assertEquals(1L, read.revision(), "the created document holds revision 1"),
                () -> assertTrue(new String(created, UTF_8).contains("\"ecosystems\":[\"general\",\"" + other + "\"]"),
                        "the created document writes general first"));
    }

    @Test
    @DisplayName("a written ecosystems member reads back and a file without the member reads general alone")
    void ecosystemsWriteAndAbsent() {
        var other = CoreGenerators.lowerCaseWords(2, 10).next();
        var document = documentWithMember("\"harnesses\":{\"default\":\"" + harness + "\"}");
        var absent = MachineConfigurationCodec.read(file, bytes(document));
        var written = MachineConfigurationCodec.writeEcosystems(file, bytes(document),
                Set.of("general", other), revision + 1);
        var read = MachineConfigurationCodec.read(file, written);

        assertAll(
                () -> assertEquals(Set.of("general"), absent.ecosystems(),
                        "a file without the member reads general alone"),
                () -> assertEquals(Set.of("general", other), read.ecosystems(),
                        "the written ecosystems read back"),
                () -> assertEquals(revision + 1, read.revision(), "the write carries the given revision"),
                () -> assertTrue(new String(written, UTF_8).contains("\"ecosystems\":[\"general\",\"" + other + "\"]"),
                        "the write stores the member with general present"));
    }

    @Test
    @DisplayName("an empty array or a write omitting general stores general, the same set as an absent member")
    void ecosystemsGeneralAlwaysStored() {
        var other = CoreGenerators.lowerCaseWords(2, 10).next();
        var document = documentWithMember("\"harnesses\":{\"default\":\"" + harness + "\"}");
        var emptyBytes = MachineConfigurationCodec.writeEcosystems(file, bytes(document), Set.of(), revision + 1);
        var omittedBytes = MachineConfigurationCodec.writeEcosystems(file, bytes(document), Set.of(other),
                revision + 1);
        var absent = MachineConfigurationCodec.read(file, bytes(document));
        var empty = MachineConfigurationCodec.read(file, emptyBytes);
        var omitted = MachineConfigurationCodec.read(file, omittedBytes);

        assertAll(
                () -> assertEquals(Set.of("general"), empty.ecosystems(),
                        "an empty write reads back as general alone"),
                () -> assertEquals(Set.of("general", other), omitted.ecosystems(),
                        "a write omitting general stores it"),
                () -> assertEquals(absent.ecosystems(), empty.ecosystems(),
                        "absent and empty read as the same set"),
                () -> assertTrue(new String(emptyBytes, UTF_8).contains("\"ecosystems\":[\"general\"]"),
                        "the empty write is stored as general"));
    }

    @Test
    @DisplayName("a file listing ecosystems without general reads general beside the listed ones")
    void ecosystemsMissingGeneralReadAddsIt() {
        var document = documentWithMember("\"ecosystems\":[\"java\"]");

        var read = MachineConfigurationCodec.read(file, bytes(document));

        assertEquals(Set.of("general", "java"), read.ecosystems(),
                "the value read back always holds general");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"ecosystems\":\"general\"", "\"ecosystems\":null",
            "\"ecosystems\":{\"java\":true}"})
    @DisplayName("a non-array ecosystems member is refused")
    void ecosystemsNonArrayRefused(String member) {
        var document = documentWithMember(member);

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "a non-array ecosystems member is unreadable"),
                () -> assertTrue(read.getMessage().contains("'ecosystems' must be an array"),
                        "the refusal names the array rule"),
                () -> assertTrue(written.getMessage().contains("'ecosystems' must be an array"),
                        "a write refuses the non-array member too"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"General\"", "\"x\"", "\"no_underscore\"", "7"})
    @DisplayName("an ecosystems entry that is no ecosystem id is refused")
    void ecosystemsEntryNotIdRefused(String entry) {
        var document = documentWithMember("\"ecosystems\":[\"general\"," + entry + "]");

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "an invalid ecosystem entry is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "a write refuses the invalid entry as unreadable"),
                () -> assertTrue(read.getMessage().contains("'ecosystems' entry is no ecosystem id"),
                        "the refusal names the entry grammar"),
                () -> assertTrue(written.getMessage().contains("'ecosystems' entry is no ecosystem id"),
                        "a write refuses the entry too"));
    }

    @Test
    @DisplayName("a duplicate ecosystems entry is refused naming the repeated id")
    void ecosystemsDuplicateRefused() {
        var document = documentWithMember("\"ecosystems\":[\"general\",\"java\",\"general\"]");

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "a duplicate ecosystem entry is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "a write refuses the duplicate as unreadable"),
                () -> assertTrue(read.getMessage().contains("'ecosystems' lists 'general' more than once"),
                        "the read refusal names the duplicate"),
                () -> assertTrue(written.getMessage().contains("'ecosystems' lists 'general' more than once"),
                        "the write refusal names the duplicate"));
    }

    @Test
    @DisplayName("an empty array on disk reads as general alone and another member's write stores general")
    void ecosystemsEmptyArrayOnDisk() {
        var document = bytes(documentWithMember("\"ecosystems\":[]"));

        var read = MachineConfigurationCodec.read(file, document);
        var written = MachineConfigurationCodec.write(file, document, ProviderDefaults.none(), revision + 1);

        assertAll(
                () -> assertEquals(Set.of("general"), read.ecosystems(), "the empty array reads as general alone"),
                () -> assertTrue(new String(written, UTF_8).contains("\"ecosystems\":[\"general\"]"),
                        "the other member's write stores general"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Java", "x", "no_underscore", ""})
    @DisplayName("a set in memory with an entry that is no ecosystem id is the caller's IllegalArgumentException")
    void ecosystemsInvalidSetIsAnIllegalArgument(String entry) {
        var document = bytes(document("2", "900"));
        var ecosystems = Set.of("general", entry);

        var written = assertThrows(IllegalArgumentException.class,
                () -> MachineConfigurationCodec.writeEcosystems(file, document, ecosystems, revision),
                "a write refuses the invalid set");
        var created = assertThrows(IllegalArgumentException.class,
                () -> MachineConfigurationCodec.createEcosystems(ecosystems), "a creation refuses the invalid set");

        assertAll(
                () -> assertTrue(written.getMessage().contains("'ecosystems' entry is no ecosystem id"),
                        "the write names the entry grammar"),
                () -> assertTrue(created.getMessage().contains("'ecosystems' entry is no ecosystem id"),
                        "the creation names the entry grammar"));
    }

    @Test
    @DisplayName("a set that holds one id twice, which a set by identity can, is refused naming the id")
    void ecosystemsRepeatedInTheSetIsAnIllegalArgument() {
        var id = CoreGenerators.lowerCaseWords(2, 10).next();
        var document = bytes(document("2", "900"));
        Set<String> ecosystems = Collections.newSetFromMap(new IdentityHashMap<>());
        ecosystems.add(id);
        ecosystems.add(new String(id.toCharArray()));

        var written = assertThrows(IllegalArgumentException.class,
                () -> MachineConfigurationCodec.writeEcosystems(file, document, ecosystems, revision),
                "a write refuses the repeated id");
        var created = assertThrows(IllegalArgumentException.class,
                () -> MachineConfigurationCodec.createEcosystems(ecosystems), "a creation refuses the repeated id");

        assertAll(
                () -> assertEquals("'ecosystems' lists '" + id + "' more than once", written.getMessage(),
                        "the write names the repeated id"),
                () -> assertEquals(written.getMessage(), created.getMessage(),
                        "the creation refuses it the same way"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"general\"", "null", "{\"java\":[true]}", "[\"general\",\"General\"]",
            "[\"general\",[\"java\"]]", "[\"java\",\"java\"]"})
    @DisplayName("an invalid member on disk is refused by read and by another write, and the ecosystems write repairs it")
    void ecosystemsWriteRepairsAnInvalidMember(String member) {
        var other = CoreGenerators.lowerCaseWords(2, 10).next();
        var invalid = "{\"format_version\":1,\"revision\":%d,\"ecosystems\":%s,\"max_build_slots\":2,"
                .formatted(revision, member) + "\"lsp_idle_timeout_seconds\":900,\"harnesses\":{\"default\":\""
                + harness + "\"}}";
        readRefused(invalid);
        writeRefused(invalid);

        var repaired = MachineConfigurationCodec.writeEcosystems(file, bytes(invalid), Set.of(other), revision + 1);
        var read = MachineConfigurationCodec.read(file, repaired);

        assertAll(
                () -> assertEquals(Set.of("general", other), read.ecosystems(), "the written set replaces the member"),
                () -> assertEquals(revision + 1, read.revision(), "the write carries the given revision"),
                () -> assertTrue(new String(repaired, UTF_8).contains("\"harnesses\":{\"default\":\"" + harness
                        + "\"}"), "the members after the invalid one are kept"));
    }

    // qualificaton is the misspelled member of the finding; the members of the control are those of $defs/settings
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"qualificaton", "Epic", "retention_days"})
    @DisplayName("a member of project_defaults the shared settings do not declare is refused by name, read and write")
    void undeclaredProjectDefaultIsRefused(String member) {
        var document = documentWithMember("\"project_defaults\":{\"epic\":{},\"" + member + "\":{}}");

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, read.outcome(),
                        "the read refuses the document as unreadable"),
                () -> assertTrue(read.getMessage().contains(SharedSettings.refusalOf(member).orElseThrow()),
                        "the read names the undeclared member"),
                () -> assertTrue(written.getMessage().contains("undeclared member '" + member + "'"),
                        "the write names the undeclared member"));
    }

    @Test
    @DisplayName("project_defaults that are no object are refused on read and on write")
    void projectDefaultsOfAnotherTypeAreRefused() {
        var document = documentWithMember("\"project_defaults\":[]");

        var read = readRefused(document);
        var written = writeRefused(document);

        assertAll(
                () -> assertTrue(read.getMessage().contains("'project_defaults' must be an object"),
                        "the read names the member of the wrong type"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, written.outcome(),
                        "the write refuses the document as unreadable"));
    }

    @Test
    @DisplayName("project_defaults with every declared member are read and written back unchanged (a control)")
    void declaredProjectDefaultsAreCopied() {
        var defaults = "\"project_defaults\":{\"commit_identity\":{\"name\":\"a\",\"email\":\"a@example.org\"},"
                + "\"epic\":{\"auto_start\":false},\"qualification\":{\"agreement_level\":90},"
                + "\"commit_trailer\":{\"name\":\"b\",\"email\":\"b@example.org\"},"
                + "\"envelope_budget_tokens\":300000,\"derivation_resolvers\":{\"x\":{\"enabled\":true}},"
                + "\"retention\":{\"task_records_days\":30}}";
        var document = bytes(documentWithMember(defaults));

        var read = MachineConfigurationCodec.read(file, document);
        var written = new String(MachineConfigurationCodec.write(file, document, ProviderDefaults.none(),
                revision + 1), UTF_8);

        assertAll(
                () -> assertEquals(revision, read.revision(), "the document is read"),
                () -> assertTrue(written.contains(defaults), "the write copies the member unchanged"),
                () -> assertTrue(SharedSettings.members().stream()
                                .allMatch(member -> defaults.contains("\"" + member + "\":")),
                        "the control holds every declared member"));
    }

    @Test
    @DisplayName("the ecosystems write repairs its own member only: another invalid member is still a StoreRefusal")
    void ecosystemsWriteRefusesAnotherInvalidMember() {
        var document = bytes(document("0", "900"));
        var ecosystems = Set.of("general");

        var refusal = assertThrows(StoreRefusal.class,
                () -> MachineConfigurationCodec.writeEcosystems(file, document, ecosystems, revision),
                "an invalid other member is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the file is refused as unreadable");
    }
}
