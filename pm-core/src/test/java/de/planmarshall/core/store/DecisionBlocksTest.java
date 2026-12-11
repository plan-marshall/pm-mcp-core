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

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionBlocks.ScopeKind;

/**
 * What a decision blocks is derived on every read (Model Work Specification, The Decision Structure): the scope while it
 * has no other runnable work, else the asking task while it waits, else nothing; a server-raised class keeps the value its
 * declaration states. The wire names are the contract of the vocabulary.
 */
@EnableGeneratorController
@DisplayName("Decision blocks")
class DecisionBlocksTest {

    @Test
    @DisplayName("a scope without other runnable work blocks that scope")
    void scopeWithoutOtherWorkBlocksTheScope() {
        assertAll("Every scope blocks itself while idle",
                () -> assertEquals(DecisionBlocks.PLAN,
                        DecisionBlocks.derive(ScopeKind.PLAN, false, true, null),
                        "a plan should block the plan"),
                () -> assertEquals(DecisionBlocks.EPIC,
                        DecisionBlocks.derive(ScopeKind.EPIC, false, false, null),
                        "an epic should block the epic"),
                () -> assertEquals(DecisionBlocks.SETUP,
                        DecisionBlocks.derive(ScopeKind.SETUP, false, false, null),
                        "a setup should block the setup"),
                () -> assertEquals(DecisionBlocks.ENTRY,
                        DecisionBlocks.derive(ScopeKind.ENTRY, false, false, null),
                        "an entry should block the entry"));
    }

    @Test
    @DisplayName("the asking task blocks while it waits, and nothing blocks otherwise")
    void taskBlocksOnlyWhileItWaits() {
        assertAll("The task decides the block beside the scope",
                () -> assertEquals(DecisionBlocks.TASK,
                        DecisionBlocks.derive(ScopeKind.PLAN, true, true, null),
                        "a waiting task should block the task"),
                () -> assertEquals(DecisionBlocks.NOTHING,
                        DecisionBlocks.derive(ScopeKind.PLAN, true, false, null),
                        "a task that does not wait should block nothing"));
    }

    @Test
    @DisplayName("a server-raised class keeps the value its declaration states")
    void declaredValueWins() {
        assertEquals(DecisionBlocks.SETUP, DecisionBlocks.derive(ScopeKind.SETUP, false, false, DecisionBlocks.SETUP),
                "the declared value should win over the derivation");
    }

    @Test
    @DisplayName("every value is written in the vocabulary of the specification")
    void wireNames() {
        assertAll("The vocabulary is written as specified",
                () -> assertEquals("plan", DecisionBlocks.PLAN.wireName(), "the plan should be written plan"),
                () -> assertEquals("epic", DecisionBlocks.EPIC.wireName(), "the epic should be written epic"),
                () -> assertEquals("setup", DecisionBlocks.SETUP.wireName(), "the setup should be written setup"),
                () -> assertEquals("entry", DecisionBlocks.ENTRY.wireName(), "the entry should be written entry"),
                () -> assertEquals("task", DecisionBlocks.TASK.wireName(), "the task should be written task"),
                () -> assertEquals("nothing", DecisionBlocks.NOTHING.wireName(),
                        "nothing should be written nothing"));
    }

    @ParameterizedTest(name = "{0} reads back from its wire name")
    @CsvSource({"plan, PLAN", "epic, EPIC", "setup, SETUP", "entry, ENTRY", "task, TASK", "nothing, NOTHING"})
    @DisplayName("every value of the vocabulary reads back from its wire name")
    void fromWireName(String wireName, DecisionBlocks expected) {
        assertEquals(Optional.of(expected), DecisionBlocks.fromWireName(wireName),
                "the wire name should read back");
    }

    @Test
    @DisplayName("an unknown wire name reads no value")
    void unknownWireName() {
        assertTrue(DecisionBlocks.fromWireName("waiting").isEmpty(),
                "an unknown name should read no value");
    }
}
