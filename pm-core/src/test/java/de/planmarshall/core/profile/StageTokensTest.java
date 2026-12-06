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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The expected tokens of a profile verification (PM-CLIENT-5, PM-SEC-8): stages times trials times models, priced once
 * per stage, and the refusal of a token set that does not price exactly the run the consent covers.
 */
@EnableGeneratorController
// A refusal is provoked through the builder and the write, so the asserting lambda always invokes more than one method.
@SuppressWarnings("java:S5778")
@DisplayName("Stage tokens")
class StageTokensTest {

    // static: only the multiplier of the expected price, which is computed from it
    private static final int TRIALS = Generators.integers(2, 12).next();
    // static: an arbitrary model name; only the number of models prices the run
    private static final List<String> MODEL = List.of(Generators.letterStrings(4, 12).next());
    private static final List<String> TWO_MODELS = List.of(MODEL.get(0), MODEL.get(0) + "-b");

    @Test
    @DisplayName("one stage for one model and one trial prices its estimate")
    void oneStagePricesItsEstimate() {
        var tokens = StageTokens.of(List.of("identity"), 1, MODEL);

        assertEquals(StageTokens.estimateOf("identity"), tokens.perStage().get("identity"),
                "one trial prices one estimate");
    }

    @Test
    @DisplayName("a model multiplies every stage of the run")
    void aModelMultipliesTheStages() {
        var tokens = StageTokens.of(List.of("launch"), 1, TWO_MODELS);

        assertEquals(StageTokens.estimateOf("launch") * TWO_MODELS.size(), tokens.perStage().get("launch"),
                "two models double the price");
    }

    @Test
    @DisplayName("a trial stage is priced per trial while another is not")
    void aTrialStageIsPricedPerTrial() {
        var tokens = StageTokens.of(List.of("faults", "launch"), TRIALS, MODEL);

        assertAll(
                () -> assertEquals(StageTokens.estimateOf("faults") * TRIALS, tokens.perStage().get("faults"),
                        "faults are priced per trial"),
                () -> assertEquals(StageTokens.estimateOf("launch"), tokens.perStage().get("launch"),
                        "launch is priced once"));
    }

    @Test
    @DisplayName("the total is the sum of the stages")
    void totalIsTheSumOfTheStages() {
        var tokens = StageTokens.of(List.of("identity", "launch"), 1, MODEL);

        assertEquals(StageTokens.estimateOf("identity") + StageTokens.estimateOf("launch"), tokens.total(),
                "the total sums the stages");
    }

    @Test
    @DisplayName("a token set that misses a stage of the run is refused")
    void aTokenSetThatMissesAStageIsRefused() {
        var tokens = StageTokens.of(List.of("identity", "launch"), 1, MODEL);
        var shown = new LinkedHashMap<>(tokens.stageTokens());
        shown.remove("launch");

        assertThrows(IllegalArgumentException.class, () -> tokens.requirePriced(shown),
                "a missing stage is refused");
    }

    @Test
    @DisplayName("a token set with a foreign stage or another figure is refused")
    void aForeignStageOrFigureIsRefused() {
        var tokens = StageTokens.of(List.of("identity"), 1, MODEL);
        var foreign = new LinkedHashMap<String, Long>(tokens.stageTokens());
        foreign.put("launch", StageTokens.estimateOf("launch"));
        var otherFigure = Map.of("identity", StageTokens.estimateOf("identity") + 1);

        assertAll(
                () -> assertFalse(tokens.prices(foreign), "an extra stage is not priced"),
                () -> assertFalse(tokens.prices(otherFigure), "another figure is not priced"));
    }

    @Test
    @DisplayName("the priced set is the run's own stages and figures")
    void thePricedSetIsTheRunsOwn() {
        var tokens = StageTokens.of(List.of("identity", "launch"), 1, MODEL);
        var expected = Map.of("identity", StageTokens.estimateOf("identity"),
                "launch", StageTokens.estimateOf("launch"));

        assertTrue(tokens.prices(expected), "the run prices its own stages");
    }

    @Test
    @DisplayName("an unknown stage is refused before it is priced")
    void unknownStageRefused() {
        var stages = List.of("identity", "no-such-stage");

        assertThrows(IllegalArgumentException.class, () -> StageTokens.of(stages, 1, MODEL),
                "an unknown stage is refused");
    }

    @Test
    @DisplayName("a run without a model or without a trial is refused")
    void aRunWithoutModelOrTrialIsRefused() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> StageTokens.of(List.of("identity"), 1, List.of()),
                        "a run prices at least one model"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> StageTokens.of(List.of("identity"), 0, MODEL),
                        "a run has at least one trial"));
    }
}
