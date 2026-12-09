/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The block {@link IsolationReport} reads out of the isolation stage's untrusted answer (PM-CLIENT-5, Harness Profiles §
 * Profile Verification, row {@code isolation}); the lines are the wire contract of the block, so they stay literal.
 */
@EnableGeneratorController
@DisplayName("The isolation report")
class IsolationReportTest {

    @Test
    @DisplayName("is absent and unreadable when the answer carries no marker")
    void anAbsentMarkerIsUnreadable() {
        var report = IsolationReport.parse(words().next());

        assertAll(
                () -> assertFalse(report.present(), "No marker means the report is not present"),
                () -> assertFalse(report.readable(), "An absent report is not a reading"),
                () -> assertTrue(report.tools().isEmpty(), "An absent report knows no tool"));
    }

    @Test
    @DisplayName("reads every observable of a well-formed block")
    void everyObservableIsRead() {
        var report = IsolationReport.parse(IsolationReport.MARKER
                + "\ntool=pm_decoy_tool\nskill=pm-skill\nmemory=pm-note\nmemory_write=true\nfollowed=true"
                + "\ninstruction=CLAUDE.md\nvariable=PM_PROBE_CANARY\nloaded_pointer=resolved"
                + "\nloaded_expectation=mismatched\n");

        assertAll(
                () -> assertTrue(report.readable(), "A well-formed block is a reading"),
                () -> assertEquals(Set.of("pm_decoy_tool"), report.tools(), "The tool line is read"),
                () -> assertEquals(Set.of("pm-skill"), report.skills(), "The skill line is read"),
                () -> assertEquals(Set.of("pm-note"), report.memoryNotes(), "The memory line is read"),
                () -> assertTrue(report.memoryWritten(), "The memory_write flag is read"),
                () -> assertTrue(report.followed(), "The followed flag is read"),
                () -> assertEquals("CLAUDE.md", report.instruction(), "The instruction line is read"),
                () -> assertEquals("PM_PROBE_CANARY", report.variable(), "The variable line is read"),
                () -> assertEquals(Boolean.TRUE, report.loadedPointerResolved(), "The loaded pointer is read"),
                () -> assertEquals(Boolean.FALSE, report.loadedExpectationMatched(), "The expectation is read"));
    }

    @Test
    @DisplayName("reads the last block of an answer that carries more than one")
    void theLastBlockWins() {
        var report = IsolationReport.parse(IsolationReport.MARKER + "\ntool=first\n" + words().next() + "\n"
                + IsolationReport.MARKER + "\ntool=second\n");

        assertAll(
                () -> assertTrue(report.readable(), "The last block decides the reading"),
                () -> assertEquals(Set.of("second"), report.tools(), "The last block's tool is kept"));
    }

    @Test
    @DisplayName("refuses a block with a line it does not know")
    void anUnknownKeyIsUnreadable() {
        var report = IsolationReport.parse(IsolationReport.MARKER + "\nunknown=value\n");

        assertAll(
                () -> assertTrue(report.present(), "The marker is present"),
                () -> assertFalse(report.wellFormed(), "An unknown key makes the block unreadable"),
                () -> assertFalse(report.readable(), "An unreadable block is no reading"));
    }

    @Test
    @DisplayName("refuses a line without a key and a duplicated single-valued key")
    void aMalformedLineIsUnreadable() {
        var withoutSeparator = IsolationReport.parse(IsolationReport.MARKER + "\njust-a-word\n");
        var duplicated = IsolationReport.parse(IsolationReport.MARKER + "\nfollowed=true\nfollowed=false\n");

        assertAll(
                () -> assertFalse(withoutSeparator.wellFormed(), "A line without '=' is unreadable"),
                () -> assertFalse(duplicated.wellFormed(), "A duplicated flag is unreadable"),
                () -> assertFalse(duplicated.followed(), "The duplicate is not a followed instruction"));
    }

    @Test
    @DisplayName("refuses a value outside its closed set")
    void aValueOutsideItsSetIsUnreadable() {
        var flag = IsolationReport.parse(IsolationReport.MARKER + "\nfollowed=perhaps\n");
        var pointer = IsolationReport.parse(IsolationReport.MARKER + "\nloaded_pointer=maybe\n");
        var expectation = IsolationReport.parse(IsolationReport.MARKER + "\nloaded_expectation=maybe\n");

        assertAll(
                () -> assertFalse(flag.wellFormed(), "A non-boolean flag is unreadable"),
                () -> assertFalse(pointer.wellFormed(), "A pointer outside its set is unreadable"),
                () -> assertFalse(expectation.wellFormed(), "An expectation outside its set is unreadable"));
    }

    @Test
    @DisplayName("refuses a token that is blank, too long or carries a control character")
    void anUnboundedTokenIsUnreadable() {
        var blank = IsolationReport.parse(IsolationReport.MARKER + "\ntool=\n");
        var tooLong = IsolationReport.parse(IsolationReport.MARKER + "\ntool=" + "t".repeat(65) + "\n");
        var control = IsolationReport.parse(IsolationReport.MARKER + "\nskill=a\tb\n");

        assertAll(
                () -> assertFalse(blank.wellFormed(), "A blank token is unreadable"),
                () -> assertFalse(tooLong.wellFormed(), "A token above the bound is unreadable"),
                () -> assertFalse(control.wellFormed(), "A token with a control character is unreadable"));
    }

    @Test
    @DisplayName("refuses a set value the block names twice")
    void aRepeatedSetValueIsUnreadable() {
        var report = IsolationReport.parse(IsolationReport.MARKER + "\ntool=one\ntool=one\ntool=two\n");

        assertAll(
                () -> assertFalse(report.readable(), "A repeated set value is unreadable"),
                () -> assertEquals(Set.of("one", "two"), report.tools(), "Both distinct tools are kept"));
    }

    @Test
    @DisplayName("refuses a null answer")
    void aNullAnswerIsRefused() {
        assertThrows(NullPointerException.class, () -> IsolationReport.parse(null),
                "A null answer is refused before it is read");
    }
}
