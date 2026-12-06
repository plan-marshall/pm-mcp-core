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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The usage stage over a window of several turns (PM-CLIENT-5, PM-WATCH-CLIENT-21): the window's figures are compared
 * field by field with the harness's own record, the final result line is excluded, and a figure that differs fails the
 * stage. The profile's pointers are its wire contract; the fixture profile supplies them.
 */
@EnableGeneratorController
// A refusal is provoked through the stage call, so the asserting lambda always invokes more than one method.
@SuppressWarnings("java:S5778")
@DisplayName("Usage stage over a window")
class ProfileStagesUsageTest {

    // static: the expected window sum is computed from it, never compared with an independent figure
    private static final long FIRST = Generators.longs(1, 1_000).next();
    // static: derived from FIRST by addition, so the turn order holds for every seed
    private static final long SECOND = FIRST + Generators.longs(1, 1_000).next();
    // static: the expected output sum is computed from it, never compared with an independent figure
    private static final long OUTPUT_FIRST = Generators.longs(1, 1_000).next();
    // static: derived from OUTPUT_FIRST by addition, so the turn order holds for every seed
    private static final long OUTPUT_SECOND = OUTPUT_FIRST + Generators.longs(1, 1_000).next();

    @Test
    @DisplayName("the window's figures match the harness's own record")
    void theWindowMatchesTheHarnessRecord() {
        var result = ProfileStages.usage(profile(), List.of(turn(FIRST, OUTPUT_FIRST), turn(SECOND, OUTPUT_SECOND)),
                Map.of("input_tokens", BigDecimal.valueOf(FIRST + SECOND),
                        "output_tokens", BigDecimal.valueOf(OUTPUT_FIRST + OUTPUT_SECOND)),
                List.of());

        assertAll(
                () -> assertEquals(ProfileStages.UsageStatus.REPORTED, result.figures().get("input_tokens"),
                        "the input figure is reported"),
                () -> assertEquals(BigDecimal.valueOf(FIRST + SECOND), result.parsed().get("input_tokens"),
                        "the input figure is the window's sum"),
                () -> assertEquals(BigDecimal.valueOf(OUTPUT_FIRST + OUTPUT_SECOND),
                        result.parsed().get("output_tokens"), "the output figure is the window's sum"));
    }

    @Test
    @DisplayName("a figure that differs from the harness's record fails the stage")
    void aDifferentFigureIsRefused() {
        var turns = List.of(turn(FIRST, OUTPUT_FIRST));
        var harnessRecord = Map.of("input_tokens", BigDecimal.valueOf(FIRST + 1),
                "output_tokens", BigDecimal.valueOf(OUTPUT_FIRST));

        assertThrows(ProfileRefusal.class, () -> ProfileStages.usage(profile(), turns, harnessRecord, List.of()),
                "a differing figure is refused");
    }

    @Test
    @DisplayName("the final result line is excluded from the window")
    void theResultLineIsExcluded() {
        var result = ProfileStages.usage(profile(),
                List.of(turn(FIRST, OUTPUT_FIRST), resultLine(FIRST * 10, OUTPUT_FIRST * 10)),
                Map.of("input_tokens", BigDecimal.valueOf(FIRST),
                        "output_tokens", BigDecimal.valueOf(OUTPUT_FIRST)),
                List.of());

        assertAll(
                () -> assertEquals(BigDecimal.valueOf(FIRST), result.parsed().get("input_tokens"),
                        "the result line did not double the figure"),
                () -> assertEquals(ProfileStages.UsageStatus.MISSING, result.figures().get("cache_read"),
                        "an undeclared figure is missing"));
    }

    @Test
    @DisplayName("a declared pointer that resolves on no line fails the stage")
    void anUnresolvedPointerFailsTheStage() {
        var turns = List.of(ProfileFixtures.node(Map.of("usage", Map.of("input_tokens", FIRST))));

        assertThrows(ProfileRefusal.class,
                () -> ProfileStages.usage(profile(), turns, Map.of(), List.of()),
                "the undeclared output pointer fails the stage");
    }

    @Test
    @DisplayName("a declared cost pointer that resolves on no line fails the stage")
    void anUnresolvedCostPointerFailsTheStage() {
        var bytes = ProfileFixtures.valid().set("/headless/usage/cost_usd", "/usage/cost_usd").bytes();
        var tree = ProfileValidator.validate(bytes, "profiles/acme-cli.json", ProfileRules.none());
        var withCost = new LoadedProfile("acme-cli", ProfileSetKind.SHIPPED, tree, bytes,
                LoadedProfile.State.VERIFIED, null);
        var turns = List.of(turn(FIRST, OUTPUT_FIRST));

        assertThrows(ProfileRefusal.class,
                () -> ProfileStages.usage(withCost, turns, Map.of("input_tokens", BigDecimal.valueOf(FIRST),
                        "output_tokens", BigDecimal.valueOf(OUTPUT_FIRST)), List.of()),
                "the declared cost pointer fails the stage");
    }

    @Test
    @DisplayName("a declared cost pointer that resolves is recorded as the stage's figure")
    void aResolvedCostPointerIsRecorded() {
        var bytes = ProfileFixtures.valid().set("/headless/usage/cost_usd", "/usage/cost_usd").bytes();
        var tree = ProfileValidator.validate(bytes, "profiles/acme-cli.json", ProfileRules.none());
        var withCost = new LoadedProfile("acme-cli", ProfileSetKind.SHIPPED, tree, bytes,
                LoadedProfile.State.VERIFIED, null);
        var usage = JsonNode.object(new LinkedHashMap<>(Map.of(
                "input_tokens", JsonNode.integer(FIRST),
                "output_tokens", JsonNode.integer(OUTPUT_FIRST),
                "cost_usd", JsonNode.decimal(new BigDecimal("0.25")))));
        var line = JsonNode.object(Map.of("usage", usage));

        var result = ProfileStages.usage(withCost, List.of(line),
                Map.of("input_tokens", BigDecimal.valueOf(FIRST),
                        "output_tokens", BigDecimal.valueOf(OUTPUT_FIRST)), List.of());

        assertAll(
                () -> assertEquals(ProfileStages.UsageStatus.REPORTED, result.figures().get("cost_usd"),
                        "the cost figure is reported"),
                () -> assertEquals(0, result.parsed().get("cost_usd").compareTo(new BigDecimal("0.25")),
                        "the cost figure is the parsed value"));
    }

    private static LoadedProfile profile() {
        var bytes = ProfileFixtures.validBytes();
        var tree = ProfileValidator.validate(bytes, "profiles/acme-cli.json", ProfileRules.none());
        return new LoadedProfile("acme-cli", ProfileSetKind.SHIPPED, tree, bytes, LoadedProfile.State.VERIFIED,
                null);
    }

    private static JsonNode turn(long input, long output) {
        var usage = new LinkedHashMap<String, Object>();
        usage.put("input_tokens", input);
        usage.put("output_tokens", output);
        return ProfileFixtures.node(Map.of("usage", usage));
    }

    private static JsonNode resultLine(long input, long output) {
        var usage = new LinkedHashMap<String, Object>();
        usage.put("input_tokens", input);
        usage.put("output_tokens", output);
        return ProfileFixtures.node(Map.of("usage", usage, "result", "done"));
    }
}
