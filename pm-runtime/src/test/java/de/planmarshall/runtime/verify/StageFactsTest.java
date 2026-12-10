/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The facts the runtime measured of one stage job (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/032): the answered absence of an unmeasured fact and the values of a measured one.
 * <p>
 * Contract literals that stay: the fact defaults ({@code -1} for an unmeasured exit code) and the usage placeholders.
 * The measured values are the reader's own.
 */
@DisplayName("The measured stage facts")
class StageFactsTest {

    @Test
    @DisplayName("a session id is kept up to the resume argument's own bound")
    // S5778 presumes a checked exception; the refusal here is an unchecked IllegalArgumentException.
    @SuppressWarnings("java:S5778")
    void aSessionIdKeepsItsOwnBound() {
        var longest = "s".repeat(StageFacts.MAX_SESSION_ID);
        var facts = StageFacts.builder().sessionId(longest).build();

        assertEquals(Optional.of(longest), facts.measuredSessionId(), "A session id at the bound is a measure");
        assertThrows(IllegalArgumentException.class,
                () -> StageFacts.builder().sessionId(longest + "s").build(),
                "A session id above the bound is refused");
    }

    @Test
    @DisplayName("the unmeasured facts answer an absence at every member")
    void unmeasuredAnswersAbsence() {
        var facts = StageFacts.unmeasured();

        assertAll(
                () -> assertNull(facts.exitCode(), "No exit code was measured"),
                () -> assertNull(facts.sigtermExitedInHeldWait(), "No held wait was measured"),
                () -> assertNull(facts.relayLeft(), "No relay end was measured"),
                () -> assertFalse(facts.resultParsed(), "No structured result was read"),
                () -> assertNull(facts.everyLineDeclaredFormat(), "No line format was read"),
                () -> assertEquals(-1, facts.measuredExitCode(), "An unmeasured exit code is -1"),
                () -> assertEquals(Set.of(), facts.measuredEnvironmentNames(), "No name was measured"),
                () -> assertEquals(Set.of(), facts.measuredEventKinds(), "No kind was measured"),
                () -> assertEquals(Map.of(), facts.measuredUsageFigures(), "No figure was measured"),
                () -> assertFalse(facts.environmentMeasured(), "The environment was not compared"),
                () -> assertFalse(facts.usageMeasured(), "No usage figure was measured"),
                () -> assertNull(facts.settingsTimeoutsMillis(), "No timeout was measured"));
    }

    @Test
    @DisplayName("the measured facts answer their values")
    void measuredAnswersTheValues() {
        var facts = StageFacts.builder()
                .exitCode(0L)
                .sigtermExitedInHeldWait(true)
                .relayLeft(false)
                .resultParsed(true)
                .everyLineDeclaredFormat(true)
                .environmentNames(Set.of("PM_TEST_SIGNAL"))
                .eventKinds(Set.of("text"))
                .usageFigures(Map.of("input_tokens", "12"))
                .pointerResolved(true)
                .settingsTimeoutsMillis(Map.of("compaction", 120L))
                .settingsBudgetMillis(60_000L)
                .build();

        assertAll(
                () -> assertEquals(0, facts.measuredExitCode(), "The measured exit code is read"),
                () -> assertEquals(Set.of("PM_TEST_SIGNAL"), facts.measuredEnvironmentNames(), "The measured names are read"),
                () -> assertEquals(Set.of("text"), facts.measuredEventKinds(), "The measured kinds are read"),
                () -> assertEquals(Map.of("input_tokens", "12"), facts.measuredUsageFigures(), "The figures are read"),
                () -> assertTrue(facts.environmentMeasured(), "The environment was compared"),
                () -> assertTrue(facts.usageMeasured(), "The measured usage is read"),
                () -> assertEquals(120L, facts.settingsTimeoutMillis("compaction"),
                        "The measured timeout of the key is read"));
    }

