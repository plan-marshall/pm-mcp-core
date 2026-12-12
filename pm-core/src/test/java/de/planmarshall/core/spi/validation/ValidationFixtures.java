/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import de.cuioss.test.generator.Generators;
import java.util.List;

import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Constraint;
import de.planmarshall.core.store.IntentRecord.ConstraintSource;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.Decider;
import de.planmarshall.core.store.IntentRecord.Decision;
import de.planmarshall.core.store.IntentRecord.NonGoal;
import de.planmarshall.core.store.IntentRecord.SourceClaim;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.ChangeType;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
import de.planmarshall.core.store.OutlineRecord.Profile;
import de.planmarshall.core.store.OutlineRecord.Verification;

/** Records and outlines the validation tests share. */
final class ValidationFixtures {

    // The drawn fixture values are assigned by reseed(), which the two consumer test classes call from @BeforeEach,
    // so they are drawn inside the seed of the running test and a replay reproduces them.
    private static String WHY;
    private static String GOAL;
    private static String NON_GOAL;
    private static String CONSTRAINT;
    private static String DECISION;
    private static String OPTION;
    private static String OTHER_OPTION;
    private static String CLAIM;
    private static String OTHER_CLAIM;
    private static String OUTLINE_TITLE;
    private static String DELIVERABLE_NAME;
    private static String DELIVERABLE_DESCRIPTION;
    private static String DELIVERABLE_CHANGE;

    private ValidationFixtures() {
    }

    /** Draws the fixture values of one test, inside the seed the generator controller set for it. */
    static void reseed() {
        WHY = Generators.letterStrings(20, 60).next();
        GOAL = Generators.letterStrings(10, 40).next();
        NON_GOAL = Generators.letterStrings(5, 40).next();
        CONSTRAINT = Generators.letterStrings(5, 40).next();
        DECISION = Generators.letterStrings(5, 40).next();
        OPTION = Generators.letterStrings(5, 20).next();
        OTHER_OPTION = Generators.letterStrings(5, 20).next();
        CLAIM = Generators.letterStrings(5, 40).next();
        OTHER_CLAIM = Generators.letterStrings(5, 40).next();
        OUTLINE_TITLE = Generators.letterStrings(20, 60).next();
        DELIVERABLE_NAME = Generators.letterStrings(5, 20).next();
        DELIVERABLE_DESCRIPTION = Generators.letterStrings(5, 20).next();
        DELIVERABLE_CHANGE = Generators.letterStrings(10, 20).next();
    }

    /** Drops every drawn fixture value: the guard of the consumers, which must reseed before they read. */
    static void clearFixtures() {
        WHY = null;
        GOAL = null;
        NON_GOAL = null;
        CONSTRAINT = null;
        DECISION = null;
        OPTION = null;
        OTHER_OPTION = null;
        CLAIM = null;
        OTHER_CLAIM = null;
        OUTLINE_TITLE = null;
        DELIVERABLE_NAME = null;
        DELIVERABLE_DESCRIPTION = null;
        DELIVERABLE_CHANGE = null;
    }

    /** Refuses a read from a consumer that read the hub before its reseed, naming the missing call. */
    private static void requireSeeded() {
        if (WHY == null) {
            throw new IllegalStateException(
                    "the validation fixture hub is unseeded: call ValidationFixtures.reseed() first");
        }
    }

    static IntentRecord intent(Criterion... criteria) {
        requireSeeded();
        return new IntentRecord(
                WHY,
                GOAL,
                List.of(criteria),
                null,
                null,
                List.of(new NonGoal("NG-1", NON_GOAL)),
                List.of(new Constraint("CN-1", CONSTRAINT, ConstraintSource.OPERATOR, null)),
                List.of(new Decision("DC-1", DECISION, List.of(OPTION, OTHER_OPTION),
                        Decider.ROLE, null, null, null)),
                List.of(), List.of(), List.of(),
                List.of(new SourceClaim(CLAIM, "goal", null),
                        new SourceClaim(OTHER_CLAIM, "CN-1", null)));
    }

    static IntentRecord intentWithoutConstraints(Criterion... criteria) {
        requireSeeded();
        return new IntentRecord(
                WHY,
                GOAL,
                List.of(criteria),
                null,
                null,
                List.of(new NonGoal("NG-1", NON_GOAL)),
                List.of(),
                List.of(new Decision("DC-1", DECISION, List.of(OPTION, OTHER_OPTION),
                        Decider.ROLE, null, null, null)),
                List.of(), List.of(), List.of(),
                List.of(new SourceClaim(CLAIM, "goal", null)));
    }

    static Criterion criterion(String id, CriterionKind kind, VerifiedBy verifiedBy) {
        var text = kind == CriterionKind.UNCHANGED
                ? "WHEN a plan is refined THE system SHALL CONTINUE TO keep the previous record intact"
                : "WHEN a plan is refined THE system SHALL write the intent record beside request.md";
        return new Criterion(id, text, kind, verifiedBy);
    }

    static OutlineRecord outline(Deliverable... deliverables) {
        requireSeeded();
        return new OutlineRecord(OUTLINE_TITLE, null, List.of(deliverables));
    }

    static Deliverable deliverable(int number, List<Integer> depends, String... satisfies) {
        requireSeeded();
        return new Deliverable(number, DELIVERABLE_NAME + " " + number, DELIVERABLE_DESCRIPTION + " " + number,
                ChangeType.FEATURE, ExecutionMode.AUTOMATED, "core", "pm-core", depends, null,
                List.of(Profile.IMPLEMENTATION),
                List.of(new AffectedFile("pm-core/src/main/java/%d.java".formatted(number), FileIntent.WRITE_NEW,
                        null)),
                DELIVERABLE_CHANGE + " " + number,
                List.of(new Verification("mvn verify", "the build is green")), List.of(satisfies));
    }

    /**
     * @param number     the deliverable number
     * @param changeType the declared change type
     * @param intent     the intent of its one affected file
     * @param satisfies  the criteria it names
     * @return the deliverable, with one affected file of the given intent
     */
    static Deliverable deliverable(int number, ChangeType changeType, FileIntent intent, String... satisfies) {
        requireSeeded();
        return new Deliverable(number, DELIVERABLE_NAME + " " + number, DELIVERABLE_DESCRIPTION + " " + number,
                changeType, ExecutionMode.AUTOMATED, "core", "pm-core", List.of(), null,
                List.of(Profile.VERIFICATION),
                List.of(new AffectedFile("pm-core/src/main/java/%d.java".formatted(number), intent, null)),
                DELIVERABLE_CHANGE + " " + number,
                List.of(new Verification("mvn verify", "the build is green")), List.of(satisfies));
    }
}
