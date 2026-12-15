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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonNode;

/**
 * The compiled default table of Store Schemas 07 (PM-EXT-6): one row per effective configuration key whose
 * {@link EffectiveConfigKey#hasCompiledDefault()} is {@code true}, and the one specification-pinned constant that is no
 * effective key.
 * <p>
 * Every value is copied from its owner, never invented: a schema {@code default} keyword, a prose default the parity
 * test classifies, or a code constant of the module that owns the value. The owner is named on every row. The table is
 * a separate class beside {@link EffectiveConfigKeys}, pinned to the key flags and to its owners by
 * {@code CompiledDefaultsTest} and the per-module owner pin tests.
 * <p>
 * The second part holds exactly one specification-pinned constant, the review rate-window floor
 * {@value #REVIEW_RATE_WINDOW_FLOOR_SECONDS} seconds of the Timeouts row {@code review-bot-windows}. It is no effective
 * key and has no owner constant yet: PLAN-CL-51 deliverable 5 declares it, and this row references that declaration.
 * The re-review completion allowance {@code 600}, the default {@code attempt_ceiling} {@code 6} and the other
 * rate-window claims remain PLAN-CL-51 deliverable 5's.
 * <p>
 * The digest of the table is the SHA-256 of the canonical serialization of its rows and pinned constants; the effective
 * configuration hash includes it, so a changed binary default changes a plan's configuration hash.
 *
 * @since 0.1
 */
@UtilityClass
public final class CompiledDefaults {

    /** The review rate-window floor of the Timeouts row {@code review-bot-windows}, in seconds. */
    public static final long REVIEW_RATE_WINDOW_FLOOR_SECONDS = 3600L;

    /** The key of the one pinned constant in {@link #pinnedConstants()}. */
    public static final String RATE_WINDOW_FLOOR_KEY = "review-bot-windows.floor_seconds";

    private static final String PROJECT_SCHEMA = "config-project.schema.json";
    private static final String WORKFLOW_SCHEMA = "config-workflow.schema.json";
    private static final String LOCAL_CONFIG_SCHEMA = "local-config.schema.json";
    private static final String MACHINE_CONFIG_SCHEMA = "machine-config.schema.json";
    private static final String PARITY_PROSE_DEFAULTS = "EffectiveConfigKeysSchemaParityTest.PROSE_DEFAULTS";

    private static final List<Row> ROWS = List.of(
            row("project.branch_prefix", JsonNode.string("feature/"), PROJECT_SCHEMA),
            row("project.issues.write_back", JsonNode.bool(false), PROJECT_SCHEMA),
            row("project.review.currency", JsonNode.string("after_last_push"), PROJECT_SCHEMA),
            row("project.review.operator_paths", JsonNode.array(List.of()), PARITY_PROSE_DEFAULTS),
            row("project.review.optional_bots", JsonNode.array(List.of()), PARITY_PROSE_DEFAULTS),
            row("workflow.plan.phase-1-init.minimum_lane", JsonNode.string("light"), WORKFLOW_SCHEMA),
            row("workflow.plan.phase-2-refine.compatibility", JsonNode.string("breaking"), WORKFLOW_SCHEMA),
            row("workflow.plan.phase-2-refine.simplicity", JsonNode.string("lean"), WORKFLOW_SCHEMA),
            row("workflow.plan.phase-5-execute.per_deliverable_verbs",
                    JsonNode.array(List.of(JsonNode.string("compile"), JsonNode.string("module-tests"))),
                    PARITY_PROSE_DEFAULTS),
            row("local-config.cleanup.plans_after_days", JsonNode.integer(30), MACHINE_CONFIG_SCHEMA),
            row("local-config.cleanup.epics_after_days", JsonNode.integer(30), MACHINE_CONFIG_SCHEMA),
            row("local-config.cleanup.logs_after_days", JsonNode.integer(30), MACHINE_CONFIG_SCHEMA),
            row("local-config.upstream_mcp.servers.*.connect_timeout_seconds", JsonNode.integer(10),
                    LOCAL_CONFIG_SCHEMA),
            row("local-config.upstream_mcp.servers.*.read_timeout_seconds", JsonNode.integer(60), LOCAL_CONFIG_SCHEMA),
            row("local-config.epic.auto_start", JsonNode.bool(true), LOCAL_CONFIG_SCHEMA),
            row("local-config.epic.overlap_max_files", JsonNode.integer(0), LOCAL_CONFIG_SCHEMA),
            row("local-config.epic.parallelization_scope", JsonNode.integer(1), LOCAL_CONFIG_SCHEMA),
            row("local-config.qualification.agreement_level", JsonNode.integer(80),
                    "QualificationSettings.DEFAULT_AGREEMENT_LEVEL (80)"),
            row("local-config.qualification.allowed_gap", JsonNode.integer(5),
                    "QualificationSettings.DEFAULT_ALLOWED_GAP (5)"),
            row("local-config.qualification.skip_roles", JsonNode.array(List.of()), LOCAL_CONFIG_SCHEMA),
            row("local-config.qualification.skip_decisions", JsonNode.bool(false), LOCAL_CONFIG_SCHEMA),
            row("local-config.commit_trailer",
                    JsonNode.object(Map.of("name", JsonNode.string("plan-marshall"),
                            "email", JsonNode.string("noreply@cuioss.de"))),
                    PARITY_PROSE_DEFAULTS),
            row("local-config.envelope_budget_tokens", JsonNode.integer(400_000),
                    "EnvelopeBudget.COMPILED_FALLBACK_TOKENS (400000), EffectiveRole.COMPILED_CONTEXT_BUDGET (400000), " +
                            PARITY_PROSE_DEFAULTS),
            row("local-config.retention.task_records_days", JsonNode.integer(5),
                    "CleanupSettings.DEFAULT_TASK_RECORDS_DAYS (5)"),
            row("local-config.retention.retired_lesson_bodies_days", JsonNode.integer(0),
                    "CleanupSettings.DEFAULT_RETIRED_LESSON_BODIES_DAYS (0)"),
            row("local-config.retention.arch_constraint_quiet_days", JsonNode.integer(90),
                    "CleanupSettings.DEFAULT_ARCH_CONSTRAINT_QUIET_DAYS (90)"),
            row("local-config.retention.workspace_rows_days", JsonNode.integer(90),
                    "CleanupSettings.DEFAULT_WORKSPACE_ROWS_DAYS (90)"));

