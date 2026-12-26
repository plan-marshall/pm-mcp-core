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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.catalogue.CatalogueAudit;
import de.planmarshall.core.catalogue.CatalogueFinding;
import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;

/**
 * The provider records and their reader (Domain Extensions § Providers): the five shipped records carry what the enum
 * carried, a second GitLab instance as a machine-level record is accepted, a record naming no implementation and a key
 * naming no record are refused, the codec round trip holds, and the schema matches the validator.
 */
@EnableGeneratorController
@SuppressWarnings({"java:S6213", "java:S1130"})
// the specification calls every catalogue entry a record
@DisplayName("Provider catalogue")
class ProviderCatalogueTest {

    private static final String PROFILES_SCHEMA = "de/planmarshall/runtime/config/provider-v1.schema.json";

    @Test
    @DisplayName("the five shipped records carry what the enum carried")
    void fiveShippedRecordsCarryTheEnumValues(@TempDir Path base) {
        var catalogue = ProviderCatalogue.load(base, null, null, null);

        assertAll("The five shipped records carry the enum values",
                () -> assertEquals(List.of("forgejo", "git", "github", "gitlab", "sonar"), catalogue.keys(),
                        "the five provider ids are shipped"),
                () -> assertEquals("git", ProviderCatalogue.require(catalogue, "git").cliVariant(),
                        "git has the git CLI variant"),
                () -> assertEquals("gh", ProviderCatalogue.require(catalogue, "github").cliVariant(),
                        "github has the gh CLI variant"),
                () -> assertEquals("glab", ProviderCatalogue.require(catalogue, "gitlab").cliVariant(),
                        "gitlab has the glab CLI variant"),
                () -> assertNull(ProviderCatalogue.require(catalogue, "forgejo").cliVariant(),
                        "forgejo has no CLI variant"),
                () -> assertNull(ProviderCatalogue.require(catalogue, "sonar").cliVariant(),
                        "sonar has no CLI variant"),
                () -> assertTrue(ProviderCatalogue.require(catalogue, "github").hasCliVariant(),
                        "github reports that it has a CLI variant"),
                () -> assertFalse(ProviderCatalogue.require(catalogue, "sonar").hasCliVariant(),
                        "sonar reports that it has no CLI variant"));
    }

    @Test
    @DisplayName("a second GitLab instance as a machine-level record is accepted")
    void aSecondGitLabInstanceIsAccepted(@TempDir Path base) throws Exception {
        var secret = KeyGenerator.getInstance("HmacSHA256").generateKey();
        writeMachineLevel(base, secret, """
                {"format_version":1,"revision":1,"records":[
                  {"provider_id":"gitlab-work","implementation":"gitlab","cli_variant":"glab",
                   "origins":["gitlab.example.com"],"display_name":"GitLab Work"}
                ]}""");

        var catalogue = ProviderCatalogue.load(base, null, secret, null);
        var record = ProviderCatalogue.require(catalogue, "gitlab-work");

        assertAll("The second GitLab instance is accepted",
                () -> assertEquals("gitlab", record.implementation(), "the implementation is gitlab"),
                () -> assertEquals("gitlab-work", record.wireName(), "the wire name is the provider_id"),
                () -> assertEquals(List.of("gitlab.example.com"), record.origins(),
                        "the origins name the second instance host"),
                () -> assertEquals("gitlab", ProviderCatalogue.require(catalogue, "gitlab").implementation(),
                        "the shipped gitlab record stays in force"));
    }

    @Test
    @DisplayName("a record naming no implementation is refused")
    void aRecordWithoutImplementationIsRefused(@TempDir Path base) throws Exception {
        var secret = KeyGenerator.getInstance("HmacSHA256").generateKey();
        writeMachineLevel(base, secret, """
                {"format_version":1,"revision":1,"records":[
                  {"provider_id":"gitlab-work","cli_variant":"glab",
                   "origins":["gitlab.example.com"],"display_name":"GitLab Work"}
                ]}""");

        var catalogue = ProviderCatalogue.load(base, null, secret, null);

        assertAll("The record without implementation is refused",
                () -> assertTrue(catalogue.record("gitlab-work").isEmpty(), "the incomplete record is absent"),
                () -> assertFalse(catalogue.refused().isEmpty(), "the refusal is reported with its finding"));
    }

