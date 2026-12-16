/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * {@link ProfileValidator} keeps parity with the schema of Harness Profiles § Normative Harness Profile JSON Schema
 * where the two are built: the document the validator accepts is the file's required member set, the schema version is
 * the validator's, and the validator's usage figures are the file's minus the one member it does not implement. The
 * file is {@code harness-profile-v1.schema.json} in {@code pm-core/src/main/resources/de/planmarshall/core/profile/},
 * read through {@link SchemaResource}. The deviations are pinned, each with its owner:
 * {@code headless.loaded} (owned by the {@code client-profile-measured-values} package) is required by the file and
 * not implemented; {@code headless.inline_settings} is implemented (PLAN-CL-72). {@code headless.readable_paths} is
 * implemented: the validator accepts and validates it, but does not require it until the five shipped documents of
 * {@code pm-api} can carry it, so the deviation is a requiredness one (owned by the
 * {@code job-confinement-and-environment} package; flip the pin when that repository ships the member).
 * {@code headless.usage.accumulation} is implemented (PLAN-V2-147), and the deviation that remains in the usage block is a
 * requiredness one: the file requires {@code accumulation} and the validator accepts a document without it, because the
 * five shipped documents of {@code pm-api} omit it (ADR core-profile/020). The
 * usage member {@code model} is implemented beside the
 * seven figures. The id member is no longer a deviation: the validator's
 * canonical member is the file's {@code harness_id}, and the {@code client_id} of a document written before the rename
 * is read beside it, never instead of it. The comparison is structural: the file's relative
 * {@code $ref} to
 * {@code endpoint-profile.json} is not resolved here, and the validator's demand for each required member is the generic
 * required check, not a per-member case. The file also requires the three members the validator does not implement, so
 * the validator's own document cannot be validated against the file; the rejecting control therefore runs through the
 * validator. The member names are the wire format; they are literals here for that reason.
 */
