/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.DecisionVote.Outcome;
import de.planmarshall.core.store.QuestionRecord.Decision;
import de.planmarshall.core.store.QuestionRecord.Origin;
import de.planmarshall.core.store.QuestionRecord.QuestionClass;
import de.planmarshall.core.store.QuestionRecord.Reversibility;

/**
 * The decision as the operator meets it (Model Work Specification, The Decision Structure): its address, its current
 * revision, what it carries, what it blocks and the support per option. It is a read model over the question log; nothing
 * of it is stored. The question ids, the envelopes and the times below are the contract of a log's lines.
 */
@EnableGeneratorController
@DisplayName("Decision structure")
class DecisionStructureTest {

    private static final Instant AT = Instant.parse("2026-10-19T09:00:00Z");
    private static final String SCOPE = "fix-relay";
    private static final String SET = "Q-001";
    private static final String SECOND = "Q-002";

    private static final String LANE_PART = "{\"part_key\":\"lane\",\"question_text\":\"Which planning lane does "
            + "this work take?\",\"decision_kind\":\"approach\",\"answer_type\":\"one\",\"options\":[{\"branch_key\":"
            + "\"light\",\"label\":\"Light\",\"description\":\"The light lane\",\"consequences\":\"A short outline\"},"
            + "{\"branch_key\":\"deep\",\"label\":\"Deep\",\"description\":\"The deep lane\",\"consequences\":"
            + "\"A narrowed domain set\"}],\"recommendation\":{\"branch_key\":\"light\",\"confidence\":80,"
            + "\"rationale\":\"few files are touched\"},\"own_words\":true,\"note\":false,\"delegation\":false}";

    private static final String DEPTH_PART = "{\"part_key\":\"depth\",\"question_text\":\"How deep does the plan "
            + "narrow its domains?\",\"decision_kind\":\"scope\",\"answer_type\":\"one\",\"options\":[{\"branch_key\":"
            + "\"wide\",\"label\":\"Wide\",\"description\":\"The wide set\",\"consequences\":\"Every domain\"},"
            + "{\"branch_key\":\"narrow\",\"label\":\"Narrow\",\"description\":\"The narrow set\",\"consequences\":"
            + "\"The touched domains\"}],\"recommendation\":{\"branch_key\":\"narrow\",\"confidence\":60,"
            + "\"rationale\":\"only two domains are touched\"},\"own_words\":false,\"note\":false,\"delegation\":"
            + "false}";

    private static QuestionRecord asked(String questionId, String questionSet, Decision decision, String envelope) {
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionClass.CLARIFICATION).origin(Origin.SERVER)
                .sourceEntity("decision-structure-test").questionSet(questionSet).revision(1).decision(decision)
                .envelope(envelope).at(AT).build();
    }

    private static QuestionRecord revised(String questionId, int revision, String envelope) {
        return QuestionRecord.builder().event(QuestionEvent.REVISED).questionId(questionId).revision(revision)
                .envelope(envelope).at(AT).build();
    }

    private static Decision decision() {
        return new Decision("Which lane", "The lane of the plan", "The work is bounded", List.of(),
                Reversibility.COSTLY);
    }

    private static List<DecisionVote> votes(String... branchKeys) {
        var votes = new ArrayList<DecisionVote>();
        for (var index = 0; index < branchKeys.length; index++) {
            votes.add(new DecisionVote(index == 0 ? "implement" : "review", index == 0, index == 0 ? null : "opencode",
                    index == 0 ? null : "deepseek-v4.1-flash", index == 0 ? null : "qt-0123456789abcdef",
                    index == 0 ? null : Outcome.SUBMITTED, branchKeys[index], 70 + index,
                    "vote number " + index));
        }
        return votes;
    }

    @Test
    @DisplayName("the structure reads the decision at its current revision")
    void readsTheCurrentRevision() {
        var lines = List.of(asked(SET, SET, decision(), LANE_PART), asked(SECOND, SET, null, DEPTH_PART),
                revised(SET, 2, LANE_PART), revised(SECOND, 2, DEPTH_PART));

        var structure = DecisionStructure.read(new DecisionAddress(SCOPE, SET), lines, DecisionBlocks.PLAN,
                Map.of(SET, votes("deep"), SECOND, votes("narrow"))).orElseThrow();

        assertAll("The structure is the decision as the operator meets it",
                () -> assertEquals("fix-relay/Q-001", structure.address().toString(),
                        "the structure should carry the decision's address"),
                () -> assertEquals(2, structure.revision(), "the structure should read revision two"),
                () -> assertEquals("Which lane", structure.decision().title(),
                        "the structure should carry the decision's title"),
                () -> assertEquals(DecisionBlocks.PLAN, structure.blocks(), "the structure should carry the block"),
                () -> assertEquals(List.of(SET, SECOND),
                        structure.parts().stream().map(DecisionStructure.PartStructure::questionId).toList(),
                        "the structure should list the parts in log order"));
    }

    @Test
    @DisplayName("each part carries the support its votes give it")
    void partsCarryTheirSupport() {
        var lines = List.of(asked(SET, SET, decision(), LANE_PART), asked(SECOND, SET, null, DEPTH_PART));

        var structure = DecisionStructure.read(new DecisionAddress(SCOPE, SET), lines, DecisionBlocks.NOTHING,
                Map.of(SET, votes("deep", "light"), SECOND, votes("narrow"))).orElseThrow();

        var lane = structure.parts().getFirst();
        assertAll("The part's support follows its votes",
                () -> assertEquals(List.of("light", "deep"), lane.optionKeys(),
                        "the part should offer its options in order"),
                () -> assertEquals("light", lane.recommendation().branchKey(),
                        "the part should carry its recommendation"),
                () -> assertEquals(1, lane.support().get(0).votes(), "light should count one vote"),
                () -> assertEquals(1, lane.support().get(1).votes(), "deep should count one vote"),
                () -> assertEquals(1, lane.support().get(0).dissent().size(), "light should carry one dissent"),
                () -> assertEquals(1, structure.parts().get(1).support().get(1).votes(),
                        "narrow should count one vote"));
    }

    @Test
    @DisplayName("a log without the decision's asked line reads no structure")
    void withoutTheAskedLine() {
        assertTrue(DecisionStructure.read(new DecisionAddress(SCOPE, SET), List.of(asked(SECOND, SET, null,
                        DEPTH_PART)), DecisionBlocks.PLAN, Map.of()).isEmpty(),
                "a log without the first question should read no structure");
    }
}
