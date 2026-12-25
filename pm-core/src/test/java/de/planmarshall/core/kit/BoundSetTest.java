/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import static de.planmarshall.core.kit.KitSelectionFixtures.item;
import static de.planmarshall.core.kit.KitSelectionFixtures.itemLabels;
import static de.planmarshall.core.kit.KitSelectionFixtures.skill;
import static de.planmarshall.core.kit.KitSelectionFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.PlanTaskRecord;

/**
 * The values the selection reads (PM-SKILL-6): the bound set and its items refuse what would make a selection ambiguous,
 * and the activities follow the task profiles and the vocabulary.
 */
@EnableGeneratorController
@DisplayName("Bound set and task activities")
class BoundSetTest {

    private static final ItemLabels JAVA = itemLabels("java", Set.of(), Set.of(), Set.of());

    private static BoundItem provider(String id, String provides) {
        return skill(KitItem.builder().id(id).labels(JAVA).provides(provides).build());
    }

    @Test
    @DisplayName("two items of one job or one id are refused, two jobs are not")
    void oneItemPerJobAndId() {
        var first = provider("first", "standards:java");
        var rivals = List.of(first, provider("second", "standards:java"));
        var twins = List.of(first, provider("first", "standards:other"));

        var rival = assertThrows(IllegalArgumentException.class, () -> new BoundSet(rivals),
                "Two items for one job must be refused");
        var twin = assertThrows(IllegalArgumentException.class, () -> new BoundSet(twins),
                "Two items of one id must be refused");

        assertAll("the sets that break a rule and the one that keeps both",
                () -> assertTrue(rival.getMessage().contains("standards:java"), "The refusal names the shared job"),
                () -> assertTrue(twin.getMessage().contains("'first'"), "The refusal names the shared id"),
                () -> assertEquals(2, new BoundSet(List.of(first, provider("second", "standards:other"))).items().size(),
                        "Two items of two jobs are a bound set"));
    }

    @Test
    @DisplayName("two tools of a server with one upstream name are refused")
    void upstreamNamesAreUnique() {
        // 'read.page' and 'read-page' both map to 'read_page'.
        var item = item("browser", JAVA);
        var tools = List.of(new BoundTool("read.page", null, 1), new BoundTool("read-page", null, 1));

        var refusal = assertThrows(IllegalArgumentException.class, () -> new BoundServer(item, "digest", tools),
                "Two tools of one upstream name must be refused");

        assertAll("the upstream names",
                () -> assertTrue(refusal.getMessage().contains("pm_up_browser_read_page"),
                        "The refusal names the upstream name"),
                () -> assertEquals("pm_up_browser__ead_page2", UpstreamToolName.of("browser", "Read.page2"),
                        "Every other character becomes an underscore"));
    }

    @Test
    @DisplayName("a skill has a skill URI, a tool a name, and neither a negative byte count")
    void itemsRefuseWhatTheyCannotBe() {
        var item = item("java-core", JAVA);
        var foreign = BoundSkill.builder().item(item).uri("https://" + word() + "/SKILL.md").digest(word());
        var directory = BoundSkill.builder().item(item).uri("skill://pm/ext/java-core").digest(word());

        assertAll("the refused members",
                () -> assertThrows(IllegalArgumentException.class, foreign::build, "Another scheme must be refused"),
                () -> assertThrows(IllegalArgumentException.class, directory::build, "A directory must be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> skill(item, -1, 0, false),
                        "Negative text bytes must be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> skill(item, 0, -1, true),
                        "Negative index bytes must be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new BoundTool(" ", null, 0),
                        "A blank tool name must be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new BoundTool("click", null, -1),
                        "Negative schema bytes must be refused"),
                () -> assertEquals(0, skill(item, 0, 0, false).countedBytes(), "Zero bytes are a valid count"));
    }

    @Test
    @DisplayName("every task profile has its activity, and the labels are the vocabulary's activities")
    void activitiesFollowProfilesAndVocabulary() {
        var withoutActivity = Arrays.stream(PlanTaskRecord.Profile.values()).map(PlanTaskRecord.Profile::wireName)
                .filter(profile -> TaskActivity.ofProfile(profile).isEmpty()).toList();
        var labels = Arrays.stream(TaskActivity.values()).flatMap(activity -> activity.label().stream())
                .collect(Collectors.toSet());

        assertAll("the closed set of activities",
                () -> assertEquals(List.of(), withoutActivity, "Every profile of a task has an activity"),
                () -> assertEquals(KitVocabulary.seed().activities(), labels, "The labels are the vocabulary's"),
                () -> assertEquals(Optional.of(TaskActivity.MODULE_TESTING), TaskActivity.ofProfile("module_testing"),
                        "The profile's wire name is read"),
                () -> assertEquals(Optional.empty(), TaskActivity.VERIFICATION.label(),
                        "A verification has no activity label"),
                () -> assertEquals(Optional.empty(), TaskActivity.ofProfile("review"),
                        "A review is a state and no profile"));
    }
}
