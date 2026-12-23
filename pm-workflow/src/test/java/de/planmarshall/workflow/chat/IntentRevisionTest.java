/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.workflow.chat.IntentRevision.Change;
import de.planmarshall.workflow.chat.IntentRevision.FollowUp;
import de.planmarshall.workflow.chat.IntentRevision.Revised;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The proposal of a changed intent (PM-WF-24, PM-WF-17): a revision carrying {@code revised_intent} where the
 * change stays within the plan's surface, the follow-up plan where it leaves it. The apply of the revised intent is
 * shown with the plan's chat apply ({@link PlanChatApplyTest}). The fixture paths are the outline's of
 * {@link ReplanFixtures}: one file {@code pm-core/src/main/java/Fixture<n>.java} per deliverable.
 */
@EnableGeneratorController
@DisplayName("IntentRevision")
class IntentRevisionTest {

    private static Change.ChangeBuilder change() {
        var outline = ReplanFixtures.outline();
        return Change.builder().judgment(ReplanFixtures.judgment())
                .deliverables(List.of(ReplanFixtures.kept(outline, 1), ReplanFixtures.kept(outline, 2),
                        ReplanFixtures.changed(outline, 3, ReplanRecord.Change.AMENDED)))
                .newTasks(List.of()).revisedIntent(ReplanFixtures.intent())
                .followUpTitle(Generators.letterStrings(5, 30).next())
                .followUpScope(Generators.letterStrings(10, 60).next());
    }

    @Test
    @DisplayName("a change within the surface is a revision carrying revised_intent, re-entering execute")
    void revisionCarriesTheRevisedIntent() {
        var drafted = change().surface(path -> path.startsWith("pm-core/")).build();

        var revised = assertInstanceOf(Revised.class, IntentRevision.propose(drafted), "a revision is proposed");

        var submit = assertInstanceOf(Reintegrate.class, revised.submit(), "the revision is a reintegration");
        assertAll(
                () -> assertEquals(drafted.revisedIntent(), submit.revision().revisedIntent(),
                        "the revision carries the revised intent"),
                () -> assertEquals(ReplanRecord.Reentry.EXECUTE, submit.reentry(), "the plan re-enters execute"),
                () -> assertEquals(drafted.deliverables(), submit.revision().outline(),
                        "the revised outline is the drafted one"),
                () -> assertEquals(drafted.judgment(), submit.judgment(), "the rationale is the drafted one"));
    }

    @Test
    @DisplayName("a change that leaves the surface is a follow-up plan, naming the files outside")
    void outsideTheSurfaceIsAFollowUp() {
        var drafted = change().surface(path -> !path.endsWith("Fixture3.java")).build();

        var followUp = assertInstanceOf(FollowUp.class, IntentRevision.propose(drafted),
                "a follow-up plan is proposed");

        assertAll(
                () -> assertEquals(List.of("pm-core/src/main/java/Fixture3.java"), followUp.outsidePaths(),
                        "the file outside the surface is named"),
                () -> assertEquals(drafted.followUpTitle(), followUp.plan().title(),
                        "the follow-up carries its title"),
                () -> assertEquals(drafted.followUpScope(), followUp.plan().scope(),
                        "the follow-up carries its scope"));
    }

    @Test
    @DisplayName("a new task outside the surface makes the change a follow-up plan too")
    void newTaskOutsideTheSurface() {
        var task = ReplanFixtures.newTask("extra", 3);
        var drafted = change().newTasks(List.of(task)).surface(path -> path.startsWith("pm-core/")).build();

        var followUp = assertInstanceOf(FollowUp.class, IntentRevision.propose(drafted),
                "a follow-up plan is proposed");

        assertEquals(task.targetFiles(), followUp.outsidePaths(), "the task's file outside is named");
    }

    @Test
    @DisplayName("matched control: a plan of no epic has no surface to leave and always proposes the revision")
    void noSurfaceAlwaysRevises() {
        var drafted = change().newTasks(List.of(ReplanFixtures.newTask("extra", 3))).build();

        var proposed = IntentRevision.propose(drafted);

        assertTrue(proposed instanceof Revised, "the change is a revision of the plan");
    }
}