    @Test
    @DisplayName("a providers key naming no record is reported as a finding and skipped by the codec")
    void aProvidersKeyNamingNoRecordIsRefused(@TempDir Path base) throws Exception {
        var key = Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
        var document = """
                {"format_version":1,"revision":1,"max_build_slots":2,"lsp_idle_timeout_seconds":900,
                 "providers":{"%s":{"available":false}}}
                """.formatted(key).getBytes(StandardCharsets.UTF_8);
        var file = base.resolve("machine-config.json");

        var read = MachineConfigurationCodec.read(file, document);

        assertAll("the unknown provider_id is reported and skipped",
                () -> assertTrue(read.providers().providers().isEmpty(), "the unknown provider is skipped"),
                () -> assertEquals(1, read.findings().size(), "one finding is reported"),
                () -> assertEquals(Code.UNKNOWN_CATALOGUE_RECORD, read.findings().getFirst().code(),
                        "the finding carries unknown_catalogue_record"));
    }

    @Test
    @DisplayName("an integrations key naming no record is refused with its finding")
    void anIntegrationsKeyNamingNoRecordIsRefused(@TempDir Path base) {
        var catalogue = ProviderCatalogue.load(base, null, null, null);
        var key = Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);

        var findings = ProviderCatalogue.checkIntegrations(catalogue,
                JsonDocument.parse(
                        "{\"%s\":{\"credential_key\":\"k\"}}".formatted(key).getBytes(StandardCharsets.UTF_8),
                        "integrations"));

