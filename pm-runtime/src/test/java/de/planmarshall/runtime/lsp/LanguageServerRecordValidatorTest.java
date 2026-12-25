/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.lsp;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.runtime.lsp.LanguageServerRecordRefusal.Outcome;

/**
 * {@link LanguageServerRecordValidator} keeps parity with the closed language-server record schema and refuses every
 * rule violation with its code and pointer (Domain Extensions § Catalogues as Data, Language Servers).
 */
@EnableGeneratorController
@DisplayName("Language-server record validation")
class LanguageServerRecordValidatorTest {

    private static final String SCHEMA = "de/planmarshall/runtime/lsp/language-server-v1.schema.json";
    private static final String FIXTURE = "language-server.json";

    private static String fixture() {
        return SchemaResource.text("lsp/" + FIXTURE);
    }

    private static LanguageServerRecord validate(String document) {
        return LanguageServerRecordValidator.validate(document.getBytes(UTF_8), FIXTURE);
    }

    private static String mutated(String from, String to) {
        var text = fixture();
        assertTrue(text.contains(from), "The fixture carries the mutated text");
        return text.replace(from, to);
    }

    private static LanguageServerRecordRefusal refused(String document) {
        return assertThrows(LanguageServerRecordRefusal.class, () -> validate(document),
                "The record is refused as a whole");
    }

    private static void assertRefused(LanguageServerRecordRefusal refusal, String key, Outcome outcome) {
        assertAll(
                () -> assertEquals(outcome, refusal.outcome(), "The refusal carries the expected outcome"),
                () -> assertTrue(refusal.getMessage().contains(FIXTURE), "The refusal names the file"),
                () -> assertTrue(refusal.getMessage().contains(key), "The refusal names the key"),
                () -> assertTrue(refusal.pointer().contains("/" + key), "The refusal points at the key"));
    }

    @Nested
    @DisplayName("accepted shapes")
    class Accepted {

        @Test
        @DisplayName("the clean fixture validates into its members")
        void cleanFixtureValidates() {
            var languageServer = validate(fixture());

            assertAll(
                    () -> assertEquals("java", languageServer.languageId(), "The language id is the record's"),
                    () -> assertEquals("jdtls", languageServer.executable(), "The executable is the record's"),
                    () -> assertEquals(List.of("-data", "/tmp/jdtls-workspace"), languageServer.args(),
                            "The argument vector is carried"),
                    () -> assertEquals("Install Eclipse JDT LS and put jdtls on your login PATH.",
                            languageServer.installHint(), "The install hint is carried"),
                    () -> assertEquals(List.of("**/*.java"), languageServer.fileGlobs(),
                            "The file globs are carried"),
                    () -> assertTrue(languageServer.enabled(), "The switch is carried"));
        }

