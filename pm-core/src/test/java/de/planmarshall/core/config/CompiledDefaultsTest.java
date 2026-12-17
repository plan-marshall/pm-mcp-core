/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.store.QualificationSettings;

/**
 * Pins the compiled default table to the key flags and to its owners (Store Schemas 07; G15, R10).
 */
@DisplayName("Compiled default table")
class CompiledDefaultsTest {

    @Test
    @DisplayName("Should hold exactly the hasCompiledDefault keys in both directions")
    void shouldHoldExactlyTheCompiledDefaultKeys() {
        var expected = EffectiveConfigKeys.all().stream().filter(EffectiveConfigKey::hasCompiledDefault)
                .map(EffectiveConfigKey::key).collect(Collectors.toCollection(TreeSet::new));
        var actual = CompiledDefaults.rows().stream().map(row -> row.key().key())
                .collect(Collectors.toCollection(TreeSet::new));

        assertEquals(25, expected.size(), "The key table should mark 25 compiled defaults");
        assertEquals(25, CompiledDefaults.rows().size(), "The table should hold 25 compiled default rows");
        assertEquals(expected, actual, "The table keys should equal the compiled-default flags");
        assertEquals(Set.of("review-bot-windows.floor_seconds"), CompiledDefaults.pinnedConstants().keySet(),
                "The pinned part should hold the one floor constant");
    }

    @Test
    @DisplayName("Should carry every owner value of the table")
    void shouldCarryEveryOwnerValue() {
        var expected = new LinkedHashMap<String, JsonNode>();
        expected.put("project.branch_prefix", JsonNode.string("feature/"));
        expected.put("project.issues.write_back", JsonNode.bool(false));
        expected.put("project.review.currency", JsonNode.string("after_last_push"));
        expected.put("project.review.operator_paths", JsonNode.array(List.of()));
        expected.put("project.review.optional_bots", JsonNode.array(List.of()));
        expected.put("workflow.plan.phase-1-init.minimum_lane", JsonNode.string("light"));
        expected.put("workflow.plan.phase-2-refine.compatibility", JsonNode.string("breaking"));
        expected.put("workflow.plan.phase-2-refine.simplicity", JsonNode.string("lean"));
        expected.put("workflow.plan.phase-5-execute.per_deliverable_verbs",
                JsonNode.array(List.of(JsonNode.string("compile"), JsonNode.string("module-tests"))));
        expected.put("local-config.cleanup.plans_after_days", JsonNode.integer(30));
        expected.put("local-config.cleanup.epics_after_days", JsonNode.integer(30));
        expected.put("local-config.cleanup.logs_after_days", JsonNode.integer(30));
        expected.put("local-config.epic.auto_start", JsonNode.bool(true));
        expected.put("local-config.epic.overlap_max_files", JsonNode.integer(0));
        expected.put("local-config.epic.parallelization_scope", JsonNode.integer(1));
        expected.put("local-config.qualification.agreement_level",
                JsonNode.integer(QualificationSettings.DEFAULT_AGREEMENT_LEVEL));
        expected.put("local-config.qualification.allowed_gap",
                JsonNode.integer(QualificationSettings.DEFAULT_ALLOWED_GAP));
        expected.put("local-config.qualification.skip_roles", JsonNode.array(List.of()));
        expected.put("local-config.qualification.skip_decisions", JsonNode.bool(false));
        expected.put("local-config.commit_trailer", JsonNode.object(Map.of("name", JsonNode.string("plan-marshall"),
                "email", JsonNode.string("noreply@cuioss.de"))));
        expected.put("local-config.envelope_budget_tokens", JsonNode.integer(400_000));
        expected.put("local-config.retention.task_records_days", JsonNode.integer(5));
        expected.put("local-config.retention.retired_lesson_bodies_days", JsonNode.integer(0));
        expected.put("local-config.retention.arch_constraint_quiet_days", JsonNode.integer(90));
        expected.put("local-config.retention.workspace_rows_days", JsonNode.integer(90));
        var actual = new LinkedHashMap<String, JsonNode>();
        CompiledDefaults.rows().forEach(row -> actual.put(row.key().key(), row.value()));

        assertEquals(expected, actual, "Every table row should equal its owner value");
        assertEquals(EffectiveRole.COMPILED_CONTEXT_BUDGET,
                CompiledDefaults.valueOf("local-config.envelope_budget_tokens").orElseThrow().integerValue()
                        .orElseThrow(),
                "EffectiveRole's constant should equal the table row");
        assertEquals(400_000, CompiledDefaults.valueOf("local-config.envelope_budget_tokens").orElseThrow()
                .integerValue().orElseThrow(), "The envelope fallback should be 400000 tokens");
    }

