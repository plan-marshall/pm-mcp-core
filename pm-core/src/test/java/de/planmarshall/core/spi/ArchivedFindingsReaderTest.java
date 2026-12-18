/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.spi.ArchivedFindingsReader.Archive;
import de.planmarshall.core.spi.ArchivedFindingsReader.Plan;
import de.planmarshall.core.spi.ArchivedFindingsReader.RoundRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The value records of {@link ArchivedFindingsReader}: the archive, a plan and a per-round record check their own
 * shape and copy their collections.
 */
// Finding and plan id shapes are contract literals of these tests.
@EnableGeneratorController
@DisplayName("Archived findings reader values")
class ArchivedFindingsReaderTest {

    private static String sha() {
        return "%040x".formatted(Generators.longs().next());
    }

    private static Finding finding() {
        return CoreGenerators.findings().next();
    }

    @Test
    @DisplayName("the archive and plan records copy their lists and refuse invalid members")
    void archiveAndPlanAreValidated() {
        var planId = "plan-" + Generators.letterStrings(3, 12).next();
        var findings = new ArrayList<>(List.of(finding()));
        var rounds = new ArrayList<>(List.of(new RoundRecord(1, List.of("F-1"), sha())));
        var plan = new Plan(planId, findings, rounds);
        var archive = new Archive(List.of(plan), List.of("plan-lost"));
        findings.clear();
        rounds.clear();

        assertAll(
                () -> assertEquals(1, plan.findings().size(), "the plan copies its findings"),
                () -> assertEquals(1, plan.roundRecords().size(), "the plan copies its round records"),
                () -> assertEquals(1, archive.plans().size(), "the archive copies its plans"),
                () -> assertEquals(List.of("plan-lost"), archive.unreadable(), "the archive names its unreadable"));
        var noFindings = List.<Finding>of();
        var noRounds = List.<RoundRecord>of();
        var noPlans = List.<Plan>of();
        var noUnreadable = List.<String>of();
        var blankUnreadable = List.of(" ");
        assertThrows(IllegalArgumentException.class, () -> new Plan(" ", noFindings, noRounds),
                "a blank plan id is refused");
        assertThrows(NullPointerException.class, () -> new Plan(null, noFindings, noRounds),
                "a null plan id is refused");
        assertThrows(IllegalArgumentException.class, () -> new Archive(noPlans, blankUnreadable),
                "a blank unreadable name is refused");
        assertThrows(NullPointerException.class, () -> new Archive(null, noUnreadable),
                "a null plan list is refused");
    }

    @Test
    @DisplayName("a round record validates the round, its finding ids and its fix commit")
    void roundRecordIsValidated() {
        var valid = new RoundRecord(2, List.of("F-1", "F-2"), sha());

        assertAll(
                () -> assertEquals(2, valid.round(), "the round keeps its number"),
                () -> assertEquals(List.of("F-1", "F-2"), valid.findingIds(), "the findings keep their order"));
        var noIds = List.<String>of();
        var duplicateIds = List.of("F-1", "F-1");
        var blankId = List.of(" ");
        var malformedSha = "not-a-sha";
        var upperSha = "A".repeat(40);
        assertThrows(IllegalArgumentException.class, () -> new RoundRecord(0, noIds, null),
                "a round below one is refused");
        assertThrows(IllegalArgumentException.class, () -> new RoundRecord(1, duplicateIds, null),
                "a finding listed twice is refused");
        assertThrows(IllegalArgumentException.class, () -> new RoundRecord(1, blankId, null),
                "a blank finding id is refused");
        assertThrows(IllegalArgumentException.class, () -> new RoundRecord(1, noIds, malformedSha),
                "a malformed fix commit is refused");
        assertThrows(IllegalArgumentException.class, () -> new RoundRecord(1, noIds, upperSha),
                "an upper-case fix commit is refused");
    }
}
