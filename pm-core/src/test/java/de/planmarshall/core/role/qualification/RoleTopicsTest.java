/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The topics of a role are defined by the {@code role} field of the corpus items, never by their paths (Model Work
 * § Corpus Topics of a Role): the review statuses {@code contested} and {@code retired} do not count, the {@code judge/}
 * topic grades no role, a {@code zero_tool} role has the own topic alone, and a judgment role is graded on
 * {@code decision/question} alone.
 */
@EnableGeneratorController
@DisplayName("Role topics")
class RoleTopicsTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    private static final String ROLE = "review-code";

    @Test
    @DisplayName("a writer role has the own and the generic topic")
    void writerTopics() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var genericTopic = "u" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(
                item(topic + "/own", ROLE, ImportedItem.ReviewStatus.CONFIRMED),
                item(topic + "/draft", ROLE, ImportedItem.ReviewStatus.DRAFT),
                item(genericTopic + "/generic", RoleTopics.GENERIC_ROLE, ImportedItem.ReviewStatus.CONFIRMED));

        var topics = RoleTopics.of(ROLE, RoleClass.WRITER, items);

        assertEquals(Set.of(Topic.OWN, Topic.GENERIC), topics.topics(), "a writer role has both topics");
    }

    @Test
    @DisplayName("only draft and confirmed items count, and the judge topic grades no role")
    void statuses() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(
                item(topic + "/contested", ROLE, ImportedItem.ReviewStatus.CONTESTED),
                item(topic + "/retired", ROLE, ImportedItem.ReviewStatus.RETIRED),
                item("judge/right", ROLE, ImportedItem.ReviewStatus.CONFIRMED));

        assertTrue(RoleTopics.of(ROLE, RoleClass.READ_ONLY, items).isEmpty(),
                "contested, retired and judge items grade none");
        assertEquals(0, RoleTopics.items(items, Topic.OWN, ROLE).size(),
                "the topic holds no countable item");
    }

    @Test
    @DisplayName("a zero_tool role has the own topic alone, and without items of its own no topic")
    void zeroTool() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var genericTopic = "u" + CoreGenerators.lowerCaseWords(3, 10).next();
        var generic = List.of(item(genericTopic + "/generic", RoleTopics.GENERIC_ROLE,
                ImportedItem.ReviewStatus.CONFIRMED));
        var own = List.of(item(topic + "/own", ROLE, ImportedItem.ReviewStatus.CONFIRMED));

        assertAll(
                () -> assertTrue(RoleTopics.of(ROLE, RoleClass.ZERO_TOOL, generic).isEmpty(),
                        "a zero tool role ignores the generic items"),
                () -> assertEquals(Set.of(Topic.OWN),
                        RoleTopics.of(ROLE, RoleClass.ZERO_TOOL, own).topics(),
                        "a zero tool role holds the own topic"),
                () -> assertEquals(Set.of(Topic.OWN, Topic.GENERIC),
                        RoleTopics.of(ROLE, RoleClass.READ_ONLY, concat(generic, own)).topics(),
                        "a read only role adds the generic topic"));
    }

    // Contract role name: the specification names the labeller role kit-labeller.
    @Test
    @DisplayName("a kit-labeller zero_tool role with own items keeps only the own topic")
    void kitLabellerOwnTopicUnchanged() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(item(topic + "/own", "kit-labeller", ImportedItem.ReviewStatus.CONFIRMED));

        var topics = RoleTopics.of("kit-labeller", RoleClass.ZERO_TOOL, items);

        assertEquals(Set.of(Topic.OWN), topics.topics(),
                "the labeller role still grades on its own items");
    }

    @Test
    @DisplayName("the topic items keep the corpus order and each item once")
    void topicItems() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var first = item(topic + "/first", ROLE, ImportedItem.ReviewStatus.CONFIRMED);
        var second = item(topic + "/second", ROLE, ImportedItem.ReviewStatus.CONFIRMED);

        var selected = RoleTopics.items(List.of(first, second, first), Topic.OWN, ROLE);

        assertEquals(List.of(first, second), selected, "the items keep the corpus order once");
    }

    @Test
    @DisplayName("an item of another role is in no topic of this role")
    void foreignItem() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var foreignRole = "f" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(item(topic + "/other", foreignRole, ImportedItem.ReviewStatus.CONFIRMED));

        assertFalse(RoleTopics.items(items, Topic.OWN, ROLE).size() > 0,
                "a foreign role contributes no item");
    }

    private static ImportedItem item(String id, String role, ImportedItem.ReviewStatus status) {
        return QualificationFixtures.item(id, role,
                "a" + CoreGenerators.lowerCaseWords(3, 10).next()).status(status).build();
    }

    private static List<ImportedItem> concat(List<ImportedItem> first, List<ImportedItem> second) {
        var all = new ArrayList<ImportedItem>(first);
        all.addAll(second);
        return all;
    }
}