        @Test
        @DisplayName("an absent enabled switch defaults to true")
        void absentEnabledDefaultsToTrue() {
            var languageServer = validate(mutated(",\n  \"enabled\": true", ""));

            assertTrue(languageServer.enabled(), "The reserved switch defaults to true when absent");
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an unknown member is refused with its name")
        void unknownMemberRefused() {
            assertRefused(refused(mutated("\"enabled\": true", "\"extra\": true, \"enabled\": true")), "extra",
                    Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        static Stream<String> requiredMembers() {
            return LanguageServerRecordValidator.REQUIRED.stream().sorted();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("requiredMembers")
        @DisplayName("a missing required member is refused")
        void missingRequiredMemberRefused(String member) {
            var document = fixture().lines()
                    .filter(line -> !line.strip().startsWith("\"" + member + "\":"))
                    .collect(Collectors.joining("\n"));

            assertRefused(refused(document), member, Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("a language id outside the grammar is refused")
        void malformedLanguageIdRefused() {
            assertRefused(refused(mutated("\"language_id\": \"java\"", "\"language_id\": \"Java!\"")),
                    "language_id", Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("an executable carrying a path separator is refused")
        void executablePathRefused() {
            assertRefused(refused(mutated("\"executable\": \"jdtls\"", "\"executable\": \"../jdtls\"")),
                    "executable", Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("a non-array argument vector is refused")
        void nonArrayArgsRefused() {
            assertRefused(refused(mutated("\"args\": [\"-data\", \"/tmp/jdtls-workspace\"]", "\"args\": \"-data\"")),
                    "args", Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty argument is refused")
        void emptyArgumentRefused() {
            assertRefused(refused(mutated("\"args\": [\"-data\", \"/tmp/jdtls-workspace\"]", "\"args\": [\"\"]")),
                    "args", Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty install hint is refused")
        void emptyInstallHintRefused() {
            assertRefused(refused(mutated("Install Eclipse JDT LS and put jdtls on your login PATH.", "")),
                    "install_hint", Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("an install hint carrying a control or escape character is refused")
        void controlCharacterInInstallHintRefused() {
            var escape = "\\" + "u001b[31m";
            var withEscape = mutated("Install Eclipse JDT LS and put jdtls on your login PATH.",
                    "Install jdtls " + escape);
            var withNewline = mutated("Install Eclipse JDT LS and put jdtls on your login PATH.",
                    "Install jdtls\\nnext line");

            assertAll(
                    () -> assertRefused(refused(withEscape), "install_hint",
                            Outcome.LANGUAGE_SERVER_RECORD_INVALID),
                    () -> assertRefused(refused(withNewline), "install_hint",
                            Outcome.LANGUAGE_SERVER_RECORD_INVALID));
        }

        @Test
        @DisplayName("a whitespace install hint is accepted as nonempty")
        void whitespaceInstallHintAccepted() {
            var languageServer = validate(mutated("Install Eclipse JDT LS and put jdtls on your login PATH.",
                    "   "));

            assertEquals("   ", languageServer.installHint(), "The whitespace hint is carried");
        }

        @Test
        @DisplayName("a duplicate file glob is refused")
        void duplicateFileGlobRefused() {
            assertRefused(refused(mutated("[\"**/*.java\"]", "[\"**/*.java\", \"**/*.java\"]")), "file_globs",
                    Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("a non-boolean enabled switch is refused")
        void nonBooleanEnabledRefused() {
            assertRefused(refused(mutated("\"enabled\": true", "\"enabled\": \"yes\"")), "enabled",
                    Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("a non-array file_globs member is refused")
        void nonArrayFileGlobsRefused() {
            assertRefused(refused(mutated("[\"**/*.java\"]", "\"**/*.java\"")), "file_globs",
                    Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("an argument vector longer than the bound is refused")
        void oversizedArgsRefused() {
            var prefix = Generators.letterStrings(4, 12).next();
            var values = new ArrayList<String>();
            for (var index = 0; index <= LanguageServerRecordValidator.MAX_ARGS; index++) {
                values.add(prefix + index);
            }
            var rendered = values.stream().map(value -> "\"" + value + "\"")
                    .collect(Collectors.joining(", "));
            assertRefused(refused(mutated("\"args\": [\"-data\", \"/tmp/jdtls-workspace\"]",
                    "\"args\": [" + rendered + "]")), "args", Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("an install hint longer than the bound is refused")
        void oversizedInstallHintRefused() {
            var filler = Generators.letterStrings(1, 1).next();
            assertRefused(refused(mutated("Install Eclipse JDT LS and put jdtls on your login PATH.",
                    filler.repeat(LanguageServerRecordValidator.MAX_INSTALL_HINT + 1))), "install_hint",
                    Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("a file_globs list longer than the bound is refused")
        void oversizedFileGlobsRefused() {
            var prefix = Generators.letterStrings(4, 12).next();
            var values = new ArrayList<String>();
            for (var index = 0; index <= LanguageServerRecordValidator.MAX_FILE_GLOBS; index++) {
                values.add("\"" + prefix + index + "\"");
            }
            assertRefused(refused(mutated("[\"**/*.java\"]",
                    "[" + String.join(", ", values) + "]")), "file_globs",
                    Outcome.LANGUAGE_SERVER_RECORD_INVALID);
        }

        @Test
        @DisplayName("a duplicate language id in the catalogue is refused")
        void duplicateCatalogueLanguageIdRefused() {
            var fixtureRecord = fixture();
            var catalogue = "{\"format_version\": 1, \"records\": [" + fixtureRecord + "," + fixtureRecord + "]}";
            var bytes = catalogue.getBytes(UTF_8);
            var refusal = assertThrows(LanguageServerRecordRefusal.class,
                    () -> LanguageServerRecords.parse(bytes, "language-servers.json"),
                    "The duplicate language id is refused");
            assertAll("The duplicate id refusal names the file and the index",
                    () -> assertEquals(Outcome.LANGUAGE_SERVER_RECORD_INVALID, refusal.outcome(),
                            "The duplicate id is invalid"),
                    () -> assertTrue(refusal.getMessage().contains("language-servers.json"),
                            "The refusal names the catalogue"),
                    () -> assertTrue(refusal.getMessage().contains("/records/1"),
                            "The refusal points at the second record"));
        }

        @Test
        @DisplayName("an unparsable document is refused as unreadable")
        void unparsableDocumentRefused() {
            assertEquals(Outcome.LANGUAGE_SERVER_RECORD_UNREADABLE, refused("{\"language_id\":").outcome(),
                    "The document is not readable as JSON");
        }

        @Test
        @DisplayName("a record whose root is not a JSON object is refused")
        void nonObjectRecordRefused() {
            assertEquals(Outcome.LANGUAGE_SERVER_RECORD_INVALID, refused("[]").outcome(),
                    "A non-object record root is invalid");
        }

        @Test
        @DisplayName("a catalogue whose root is not a JSON object is refused")
        void nonObjectCatalogueRefused() {
            var document = "[]".getBytes(UTF_8);
            var refusal = assertThrows(LanguageServerRecordRefusal.class,
                    () -> LanguageServerRecords.parse(document, "language-servers.json"),
                    "The array catalogue is refused");

            assertAll(
                    () -> assertEquals(Outcome.LANGUAGE_SERVER_RECORD_INVALID, refusal.outcome(),
                            "A non-object catalogue is invalid"),
                    () -> assertEquals("", refusal.pointer(), "The refusal points at the root"));
        }

        @Test
        @DisplayName("a catalogue with an unknown member is refused with its name")
        void unknownCatalogueMemberRefused() {
            var document = "{\"format_version\": 1, \"records\": [], \"extra\": true}".getBytes(UTF_8);
            var refusal = assertThrows(LanguageServerRecordRefusal.class,
                    () -> LanguageServerRecords.parse(document, "language-servers.json"),
                    "The extra catalogue member is refused");

            assertAll(
                    () -> assertEquals(Outcome.LANGUAGE_SERVER_RECORD_INVALID, refusal.outcome(),
                            "The unknown member is invalid"),
                    () -> assertEquals("/extra", refusal.pointer(), "The refusal points at the member"));
        }

        @Test
        @DisplayName("a catalogue of another format version is refused")
        void otherCatalogueVersionRefused() {
            var document = "{\"format_version\": 2, \"records\": []}".getBytes(UTF_8);
            var refusal = assertThrows(LanguageServerRecordRefusal.class,
                    () -> LanguageServerRecords.parse(document, "language-servers.json"),
                    "The unsupported catalogue version is refused");

            assertAll(
                    () -> assertEquals(Outcome.LANGUAGE_SERVER_RECORD_INVALID, refusal.outcome(),
                            "The other format version is invalid"),
                    () -> assertEquals("/format_version", refusal.pointer(), "The refusal points at the version"));
        }

        @Test
        @DisplayName("a catalogue whose records member is not an array is refused")
        void nonArrayCatalogueRecordsRefused() {
            var document = "{\"format_version\": 1, \"records\": {}}".getBytes(UTF_8);
            var refusal = assertThrows(LanguageServerRecordRefusal.class,
                    () -> LanguageServerRecords.parse(document, "language-servers.json"),
                    "The non-array records member is refused");

            assertAll(
                    () -> assertEquals(Outcome.LANGUAGE_SERVER_RECORD_INVALID, refusal.outcome(),
                            "The non-array records member is invalid"),
                    () -> assertEquals("/records", refusal.pointer(), "The refusal points at the records member"));
        }

        @Test
        @DisplayName("a null parent pointer starts at the root and escapes the member")
        void nullParentPointerStartsAtRoot() {
            assertEquals("/a~1b~0c", LanguageServerRecordRefusal.pointer(null, "a/b~c"),
                    "The null parent pointer starts at the root");
        }
    }

    @Nested
    @DisplayName("schema parity and the shipped catalogue")
    class SchemaParity {

        @Test
        @DisplayName("the schema file is a closed JSON schema file of the module")
        void schemaFileIsClosed() {
            var schema = SchemaResource.load(SCHEMA);

            assertAll(
                    () -> assertEquals("object", schema.get("type"), "The schema describes a JSON object"),
                    () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                            "The schema closes its members"));
        }

        @Test
        @DisplayName("the members, required set and grammars are the schema's")
        void membersAndGrammarsAreTheSchemas() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));

            assertAll(
                    () -> assertEquals(LanguageServerRecordValidator.MEMBERS, properties.keySet(),
                            "The members are the schema's properties"),
                    () -> assertEquals(Set.copyOf(LanguageServerRecordValidator.REQUIRED),
                            Set.copyOf(SchemaResource.array(schema.get("required")).stream().map(String::valueOf)
                                    .toList()), "The required members are the schema's"),
                    () -> assertEquals(LanguageServerRecordValidator.LANGUAGE_ID_PATTERN,
                            SchemaResource.object(properties.get("language_id")).get("pattern"),
                            "The language id grammar is the schema's"),
                    () -> assertEquals(LanguageServerRecordValidator.EXECUTABLE_PATTERN,
                            SchemaResource.object(properties.get("executable")).get("pattern"),
                            "The executable grammar is the schema's"),
                    () -> assertEquals(1, SchemaResource.object(properties.get("install_hint")).get("minLength"),
                            "The install hint is nonempty in the schema"),
                    () -> assertEquals(LanguageServerRecordValidator.INSTALL_HINT_PATTERN,
                            SchemaResource.object(properties.get("install_hint")).get("pattern"),
                            "The install hint grammar is the schema's"));
        }

        @Test
        @DisplayName("the schema pattern refuses control and format characters as the validator does")
        void schemaRefusesControlAndFormatCharacters() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));
            var pattern = Pattern.compile(String.valueOf(
                    SchemaResource.object(properties.get("install_hint")).get("pattern")));
            var escape = "Install jdtls " + "\\".substring(0, 0) + "\u001b[31m";
            var format = "Install jdtls \u200bnext";

            assertAll(
                    () -> assertFalse(pattern.matcher("Install jdtls\nnext line").matches(),
                            "The schema pattern refuses a newline in the hint"),
                    () -> assertFalse(pattern.matcher(escape).matches(),
                            "The schema pattern refuses an escape character"),
                    () -> assertFalse(pattern.matcher(format).matches(),
                            "The schema pattern refuses a format character"),
                    () -> assertTrue(pattern.matcher("   ").matches(),
                            "The schema pattern accepts spaces in the hint"));
        }

        @Test
        @DisplayName("the shipped catalogue holds java, javascript and python")
        void shippedCatalogueHoldsTheThreeLanguages() {
            var records = LanguageServerRecords.compiled();

            assertAll(
                    () -> assertEquals(Set.of("java", "javascript", "python"), records.ids(),
                            "The shipped records cover the three languages"),
                    () -> assertTrue(records.find("java").isPresent(), "The Java record is shipped"),
                    () -> assertFalse(records.find("cobol").isPresent(), "An unknown language id is absent"));
        }

        @Test
        @DisplayName("a disabled record is omitted by ids, records and find, catching a removed enabled filter")
        void disabledRecordIsOmittedFromAccessors() {
            var disabled = fixture()
                    .replace("\"language_id\": \"java\"", "\"language_id\": \"cobol\"")
                    .replace("\"enabled\": true", "\"enabled\": false");
            var catalogue = "{\"format_version\": 1, \"records\": [" + fixture() + "," + disabled + "]}";

            var records = LanguageServerRecords.parse(catalogue.getBytes(UTF_8), "language-servers.json");

            assertAll(
                    () -> assertEquals(Set.of("java"), records.ids(),
                            "The ids omit the disabled record"),
                    () -> assertEquals(List.of("java"),
                            records.records().stream().map(LanguageServerRecord::languageId).toList(),
                            "The records omit the disabled record"),
                    () -> assertFalse(records.find("cobol").isPresent(),
                            "The disabled record is not found by id"));
        }

        @Test
        @DisplayName("the schema is a file of the module's own resources")
        void schemaIsTheModulesOwnFile() {
            var resource = LanguageServerRecordValidatorTest.class.getClassLoader().getResource(SCHEMA);

            assertTrue(resource != null && "file".equals(resource.getProtocol()),
                    "The schema file resolves from the module's resources");
        }
    }

    @Test
    @DisplayName("an empty document is refused at the same member on every run")
    void firstAbsentRequiredMemberIsTheSameOnEveryRun() {
        assertEquals("/language_id", refused("{}").pointer(), "the first absent member in order is named");
    }
}
