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
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code own} and {@code generic} topics of a role are defined by the {@code role} field of the corpus items, never
 * by their paths (Model Work § Corpus Topics of a Role); the {@code kit-item} topic of a {@code zero_tool} role is
 * named by the item's own {@code topic} field. The review statuses {@code contested} and {@code retired} do not count,
 * the {@code judge/} topic grades no role, a {@code zero_tool} role has the own topic alone and gets the {@code kit-item}
 * topic beside it when its items name the prompt {@code kit-item}, and a judgment role is graded on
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
    @DisplayName("the kit-item topic has the wire name kit-item")
    void kitItemWireName() {
        assertAll(
                () -> assertEquals("kit-item", Topic.KIT_ITEM.wireName(),
                        "the kit-item topic keeps its wire name"),
                () -> assertEquals(Optional.of(Topic.KIT_ITEM), Topic.fromWireName("kit-item"),
                        "the kit-item wire name resolves"));
    }

    @Test
    @DisplayName("a zero_tool role with kit-item items holds kit-item beside own")
    void zeroToolRoleGetsKitItemBesideOwn() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var kitItem = "kit-item/" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(item(topic + "/own", ROLE, ImportedItem.ReviewStatus.CONFIRMED),
                item(kitItem, ROLE, ImportedItem.ReviewStatus.CONFIRMED));

        var topics = RoleTopics.of(ROLE, RoleClass.ZERO_TOOL, items);

        assertEquals(Set.of(Topic.OWN, Topic.KIT_ITEM), topics.topics(),
                "the zero tool role holds kit-item beside own");
    }

    @Test
    @DisplayName("a zero_tool role without kit-item items does not get the topic")
    void zeroToolRoleWithoutKitItemItems() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(item(topic + "/own", ROLE, ImportedItem.ReviewStatus.CONFIRMED));

        var topics = RoleTopics.of(ROLE, RoleClass.ZERO_TOOL, items);

        assertAll(
                () -> assertTrue(topics.contains(Topic.OWN), "the own topic is present"),
                () -> assertFalse(topics.contains(Topic.KIT_ITEM), "the kit-item topic is absent"));
    }

    @Test
    @DisplayName("a role with only kit-item items cannot qualify on kit-item alone")
    void kitItemOnlyRoleIsNotQualifiable() {
        var kitItem = "kit-item/" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(item(kitItem, ROLE, ImportedItem.ReviewStatus.CONFIRMED));

        var topics = RoleTopics.of(ROLE, RoleClass.ZERO_TOOL, items);

        assertAll(
                () -> assertTrue(topics.isEmpty(), "the own topic stays required"),
                () -> assertFalse(topics.contains(Topic.KIT_ITEM), "kit-item alone gives no topic"));
    }

    @Test
    @DisplayName("a non-zero_tool role never gets the kit-item topic")
    void nonZeroToolRoleDoesNotGetKitItem() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var kitItem = "kit-item/" + CoreGenerators.lowerCaseWords(3, 10).next();
        var items = List.of(item(topic + "/own", ROLE, ImportedItem.ReviewStatus.CONFIRMED),
                item(kitItem, ROLE, ImportedItem.ReviewStatus.CONFIRMED));

        var topics = RoleTopics.of(ROLE, RoleClass.READ_ONLY, items);

        assertEquals(Set.of(Topic.OWN), topics.topics(),
                "only a zero tool role gets kit-item");
    }

    @Test
    @DisplayName("the topic items select each topic on its own items")
    void kitItemTopicItemsAreSelectedOnTheirOwn() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var kitItem = "kit-item/" + CoreGenerators.lowerCaseWords(3, 10).next();
        var foreignRole = "f" + CoreGenerators.lowerCaseWords(3, 10).next();
        var own = item(topic + "/own", ROLE, ImportedItem.ReviewStatus.CONFIRMED);
        var kit = item(kitItem, ROLE, ImportedItem.ReviewStatus.CONFIRMED);
        var foreign = item("kit-item/" + CoreGenerators.lowerCaseWords(3, 10).next(), foreignRole,
                ImportedItem.ReviewStatus.CONFIRMED);
        var retired = item("kit-item/" + CoreGenerators.lowerCaseWords(3, 10).next() + "-r", ROLE,
                ImportedItem.ReviewStatus.RETIRED);

        var items = List.of(own, kit, foreign, retired);

        assertAll(
                () -> assertEquals(List.of(kit), RoleTopics.items(items, Topic.KIT_ITEM, ROLE),
                        "kit-item items are selected for the topic"),
                () -> assertEquals(List.of(own), RoleTopics.items(items, Topic.OWN, ROLE),
                        "kit-item items are not own items"));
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