    @Test
    @DisplayName("Should carry the schema default of every schema owned row")
    void shouldCarryTheSchemaDefaultOfEverySchemaOwnedRow() {
        var defaults = new LinkedHashMap<String, JsonNode>();
        collectDefaults("de/planmarshall/core/config/config-project.schema.json", "project", defaults);
        collectDefaults("de/planmarshall/core/config/config-workflow.schema.json", "workflow", defaults);
        collectDefaults("de/planmarshall/core/config/local-config.schema.json", "local-config", defaults);
        collectSettingsDefaults("de/planmarshall/core/config/local-config.schema.json", "local-config", defaults);
        // Rows owned by the machine schema (pm-runtime, not on this module's test classpath) and by prose or code
        // constants are named here, so every non-schema owner is stated in the test.
        var namedNonSchemaOwners = new LinkedHashMap<String, String>();
        namedNonSchemaOwners.put("project.review.operator_paths",
                "EffectiveConfigKeysSchemaParityTest.PROSE_DEFAULTS");
        namedNonSchemaOwners.put("project.review.optional_bots",
                "EffectiveConfigKeysSchemaParityTest.PROSE_DEFAULTS");
        namedNonSchemaOwners.put("workflow.plan.phase-5-execute.per_deliverable_verbs",
                "EffectiveConfigKeysSchemaParityTest.PROSE_DEFAULTS");
        namedNonSchemaOwners.put("local-config.cleanup.plans_after_days", "machine-config.schema.json");
        namedNonSchemaOwners.put("local-config.cleanup.epics_after_days", "machine-config.schema.json");
        namedNonSchemaOwners.put("local-config.cleanup.logs_after_days", "machine-config.schema.json");
        namedNonSchemaOwners.put("local-config.qualification.agreement_level",
                "QualificationSettings.DEFAULT_AGREEMENT_LEVEL (80)");
        namedNonSchemaOwners.put("local-config.qualification.allowed_gap",
                "QualificationSettings.DEFAULT_ALLOWED_GAP (5)");
        namedNonSchemaOwners.put("local-config.commit_trailer",
                "EffectiveConfigKeysSchemaParityTest.PROSE_DEFAULTS");
        namedNonSchemaOwners.put("local-config.envelope_budget_tokens",
                "EnvelopeBudget.COMPILED_FALLBACK_TOKENS (400000), EffectiveRole.COMPILED_CONTEXT_BUDGET (400000), " +
                        "EffectiveConfigKeysSchemaParityTest.PROSE_DEFAULTS");
        namedNonSchemaOwners.put("local-config.retention.task_records_days",
                "CleanupSettings.DEFAULT_TASK_RECORDS_DAYS (5)");
        namedNonSchemaOwners.put("local-config.retention.retired_lesson_bodies_days",
                "CleanupSettings.DEFAULT_RETIRED_LESSON_BODIES_DAYS (0)");
        namedNonSchemaOwners.put("local-config.retention.arch_constraint_quiet_days",
                "CleanupSettings.DEFAULT_ARCH_CONSTRAINT_QUIET_DAYS (90)");
        namedNonSchemaOwners.put("local-config.retention.workspace_rows_days",
                "CleanupSettings.DEFAULT_WORKSPACE_ROWS_DAYS (90)");

        for (var row : CompiledDefaults.rows()) {
            var key = row.key().key();
            if (defaults.containsKey(key)) {
                assertEquals(defaults.get(key), row.value(),
                        "The row of " + key + " should equal its schema default");
            } else {
                assertTrue(namedNonSchemaOwners.containsKey(key),
                        "A row without a schema default should be named as prose or code: " + key);
                assertEquals(namedNonSchemaOwners.get(key), row.owner(),
                        "The non-schema owner of " + key + " should be named");
            }
        }
        for (var key : defaults.keySet()) {
            assertTrue(CompiledDefaults.holds(key), "Every schema default should have a table row: " + key);
        }
    }