    private static final Map<String, Long> PINNED = Map.of(RATE_WINDOW_FLOOR_KEY, REVIEW_RATE_WINDOW_FLOOR_SECONDS);

    /**
     * One compiled default value and the owner it was copied from.
     *
     * @param key   the effective configuration key the row belongs to
     * @param value the compiled default value, typed by the key's domain
     * @param owner the owner the value is copied from: a schema file, a classified prose default or a code constant
     */
    public record Row(EffectiveConfigKey key, JsonNode value, String owner) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the value lies outside the key's domain
         */
        public Row {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(owner, "owner");
            if (!admits(key.domain(), value)) {
                throw new IllegalArgumentException(
                        "The compiled default of '%s' lies outside its domain: %s".formatted(key.key(), value));
            }
        }
    }

    /**
     * @return every keyed row in key order, immutable
     */
    public static List<Row> rows() {
        return ROWS;
    }

    /**
     * @return the one specification-pinned constant, keyed by its Timeouts row name, immutable
     */
    public static Map<String, Long> pinnedConstants() {
        return PINNED;
    }

    /**
     * @param effectiveKey an effective-key form, a concrete wildcard key included
     * @return the row of the key, empty when the table holds no compiled default for it
     */
    public static Optional<Row> row(String effectiveKey) {
        var requested = Objects.requireNonNull(effectiveKey, "effectiveKey");
        var exact = ROWS.stream().filter(row -> row.key().key().equals(requested)).findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        var registered = EffectiveConfigKeys.find(requested);
        if (registered.isEmpty()) {
            return Optional.empty();
        }
        return ROWS.stream().filter(row -> row.key().equals(registered.get())).findFirst();
    }

    /**
     * @param effectiveKey an effective-key form, a concrete wildcard key included
     * @return the compiled default value of the key, empty when the table holds none
     */
    public static Optional<JsonNode> valueOf(String effectiveKey) {
        return row(effectiveKey).map(Row::value);
    }

    /**
     * @param effectiveKey an effective-key form
     * @return whether the table compiles a default for the key
     */
    public static boolean holds(String effectiveKey) {
        return row(effectiveKey).isPresent();
    }

    /**
     * @return the SHA-256 of the canonical serialization of the table, sixty-four lower-case hexadecimal digits
     */
    public static String digest() {
        return digest(ROWS);
    }

    /**
     * @param rows a table, in any order
     * @return the SHA-256 over the canonical serialization of the rows and the pinned constants
     */
    static String digest(List<Row> rows) {
        Objects.requireNonNull(rows, "rows");
        var sorted = new TreeMap<String, JsonNode>();
        for (var row : rows) {
            sorted.put(row.key().key(), row.value());
        }
        var members = new LinkedHashMap<String, JsonNode>();
        members.put("rows", JsonNode.object(sorted));
        var pinned = new TreeMap<String, JsonNode>();
        PINNED.forEach((key, value) -> pinned.put(key, JsonNode.integer(value)));
        members.put("pinned", JsonNode.object(pinned));
        var hash = CanonicalJson.digest(JsonNode.object(members));
        return hash.substring(hash.indexOf(':') + 1);
    }

    private static Row row(String key, JsonNode value, String owner) {
        return new Row(EffectiveConfigKeys.find(key).orElseThrow(
                () -> new IllegalArgumentException("The table has no effective key '%s'".formatted(key))), value, owner);
    }

    private static boolean admits(ConfigValueDomain domain, JsonNode value) {
        return switch (domain) {
            case ConfigValueDomain.Enumeration enumeration -> value.isString()
                    && enumeration.values().contains(value.text().orElseThrow());
            case ConfigValueDomain.IntegerRange range -> value.isInteger()
                    && (range.min() == null || value.integerValue().orElseThrow() >= range.min())
                    && (range.max() == null || value.integerValue().orElseThrow() <= range.max());
            case ConfigValueDomain.Bool _ -> value.isBoolean();
            case ConfigValueDomain.Text _ -> value.isString();
            case ConfigValueDomain.ListOf list -> value.isArray()
                    && value.elements().stream().allMatch(element -> admits(list.element(), element));
            case ConfigValueDomain.Object _ -> value.isObject();
            case ConfigValueDomain.Union union -> union.alternatives().stream().anyMatch(part -> admits(part, value));
        };
    }
}
