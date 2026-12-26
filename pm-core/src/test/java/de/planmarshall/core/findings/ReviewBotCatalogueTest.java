/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.catalogue.CatalogueLevel;
import de.planmarshall.core.config.ConfigFileReader;
import de.planmarshall.core.config.ConfigFinding;
import de.planmarshall.core.config.EffectiveConfigKeys;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.ReviewBotWindows;

/**
 * The review-bot records and their reader (Store Schemas § Review-Bot Registry Record): both shipped records read
 * through the catalogue mechanism, the schema bounds, the removed {@code no_new_commits_class},
 * {@code project.json}'s removed {@code review.bot_registry}, the unregistered token and an operator level record.
 */
@EnableGeneratorController
@SuppressWarnings({"java:S6213", "java:S1130"})
// the specification calls every catalogue entry a record
@DisplayName("Review-bot catalogue")
class ReviewBotCatalogueTest {

    @Test
    @DisplayName("both shipped records load through the reader")
    void bothShippedRecordsLoad(@TempDir Path base) {
        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        assertAll("Both shipped records load",
                () -> assertEquals(List.of("coderabbit", "sourcery"), catalogue.keys(),
                        "the shipped records are coderabbit and sourcery"),
                () -> assertEquals("pr-comment-bot",
                        catalogue.record("coderabbit").orElseThrow().members().get("implementation").text()
                                .orElseThrow(), "coderabbit names pr-comment-bot"),
                () -> assertEquals("@sourcery-ai review",
                        catalogue.record("sourcery").orElseThrow().members().get("trigger_token").text().orElseThrow(),
                        "sourcery carries its trigger"),
                () -> assertEquals(CatalogueLevel.RELEASE,
                        catalogue.record("coderabbit").orElseThrow().memberLevels().get("trigger_token"),
                        "the shipped member provenance is release"));
    }