    @Test
    @DisplayName("the settings map keeps only bounded keys and at most its bound")
    void settingsTimeoutsAreBounded() {
        var overLong = "k".repeat(StageFacts.MAX_NAME + 1);
        var settings = new LinkedHashMap<String, Long>();
        settings.put(" ", 120L);
        settings.put("key\u0001name", 120L);
        settings.put(overLong, 120L);
        for (var index = 0; index < StageFacts.MAX_SETTINGS_KEYS + 1; index++) {
            settings.put("key-" + index, 120L);
        }

        var facts = StageFacts.builder().settingsTimeoutsMillis(settings).settingsBudgetMillis(60_000L).build();

        assertAll(
                () -> assertEquals(StageFacts.MAX_SETTINGS_KEYS, facts.settingsTimeoutsMillis().size(),
                        "Only the map's bound of keys survives"),
                () -> assertNull(facts.settingsTimeoutMillis(overLong), "An over-long key is dropped"),
                () -> assertNull(facts.settingsTimeoutMillis(" "), "A blank key is dropped"),
                () -> assertEquals(120L, facts.settingsTimeoutMillis("key-0"), "A bounded key is kept"));
    }

    @Test
    @DisplayName("a timeout that is no measure stays unmeasured per key")
    void invalidSettingsTimeoutsAreNoMeasure() {
        var facts = StageFacts.builder()
                .settingsTimeoutsMillis(Map.of("zero", 0L, "negative", -5L, "over", 61_000L, "measured", 120L))
                .settingsBudgetMillis(60_000L)
                .build();

        assertAll(
                () -> assertNull(facts.settingsTimeoutMillis("zero"), "A zero timeout is no measure"),
                () -> assertNull(facts.settingsTimeoutMillis("negative"), "A negative timeout is no measure"),
                () -> assertNull(facts.settingsTimeoutMillis("over"), "A timeout past the budget is no measure"),
                () -> assertNull(facts.settingsTimeoutMillis("absent"), "A key without a timeout is unmeasured"),
                () -> assertEquals(120L, facts.settingsTimeoutMillis("measured"), "The measured timeout is a measure"));
    }

    @Test
    @DisplayName("an environment name outside the model's bound is dropped at construction")
    void invalidEnvironmentNamesAreDropped() {
        var truncated = "a".repeat(StageFacts.MAX_NAME + 1);

        var facts = StageFacts.builder()
                .environmentNames(Set.of(truncated, "", " ", "signal\u0001name", "PM_TEST_SIGNAL"))
                .build();

        assertAll(
                () -> assertEquals(Set.of("PM_TEST_SIGNAL"), facts.measuredEnvironmentNames(),
                        "Only the bounded name survives"),
                () -> assertTrue(facts.environmentMeasured(),
                        "The runtime did compare the two environments"));
    }

    @Test
    @DisplayName("a comparison whose every name was dropped is no measurement")
    void aComparisonWithoutAnAdmissibleNameIsNoMeasurement() {
        var truncated = "a".repeat(StageFacts.MAX_NAME + 1);

        var facts = StageFacts.builder()
                .environmentNames(Set.of(truncated, "", " ", "signal\u0001name"))
                .build();

        assertAll(
                () -> assertNull(facts.environmentNames(), "No admissible name leaves the comparison unmeasured"),
                () -> assertFalse(facts.environmentMeasured(), "A dropped name is not a measurement"));
    }

    @Test
    @DisplayName("a usage figure outside the closed set or over the bound is dropped")
    void usageFiguresAreBounded() {
        var overLong = "a".repeat(StageFacts.MAX_FIGURE_VALUE + 1);

        var facts = StageFacts.builder()
                .usageFigures(Map.of("bogus_figure", "1", "input_tokens", overLong))
                .build();

        assertAll(
                () -> assertTrue(facts.measuredUsageFigures().isEmpty(), "No admissible figure survives"),
                () -> assertNull(facts.usageFigures(), "A dropped figure map is no measurement"));
    }

    @Test
    @DisplayName("an activity kind outside the closed vocabulary is dropped at construction")
    void invalidEventKindsAreDropped() {
        var facts = StageFacts.builder()
                .eventKinds(Set.of("text", "bogus"))
                .build();

        assertEquals(Set.of("text"), facts.measuredEventKinds(), "Only the declared kind survives");
    }
}
