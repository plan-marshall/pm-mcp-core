/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.EpicLandingPort.BranchObservation;
import de.planmarshall.core.spi.EpicLandingPort.LandingAttempt;

/**
 * The landing snapshot: what the epic branch holds that the default branch lacks, the epics and queue rows and
 * landings and inbox records it names, the stray-path report and the {@code ledger_unlanded} predicate.
 */
@EnableGeneratorController
@DisplayName("EpicLandingSnapshot")
class EpicLandingSnapshotTest {

    @Test
    @DisplayName("derives the epics touched, the queue rows, the landings and the inbox records from the observation")
    void derivesTheSnapshot() {
        var queueRow = ".marshall/epics/epic-a/queue/plan-a.json";
        var epicB = ".marshall/epics/epic-b/epic.json";
        var inbox = ".marshall/epics/epic-a/inbox.jsonl";
        var landings = List.of("plan-a");
        var inboxRecords = List.of("msg-0001");
        var observation = new BranchObservation("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "main",
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", List.of("c1", "c2"),
                List.of(queueRow, epicB, inbox), landings, inboxRecords);

        var snapshot = EpicLandingSnapshot.from(observation);

        assertAll("the snapshot",
                () -> assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", snapshot.head(),
                        "the snapshot names the head"),
                () -> assertEquals("main", snapshot.baseBranch(), "the snapshot names the base branch"),
                () -> assertEquals(List.of("c1", "c2"), snapshot.commits(), "the commits are listed"),
                () -> assertEquals(Map.of("epic-a", List.of(inbox, queueRow), "epic-b", List.of(epicB)),
                        snapshot.changedPathsByEpic(), "the changed paths are grouped by epic"),
                () -> assertEquals(List.of(queueRow), snapshot.queueRowsChanged(), "the queue rows are derived"),
                () -> assertEquals(landings, snapshot.landingsAdded(), "the landings added are kept"),
                () -> assertEquals(inboxRecords, snapshot.inboxRecordsAdded(), "the inbox records added are kept"));
    }

    @Test
    @DisplayName("an empty snapshot is empty and never unlanded")
    void emptySnapshot() {
        var snapshot = EpicLandingSnapshot.from(new BranchObservation("a".repeat(40), "main", "b".repeat(40),
                List.of(), List.of(), List.of(), List.of()));

        assertAll("the empty snapshot",
                () -> assertTrue(snapshot.isEmpty(), "the empty snapshot reports empty"),
                () -> assertFalse(snapshot.ledgerUnlanded(null), "an empty snapshot is never unlanded"),
                () -> assertFalse(snapshot.ledgerUnlanded(new LandingAttempt("a".repeat(40), false)),
                        "an empty snapshot stays unlanded false"));
    }

    @Test
    @DisplayName("ledger_unlanded is false only while the last landing failed on the same head")
    void ledgerUnlandedPredicate() {
        var head = "a".repeat(40);
        var snapshot = EpicLandingSnapshot.from(new BranchObservation(head, "main", "b".repeat(40),
                List.of("c1"), List.of(".marshall/epics/epic-a/epic.json"), List.of(), List.of()));

        assertAll("the ledger_unlanded predicate",
                () -> assertFalse(snapshot.ledgerUnlanded(new LandingAttempt(head, true)),
                        "a failed landing on the same head is not unlanded"),
                () -> assertTrue(snapshot.ledgerUnlanded(new LandingAttempt("c".repeat(40), true)),
                        "a failed landing on another head is unlanded"),
                () -> assertTrue(snapshot.ledgerUnlanded(new LandingAttempt(head, false)),
                        "a successful landing leaves the new snapshot unlanded"),
                () -> assertTrue(snapshot.ledgerUnlanded(null), "no earlier landing is unlanded"),
                () -> assertFalse(EpicLandingSnapshot.ledgerUnlandedPredicate(snapshot,
                        new LandingAttempt(head, true)).getAsBoolean(),
                        "the predicate value answers the failed head"));
    }

    @Test
    @DisplayName("a path that is not a ledger path is reported, and the archived root only while archiving")
    void strayPaths() {
        var stray = ".marshall/config/project.json";
        var archived = ".marshall/archived-epics/epic-a-2026-12-18/epic.json";
        var active = ".marshall/epics/epic-a/epic.json";
        var snapshot = EpicLandingSnapshot.from(new BranchObservation("a".repeat(40), "main", "b".repeat(40),
                List.of("c1"), List.of(active, archived, stray), List.of(), List.of()));

        assertAll("the stray paths",
                () -> assertEquals(List.of(archived, stray), snapshot.strayPaths(false),
                        "the non-ledger path is reported and the archive while not archiving"),
                () -> assertEquals(List.of(stray), snapshot.strayPaths(true),
                        "the archive is a ledger path while archiving"),
                () -> assertFalse(snapshot.strayPaths(true).contains(active),
                        "the active ledger path is never stray"));
    }
}
