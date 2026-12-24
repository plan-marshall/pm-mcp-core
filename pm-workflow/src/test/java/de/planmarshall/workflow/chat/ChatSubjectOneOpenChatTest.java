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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * One open chat per subject (PM-WF-24): a subject is the pair of its kind and id within its scope, so equal ids of
 * two scopes are two subjects, and a second open on one pair answers the chat that is open and mints none.
 */
@EnableGeneratorController
@DisplayName("One open chat per subject")
class ChatSubjectOneOpenChatTest {

    // The decision id and the role names are contracts: an id of the D-<n> form and the planning roles.
    private static final String DECISION_ID = "D-0001";
    private static final String REPLAN = "replan";
    private static final String DECOMPOSE = "decompose";

    @TempDir
    Path root;

    private ChatRecordStore chats;

    @BeforeEach
    void createStore() {
        chats = new ChatRecordStore(root);
    }

    private ChatRecord open(ChatSubject subject, String role) throws IOException {
        Files.createDirectories(chats.recordPath(subject.recordSubject(), subject.recordScope()).getParent()
                .getParent());
        return chats.open(subject.recordSubject(), subject.recordScope(), role);
    }

    private static ChatSubject.Decision decision(String planId) {
        return ChatSubject.Decision.builder().decisionId(DECISION_ID).subject(new ChatSubject.Plan(planId))
                .raiser(ChatSubject.Raiser.SERVER_RULE).build();
    }

    @Test
    @DisplayName("the decision D-0001 of two plans opens two chats, each with its own record")
    void equalDecisionIdsOfTwoPlansOpenSeparately() throws IOException {
        var first = decision("plan-" + CoreGenerators.lowerCaseWords(4, 10).next());
        var second = decision("plan-" + CoreGenerators.lowerCaseWords(11, 16).next());

        var one = open(first, REPLAN);
        var two = open(second, REPLAN);

        assertAll(
                () -> assertNotEquals(one.chatId(), two.chatId(), "each plan's decision should have its chat"),
                () -> assertNotEquals(chats.recordPath(first.recordSubject(), first.recordScope()),
                        chats.recordPath(second.recordSubject(), second.recordScope()),
                        "each plan's decision should have its record"),
                () -> assertTrue(chats.current(first.recordSubject(), first.recordScope()).orElseThrow().isOpen(),
                        "the first plan's chat should stay open"));
    }

    @Test
    @DisplayName("one register item id of two epics opens two chats")
    void equalItemIdsOfTwoEpicsOpenSeparately() throws IOException {
        var itemId = CoreGenerators.epicRegisterItems().next().itemId();
        var first = new ChatSubject.RegisterItem(CoreGenerators.epicHeaders().next().epicId(), itemId);
        var second = new ChatSubject.RegisterItem(CoreGenerators.epicHeaders().next().epicId() + "-b", itemId);

        var one = open(first, DECOMPOSE);
        var two = open(second, DECOMPOSE);

        assertAll(
                () -> assertNotEquals(one.chatId(), two.chatId(), "each epic's item should have its chat"),
                () -> assertEquals(first.recordSubject(), second.recordSubject(),
                        "the two subjects should differ by their scope alone"));
    }

    @Test
    @DisplayName("the findings and the watches of one epic keep separate records")
    void findingsAndWatchesKeepSeparateRecords() throws IOException {
        var epicId = CoreGenerators.epicHeaders().next().epicId();
        var findings = new ChatSubject.Register(epicId, EpicRegisterItem.Register.FINDINGS);
        var watches = new ChatSubject.Register(epicId, EpicRegisterItem.Register.WATCHES);

        var one = open(findings, DECOMPOSE);
        var two = open(watches, DECOMPOSE);

        assertAll(
                // The id form <epic_id>.<register> is the contract of a register subject.
                () -> assertEquals(epicId + ".findings", findings.id(), "the subject should name its register"),
                () -> assertEquals(epicId + ".watches", watches.id(), "the subject should name its register"),
                () -> assertNotEquals(one.chatId(), two.chatId(), "each register should have its own chat"),
                () -> assertNotEquals(chats.recordPath(findings.recordSubject(), findings.recordScope()),
                        chats.recordPath(watches.recordSubject(), watches.recordScope()),
                        "each register should have its own record"));
    }

    @Test
    @DisplayName("a second open on one kind and id answers the open chat and mints none")
    void secondOpenAnswersTheOpenChat() throws IOException {
        var subject = decision("plan-" + CoreGenerators.lowerCaseWords(4, 10).next());
        var open = open(subject, REPLAN);

        var again = open(subject, REPLAN);

        assertAll(
                () -> assertEquals(open.chatId(), again.chatId(), "the second open should answer the open chat"),
                () -> assertEquals(open, again, "the second open should change nothing"));
    }
}
