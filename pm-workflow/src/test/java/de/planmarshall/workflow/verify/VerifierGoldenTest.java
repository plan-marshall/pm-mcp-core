/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pins every finding of the static verifier over the fixtures of the verifier tests (PM-IMPL-5, PM-TEST-3): the
 * refused and the passing units, the reason units and the units of the transition fuzzer, each verified by the
 * validator its own test builds. A golden file holds every violation and every advisory with its rule, its place and
 * its message, so a change that keeps the files byte-identical has changed no verdict.
 */
// The golden files and the fixture paths are the contract of this test.
@DisplayName("Golden findings of the verifier fixtures")
class VerifierGoldenTest {

    private static final String REASONS_REFUSED = "verify/reasons/refused";

    private static final String REASONS_PASSING = "verify/reasons/passing";

    private static final String FUZZ = "verify/fuzz";

    /** The validator of {@link WorkflowValidatorTest}, over the refused and the passing units. */
    private final WorkflowValidator validator = new WorkflowValidator(TestPrimitives.registry(),
            List.of("verify.entry"), TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(),
            SchemaRegistry.defaults(), TestPrimitives.catalog(),
            new WorkflowValidator.Reads(WorkflowValidatorTest.CONFIG, FactKindRegistry.empty()));

    /** The validator of the reason tests of {@link WorkflowValidatorTest}. */
    private final WorkflowValidator reasonValidator =
            new WorkflowValidator(ReasonVerifyPrimitives.registry(), List.of());

    /** The validator of {@link TransitionFuzzerTest}. */
    private final WorkflowValidator fuzzValidator = new WorkflowValidator(TestPrimitives.registry(),
            List.of("verify.entry"), TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(),
            SchemaRegistry.defaults(), TestPrimitives.catalog());

    private static String findings(WorkflowValidator validator, List<String> resources) {
        return resources.stream()
                .map(resource -> GoldenFindings.section(resource, validator.verify(VerifyFixtures.parse(resource))))
                .collect(Collectors.joining("\n"));
    }

    // The counts are those of the fixture directories the golden files were recorded over.
    @Test
    @DisplayName("Should cover every fixture of the verifier tests")
    void shouldCoverEveryFixture() {
        assertEquals(List.of(119, 9, 2, 1, 2),
                List.of(VerifyFixtures.list(VerifyFixtures.REFUSED).size(),
                        VerifyFixtures.list(VerifyFixtures.PASSING).size(),
                        VerifyFixtures.list(REASONS_REFUSED).size(), VerifyFixtures.list(REASONS_PASSING).size(),
                        VerifyFixtures.list(FUZZ).size()),
                "the fixture directories hold the recorded units");
    }

    @Test
    @DisplayName("Should report the recorded findings for every refused unit")
    void shouldKeepTheFindingsOfTheRefusedUnits() {
        GoldenFindings.assertGolden("refused", findings(validator, VerifyFixtures.list(VerifyFixtures.REFUSED)));
    }

    @Test
    @DisplayName("Should report the recorded findings for every passing unit")
    void shouldKeepTheFindingsOfThePassingUnits() {
        GoldenFindings.assertGolden("passing", findings(validator, VerifyFixtures.list(VerifyFixtures.PASSING)));
    }

    @Test
    @DisplayName("Should report the recorded findings for every reason unit")
    void shouldKeepTheFindingsOfTheReasonUnits() {
        GoldenFindings.assertGolden("reasons", findings(reasonValidator, VerifyFixtures.list(REASONS_REFUSED))
                + "\n" + findings(reasonValidator, VerifyFixtures.list(REASONS_PASSING)));
    }

    // The unit and the prune records are those of the outcome-coverage tests of WorkflowValidatorTest.
    @Test
    @DisplayName("Should report the recorded findings with and without what a prune record settles")
    void shouldKeepTheFindingsOfASettledOutcome() {
        var unit = VerifyFixtures.parseSource("inline.pmwf", VerifyFixtures.inlineUnit("verify.inline", "workspace",
                """
                        state verify.entry
                        job test.build
                        succeeded -> verify.done
                        failed -> verify.done

                        state verify.done terminal done success
                        """));

        GoldenFindings.assertGolden("settled", String.join("\n",
                GoldenFindings.section("no prune record", validator.verify(unit, Map.of())),
                GoldenFindings.section("a record that settles 'cancelled' of the state",
                        validator.verify(unit, Map.of("verify.entry", Set.of("cancelled")))),
                GoldenFindings.section("a record of another state",
                        validator.verify(unit, Map.of("verify.done", Set.of("cancelled")))),
                GoldenFindings.section("a record of another outcome",
                        validator.verify(unit, Map.of("verify.entry", Set.of("failed"))))));
    }

    @Test
    @DisplayName("Should report the recorded findings for the units of the fuzzer")
    void shouldKeepTheFindingsOfTheFuzzUnits() {
        GoldenFindings.assertGolden("fuzz", findings(fuzzValidator, VerifyFixtures.list(FUZZ)));
    }
}
