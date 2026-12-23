/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static de.planmarshall.workflow.finalize.SectionFixtures.completed;
import static de.planmarshall.workflow.finalize.SectionFixtures.design;
import static de.planmarshall.workflow.finalize.SectionFixtures.shortcut;
import static de.planmarshall.workflow.finalize.SectionFixtures.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.spi.validation.SelfReviewSubmission;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.Accepted;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.ConflictItem;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.CriterionItem;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.CriterionResult;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.Refused;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.finalize.ChangeMap.Reach;
import de.planmarshall.workflow.finalize.ChangeMap.State;
import de.planmarshall.workflow.finalize.ChangeMapDelta.Coordinate;
import de.planmarshall.workflow.finalize.ChangeMapDelta.ThirdParty;
import de.planmarshall.workflow.finalize.OwnCallsSection.Listed;

/**
 * The self-review judges a change against the plan's intent record (PM-WF-29). A change can meet every criterion and
 * still work against an own call a writer stated, so the review's facts carry the intent record, the own calls and
 * the change map, and a conflict names an own call by the id of its decision-log record. A conflict accepted for an
 * id the plan does not record as an own call would file a finding against nothing; a map that could not be computed
 * must neither hide the other two records nor stop the review. The fact names and the refusal code are the contract.
 */
@EnableGeneratorController
@DisplayName("Facts and conflict check of the self-review")
class SelfReviewFactsTest {

    private static final IntentRecord INTENT = ReplanFixtures.intent(List.of(ReplanFixtures.criterion("AC-1")));

    private static final List<Listed> OWN_CALLS = OwnCallsSection.of(List.of(
            completed("TASK-001", "D1", design("D-0004"), shortcut("D-0005", "src/main/java/App.java"))));

    private static ChangeMap map() {
        var thirdParty = new ThirdParty(List.of(new Coordinate("app", "org.example", "library", "1.0", "compile")),
                List.of(), null, null);
        return new ChangeMap(State.COMPLETE, ChangeMapDelta.withoutTrees(thirdParty),
                Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0).dependents(List.of()).build(),
                List.of(), null, null);
    }

    private static SelfReviewSubmission conflictAgainst(String item) {
        return new SelfReviewSubmission(List.of(new CriterionItem("AC-1", CriterionResult.MET, words(), null)),
                List.of(), List.of(new ConflictItem(item, words(), Severity.MAJOR)));
    }

    @Test
    @DisplayName("carries the intent record, the own calls and the change map (fact names)")
    void carriesTheThreeRecords() {
        var map = map();

        var facts = SelfReviewFacts.of(INTENT, OWN_CALLS, map);

        assertAll("The facts carry the three records",
                () -> assertEquals(List.of("intent_record", "own_calls", "change_map"), List.copyOf(facts.keySet()),
                        "The facts name the three records"),
                () -> assertSame(INTENT, facts.get("intent_record"), "The intent record is the plan's"),
                () -> assertEquals(OwnCallsSection.asFacts(OWN_CALLS), facts.get("own_calls"),
                        "The own calls are carried as data"),
                () -> assertEquals(map.asFacts().get("change_map"), facts.get("change_map"),
                        "The map is the one the finalize facts carry"));
    }

    @Test
    @DisplayName("accepts a conflict that names a recorded own call by the id of its decision-log record")
    void acceptsAConflictAgainstARecordedOwnCall() {
        var outcome = SelfReviewFacts.validate(conflictAgainst("D-0005"), INTENT, OWN_CALLS);

        var accepted = assertInstanceOf(Accepted.class, outcome, "A recorded own call is a record of the plan");
        assertEquals(RoundOutcome.FINDINGS, accepted.outcome(), "The conflict makes the round findings");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"D-0099", "D-0001", "D-5", "OC-1"})
    @DisplayName("refuses a conflict naming an id the plan does not record as an own call, with the item named")
    void refusesAConflictAgainstAnotherId(String item) {
        // D-0001 stands for a decision-log record of another decision point: the plan records it, but not as an own
        // call, so no task record holds it and the check is not handed it.
        var outcome = SelfReviewFacts.validate(conflictAgainst(item), INTENT, OWN_CALLS);

        var refused = assertInstanceOf(Refused.class, outcome, "An id that is no own call is refused");
        assertAll("The refusal names the item",
                () -> assertEquals("invalid_link_args", refused.code(), "The refusal carries its code"),
                () -> assertTrue(refused.detail().contains("'" + item + "'"), "The detail names the item"));
    }

    @Test
    @DisplayName("keeps the facts complete beside an indeterminate map, which blocks nothing")
    void keepsTheFactsBesideAnIndeterminateMap() {
        var cause = "the realized footprint is not measured";
        var indeterminate = new ChangeMap(State.INDETERMINATE, ChangeMapDelta.withoutTrees(ThirdParty.unchanged()),
                Reach.notComputed(cause), List.of(), cause, null);

        var facts = SelfReviewFacts.of(INTENT, OWN_CALLS, indeterminate);
        var outcome = SelfReviewFacts.validate(conflictAgainst("D-0004"), INTENT, OWN_CALLS);

        assertAll("The review goes on without the map",
                () -> assertEquals("indeterminate", ((Map<?, ?>) facts.get("change_map")).get("state"),
                        "The facts name the map as indeterminate"),
                () -> assertSame(INTENT, facts.get("intent_record"), "The intent record is still carried"),
                () -> assertEquals(2, ((List<?>) facts.get("own_calls")).size(), "The own calls are still carried"),
                () -> assertInstanceOf(Accepted.class, outcome, "The submission is judged all the same"));
    }
}