    private static void collectDefaults(String resource, String stem, LinkedHashMap<String, JsonNode> defaults) {
        var schema = SchemaResource.load(resource);
        var properties = schema.get("properties");
        if (properties instanceof Map<?, ?> map) {
            collectProperties(map, stem, defaults);
        }
    }

    private static void collectSettingsDefaults(String resource, String stem,
            LinkedHashMap<String, JsonNode> defaults) {
        var schema = SchemaResource.load(resource);
        var defs = schema.get("$defs");
        if (defs instanceof Map<?, ?> defsMap && defsMap.get("settings") instanceof Map<?, ?> settings
                && settings.get("properties") instanceof Map<?, ?> properties) {
            collectProperties(properties, stem, defaults);
        }
    }

    private static void collectProperties(Map<?, ?> properties, String prefix,
            LinkedHashMap<String, JsonNode> defaults) {
        for (var entry : properties.entrySet()) {
            var name = String.valueOf(entry.getKey());
            var node = (Map<?, ?>) entry.getValue();
            var key = prefix + "." + name;
            if (node.containsKey("default")) {
                defaults.put(key, toJsonNode(node.get("default")));
            }
            if (node.get("properties") instanceof Map<?, ?> nested) {
                collectProperties(nested, key, defaults);
            }
        }
    }

    private static JsonNode toJsonNode(Object value) {
        if (value instanceof Map<?, ?> map) {
            var members = new LinkedHashMap<String, JsonNode>();
            map.forEach((key, element) -> members.put(String.valueOf(key), toJsonNode(element)));
            return JsonNode.object(members);
        }
        if (value instanceof List<?> list) {
            return JsonNode.array(list.stream().map(CompiledDefaultsTest::toJsonNode).toList());
        }
        if (value instanceof Boolean bool) {
            return JsonNode.bool(bool);
        }
        if (value instanceof Number number) {
            return JsonNode.integer(number.longValue());
        }
        if (value instanceof String text) {
            return JsonNode.string(text);
        }
        throw new IllegalArgumentException("A schema default is a JSON value: " + value);
    }

    @Test
    @DisplayName("Should hold the Timeouts row review-bot-windows literal 3600 floor")
    void shouldHoldTheReviewRateWindowFloor3600() {
        assertEquals(3600L, CompiledDefaults.REVIEW_RATE_WINDOW_FLOOR_SECONDS,
                "The floor constant should equal the Timeouts 3600 literal");
        assertEquals(Map.of(CompiledDefaults.RATE_WINDOW_FLOOR_KEY, 3600L), CompiledDefaults.pinnedConstants(),
                "The pinned table should hold only the floor constant");
    }

    @Test
    @DisplayName("Should change the digest on a changed value but not on row reorder")
    void shouldChangeDigestOnValueChangeAndNotOnReorder() {
        var original = CompiledDefaults.rows();
        var reversed = new ArrayList<>(original);
        Collections.reverse(reversed);
        var changed = new ArrayList<>(original);
        changed.set(0, new CompiledDefaults.Row(original.getFirst().key(), JsonNode.string("trunk/"),
                original.getFirst().owner()));

        assertEquals(CompiledDefaults.digest(original), CompiledDefaults.digest(reversed),
                "A reordered construction should keep the same digest");
        assertNotEquals(CompiledDefaults.digest(original), CompiledDefaults.digest(changed),
                "A changed default value should change the digest");
        assertTrue(CompiledDefaults.digest().matches("[0-9a-f]{64}"), "The digest should be 64 hex digits");
    }

    @Test
    @DisplayName("Should resolve no concrete wildcard key of a removed upstream_mcp row")
    void shouldResolveAConcreteWildcardKey() {
        var concrete = "local-config.upstream_mcp.servers.example.connect_timeout_seconds";

        assertTrue(CompiledDefaults.valueOf(concrete).isEmpty(),
                "A concrete wildcard key of a removed row should be absent");
        assertTrue(CompiledDefaults.valueOf("project.base_branch").isEmpty(),
                "A key without a compiled default should be absent");
    }
}
