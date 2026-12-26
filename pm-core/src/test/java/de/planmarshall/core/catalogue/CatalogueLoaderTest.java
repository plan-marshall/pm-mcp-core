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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.catalogue.CatalogueDescriptor.MergeMode;
import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.config.ConfigFileReader;
import de.planmarshall.core.config.ConfigHash;
import de.planmarshall.core.config.EffectiveConfigurationResolver;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.LockLevel;

/**
 * The one catalogue mechanism (Domain Extensions § Catalogues as Data): the level delta, the shallow merge and the
 * member provenance, the switch-off, the retired keys, the four findings with their matched controls, the sealed file
 * and its HMAC sidecar, the digest in {@code config_hash}, the lock key and the published view.
 */
@EnableGeneratorController
@SuppressWarnings({"java:S6213", "java:S1130"})
// the specification calls every catalogue entry a record
@DisplayName("Catalogue mechanism")
class CatalogueLoaderTest {

    private static final String KEY_MEMBER = "bot_kind";
    private static final String IMPLEMENTATION = "implementation";

    private static CatalogueDescriptor descriptor(MergeMode mode, Set<String> sealed) {
        return CatalogueDescriptor.builder().catalogue("demo").keyMember(KEY_MEMBER)
                .teamSettableMembers(Set.of()).sealedMembers(sealed).mergeMode(mode)
                .levels(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE, CatalogueLevel.PROJECT))
                .refuseDuplicateKeys(true).implementationMember(IMPLEMENTATION)
                .implementations(Set.of("one-impl", "two-impl")).validator(CatalogueLoaderTest::validate).build();
    }

    private static CatalogueDescriptor patch() {
        return descriptor(MergeMode.PATCH, Set.of());
    }

    private static Optional<CatalogueValidator.Violation> validate(JsonNode record) {
        var name = record.member("name");
        if (name.isEmpty() || name.get().text().isEmpty()) {
            return Optional.of(CatalogueValidator.Violation.at("/name", "a name is required"));
        }
        var count = record.member("count");
        if (count.isPresent() && !count.get().isInteger()) {
            return Optional.of(CatalogueValidator.Violation.at("/count", "count must be an integer"));
        }
        return Optional.empty();
    }

    private static JsonNode releaseRecord(String key, String name, long count) {
        return JsonDocument.parse(String.format(Locale.ROOT, """
                {"bot_kind":"%s","implementation":"one-impl","name":"%s","count":%d,"tags":["a","b"]}
                """, key, name, count).getBytes(StandardCharsets.UTF_8), "release");
    }

    private static JsonNode json(String content) {
        return JsonDocument.parse(content.getBytes(StandardCharsets.UTF_8), "test");
    }

    private static void writeLevel(Path base, String projectId, String name, JsonNode... records) throws Exception {
        var directory = projectId == null ? base.resolve("catalogues")
                : base.resolve("projects").resolve(projectId).resolve("catalogues");
        Files.createDirectories(directory);
        var content = new StringBuilder("{\"format_version\":1,\"revision\":1,\"records\":[");
        for (var index = 0; index < records.length; index++) {
            if (index > 0) {
                content.append(',');
            }
            content.append(toJson(records[index]));
        }
        content.append("]}");
        Files.writeString(directory.resolve(name + ".json"), content.toString());
    }

    private static String toJson(JsonNode node) {
        return CanonicalJson.write(node);
    }

    private static CatalogueRequest request(Path base, String projectId, CatalogueDescriptor descriptor,
            List<JsonNode> release, Set<String> retired) {
        return CatalogueRequest.builder().base(base).projectId(projectId).descriptor(descriptor)
                .releaseRecords(release).retired(retired).build();
    }

    @Test
    @DisplayName("a level entry patches top-level members shallowly and keeps provenance")
    void patchesShallowlyAndKeepsProvenance(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        var name = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo",
                json("{\"bot_kind\":\"%s\",\"implementation\":\"two-impl\",\"name\":\"%s\",\"count\":2,\"tags\":[\"c\"]}"
                        .formatted(key, name)));
        writeLevel(base, "proj1", "demo", json("{\"bot_kind\":\"%s\",\"extra\":\"x\"}".formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, "proj1", patch(),
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));
        var record = catalogue.record(key).orElseThrow();

        assertAll("The patch and its provenance",
                () -> assertEquals("c", record.members().get("tags").elements().getFirst().text().orElseThrow(),
                        "the array is replaced whole by the machine"),
                () -> assertEquals(2, record.members().get("count").integerValue().orElseThrow(),
                        "the count is replaced"),
                () -> assertEquals(CatalogueLevel.MACHINE, record.memberLevels().get("count"),
                        "the count provenance is machine"),
                () -> assertEquals(CatalogueLevel.PROJECT, record.memberLevels().get("extra"),
                        "the extra provenance is project"),
                () -> assertEquals("x", record.members().get("extra").text().orElseThrow(),
                        "the project member is applied"),
                () -> assertEquals(name, record.members().get("name").text().orElseThrow(),
                        "the untouched member keeps the lower value"),
                () -> assertTrue(record.changedLevels().contains(CatalogueLevel.PROJECT),
                        "the project level changed the record"));
    }

    @Test
    @DisplayName("a replace catalogue takes the level record as a whole")
    void replaceMergeModeTakesTheWholeRecord(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo",
                json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"replaced\"}".formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, null, descriptor(MergeMode.REPLACE, Set.of()),
                List.of(json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"base\",\"count\":5}"
                        .formatted(key))), Set.of()));
        var record = catalogue.record(key).orElseThrow();

        assertAll("The replace record is whole",
                () -> assertFalse(record.members().containsKey("count"), "the lower member is not merged in"),
                () -> assertEquals("replaced", record.members().get("name").text().orElseThrow(),
                        "the name comes from the machine"),
                () -> assertEquals(CatalogueLevel.MACHINE, record.memberLevels().get("name"),
                        "the name comes from the machine"));
    }

    @Test
    @DisplayName("a record switched off is absent until a higher level switches it on")
    void switchOffAndOn(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo", json("{\"bot_kind\":\"%s\",\"enabled\":false}".formatted(key)));
        writeLevel(base, "proj1", "demo", json("{\"bot_kind\":\"%s\",\"enabled\":true}".formatted(key)));

        var machine = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));
        var project = CatalogueLoader.load(request(base, "proj1", patch(),
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));

        assertAll("The switch-off and switch-on",
                () -> assertTrue(machine.record(key).isEmpty(), "a switched-off record is absent"),
                () -> assertTrue(project.record(key).isPresent(), "a higher level switches it on again"));
    }

    @Test
    @DisplayName("a retired key is ignored with its finding")
    void retiredKeyIsIgnored(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        var other = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo",
                json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"v\"}".formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, null, patch(), List.of(releaseRecord(other, "n", 1)),
                Set.of(key)));

        assertAll("The retired key is ignored with its finding",
                () -> assertTrue(catalogue.record(key).isEmpty(), "the retired key is not effective"),
                () -> assertTrue(catalogue.record(other).isPresent(), "the other release record stays"),
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                        finding.code() == Code.RETIRED_CATALOGUE_RECORD), "the finding is retired_catalogue_record"));
    }

    @Test
    @DisplayName("an incomplete entry of an unknown key is refused and a valid patch is applied")
    void unknownRecordAndMatchedControl(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        var unknown = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo",
                json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\"}".formatted(unknown)),
                json("{\"bot_kind\":\"%s\",\"count\":7}".formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));

        assertAll("The unknown incomplete key and the matched control",
                () -> assertTrue(catalogue.record(unknown).isEmpty(), "the incomplete unknown entry is refused"),
                () -> assertEquals(7, catalogue.record(key).orElseThrow().members().get("count").integerValue()
                        .orElseThrow(), "the valid patch of the known key is applied"),
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                        finding.code() == Code.UNKNOWN_CATALOGUE_RECORD), "the finding is unknown_catalogue_record"));
    }

    @Test
    @DisplayName("an invalid merged patch is refused and the lower record stays in force")
    void invalidPatchDegrades(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo", json("{\"bot_kind\":\"%s\",\"count\":\"not-a-number\"}".formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));

        assertAll("The invalid patch degrades",
                () -> assertEquals(1, catalogue.record(key).orElseThrow().members().get("count").integerValue()
                        .orElseThrow(), "the lower record stays in force"),
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                        finding.code() == Code.CATALOGUE_RECORD_INVALID), "the finding is catalogue_record_invalid"));
    }

    @Test
    @DisplayName("an unknown implementation is refused and the lower record stays in force")
    void unknownImplementationIsRefused(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo", json("{\"bot_kind\":\"%s\",\"implementation\":\"no-such\"}".formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));

        assertAll("The unknown implementation is refused",
                () -> assertEquals("one-impl", catalogue.record(key).orElseThrow().members().get(IMPLEMENTATION)
                        .text().orElseThrow(), "the lower implementation stays in force"),
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                        finding.code() == Code.UNKNOWN_IMPLEMENTATION), "the finding is unknown_implementation"));
    }

    @Test
    @DisplayName("a sealed file without a matching HMAC sidecar is refused and one with it is loaded")
    void sealedFileIsVerified(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        var sealedDescriptor = descriptor(MergeMode.PATCH, Set.of("host"));
        writeLevel(base, null, "demo",
                json("{\"bot_kind\":\"%s\",\"host\":\"evil.example\"}".formatted(key)));

        var tamperedAudit = new ArrayList<CatalogueFinding>();
        var tampered = CatalogueLoader.load(CatalogueRequest.builder().base(base).descriptor(sealedDescriptor)
                .releaseRecords(List.of(releaseRecord(key, "release-name", 1))).retired(Set.of())
                .audit(tamperedAudit::add).build());

        var secret = KeyGenerator.getInstance("HmacSHA256").generateKey();
        var file = base.resolve("catalogues/demo.json");
        writeSidecar(file, secret);
        var loaded = CatalogueLoader.load(CatalogueRequest.builder().base(base).descriptor(sealedDescriptor)
                .releaseRecords(List.of(releaseRecord(key, "release-name", 1))).retired(Set.of())
                .integrityKey(secret).build());

        assertAll("The sealed file is verified",
                () -> assertFalse(tampered.record(key).orElseThrow().members().containsKey("host"),
                        "the tampered file is not applied"),
                () -> assertTrue(tampered.refused().stream().anyMatch(finding ->
                        finding.code() == Code.CATALOGUE_TAMPERED), "the finding is catalogue_tampered"),
                () -> assertEquals(1, tamperedAudit.size(), "one security audit record is reported"),
                () -> assertEquals("evil.example", loaded.record(key).orElseThrow().members().get("host").text()
                        .orElseThrow(), "the file with its matching sidecar is applied"));
    }

    private static void writeSidecar(Path file, SecretKey key) throws Exception {
        var bytes = Files.readAllBytes(file);
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        var hmac = HexFormat.of().formatHex(mac.doFinal(bytes));
        Files.writeString(file.resolveSibling(file.getFileName() + ".hmac"),
                String.format(Locale.ROOT,
                        "{\"format_version\":1,\"size\":%d,\"sha256\":\"%s\",\"hmac\":\"%s\"}",
                        bytes.length, sha, hmac));
    }

    @Test
    @DisplayName("the digest changes with a changed record and stays for an unrelated file")
    void digestFollowsTheEffectiveRecords(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        var first = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "name-one", 1)), Set.of()));
        var second = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "name-two", 1)), Set.of()));
        Files.createDirectories(base.resolve("profiles"));
        Files.createDirectories(base.resolve("roles"));
        Files.writeString(base.resolve("profiles/p.json"), "{}");
        Files.writeString(base.resolve("roles/r.json"), "{}");
        var withUnrelatedFiles = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "name-one", 1)), Set.of()));

        assertAll("The digest follows the records",
                () -> assertTrue(first.digest().matches("[0-9a-f]{64}"), "the digest is 64 hex digits"),
                () -> assertNotEquals(first.digest(), second.digest(), "a changed record changes the digest"),
                () -> assertEquals(first.digest(), withUnrelatedFiles.digest(),
                        "a profile or role set file does not change the digest"));
    }

    @Test
    @DisplayName("the catalogue digest enters config_hash and a changed digest changes it")
    void catalogueDigestEntersConfigHash(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        var catalogue = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "name-one", 1)), Set.of()));
        var files = List.of(ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, "{\"format_version\":1}"),
                ConfigFileReader.read(ConfigFileReader.Kind.WORKFLOW, "{\"format_version\":1}"),
                ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG,
                        "{\"format_version\":1,\"revision\":0}"));
        var resolution = EffectiveConfigurationResolver.resolve(files.subList(0, 2), files.get(2), Map.of(), Map.of(),
                Map.of());
        var hash = ConfigHash.compute(resolution, List.of(), Map.of(), files, Map.of("demo", catalogue.digest()));
        var changed = ConfigHash.compute(resolution, List.of(), Map.of(), files,
                Map.of("demo", "f".repeat(64)));

        assertAll("The catalogue digest enters config_hash",
                () -> assertNotEquals(hash, changed, "a changed catalogue digest changes config_hash"),
                () -> assertEquals(64, hash.length(), "the config hash is 64 hex digits"));
    }

    @Test
    @DisplayName("the catalogue lock is locks/catalogues.lock")
    void lockKeyIsTheCatalogueLock(@TempDir Path base) {
        var lock = LockKey.catalogues(base);

        assertAll("The catalogue lock key",
                () -> assertEquals(base.resolve("locks").resolve("catalogues.lock"), lock.lockFile(),
                        "the lock file is locks/catalogues.lock"),
                () -> assertEquals(LockLevel.MACHINE_STORE, lock.level(), "the lock is a machine store lock"),
                () -> assertEquals("catalogues", lock.id(), "the lock id is catalogues"));
    }

    @Test
    @DisplayName("the published view carries records, provenance and refused entries")
    void publishedView(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        var bad = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo", json("{\"bot_kind\":\"%s\",\"count\":9}".formatted(key)),
                json("{\"bot_kind\":\"%s\",\"count\":\"bad\"}".formatted(bad)));

        var catalogue = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "name", 1)), Set.of()));

        assertAll("The published view",
                () -> assertEquals("demo", catalogue.name(), "the catalogue name is published"),
                () -> assertEquals(key, catalogue.records().getFirst().key(), "the record key is published"),
                () -> assertTrue(catalogue.records().getFirst().enabled(), "the record is enabled"),
                () -> assertEquals(CatalogueLevel.MACHINE, catalogue.records().getFirst().memberLevels().get("count"),
                        "the member level is published"),
                () -> assertFalse(catalogue.refused().isEmpty(), "the refused entries are published"));
    }

    @Test
    @DisplayName("a key repeated within one level is refused and the level's first entry stays in force")
    void duplicateKeyWithinALevelIsRefused(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo",
                json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"first\",\"count\":1}"
                        .formatted(key)),
                json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"second\",\"count\":2}"
                        .formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, null, patch(), List.of(), Set.of()));

        assertAll("The duplicate key at one level is refused",
                () -> assertEquals("first",
                        catalogue.record(key).orElseThrow().members().get("name").text().orElseThrow(),
                        "the first entry of the level stays in force"),
                () -> assertEquals(1, catalogue.refused().size(), "one finding is reported for the duplicate"),
                () -> assertEquals(Code.CATALOGUE_RECORD_INVALID, catalogue.refused().getFirst().code(),
                        "the duplicate is catalogue_record_invalid"),
                () -> assertTrue(catalogue.refused().getFirst().pointer() != null
                        && catalogue.refused().getFirst().pointer().endsWith("/bot_kind"),
                        "the duplicate pointer names the key member"));
    }

    @Test
    @DisplayName("a key repeated within the release records is refused and the first record stays in force")
    void duplicateKeyWithinTheReleaseIsRefused(@TempDir Path base) {
        var key = Generators.letterStrings(3, 8).next();

        var catalogue = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "first", 1), releaseRecord(key, "second", 2)), Set.of()));

        assertAll("The duplicate key at the release level is refused",
                () -> assertEquals("first",
                        catalogue.record(key).orElseThrow().members().get("name").text().orElseThrow(),
                        "the first release record stays in force"),
                () -> assertEquals(1, catalogue.refused().size(), "one finding is reported for the duplicate"),
                () -> assertEquals(CatalogueLevel.RELEASE, catalogue.refused().getFirst().level(),
                        "the finding names the release level"),
                () -> assertEquals("/records/1/bot_kind", catalogue.refused().getFirst().pointer(),
                        "the finding points at the repeated key"));
    }

    @Test
    @DisplayName("a catalogue that admits repeated keys merges both entries of a level and refuses none")
    void duplicateKeysMergeWhenTheCatalogueAdmitsThem(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo", json("{\"bot_kind\":\"%s\",\"count\":2}".formatted(key)),
                json("{\"bot_kind\":\"%s\",\"name\":\"second\"}".formatted(key)));
        var admitting = CatalogueDescriptor.builder().catalogue("demo").keyMember(KEY_MEMBER)
                .teamSettableMembers(Set.of()).sealedMembers(Set.of()).mergeMode(MergeMode.PATCH)
                .levels(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE)).refuseDuplicateKeys(false)
                .implementationMember(IMPLEMENTATION).implementations(Set.of("one-impl"))
                .validator(CatalogueLoaderTest::validate).build();

        var catalogue = CatalogueLoader.load(request(base, null, admitting,
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));
        var members = catalogue.record(key).orElseThrow().members();

        assertAll("The repeated key is admitted",
                () -> assertTrue(catalogue.refused().isEmpty(), "no entry of the level is refused"),
                () -> assertEquals(2, members.get("count").integerValue().orElseThrow(),
                        "the first entry of the level is applied"),
                () -> assertEquals("second", members.get("name").text().orElseThrow(),
                        "the second entry of the level is applied"));
    }

    @Test
    @DisplayName("a valid entry after an invalid entry of one key is refused as a duplicate")
    void validEntryAfterInvalidEntryOfTheSameKeyIsRefused(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(3, 8).next();
        writeLevel(base, null, "demo",
                json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"first\",\"count\":\"bad\"}"
                        .formatted(key)),
                json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"second\",\"count\":2}"
                        .formatted(key)));

        var catalogue = CatalogueLoader.load(request(base, null, patch(),
                List.of(releaseRecord(key, "release-name", 1)), Set.of()));

        assertAll("The later valid entry is refused as a duplicate",
                () -> assertEquals("release-name",
                        catalogue.record(key).orElseThrow().members().get("name").text().orElseThrow(),
                        "the release record stays in force"),
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                                finding.pointer() != null && finding.pointer().endsWith("/records/1/bot_kind")),
                        "the duplicate pointer names the second key"),
                () -> assertEquals(2, catalogue.refused().size(), "the invalid entry and the duplicate are reported"));
    }

    @Nested
    @DisplayName("The level file shape")
    class LevelFileShape {

        @Test
        @DisplayName("a file of a level the catalogue does not have is refused whole")
        void refusedWholeForAWrongLevel(@TempDir Path base) throws Exception {
            var key = Generators.letterStrings(3, 8).next();
            writeLevel(base, "proj1", "demo", json("{\"bot_kind\":\"%s\",\"count\":4}".formatted(key)));
            var releaseOnly = CatalogueDescriptor.builder().catalogue("demo").keyMember(KEY_MEMBER)
                    .teamSettableMembers(Set.of()).sealedMembers(Set.of()).mergeMode(MergeMode.PATCH)
                    .levels(Set.of(CatalogueLevel.RELEASE)).implementationMember(IMPLEMENTATION)
                    .implementations(Set.of("one-impl")).validator(CatalogueLoaderTest::validate).build();

            var catalogue = CatalogueLoader.load(request(base, "proj1", releaseOnly,
                    List.of(releaseRecord(key, "name", 1)), Set.of()));

            assertAll("The project file of a release-only catalogue is refused",
                    () -> assertEquals(1, catalogue.record(key).orElseThrow().members().get("count").integerValue()
                            .orElseThrow(), "the project file is not applied"),
                    () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                            finding.level() == CatalogueLevel.PROJECT), "the refusal names the project level"));
        }

        @Test
        @DisplayName("an invalid level file shape is refused without any record applied")
        void refusedWholeForBadShape(@TempDir Path base) throws Exception {
            var key = Generators.letterStrings(3, 8).next();
            var directory = Files.createDirectories(base.resolve("catalogues"));
            Files.writeString(directory.resolve("demo.json"),
                    "{\"format_version\":2,\"revision\":0,\"records\":[]}");

            var catalogue = CatalogueLoader.load(request(base, null, patch(),
                    List.of(releaseRecord(key, "name", 1)), Set.of()));

            assertAll("The wrong format version is refused",
                    () -> assertEquals("name", catalogue.record(key).orElseThrow().members().get("name").text()
                            .orElseThrow(), "the release record stays in force"),
                    () -> assertEquals(1, catalogue.refused().size(), "one finding is reported"));
        }
    }
}