    @Test
    @DisplayName("a 64-character trigger mention is accepted and a 65-character one is refused")
    void mentionBoundaryIsTheSchemaPattern(@TempDir Path base) throws Exception {
        // Contract: the schema's mention pattern caps a mention at 64 characters.
        var acceptedMention = "@" + "a".repeat(39) + " " + "b".repeat(23);
        assertEquals(64, acceptedMention.length(), "The generated accepted mention has 64 characters");
        var acceptedBase = Files.createDirectories(base.resolve("accepted"));
        writeMachineLevel(acceptedBase, "coderabbit", "\"trigger_token\":\"" + acceptedMention + "\"");
        var accepted = ReviewBotCatalogue.load(acceptedBase, null, null, null);
        assertAll("The 64-character mention is accepted",
                () -> assertTrue(accepted.refused().isEmpty(), "no record is refused"),
                () -> assertEquals(acceptedMention,
                        accepted.record("coderabbit").orElseThrow().members().get("trigger_token").text()
                                .orElseThrow(), "the 64-character mention replaces the trigger"));

        var longMention = "@" + "a".repeat(30) + " " + "b".repeat(33);
        assertEquals(65, longMention.length(), "The generated mention has 65 characters");
        writeMachineLevel(base, "coderabbit", "\"trigger_token\":\"" + longMention + "\"");

        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        assertAll("The long mention is refused",
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                                finding.code() == Code.CATALOGUE_RECORD_INVALID),
                        "the finding is catalogue_record_invalid"),
                () -> assertEquals("@coderabbitai review",
                        catalogue.record("coderabbit").orElseThrow().members().get("trigger_token").text().orElseThrow(),
                        "the release record stays in force"));
    }

    @Test
    @DisplayName("rate_interval_seconds above the ReviewBotWindows maximum and attempt_ceiling above its maximum are refused")
    void rateIntervalAndCeilingBounds(@TempDir Path base) throws Exception {
        var tooLongInterval = ReviewBotWindows.MAX_RATE_INTERVAL_SECONDS + 1;
        var tooHighCeiling = ReviewBotWindows.MAX_ATTEMPT_CEILING + 1;
        writeMachineLevelRaw(base, "{\"bot_kind\":\"coderabbit\",\"rate_interval_seconds\":" + tooLongInterval + "}",
                "{\"bot_kind\":\"sourcery\",\"attempt_ceiling\":" + tooHighCeiling + "}");

        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        assertAll("The bounds refuse both values",
                () -> assertEquals(2, catalogue.refused().stream().filter(finding ->
                                finding.code() == Code.CATALOGUE_RECORD_INVALID).count(),
                        "both out-of-bound records are refused"),
                () -> assertNull(catalogue.record("sourcery").orElseThrow().members().get("attempt_ceiling"),
                        "the sourcery ceiling stays absent"),
                () -> assertEquals("@coderabbitai review",
                        catalogue.record("coderabbit").orElseThrow().members().get("trigger_token").text().orElseThrow(),
                        "the coderabbit record stays in force"));
    }

    @Test
    @DisplayName("a record with no_new_commits_class is refused")
    void noNewCommitsClassIsRefused(@TempDir Path base) throws Exception {
        writeMachineLevel(base, "coderabbit", "\"no_new_commits_class\":\"refused\"");

        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        assertTrue(catalogue.refused().stream().anyMatch(finding ->
                finding.code() == Code.CATALOGUE_RECORD_INVALID), "the removed member is refused");
    }

    @Test
    @DisplayName("a project configuration carrying review.bot_registry is refused as an unknown key")
    void projectBotRegistryIsAnUnknownKey() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT,
                "{\"format_version\":1,\"review\":{\"bot_registry\":[]}}");

        assertAll("review.bot_registry is an unknown key",
                () -> assertTrue(reading.findings().stream().anyMatch(finding ->
                                finding.code() == ConfigFinding.Code.UNKNOWN_CONFIG_KEY),
                        "the finding is unknown_config_key"),
                () -> assertTrue(EffectiveConfigKeys.find("project.review.bot_registry").isEmpty(),
                        "the compiled key table holds none"));
    }

    @Test
    @DisplayName("an unregistered token fails loud as unregistered_kind")
    void unregisteredTokenFailsLoud(@TempDir Path base) {
        var catalogue = ReviewBotCatalogue.load(base, null, null, null);
        var token = Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);

        var thrown = assertThrows(UnregisteredKindException.class,
                () -> ReviewBotCatalogue.require(catalogue, token), "the unregistered token fails loud");

        assertAll("The unregistered token fails loud",
                () -> assertEquals("unregistered_kind", thrown.findingCode(), "the code is unregistered_kind"),
                () -> assertEquals(token, thrown.botKind(), "the refusal names the token"));
    }

    @Test
    @DisplayName("an operator-level record is added and a shipped one switched off")
    void operatorRecordAddedAndShippedSwitchedOff(@TempDir Path base) throws Exception {
        var record = """
                {"bot_kind":"cuioss-review-bot","implementation":"pr-comment-bot","author_login":"cuioss-review-bot",
                 "trigger_token":"@cuioss-review-bot review",
                 "publish_shapes":["pr_review"],"participation_evidence":["pr_review"],
                 "participation_requires_update":false,"reviewed_sha_carrier":"body_pattern",
                 "rate_limit_class":"unknown"}
                """;
        writeMachineLevelRaw(base, record, "{\"bot_kind\":\"sourcery\",\"enabled\":false}");

        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        assertAll("The operator record is added and sourcery is off",
                () -> assertTrue(catalogue.record("cuioss-review-bot").isPresent(), "the operator record is present"),
                () -> assertTrue(catalogue.record("sourcery").isEmpty(), "the switched-off record is absent"),
                () -> assertEquals("cuioss-review-bot",
                        catalogue.record("cuioss-review-bot").orElseThrow().members().get("author_login").text()
                                .orElseThrow(), "the operator record carries its login"),
                () -> assertFalse(catalogue.keys().isEmpty(), "the effective catalogue is not empty"));
    }

    @Test
    @DisplayName("the validator refuses every malformed member and keeps the release record")
    void malformedMembersAreRefused(@TempDir Path base) throws Exception {
        var records = List.of(
                "{\"bot_kind\":\"coderabbit\",\"author_login\":\"\"}",
                "{\"bot_kind\":\"coderabbit\",\"enabled\":\"yes\"}",
                "{\"bot_kind\":\"coderabbit\",\"trigger_verbs\":[]}",
                "{\"bot_kind\":\"coderabbit\",\"trigger_verbs\":{\"incremental\":\"bad\"}}",
                "{\"bot_kind\":\"coderabbit\",\"trigger_semantics\":\"bad\"}",
                "{\"bot_kind\":\"coderabbit\",\"reviewed_sha_pattern\":5}",
                "{\"bot_kind\":\"coderabbit\",\"publish_shapes\":[\"nope\"]}",
                "{\"bot_kind\":\"coderabbit\",\"participation_evidence\":[\"nope\"]}",
                "{\"bot_kind\":\"coderabbit\",\"reviewed_sha_carrier\":\"nope\"}",
                "{\"bot_kind\":\"coderabbit\",\"rate_limit_class\":\"nope\"}",
                "{\"bot_kind\":\"coderabbit\",\"refusal_patterns\":[1]}",
                "{\"bot_kind\":\"coderabbit\",\"participation_markers\":\"x\"}",
                "{\"bot_kind\":\"coderabbit\",\"participation_markers\":[{\"pattern\":\"x\"}]}",
                "{\"bot_kind\":\"coderabbit\",\"participation_markers\":[{\"pattern\":\"x\",\"validated_on_prs\":1,\"extra\":1}]}",
                "{\"bot_kind\":\"coderabbit\",\"severity_map\":{\"a\":1}}",
                "{\"bot_kind\":\"coderabbit\",\"config_verdicts\":{}}",
                "{\"bot_kind\":\"coderabbit\",\"rate_interval_seconds\":0}",
                "{\"bot_kind\":\"coderabbit\",\"attempt_ceiling\":0}",
                "{\"bot_kind\":\"coderabbit\",\"implementation\":\"bad id!\"}",
                "{\"bot_kind\":\"coderabbit\",\"participation_requires_update\":\"yes\"}");
        writeMachineLevelRaw(base, records.toArray(String[]::new));

        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        assertAll("Every malformed record is refused",
                () -> assertEquals(records.size(), catalogue.refused().size(),
                        "every malformed record reports one finding"),
                () -> assertEquals("@coderabbitai review",
                        catalogue.record("coderabbit").orElseThrow().members().get("trigger_token").text().orElseThrow(),
                        "the release record stays in force"));
    }

    @Test
    @DisplayName("the implementations the shipped records name equal the registry's closed ids")
    void shippedRecordImplementationsEqualRegistryIds() {
        var records = ReviewBotCatalogue.parseRelease(ReviewBotCatalogue.shippedResource()).records();
        var implementations = new HashSet<String>();
        for (var record : records) {
            implementations.add(record.member("implementation").flatMap(JsonNode::text).orElseThrow(
                    () -> new AssertionError("a shipped record names no implementation")));
        }

        assertAll("Shipped registry ids",
                () -> assertFalse(records.isEmpty(), "the release ships review-bot records"),
                () -> assertEquals(ReviewBotCatalogue.descriptor().implementations(), implementations,
                        "the shipped implementations equal the registry ids"));
    }

    @Nested
    @DisplayName("the validator parity with review-bot-registry.schema.json")
    class SchemaParity {

        private static final String SCHEMA = "de/planmarshall/core/findings/review-bot-registry.schema.json";

        @Test
        @DisplayName("the validator member set and required set equal the schema's")
        void memberAndRequiredSetsEqualSchema() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));

            assertAll("Member sets",
                    () -> assertEquals(ReviewBotCatalogue.MEMBERS, new HashSet<>(properties.keySet()),
                            "the validator members equal the schema properties"),
                    () -> assertEquals(ReviewBotCatalogue.REQUIRED,
                            SchemaResource.array(schema.get("required")).stream().map(String::valueOf).toList(),
                            "required members equal the schema list"));
        }

        @Test
        @DisplayName("the rate interval and attempt ceiling bounds equal ReviewBotWindows")
        void boundsEqualReviewBotWindows() {
            var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
            var interval = SchemaResource.object(properties.get("rate_interval_seconds"));
            var ceiling = SchemaResource.object(properties.get("attempt_ceiling"));

            assertAll("ReviewBotWindows bounds",
                    () -> assertEquals(ReviewBotWindows.MAX_RATE_INTERVAL_SECONDS,
                            ((Number) interval.get("maximum")).longValue(),
                            "the interval maximum should equal the compiled maximum"),
                    () -> assertEquals(ReviewBotWindows.MAX_ATTEMPT_CEILING,
                            ((Number) ceiling.get("maximum")).longValue(),
                            "the attempt ceiling maximum equals the compiled maximum"),
                    () -> assertEquals(ReviewBotWindows.DEFAULT_ATTEMPT_CEILING,
                            ((Number) ceiling.get("default")).longValue(),
                            "the attempt ceiling default equals the compiled default"),
                    () -> assertEquals(1L, ((Number) interval.get("minimum")).longValue(),
                            "the interval minimum should be one"),
                    () -> assertEquals(1L, ((Number) ceiling.get("minimum")).longValue(),
                            "the attempt ceiling minimum should be one"));
        }

        @Test
        @DisplayName("the validator's closed sets and mention patterns equal the schema's")
        void closedSetsAndMentionPatternEqualSchema() {
            var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
            var verbs = SchemaResource.object(SchemaResource.object(properties.get("trigger_verbs")).get("properties"));

            assertAll("Closed values and mention patterns",
                    () -> assertEquals(ReviewBotCatalogue.PUBLISH_SHAPES,
                            enumValues(properties, "publish_shapes"),
                            "the publish shapes should equal the schema enum"),
                    () -> assertEquals(ReviewBotCatalogue.PARTICIPATION_EVIDENCE,
                            enumValues(properties, "participation_evidence"),
                            "the participation evidence should equal the schema enum"),
                    () -> assertEquals(ReviewBotCatalogue.REVIEWED_SHA_CARRIERS,
                            enumValues(properties, "reviewed_sha_carrier"),
                            "the reviewed SHA carriers should equal the schema enum"),
                    () -> assertEquals(ReviewBotCatalogue.TRIGGER_SEMANTICS,
                            enumValues(properties, "trigger_semantics"),
                            "the trigger semantics should equal the schema enum"),
                    () -> assertEquals(ReviewBotCatalogue.RATE_LIMIT_CLASSES,
                            enumValues(properties, "rate_limit_class"),
                            "the rate-limit classes should equal the schema enum"),
                    () -> assertEquals(ReviewBotCatalogue.MENTION.pattern(),
                            SchemaResource.object(properties.get("trigger_token")).get("pattern"),
                            "the trigger token pattern should equal the schema pattern"),
                    () -> assertEquals(ReviewBotCatalogue.MENTION.pattern(),
                            SchemaResource.object(verbs.get("incremental")).get("pattern"),
                            "the incremental verb pattern should equal the schema pattern"),
                    () -> assertEquals(ReviewBotCatalogue.MENTION.pattern(),
                            SchemaResource.object(verbs.get("full")).get("pattern"),
                            "the full verb pattern should equal the schema pattern"),
                    () -> assertEquals(ReviewBotCatalogue.BOT_KIND.pattern(),
                            SchemaResource.object(properties.get("bot_kind")).get("pattern"),
                            "the bot kind pattern should equal the schema pattern"),
                    () -> assertEquals(ReviewBotCatalogue.IMPLEMENTATION_ID.pattern(),
                            SchemaResource.object(properties.get("implementation")).get("pattern"),
                            "the implementation pattern should equal the schema pattern"));
        }

        private static Set<String> enumValues(Map<?, ?> properties, String member) {
            var schema = SchemaResource.object(properties.get(member));
            if (schema.containsKey("enum")) {
                return strings(SchemaResource.array(schema.get("enum")));
            }
            return strings(SchemaResource.array(SchemaResource.object(schema.get("items")).get("enum")));
        }

        private static Set<String> strings(List<?> values) {
            var result = new HashSet<String>();
            values.forEach(value -> result.add(String.valueOf(value)));
            return result;
        }
    }

    private static void writeMachineLevel(Path base, String botKind, String patchMember) throws Exception {
        writeMachineLevelRaw(base, "{\"bot_kind\":\"" + botKind + "\"," + patchMember + "}");
    }

    private static void writeMachineLevelRaw(Path base, String... records) throws Exception {
        var directory = Files.createDirectories(base.resolve("catalogues"));
        var content = "{\"format_version\":1,\"revision\":1,\"records\":[" + String.join(",", records) + "]}";
        Files.writeString(directory.resolve("review-bots.json"), content, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("an empty document is refused at the same member on every run")
    void firstAbsentRequiredMemberIsTheSameOnEveryRun() {
        var violation = ReviewBotCatalogue.validate(JsonNode.object(Map.of())).orElseThrow();

        assertEquals("/bot_kind", violation.pointer(), "the first absent member in order is named");
    }
}