        assertAll("The unknown integrations key is refused",
                () -> assertEquals(1, findings.size(), "one finding is reported"),
                () -> assertEquals(Code.UNKNOWN_CATALOGUE_RECORD, findings.getFirst().code(),
                        "the finding is unknown_catalogue_record"));
    }

    @Test
    @DisplayName("the codec round trip keeps the provider records by provider_id")
    void codecRoundTrip(@TempDir Path base) {
        var defaults = new ProviderDefaults(Map.of(Provider.GITHUB,
                ProviderDefault.verified(new VerificationResult(true, Instant.EPOCH,
                        List.of(new VerificationResult.Check("origin", true))), ProviderVariant.CLI)
                        .withCredentialKey("github")));
        var file = base.resolve("machine-config.json");
        var written = MachineConfigurationCodec.create(defaults);

        var read = MachineConfigurationCodec.read(file, written);

        assertAll("The codec round trip holds",
                () -> assertTrue(read.providers().available(Provider.GITHUB), "github stays available"),
                () -> assertEquals("github", read.providers().providers().keySet().iterator().next().providerId(),
                        "the key is the provider_id"),
                () -> assertEquals("github", read.providers().of("github").orElseThrow().credentialKey(),
                        "the credential key survives the round trip"));
    }

    @Test
    @DisplayName("the provider schema matches the validator and the shipped records")
    void schemaParity(@TempDir Path base) {
        var schema = SchemaResource.load(PROFILES_SCHEMA);
        var properties = SchemaResource.object(schema.get("properties"));
        var catalogue = ProviderCatalogue.load(base, null, null, null);

        assertAll("The provider schema matches its records",
                () -> assertEquals(Set.of("provider_id", "implementation", "cli_variant", "origins", "display_name",
                        "enabled"), properties.keySet(), "the schema declares the closed member set"),
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"), "the record schema is closed"),
                () -> assertTrue(catalogue.refused().isEmpty(), "every shipped record validates"),
                () -> assertTrue(catalogue.records().stream().allMatch(record -> record.members().containsKey(
                        "provider_id")), "every effective record carries its provider_id"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{\"provider_id\":\"one\",\"implementation\":\"git\",\"cli_variant\":\"git\",\"origins\":[],\"display_name\":\"One\",\"extra\":1}",
            "{\"provider_id\":\"two\",\"implementation\":\"git\",\"cli_variant\":\"bad\",\"origins\":[],\"display_name\":\"Two\"}",
            "{\"provider_id\":\"three\",\"implementation\":\"git\",\"cli_variant\":null,\"origins\":\"x\",\"display_name\":\"Three\"}",
            "{\"provider_id\":\"four\",\"implementation\":\"git\",\"cli_variant\":null,\"origins\":[\"bad host\"],\"display_name\":\"Four\"}",
            "{\"provider_id\":\"five\",\"implementation\":\"git\",\"cli_variant\":null,\"origins\":[],\"display_name\":\" \"}",
            "{\"provider_id\":\"six\",\"implementation\":\"git\",\"cli_variant\":null,\"origins\":[],\"display_name\":\"Six\",\"enabled\":\"yes\"}",
            "{\"provider_id\":\"BAD!\",\"implementation\":\"git\",\"cli_variant\":null,\"origins\":[],\"display_name\":\"Seven\"}",
            "{\"provider_id\":\"eight\",\"implementation\":\"nope\",\"cli_variant\":null,\"origins\":[],\"display_name\":\"Eight\"}",
            "{\"provider_id\":\"nine\",\"implementation\":\"git\",\"cli_variant\":null,\"origins\":[\"gitlab.example.com\",\"gitlab.example.com\"],\"display_name\":\"Nine\"}"
    })
    @DisplayName("the validator refuses every malformed provider record")
    void malformedProviderRecordIsRefused(String record, @TempDir Path base) throws Exception {
        var baseline = ProviderCatalogue.load(base, null, null, null).keys();
        var secret = KeyGenerator.getInstance("HmacSHA256").generateKey();
        writeMachineLevel(base, secret,
                "{\"format_version\":1,\"revision\":1,\"records\":[" + record + "]}");

        var catalogue = ProviderCatalogue.load(base, null, secret, null);

        assertAll("The malformed provider record is refused",
                () -> assertEquals(1, catalogue.refused().size(), "one finding is reported"),
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                                finding.code() == Code.CATALOGUE_RECORD_INVALID
                                        || finding.code() == Code.UNKNOWN_CATALOGUE_RECORD
                                        || finding.code() == Code.UNKNOWN_IMPLEMENTATION),
                        "the finding is a record refusal"),
                () -> assertEquals(baseline, catalogue.keys(), "the malformed record is absent"));
    }

    @Test
    @DisplayName("the codec reads a signed second provider instance with the integrity key")
    void codecReadsSignedSecondInstance(@TempDir Path base) throws Exception {
        var secret = KeyGenerator.getInstance("HmacSHA256").generateKey();
        writeMachineLevel(base, secret, """
                {"format_version":1,"revision":1,"records":[
                  {"provider_id":"gitlab-work","implementation":"gitlab","cli_variant":"glab",
                   "origins":["gitlab.example.com"],"display_name":"GitLab Work"}
                ]}""");
        var document = """
                {"format_version":1,"revision":1,"max_build_slots":2,"lsp_idle_timeout_seconds":900,
                 "providers":{"gitlab-work":{"available":false,"variant":"native"}}}
                """.getBytes(StandardCharsets.UTF_8);
        var file = base.resolve("machine-config.json");

        var read = MachineConfigurationCodec.read(file, document, secret, CatalogueAudit.NONE);
        var tamperedAudit = new ArrayList<CatalogueFinding>();
        var withoutKey = MachineConfigurationCodec.read(file, document, null, tamperedAudit::add);

        assertAll("The signed second provider instance is read",
                () -> assertTrue(read.providers().of("gitlab-work").isPresent(),
                        "the second provider instance is present"),
                () -> assertTrue(withoutKey.providers().of("gitlab-work").isEmpty(),
                        "the tampered signed layer is not applied"),
                () -> assertTrue(tamperedAudit.stream().anyMatch(finding -> finding.code()
                                == CatalogueFinding.Code.CATALOGUE_TAMPERED),
                        "the refusal reports catalogue_tampered"));
    }

    @ParameterizedTest(name = "invalid ecosystems before the providers: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a tampered catalogue is audited once although an invalid ecosystems member is read around")
    void tamperedCatalogueBesideInvalidEcosystems(boolean before, @TempDir Path base) throws Exception {
        writeMachineLevel(base, KeyGenerator.getInstance("HmacSHA256").generateKey(), """
                {"format_version":1,"revision":1,"records":[
                  {"provider_id":"gitlab-work","implementation":"gitlab","cli_variant":"glab",
                   "origins":["gitlab.example.com"],"display_name":"GitLab Work"}
                ]}""");
        var head = "{\"format_version\":1,\"revision\":1,\"max_build_slots\":2,\"lsp_idle_timeout_seconds\":900,";
        var providers = "\"providers\":{\"gitlab-work\":{\"available\":false,\"variant\":\"native\"}}";
        var ecosystems = "\"ecosystems\":\"java\"";
        var document = head + (before ? ecosystems + "," + providers : providers + "," + ecosystems) + "}";
        var file = base.resolve("machine-config.json");
        var expected = new ArrayList<CatalogueFinding>();
        MachineConfigurationCodec.read(file, (head + providers + "}").getBytes(StandardCharsets.UTF_8), null,
                expected::add);
        var audited = new ArrayList<CatalogueFinding>();

        var read = MachineConfigurationCodec.readEcosystems(file, document.getBytes(StandardCharsets.UTF_8), null,
                audited::add);

        assertAll("The tampered catalogue beside the invalid member",
                () -> assertTrue(read.defectValue().isPresent(), "the defect of the member is reported"),
                () -> assertEquals(List.of(CatalogueFinding.Code.CATALOGUE_TAMPERED),
                        audited.stream().map(CatalogueFinding::code).toList(), "the tampering is audited once"),
                () -> assertEquals(expected, audited, "the events are those of a valid document"));
    }

    @Test
    @DisplayName("the shipped provider catalogue is registered for the native image")
    void nativeImageRegistration() throws Exception {
        var config = SchemaResource.object(SchemaResource.parse(
                Files.readString(Path.of("src/main/resources/META-INF/native-image/de.planmarshall/"
                        + "pm-runtime-catalogues/resource-config.json"))));
        var includes = SchemaResource.array(SchemaResource.object(config.get("resources")).get("includes"));

        assertTrue(includes.stream().anyMatch(entry -> Pattern
                        .compile(String.valueOf(SchemaResource.object(entry).get("pattern")))
                        .matcher("catalogues/providers.json").matches()),
                "providers.json is named in the resource config");
    }

    private static void writeMachineLevel(Path base, SecretKey key, String content) throws Exception {
        var directory = Files.createDirectories(base.resolve("catalogues"));
        var file = directory.resolve("providers.json");
        var bytes = content.getBytes(StandardCharsets.UTF_8);
        Files.write(file, bytes);
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        var hmac = HexFormat.of().formatHex(mac.doFinal(bytes));
        Files.writeString(file.resolveSibling("providers.json.hmac"),
                "{\"format_version\":1,\"size\":%d,\"sha256\":\"%s\",\"hmac\":\"%s\"}"
                        .formatted(bytes.length, sha, hmac));
    }

    @Test
    @DisplayName("an empty document is refused at the same member on every run")
    void firstAbsentRequiredMemberIsTheSameOnEveryRun() {
        var violation = ProviderCatalogue.validate(JsonNode.object(Map.of())).orElseThrow();

        assertEquals("/provider_id", violation.pointer(), "the first absent member in order is named");
    }
}
