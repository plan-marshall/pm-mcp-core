/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.catalogue.ServerTemplate.EnvValue;
import de.planmarshall.core.catalogue.TemplateVerdict.Verdict;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.RecordingLockManager;
import de.planmarshall.core.text.CredentialShapes;

/**
 * The fixed environment values of a server template (PM-WATCH-TOOL-34). The names and the bounds are the contract:
 * Domain Extensions § The Environment of the Server lists them, and a list of this test is written from there.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The fixed environment values of a server template")
class ServerTemplateEnvironmentValuesTest {

    private static final String TEMPLATE_ID = ServerTemplateLevels.TEMPLATE_ID;

    @TempDir
    Path base;

    private static String word() {
        return Generators.letterStrings(8, 16).next().toLowerCase(Locale.ROOT);
    }

    private static String entry(String name, String value) {
        return "{\"name\":\"" + name + "\",\"value\":\"" + value + "\"}";
    }

    private static String member(String... entries) {
        return "\"env_values\":[" + String.join(",", entries) + "]";
    }

    /** Asserts that the machine record is refused at the entry, the release record holds and the value is nowhere. */
    private static void assertRefused(Catalogue catalogue, int index, String value) {
        var findings = catalogue.refused();
        assertAll("The refused record",
                () -> assertEquals(List.of(Code.CATALOGUE_RECORD_INVALID),
                        findings.stream().map(CatalogueFinding::code).toList(), "the record is invalid, once"),
                () -> assertTrue(String.valueOf(findings.getFirst().pointer()).endsWith("/env_values/" + index),
                        "the pointer names the entry"),
                () -> assertTrue(findings.getFirst().reason().contains("entry " + index),
                        "the reason names the entry"),
                () -> assertFalse(findings.toString().contains(value), "the finding does not contain the value"),
                () -> assertEquals(ServerTemplateLevels.RELEASE_VERSION, ServerTemplateLevels.version(catalogue),
                        "the record of the level below stays in force"));
        for (var level : TestLogLevel.values()) {
            LogAsserts.assertNoLogMessagePresent(level, value);
        }
    }

    static Stream<String> refusedNames() {
        return Stream.of("PATH", "HOME", "USER", "LOGNAME", "LANG", "LC_ALL", "LC_CTYPE", "TMPDIR", "HTTPS_PROXY",
                "HTTP_PROXY", "NO_PROXY", "https_proxy", "PM_MCP_JOB_ID", "PM_MCP_JOB_TOKEN", "GH_TOKEN",
                "SAMPLE_API_KEY", "sample_password", "LD_PRELOAD", "DYLD_INSERT_LIBRARIES", "PYTHONPATH", "NODE_OPTIONS",
                "node_options", "NODE_PATH", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH",
                "RUBYOPT", "RUBYLIB", "GEM_HOME", "GEM_PATH", "PERL5OPT", "PERL5LIB", "PERLLIB", "BASH_ENV", "ZDOTDIR",
                "1BAD", "BAD-NAME", "", "A".repeat(129));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedNames")
    @DisplayName("a name of the runtime, a credential, a code loader and a name outside the grammar are refused")
    void refusesTheName(String name) throws Exception {
        var value = word();

        // env is empty, so that no name is refused only because it stands there as well
        var catalogue = ServerTemplateLevels.patched(base,
                "\"env\":[]," + member(entry("SAMPLE_MODE", word()), entry(name, value)), Set.of());

        assertRefused(catalogue, 1, value);
    }

    @Test
    @DisplayName("a repeated name and a name that stands in env are refused at the later entry")
    void refusesANameThatStandsTwice() throws Exception {
        var value = word();
        // FIXED stands in env too and is no variable of the runtime, so only the comparison with env refuses it
        var env = "\"env\":[\"PATH\",\"FIXED\"],";

        var repeated = ServerTemplateLevels.patched(Files.createDirectories(base.resolve("repeated")),
                member(entry("FIXED", word()), entry("FIXED", value)), Set.of());
        var allowlisted = ServerTemplateLevels.patched(Files.createDirectories(base.resolve("allowlisted")),
                env + member(entry("FIXED", value)), Set.of());

        assertRefused(repeated, 1, value);
        assertRefused(allowlisted, 0, value);
    }

    static Stream<Arguments> refusedValues() {
        var provider = CredentialShapes.PROVIDER_PREFIXES.getFirst();
        var token = provider.prefix() + "A".repeat(provider.length());
        return Stream.of(
                Arguments.of("a provider token", token, token),
                Arguments.of("a token within a text", "x=" + token + ";", token),
                Arguments.of("the header of a private key", "-----BEGIN PRIVATE KEY-----", "PRIVATE KEY"),
                Arguments.of("a value over the bound", "v".repeat(1025), "vvvv"),
                Arguments.of("a line feed", "first\\nsecond", "second"),
                Arguments.of("a trailing line feed", "trailing\\n", "trailing"),
                Arguments.of("a zero byte", "first\\u0000second", "second"),
                Arguments.of("a delete character", "first\\u007fsecond", "second"),
                Arguments.of("a C1 control character", "first\\u009bsecond", "second"),
                Arguments.of("an unpaired surrogate", "first\\ud800second", "second"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedValues")
    @DisplayName("a value with a token, over the bound, with a control character or half a pair is refused unnamed")
    void refusesTheValue(String label, String value, String visible) throws Exception {
        var catalogue = ServerTemplateLevels.patched(base, member(entry("SAMPLE_MODE", value)), Set.of());

        assertRefused(catalogue, 0, visible);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"SAMPLE_MODE\"", "{\"name\":\"SAMPLE_MODE\"}", "{\"value\":\"fixed-text\"}",
            "{\"name\":7,\"value\":\"fixed-text\"}", "{\"name\":\"SAMPLE_MODE\",\"value\":7}",
            "{\"name\":\"SAMPLE_MODE\",\"value\":\"fixed-text\",\"extra\":1}"})
    @DisplayName("an entry that is no object of exactly a name and a value is refused")
    void refusesTheShapeOfAnEntry(String entry) throws Exception {
        assertRefused(ServerTemplateLevels.patched(base, member(entry), Set.of()), 0, "fixed-text");
    }

    @Test
    @DisplayName("env_values that is no list or holds more than 128 entries is refused at the member")
    void refusesTheListItself() {
        var tooMany = Stream.iterate(0, index -> index + 1).limit(129).map(index -> entry("SAMPLE_" + index, "x"))
                .toList();

        assertAll("The list of fixed values",
                () -> assertEquals("/env_values", violation("{}"), "an object is no list of entries"),
                () -> assertEquals("/env_values", violation("[" + String.join(",", tooMany) + "]"),
                        "129 entries are over the bound"),
                () -> assertEquals("", violation("[" + String.join(",", tooMany.subList(0, 128)) + "]"),
                        "128 entries are within the bound"));
    }

    /** @return the pointer of the first violation, or the empty string for a valid record */
    private static String violation(String envValues) {
        return ServerTemplateCatalogue.validate(ServerTemplateLevels.completeRecord(envValues, "null"), Set.of())
                .map(CatalogueValidator.Violation::pointer).orElse("");
    }

    static Stream<EnvValue> harmlessEntries() {
        return Stream.of(new EnvValue("NODE_ENV", "production"), new EnvValue("JAVA_HOME", "/opt/jdk"),
                new EnvValue("SAMPLE_OFFLINE", ""), new EnvValue("SAMPLE_TEXT", "\u00e4".repeat(1024)),
                new EnvValue("SAMPLE_PAIR", "\uD83D\uDE00"),
                new EnvValue("SAMPLE_HINT", CredentialShapes.DOCUMENTED_EXAMPLES.iterator().next()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("harmlessEntries")
    @DisplayName("matched control: a harmless entry is valid and read back, a documented example included")
    void acceptsAHarmlessEntry(EnvValue fixed) throws Exception {
        var catalogue = ServerTemplateLevels.patched(base, member(entry(fixed.name(), fixed.value())), Set.of());

        assertAll("The record with a harmless entry",
                () -> assertEquals(List.of(), catalogue.refused(), "the record is not refused"),
                () -> assertEquals(ServerTemplateLevels.MACHINE_VERSION, ServerTemplateLevels.version(catalogue),
                        "the machine record is in force"),
                () -> assertEquals(List.of(fixed), ServerTemplateCatalogue.find(catalogue, TEMPLATE_ID).orElseThrow()
                        .envValues(), "the fixed value is read back"));
    }

    @Test
    @DisplayName("matched control: an empty list of fixed values is valid")
    void acceptsAnEmptyList() throws Exception {
        var catalogue = ServerTemplateLevels.patched(base, member(), Set.of());

        assertAll("The record with an empty list",
                () -> assertEquals(List.of(), catalogue.refused(), "the record is not refused"),
                () -> assertEquals(List.of(), ServerTemplateCatalogue.find(catalogue, TEMPLATE_ID).orElseThrow()
                        .envValues(), "the template fixes no value"));
    }

    @Test
    @DisplayName("a changed fixed value changes the pin, and an item of the first value is update_available")
    void aChangedValueIsAnUpdate() {
        var value = word();
        var first = ServerTemplateLevels.release(base, ServerTemplateLevels.completeRecord(
                "[" + entry("SAMPLE_MODE", value) + "]", "null"), Set.of());
        var second = ServerTemplateLevels.release(base, ServerTemplateLevels.completeRecord(
                "[" + entry("SAMPLE_MODE", value + "x") + "]", "null"), Set.of());
        var recorded = ServerTemplateCatalogue.pin(first.records().getFirst());
        var reference = TemplateRef.parse(TEMPLATE_ID + "@" + ServerTemplateLevels.RELEASE_VERSION);

        assertAll("The pin of a record with a fixed value",
                () -> assertNotEquals(recorded, ServerTemplateCatalogue.pin(second.records().getFirst()),
                        "another value has another digest"),
                () -> assertEquals(Verdict.CURRENT, TemplateVerdict.evaluate(reference, recorded, first).verdict(),
                        "the item of the first value is current"),
                () -> assertEquals(Verdict.UPDATE_AVAILABLE,
                        TemplateVerdict.evaluate(reference, recorded, second).verdict(),
                        "the item of the first value has an update"));
    }

    @Nested
    @DisplayName("Against the redaction registry")
    class Redaction {

        @Test
        @DisplayName("a value equal to a registered value and one that contains it are refused without being named")
        void refusesARegisteredValue() throws Exception {
            var registered = word();

            var equal = ServerTemplateLevels.patched(Files.createDirectories(base.resolve("equal")),
                    member(entry("SAMPLE_MODE", registered)), Set.of(registered));
            var containing = ServerTemplateLevels.patched(Files.createDirectories(base.resolve("containing")),
                    member(entry("SAMPLE_MODE", "a-" + registered + "-b")), List.of("", registered));

            assertRefused(equal, 0, registered);
            assertRefused(containing, 0, registered);
        }

        @Test
        @DisplayName("matched control: the record loads without that registered value, and an empty one refuses nothing")
        void acceptsAnUnregisteredValue() throws Exception {
            var member = member(entry("SAMPLE_MODE", word()));

            var without = ServerTemplateLevels.patched(Files.createDirectories(base.resolve("without")), member,
                    Set.of());
            var withEmpty = ServerTemplateLevels.patched(Files.createDirectories(base.resolve("empty")), member,
                    Set.of(""));

            assertAll("The record with an unregistered value",
                    () -> assertEquals(List.of(), without.refused(), "no registered value refuses nothing"),
                    () -> assertEquals(List.of(), withEmpty.refused(), "an empty registered value refuses nothing"));
        }

        @Test
        @DisplayName("an operator's change that brings a registered value is refused and writes nothing")
        void refusesAnOperatorsChange() throws Exception {
            var registered = word();
            var key = KeyGenerator.getInstance("HmacSHA256").generateKey();
            var set = Map.of("env_values", ServerTemplateLevels.json("[" + entry("SAMPLE_MODE", registered) + "]"));
            var file = base.resolve("catalogues/server-templates.json");

            var refused = assertInstanceOf(CatalogueChange.Refused.class, CatalogueChange.apply(
                    change(set, Set.of(registered), key)), "the change is refused");
            var writtenByTheRefused = Files.exists(file);
            var control = CatalogueChange.apply(change(set, Set.of(), key));

            assertAll("The operator's change",
                    () -> assertEquals(List.of(Code.CATALOGUE_RECORD_INVALID),
                            refused.findings().stream().map(CatalogueFinding::code).toList(),
                            "the loader's finding is named"),
                    () -> assertFalse(refused.toString().contains(registered),
                            "the refusal does not contain the value"),
                    () -> assertFalse(writtenByTheRefused, "nothing is written by a refused change"),
                    () -> assertInstanceOf(CatalogueChange.Applied.class, control,
                            "the change without that value is applied"));
        }

        private CatalogueChange.Request change(Map<String, JsonNode> set,
                Set<String> redactionValues, SecretKey key) {
            return CatalogueChange.Request.builder()
                    .catalogue(CatalogueRequest.builder().base(base)
                            .descriptor(ServerTemplateCatalogue.descriptor(redactionValues))
                            .releaseRecords(List.of(ServerTemplateLevels.completeRecord("[]", "null"))).retired(Set.of())
                            .integrityKey(key).locks(new RecordingLockManager()).audit(CatalogueAudit.NONE).build())
                    .level(CatalogueLevel.MACHINE).key(TEMPLATE_ID).set(set)
                    .confirmed(set.keySet()).clock(Clock.systemUTC()).build();
        }
    }
}
