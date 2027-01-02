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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.catalogue.TemplateVerdict.Verdict;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;

/**
 * The kit item verdict against the effective server-template catalogue (Domain Extensions § Local MCP Server
 * Templates): {@code current}, {@code update_available} for another version or another pin, {@code template_unknown}
 * and the separate {@code catalogue_unreadable} result of a loader refusal, with the empty catalogue, the machine
 * switch-off, two items on one template id and a reference that sorts either way.
 */
@EnableGeneratorController
@SuppressWarnings({"java:S6213", "java:S1130"})
// the specification calls every catalogue entry a record
@DisplayName("Template verdict")
class TemplateVerdictTest {

    private static final String FIXTURES = "src/test/resources/de/planmarshall/core/catalogue/server-templates/";
    private static final String TEMPLATE_ID = "sample-server";
    private static final String RECORDED_PIN = "f".repeat(64);

    @Test
    @DisplayName("a reference at the effective version and recorded pin is current")
    void currentWhenVersionAndPinMatch(@TempDir Path base) throws Exception {
        var catalogue = load(base, "valid-package.json");
        var pin = ServerTemplateCatalogue.pin(catalogue.record(TEMPLATE_ID).orElseThrow());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), pin, catalogue);

        assertAll("The current verdict",
                () -> assertEquals(TEMPLATE_ID, verdict.templateId(), "the verdict keeps the template_id"),
                () -> assertEquals("1.0.0", verdict.version(), "the verdict carries the effective version"),
                () -> assertEquals(pin, verdict.pin(), "the verdict carries the effective pin"),
                () -> assertEquals(Verdict.CURRENT, verdict.verdict(), "the verdict is current"),
                () -> assertEquals("current", verdict.verdict().wireName(), "the verdict wire name is current"));
    }

    @Test
    @DisplayName("a reference at a higher or lower version is update_available and carries the effective record")
    void updateAvailableForHigherOrLowerVersion(@TempDir Path base) throws Exception {
        var catalogue = load(base, "valid-package.json");
        var pin = ServerTemplateCatalogue.pin(catalogue.record(TEMPLATE_ID).orElseThrow());

        var lower = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@0.9.0"), pin, catalogue);
        var higher = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@9.9.9"), pin, catalogue);

        assertAll("The version difference is not ordered",
                () -> assertEquals(Verdict.UPDATE_AVAILABLE, lower.verdict(), "the lower version is an update"),
                () -> assertEquals("1.0.0", lower.version(), "the lower reference carries effective version"),
                () -> assertEquals(pin, lower.pin(), "the lower reference carries the effective pin"),
                () -> assertEquals(Verdict.UPDATE_AVAILABLE, higher.verdict(), "the higher version is an update"),
                () -> assertEquals("1.0.0", higher.version(), "the higher reference carries effective version"),
                () -> assertEquals(pin, higher.pin(), "the higher reference carries the effective pin"));
    }

    @Test
    @DisplayName("a reference at the effective version with another pin is update_available")
    void updateAvailableWhenPinDiffers(@TempDir Path base) throws Exception {
        var catalogue = load(base, "valid-package.json");
        var effectivePin = ServerTemplateCatalogue.pin(catalogue.record(TEMPLATE_ID).orElseThrow());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), RECORDED_PIN, catalogue);

        assertAll("The pin difference is an update",
                () -> assertEquals(Verdict.UPDATE_AVAILABLE, verdict.verdict(), "the different pin is an update"),
                () -> assertEquals("1.0.0", verdict.version(), "the verdict carries the effective version"),
                () -> assertEquals(effectivePin, verdict.pin(), "the verdict carries the effective pin"));
    }

    @Test
    @DisplayName("an empty catalogue reports template_unknown for the reference")
    void emptyCatalogueReportsTemplateUnknown(@TempDir Path base) {
        var catalogue = ServerTemplateCatalogue.load(base, null, null, null, Set.of());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse("missing-server@1.0.0"), RECORDED_PIN, catalogue);

        assertAll("The empty catalogue verdict",
                () -> assertEquals(Verdict.TEMPLATE_UNKNOWN, verdict.verdict(), "the verdict is template_unknown"),
                () -> assertEquals("missing-server", verdict.templateId(), "the verdict keeps the reference id"),
                () -> assertEquals("1.0.0", verdict.version(), "the verdict keeps the reference version"),
                () -> assertEquals(RECORDED_PIN, verdict.pin(), "the verdict keeps the recorded pin"));
    }

    @Test
    @DisplayName("a record switched off at the machine level over a shipped one is template_unknown")
    void switchedOffRecordIsTemplateUnknown(@TempDir Path base) throws Exception {
        var key = secret();
        var level = writeLevel(base,
                "{\"format_version\":1,\"revision\":1,\"records\":[{\"template_id\":\"sample-server\","
                        + "\"enabled\":false}]}");
        writeSidecar(level, key);
        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, releaseFrom("valid-package.json"), key, null,
                CatalogueAudit.NONE, Set.of());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), RECORDED_PIN, catalogue);

        assertAll("The switched-off record is unknown",
                () -> assertTrue(catalogue.record(TEMPLATE_ID).isEmpty(), "the switched-off record is absent"),
                () -> assertTrue(catalogue.refused().isEmpty(), "the switch-off is no loader refusal"),
                () -> assertEquals(Verdict.TEMPLATE_UNKNOWN, verdict.verdict(), "the verdict is template_unknown"));
    }

    @Test
    @DisplayName("a loader refusal is its own result and never template_unknown")
    void catalogueUnreadableIsItsOwnResult(@TempDir Path base) throws Exception {
        var release = releaseFrom("missing-digest.json");
        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, release, null, null, CatalogueAudit.NONE, Set.of());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), RECORDED_PIN, catalogue);

        assertAll("The loader refusal is unreadable",
                () -> assertEquals(Verdict.CATALOGUE_UNREADABLE, verdict.verdict(), "the verdict is unreadable"),
                () -> assertNotEquals(Verdict.TEMPLATE_UNKNOWN, verdict.verdict(),
                        "the unreadable result is not template_unknown"),
                () -> assertEquals("catalogue_unreadable", verdict.verdict().wireName(),
                        "the unreadable wire name is catalogue_unreadable"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusalsThatNameAnotherKey")
    @DisplayName("a refusal that names another or a retired key leaves the absent template template_unknown")
    void refusalOfAnotherKeyLeavesTemplateUnknown(String label, String level, Set<String> retired, Code code,
            @TempDir Path base) throws Exception {
        var key = secret();
        writeSidecar(writeLevel(base, level), key);
        var catalogue = ServerTemplateCatalogue.loadFrom(base, null,
                new ServerTemplateCatalogue.Release(List.of(), retired), key, null, CatalogueAudit.NONE, Set.of());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), RECORDED_PIN, catalogue);

        assertAll("The refusal does not concern the template",
                () -> assertEquals(List.of(code), catalogue.refused().stream().map(CatalogueFinding::code).toList(),
                        "the loader refused exactly the one entry"),
                () -> assertEquals(Verdict.TEMPLATE_UNKNOWN, verdict.verdict(), "the verdict is template_unknown"));
    }

    static Stream<Arguments> refusalsThatNameAnotherKey() {
        return Stream.of(
                Arguments.of("an incomplete record of another key", level("{\"template_id\":\"other-server\"}"),
                        Set.of(), Code.UNKNOWN_CATALOGUE_RECORD),
                Arguments.of("another retired key", level("{\"template_id\":\"other-server\"}"),
                        Set.of("other-server"), Code.RETIRED_CATALOGUE_RECORD),
                Arguments.of("the template's own retired key", level("{\"template_id\":\"sample-server\"}"),
                        Set.of(TEMPLATE_ID), Code.RETIRED_CATALOGUE_RECORD));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusalsThatCouldBeTheTemplate")
    @DisplayName("a refusal that names the template's key or no key makes the absence catalogue_unreadable")
    void refusalThatCouldBeTheTemplateIsUnreadable(String label, String level, @TempDir Path base) throws Exception {
        var key = secret();
        writeSidecar(writeLevel(base, level), key);
        var catalogue = ServerTemplateCatalogue.loadFrom(base, null,
                new ServerTemplateCatalogue.Release(List.of(), Set.of()), key, null, CatalogueAudit.NONE, Set.of());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), RECORDED_PIN, catalogue);

        assertAll("The refusal can hide the template",
                () -> assertEquals(1, catalogue.refused().size(), "the loader refused exactly the one entry"),
                () -> assertEquals(Verdict.CATALOGUE_UNREADABLE, verdict.verdict(), "the verdict is unreadable"));
    }

    static Stream<Arguments> refusalsThatCouldBeTheTemplate() {
        return Stream.of(
                Arguments.of("an incomplete record of the template", level("{\"template_id\":\"sample-server\"}")),
                Arguments.of("a record without its key member", level("{\"version\":\"1.0.0\"}")),
                Arguments.of("a record whose key is no string", level("{\"template_id\":7}")),
                Arguments.of("an entry that is no object", level("\"sample-server\"")),
                Arguments.of("a level file of another format version",
                        "{\"format_version\":2,\"revision\":1,\"records\":[]}"));
    }

    @Test
    @DisplayName("a level file whose sidecar does not verify makes the absence catalogue_unreadable")
    void tamperedLevelFileIsUnreadable(@TempDir Path base) throws Exception {
        writeSidecar(writeLevel(base, level("{\"template_id\":\"other-server\"}")), secret());
        var catalogue = ServerTemplateCatalogue.loadFrom(base, null,
                new ServerTemplateCatalogue.Release(List.of(), Set.of()), secret(), null, CatalogueAudit.NONE, Set.of());

        var verdict = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), RECORDED_PIN, catalogue);

        assertAll("The tampered file can hide the template",
                () -> assertEquals(List.of(Code.CATALOGUE_TAMPERED),
                        catalogue.refused().stream().map(CatalogueFinding::code).toList(),
                        "the loader refused the whole level file"),
                () -> assertEquals(Verdict.CATALOGUE_UNREADABLE, verdict.verdict(), "the verdict is unreadable"));
    }

    @Test
    @DisplayName("the pin is the catalogue digest of the one record: 64 lowercase hex digits without a prefix")
    void pinIsTheBareCatalogueDigest(@TempDir Path base) throws Exception {
        var record = load(base, "valid-package.json").record(TEMPLATE_ID).orElseThrow();
        var canonical = CanonicalJson.write(JsonNode.object(Map.of(TEMPLATE_ID, JsonNode.object(record.members()))));
        var expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(canonical.getBytes(StandardCharsets.UTF_8)));

        var pin = ServerTemplateCatalogue.pin(record);

        assertAll("The form of the pin",
                () -> assertTrue(pin.matches("[0-9a-f]{64}"), "the pin is 64 lowercase hex digits"),
                () -> assertEquals(CatalogueLoader.digest(List.of(record)), pin, "the pin is the catalogue digest"),
                () -> assertEquals(expected, pin, "the pin hashes the canonical keyed record"));
    }

    @Test
    @DisplayName("two items naming one template_id at two versions read the effective record")
    void twoItemsAtTwoVersions(@TempDir Path base) throws Exception {
        var catalogue = load(base, "valid-package.json");
        var pin = ServerTemplateCatalogue.pin(catalogue.record(TEMPLATE_ID).orElseThrow());

        var current = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@1.0.0"), pin, catalogue);
        var outdated = TemplateVerdict.evaluate(TemplateRef.parse(TEMPLATE_ID + "@2.0.0"), pin, catalogue);

        assertAll("Two items on one template id",
                () -> assertEquals(TEMPLATE_ID, current.templateId(), "the current item keeps the template_id"),
                () -> assertEquals(Verdict.CURRENT, current.verdict(), "the matching item is current"),
                () -> assertEquals(TEMPLATE_ID, outdated.templateId(), "the outdated item keeps the template_id"),
                () -> assertEquals(Verdict.UPDATE_AVAILABLE, outdated.verdict(), "the other version is an update"),
                () -> assertEquals("1.0.0", outdated.version(), "the outdated item names effective version"),
                () -> assertEquals(pin, outdated.pin(), "the outdated item names the effective pin"));
    }

    private static String level(String record) {
        return "{\"format_version\":1,\"revision\":1,\"records\":[" + record + "]}";
    }

    private static Catalogue load(Path base, String fixture) throws IOException {
        return ServerTemplateCatalogue.loadFrom(base, null, releaseFrom(fixture), null, null, CatalogueAudit.NONE, Set.of());
    }

    private static String fixture(String name) throws IOException {
        return Files.readString(Path.of(FIXTURES + name), StandardCharsets.UTF_8);
    }

    private static ServerTemplateCatalogue.Release releaseFrom(String fixture) throws IOException {
        var root = JsonDocument.parse(fixture(fixture).getBytes(StandardCharsets.UTF_8), fixture);
        return new ServerTemplateCatalogue.Release(root.member("records").orElseThrow().elements(), Set.of());
    }

    private static SecretKey secret() throws Exception {
        return KeyGenerator.getInstance("HmacSHA256").generateKey();
    }

    private static Path writeLevel(Path base, String content) throws IOException {
        var directory = Files.createDirectories(base.resolve("catalogues"));
        var file = directory.resolve("server-templates.json");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static void writeSidecar(Path file, SecretKey key) throws Exception {
        var bytes = Files.readAllBytes(file);
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        var hmac = HexFormat.of().formatHex(mac.doFinal(bytes));
        Files.writeString(file.resolveSibling("server-templates.json.hmac"),
                "{\"format_version\":1,\"size\":%d,\"sha256\":\"%s\",\"hmac\":\"%s\"}"
                        .formatted(bytes.length, sha, hmac), StandardCharsets.UTF_8);
    }
}
