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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link MachineConfigurationCodec} keeps parity with the schema of Store Schemas § Machine Configuration Store: a
 * document the codec creates carries exactly the members the schema requires, in schema order, its provider keys and
 * variant values are the schema's closed lists, and its defaults and its format version are the schema's. The codec
 * owns {@code providers}, {@code sources.documents_mode}, {@code cleanup}, {@code plan_defaults}, {@code transcribe}
 * and {@code ecosystems} and copies every other member through, so the parity is stated over the document it creates,
 * not over the members the owner may add. The schema is the file
 * {@code machine-config.schema.json} beside the codec in
 * {@code pm-runtime/src/main/resources/de/planmarshall/runtime/config/}, read from the class path through
 * {@link SchemaResource}.
 */
@EnableGeneratorController
@DisplayName("Machine configuration schema parity")
class MachineConfigurationSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/runtime/config/machine-config.schema.json";

    @Test
    @DisplayName("a created document has exactly the members the schema requires, in schema order")
    void createdDocumentMembers() {
        var schema = SchemaResource.load(SCHEMA);
        var properties = SchemaResource.object(schema.get("properties"));
        var created = document(MachineConfigurationCodec.create(ProviderDefaults.none()));

        assertAll(
                () -> assertEquals(names(SchemaResource.array(schema.get("required"))), names(created.keySet()),
                        "The created members are the required ones in order"),
                () -> assertEquals(SchemaResource.object(properties.get("format_version")).get("const"),
                        created.get("format_version"), "The format version is the schema const"),
                () -> assertEquals(SchemaResource.object(properties.get("max_build_slots")).get("default"),
                        created.get("max_build_slots"), "The build slot default is the schema's"),
                () -> assertEquals(SchemaResource.object(properties.get("lsp_idle_timeout_seconds")).get("default"),
                        created.get("lsp_idle_timeout_seconds"), "The LSP timeout default is the schema's"));
    }

    @Test
    @DisplayName("the providers member is the schema's and names the closed provider list")
    void providersMember() {
        var schema = SchemaResource.load(SCHEMA);
        var defaults = new ProviderDefaults(Map.of(Provider.GITHUB,
                ProviderDefault.verified(new VerificationResult(true, Instant.EPOCH,
                        List.of(new VerificationResult.Check("origin", true))), ProviderVariant.CLI)
                        .withCredentialKey("github")));
        var created = document(MachineConfigurationCodec.create(defaults));
        var providers = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("providers"));
        var written = SchemaResource.object(SchemaResource.object(created.get("providers")).get("github"));
        var expected = new ArrayList<>(names(SchemaResource.array(schema.get("required"))));
        expected.add("providers");

        assertEquals(expected, names(created.keySet()), "The providers follow the required members");
        var propertyNames = SchemaResource.object(providers.get("propertyNames"));
        assertAll("The provider keys are bounded by provider_id grammar",
                () -> assertFalse(propertyNames.containsKey("enum"), "the schema no longer fixes the five names"),
                () -> assertTrue(propertyNames.containsKey("pattern"), "the provider keys carry a pattern"));
        assertAll(
                () -> assertEquals(Boolean.TRUE, written.get("available"), "The provider is recorded available"),
                () -> assertEquals("cli", written.get("variant"), "The written variant is the cli one"),
                () -> assertEquals("github", written.get("credential_key"), "The written key names the entry"));
    }

    @Test
    @DisplayName("the ecosystems member is the schema's closed array of ecosystem ids")
    void ecosystemsMember() {
        var schema = SchemaResource.load(SCHEMA);
        var properties = SchemaResource.object(schema.get("properties"));
        var ecosystems = SchemaResource.object(properties.get("ecosystems"));
        var items = SchemaResource.object(ecosystems.get("items"));
        var contains = SchemaResource.object(ecosystems.get("contains"));
        var other = CoreGenerators.lowerCaseWords(2, 10).next();
        var created = document(MachineConfigurationCodec.createEcosystems(Set.of("general", other)));

        assertAll(
                () -> assertEquals("array", ecosystems.get("type"), "the ecosystems member is an array"),
                () -> assertEquals(Boolean.TRUE, ecosystems.get("uniqueItems"), "the ecosystems array is unique"),
                () -> assertEquals(MachineConfigurationCodec.ECOSYSTEM_ID_PATTERN, items.get("pattern"),
                        "the ecosystem id grammar is the schema pattern"),
                () -> assertEquals("general", contains.get("const"), "the array always holds general"),
                () -> assertEquals(List.of("general"), SchemaResource.array(ecosystems.get("default")),
                        "the absent member uses general alone"),
                () -> assertEquals(List.of("general", other), SchemaResource.array(created.get("ecosystems")),
                        "the codec writes the general ecosystem and the other one"),
                () -> assertFalse(names(SchemaResource.array(schema.get("required"))).contains("ecosystems"),
                        "the optional ecosystems member is no required one"));
    }

    /**
     * The schema closes the document with {@code additionalProperties: false} and carries no member the section does
     * not name. This module's test scope carries no JSON-schema validator (CLAUDE.md forbids adding the dependency), so
     * the refusal of an undeclared key is asserted structurally here; the codec's refusal of one is
     * {@link ClosedMembers}.
     */
    @Test
    @DisplayName("the closed schema carries ecosystems and an unnamed key stays outside it")
    void undeclaredKeyIsNotACarriedMember() {
        var schema = SchemaResource.load(SCHEMA);
        var properties = SchemaResource.object(schema.get("properties"));

        assertAll(
                () -> assertTrue(properties.containsKey("ecosystems"),
                        "the ecosystems member is the schema's"),
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the schema closes the document"),
                () -> assertFalse(properties.containsKey("ecosystems_unlisted"),
                        "an unnamed key is no schema member"));
    }

    @Test
    @DisplayName("the variant values and the format version are those of the schema")
    void variantAndVersion() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var provider = SchemaResource.object(
                SchemaResource.object(properties.get("providers")).get("additionalProperties"));
        var variant = SchemaResource.object(SchemaResource.object(provider.get("properties")).get("variant"));

        assertEquals(Arrays.stream(ProviderVariant.values()).map(ProviderVariant::wireName).toList(),
                names(SchemaResource.array(variant.get("enum"))), "The variant values are the schema's");
        assertEquals(MachineConfigurationCodec.FORMAT_VERSION,
                ((Number) SchemaResource.object(properties.get("format_version")).get("const")).intValue(),
                "The format version is the schema const");
    }

    @Test
    @DisplayName("the defaults of the codec are the schema's defaults")
    void defaults() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));

        assertEquals(MachineConfigurationCodec.DEFAULT_MAX_BUILD_SLOTS,
                ((Number) SchemaResource.object(properties.get("max_build_slots")).get("default")).intValue(),
                "The build slot default is the schema's");
        assertEquals(MachineConfigurationCodec.DEFAULT_LSP_IDLE_TIMEOUT_SECONDS,
                ((Number) SchemaResource.object(properties.get("lsp_idle_timeout_seconds")).get("default")).intValue(),
                "The LSP timeout default is the schema's");
    }

    @Test
    @DisplayName("the settings bounds of the codec are the schema's")
    void settingsBounds() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var buildSlots = SchemaResource.object(properties.get("max_build_slots"));
        var lspIdleTimeout = SchemaResource.object(properties.get("lsp_idle_timeout_seconds"));

        assertAll(
                () -> assertEquals(MachineConfigurationCodec.MIN_BUILD_SLOTS,
                        ((Number) buildSlots.get("minimum")).intValue(), "the lowest build slot count is the schema's"),
                () -> assertEquals(MachineConfigurationCodec.MAX_BUILD_SLOTS,
                        ((Number) buildSlots.get("maximum")).intValue(), "the highest build slot count is the schema's"),
                () -> assertEquals(MachineConfigurationCodec.MIN_LSP_IDLE_TIMEOUT_SECONDS,
                        ((Number) lspIdleTimeout.get("minimum")).intValue(),
                        "the lowest LSP idle timeout is the schema's"));
    }

    @Test
    @DisplayName("the documents mode and its default are the schema's")
    void documentsMode() {
        var sources = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"))
                .get("sources"));
        var mode = SchemaResource.object(SchemaResource.object(sources.get("properties")).get("documents_mode"));

        assertAll(
                () -> assertEquals(Arrays.stream(DocumentsMode.values()).map(DocumentsMode::wireName).toList(),
                        names(SchemaResource.array(mode.get("enum"))), "the documents modes are the schema's list"),
                () -> assertEquals(DocumentsMode.DEFAULT.wireName(), mode.get("default"),
                        "the default documents mode is the schema's"));
    }

    @Test
    @DisplayName("the cleanup durations and their bounds are the schema's")
    void cleanup() {
        var schema = SchemaResource.load(SCHEMA);
        var cleanup = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("cleanup"));
        var properties = SchemaResource.object(cleanup.get("properties"));
        var duration = SchemaResource.object(SchemaResource.object(schema.get("$defs")).get("cleanup_duration"));
        var days = SchemaResource.object(SchemaResource.array(duration.get("oneOf")).getFirst());
        var reminder = SchemaResource.object(properties.get("remind_after_days"));
        var created = document(MachineConfigurationCodec.createCleanup(CleanupDurations.defaults()));
        var written = SchemaResource.object(created.get("cleanup"));

        assertAll(
                () -> assertEquals(names(properties.keySet()), names(written.keySet()),
                        "the written cleanup members are the schema's"),
                () -> assertEquals(CleanupDuration.MIN_DAYS, ((Number) days.get("minimum")).intValue(),
                        "the lowest cleanup duration is the schema's"),
                () -> assertEquals(CleanupDuration.DEFAULT_DAYS, ((Number) duration.get("default")).intValue(),
                        "the default cleanup duration is the schema's"),
                () -> assertEquals(CleanupDurations.MIN_REMIND_DAYS, ((Number) reminder.get("minimum")).intValue(),
                        "the lowest reminder interval is the schema's"),
                () -> assertEquals(CleanupDurations.DEFAULT_REMIND_DAYS,
                        ((Number) reminder.get("default")).intValue(),
                        "the default reminder interval is the schema's"));
    }

    @Test
    @DisplayName("the plan defaults and their variants are the schema's")
    void planDefaults() {
        var schema = SchemaResource.load(SCHEMA);
        var defaults = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("plan_defaults"));
        var properties = SchemaResource.object(defaults.get("properties"));
        var created = document(MachineConfigurationCodec.createPlanDefaults(PlanDefaults.shipped()));
        var written = SchemaResource.object(created.get("plan_defaults"));

        assertAll(
                () -> assertEquals(names(PlanDefaults.KEYS), names(properties.keySet()),
                        "the plan default keys are the schema's"),
                () -> assertEquals(PlanDefaults.LANDING_VARIANTS,
                        names(SchemaResource.array(SchemaResource.object(properties.get("landing")).get("enum"))),
                        "the landing variants are the schema's"),
                () -> assertEquals(PlanDefaults.METHOD_VARIANTS,
                        names(SchemaResource.array(SchemaResource.object(properties.get("method")).get("enum"))),
                        "the method variants are the schema's"),
                () -> assertEquals(PlanDefaults.ASKING_VARIANTS,
                        names(SchemaResource.array(SchemaResource.object(properties.get("asking")).get("enum"))),
                        "the asking variants are the schema's"),
                () -> assertEquals(PlanDefaults.POSTURES,
                        names(SchemaResource.array(SchemaResource.object(properties.get("posture")).get("enum"))),
                        "the postures are the schema's"),
                () -> assertEquals(PlanDefaults.shipped().landing(), written.get("landing"),
                        "the shipped landing is the member the codec writes"),
                () -> assertEquals(PlanDefaults.shipped().method(), written.get("method"),
                        "the shipped method is the member the codec writes"),
                () -> assertEquals(PlanDefaults.shipped().asking(), written.get("asking"),
                        "the shipped asking is the member the codec writes"),
                () -> assertFalse(written.containsKey("posture"),
                        "a shipped posture stays absent, as the schema's optional one"));
    }

    /**
     * The schema closes the document with {@code additionalProperties: false}, and the strict reader holds the same
     * set: every member the schema names is read or copied, any other one is refused by its name. No JSON-schema
     * validator is in the module's test scope, so the two are compared through the codec's own answers.
     */
    @Nested
    @DisplayName("The closed set of top-level members")
    class ClosedMembers {

        private static final Path FILE = Path.of("machine-config.json");

        /** One value the schema admits for every member it names, in the schema's order. */
        private static final String EVERY_MEMBER = """
                {"format_version":1,"revision":7,"max_build_slots":2,"model_slots":3,"lsp_idle_timeout_seconds":60,\
                "lsp_start_timeout_seconds":120,"lsp_request_timeout_seconds":60,"max_lsp_instances":3,\
                "drain_timeout_seconds":600,"escalation_cap_seconds":1800,"progress_wait_max_seconds":1800,\
                "audit_rotation":{"max_days":30},"harness_profiles":{},"proxy":{"https_proxy":"http://proxy:3128"},\
                "web":{"enabled":false},"language":{"interface":"en"},"diagrams":{"format":"text"},\
                "ecosystems":["general"],"harnesses":{"default":"harness-one"},"credentials":{"store":"os"},\
                "providers":{"github":{"available":false,"variant":"native"}},\
                "plan_defaults":{"landing":"landing.main","method":"%s","asking":"%s"},\
                "sources":{"documents_mode":"copy"},"cleanup":{"plans_after_days":30,"epics_after_days":30,\
                "logs_after_days":30,"reports_after_days":30,"unenrolled_after_days":30,"remind_after_days":3},\
                "console":{"notify":true},"transcribe":{"methods":[]},"project_defaults":{}}"""
                .formatted(PlanDefaults.shipped().method(), PlanDefaults.shipped().asking());

        @Test
        @DisplayName("an undeclared top-level member is refused by its name, on a read and on a write")
        void undeclaredMemberIsRefused() {
            var undeclared = "undeclared_" + CoreGenerators.lowerCaseWords(3, 12).next();
            var document = EVERY_MEMBER.replace("\"console\":", "\"" + undeclared + "\":{\"kept\":true},\"console\":")
                    .getBytes(UTF_8);

            var read = assertThrows(StoreRefusal.class, () -> MachineConfigurationCodec.read(FILE, document),
                    "a read refuses the undeclared member");
            var none = ProviderDefaults.none();
            var written = assertThrows(StoreRefusal.class,
                    () -> MachineConfigurationCodec.write(FILE, document, none, 8),
                    "a write refuses the undeclared member");

            assertAll("the refusals name the member",
                    () -> assertTrue(read.getMessage().contains(undeclared), "the refused read names the member"),
                    () -> assertTrue(written.getMessage().contains(undeclared), "the refused write names the member"),
                    () -> assertEquals(Boolean.FALSE, SchemaResource.load(SCHEMA).get("additionalProperties"),
                            "the schema closes the document as well"));
        }

        @Test
        @DisplayName("a document with every member the schema names is read and written back unchanged")
        void everyDeclaredMemberIsKept() {
            var document = EVERY_MEMBER.getBytes(UTF_8);
            var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));

            var read = MachineConfigurationCodec.read(FILE, document);
            var written = MachineConfigurationCodec.write(FILE, document, read.providers(), read.revision());

            assertAll("the declared members",
                    () -> assertEquals(names(properties.keySet()), names(document(document).keySet()),
                            "the document holds every declared member"),
                    () -> assertEquals(EVERY_MEMBER, new String(written, UTF_8),
                            "every declared member is written back"));
        }

        @Test
        @DisplayName("the schema admits an http:// proxy and refuses an https:// one, as the proxy selector does")
        void proxyIsHttpOnly() {
            var proxy = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"))
                    .get("proxy"));
            var address = SchemaResource.object(SchemaResource.object(proxy.get("properties")).get("https_proxy"));
            var pattern = Pattern.compile(String.valueOf(address.get("pattern")));
            var host = CoreGenerators.lowerCaseWords(3, 12).next() + ":3128";

            assertAll("the scheme of the proxy",
                    () -> assertFalse(pattern.matcher("https://" + host).find(), "an https:// proxy is refused"),
                    () -> assertTrue(pattern.matcher("http://" + host).find(), "an http:// proxy is admitted"),
                    () -> assertFalse(pattern.matcher("http://user@" + host).find(), "user information is refused"),
                    () -> assertFalse(pattern.matcher("http://" + host + "?q").find(),
                            "a query in the address is refused"),
                    () -> assertFalse(pattern.matcher("http://" + host + "#f").find(),
                            "a fragment in the address is refused"));
        }
    }

    private static Map<?, ?> document(byte[] written) {
        return SchemaResource.object(SchemaResource.parse(new String(written, UTF_8)));
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }
}