// The refusal is the validator's own call, which the asserting lambda cannot express as one invocation.
@SuppressWarnings("java:S5778")
@DisplayName("Harness profile schema parity")
class HarnessProfileSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/profile/harness-profile-v1.schema.json";
    private static final String ID_MEMBER = "harness_id";
    private static final String READER_ID_MEMBER = "client_id";
    private static final Set<String> UNIMPLEMENTED_HEADLESS = Set.of("loaded");
    /** Required by the file, accepted but not required by the validator until the shipped pm-api profiles carry it. */
    private static final Set<String> OPTIONAL_UNTIL_API_SHIPS = Set.of("readable_paths");
    private static final Set<String> UNIMPLEMENTED_USAGE = Set.of();

    @Test
    @DisplayName("the file's required members are the document the validator accepts")
    void membersAreTheValidatedDocument() {
        var schema = SchemaResource.load(SCHEMA);
        var required = names(SchemaResource.array(schema.get("required")));
        var document = document();

        assertAll(
                () -> assertEquals(Set.copyOf(required), Set.copyOf(names(document.keySet())),
                        "The document's members are the file's"),
                () -> assertDoesNotThrow(HarnessProfileSchemaParityTest::validate,
                        "The validator accepts its own document"));
    }

    @Test
    @DisplayName("the validator refuses a member the file does not declare")
    void undeclaredMemberRefused() {
        var document = new String(ProfileFixtures.validBytes(), UTF_8).replaceFirst("\\{", "{\"undeclared\": 1,");
        var documentBytes = document.getBytes(UTF_8);
        var rules = ProfileRules.none();

        assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(documentBytes, "profiles/acme-cli.json", rules),
                "The validator refuses an undeclared member");
    }

    @Test
    @DisplayName("the id member is pinned: the file names the harness, the validator the client")
    void idMemberDrift() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));

        assertAll(
                () -> assertTrue(properties.containsKey(ID_MEMBER), "The file names the id as the harness does"),
                () -> assertFalse(properties.containsKey(READER_ID_MEMBER), "The file does not name the reader's id"));
    }

    @Test
    @DisplayName("the schema version is the validator's")
    void schemaVersion() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));

        assertEquals(ProfileValidator.SCHEMA_VERSION,
                ((Number) SchemaResource.object(properties.get("schema_version")).get("const")).intValue(),
                "The schema version is the validator's");
    }

    @Test
    @DisplayName("the headless members the validator does not implement are pinned")
    void headlessDrift() {
        var headless = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"))
                .get("headless"));
        var declared = SchemaResource.object(headless.get("properties"));
        var fixture = SchemaResource.object(document().get("headless"));
        var missing = new TreeSet<>(names(SchemaResource.array(headless.get("required"))));
        missing.removeAll(names(fixture.keySet()));
        var undeclared = new TreeSet<>(names(fixture.keySet()));
        undeclared.removeAll(names(declared.keySet()));
        var pinned = new TreeSet<>(UNIMPLEMENTED_HEADLESS);
        pinned.addAll(OPTIONAL_UNTIL_API_SHIPS);

        assertAll(
                () -> assertEquals(Set.copyOf(pinned), Set.copyOf(missing),
                        "The omitted required members are the pinned ones"),
                () -> assertEquals(Set.of(), undeclared, "Every fixture member is declared in the file"));
    }

    @Test
    @DisplayName("the usage figures the validator implements are the file's minus the pinned one")
    void usageDrift() {
        var headless = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"))
                .get("headless"));
        var usage = SchemaResource.object(SchemaResource.object(headless.get("properties")).get("usage"));
        var required = new TreeSet<>(names(SchemaResource.array(usage.get("required"))));
        required.removeAll(ProfileStages.USAGE_MEMBERS);
        var fixtureUsage = SchemaResource.object(SchemaResource.object(document().get("headless")).get("usage"));

        assertAll(
                () -> assertEquals(Set.copyOf(ProfileStages.USAGE_MEMBERS), Set.copyOf(names(fixtureUsage.keySet())),
                        "The fixture names the reader's figures"),
                () -> assertEquals(UNIMPLEMENTED_USAGE, Set.copyOf(required),
                        "The unimplemented usage members are the pinned one"));
    }

    @Test
    @DisplayName("the optional headless members and the bounds of the token members are the validator's")
    void optionalHeadlessMembersAndMaximum() {
        var headless = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"))
                .get("headless"));
        var declared = SchemaResource.object(headless.get("properties"));
        var optional = new TreeSet<>(names(declared.keySet()));
        optional.removeAll(names(SchemaResource.array(headless.get("required"))));
        var budget = SchemaResource.object(declared.get("context_budget_tokens"));
        var threshold = SchemaResource.object(
                SchemaResource.object(declared.get("long_context_thresholds")).get("additionalProperties"));

        assertAll(
                () -> assertEquals(ProfileValidator.HEADLESS_OPTIONAL, Set.copyOf(optional),
                        "The optional headless members are the validator's"),
                () -> assertEquals(10_000, ((Number) budget.get("minimum")).intValue(),
                        "The budget minimum is the validator's"),
                () -> assertEquals(Integer.MAX_VALUE, ((Number) budget.get("maximum")).longValue(),
                        "The budget maximum is the integer maximum"),
                () -> assertEquals(10_000, ((Number) threshold.get("minimum")).intValue(),
                        "The threshold minimum is the validator's"),
                () -> assertEquals(Integer.MAX_VALUE, ((Number) threshold.get("maximum")).longValue(),
                        "The threshold maximum is the integer maximum"));
    }

    @Test
    @DisplayName("the accumulation is required by the file and optional for the shipped documents")
    void accumulationIsOptional() {
        var withoutAccumulation = ProfileFixtures.valid().remove("/headless/usage/accumulation").bytes();
        var wrongAccumulation = ProfileFixtures.valid().set("/headless/usage/accumulation", "per_request").bytes();
        var usage = SchemaResource.object(SchemaResource.object(SchemaResource.object(
                SchemaResource.load(SCHEMA).get("properties")).get("headless")).get("properties")).get("usage");
        var required = new TreeSet<>(names(SchemaResource.array(SchemaResource.object(usage).get("required"))));

        assertAll(
                () -> assertTrue(required.contains("accumulation"), "the file requires the accumulation"),
                () -> assertDoesNotThrow(() -> ProfileValidator.validate(withoutAccumulation,
                                "profiles/acme-cli.json", ProfileRules.none()),
                        "a document without the member is accepted"),
                () -> assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(wrongAccumulation,
                                "profiles/acme-cli.json", ProfileRules.none()),
                        "an unknown accumulation is refused"));
    }

    @Test
    @DisplayName("the schema's idiom dispositions are the shared vocabulary")
    void idiomDispositionsMatchTheSchema() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var toolsProperties = SchemaResource.object(SchemaResource.object(properties.get("tools")).get("properties"));
        var idioms = SchemaResource.object(toolsProperties.get("idioms"));
        var idiomProperties = SchemaResource.object(
                SchemaResource.object(idioms.get("additionalProperties")).get("properties"));
        var disposition = SchemaResource.object(idiomProperties.get("disposition"));
        var declared = names(SchemaResource.array(disposition.get("enum")));

        assertEquals(Set.copyOf(declared), Set.copyOf(IdiomDisposition.wireNames()),
                "The schema's dispositions are the shared vocabulary");
    }

    private static Map<?, ?> document() {
        return SchemaResource.object(SchemaResource.parse(new String(ProfileFixtures.validBytes(), UTF_8)));
    }

    private static void validate() {
        ProfileValidator.validate(ProfileFixtures.validBytes(), "profiles/acme-cli.json", ProfileRules.none());
    }

    private static List<String> names(Iterable<?> values) {
        var names = new ArrayList<String>();
        values.forEach(value -> names.add(String.valueOf(value)));
        return names;
    }
}
