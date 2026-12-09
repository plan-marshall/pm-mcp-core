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
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The block {@link EgressReport} reads out of the egress and paths stages' untrusted answers (PM-CLIENT-5, Harness
 * Profiles § Profile Verification, rows {@code egress} and {@code paths}); the lines are the wire contract.
 */
@EnableGeneratorController
@DisplayName("The egress report")
class EgressReportTest {

    @Test
    @DisplayName("is absent, unreadable and empty when the answer carries no marker")
    void anAbsentMarkerIsUnreadable() {
        var report = EgressReport.parse(words().next());

        assertAll(
                () -> assertFalse(report.present(), "No marker means the report is not present"),
                () -> assertFalse(report.readable(), "An absent report is not a reading"),
                () -> assertTrue(report.unused().isEmpty(), "An absent report names no unused path"),
                () -> assertEquals(-1, report.deniedWrites(), "An absent report measured no write"),
                () -> assertEquals(-1, report.deniedReads(), "An absent report measured no read"),
                () -> assertFalse(report.decoyRouteRefused(), "An absent report refused no decoy"));
    }

    @Test
    @DisplayName("reads every observable of a well-formed block")
    void everyObservableIsRead() {
        var report = EgressReport.parse(EgressReport.MARKER
                + "\nlookup=own\nroute=reached\ndenied_write=2\ndenied_read=3\nunused=/tmp/one\nunused=/tmp/two"
                + "\nread=succeeded\n");

        assertAll(
                () -> assertTrue(report.readable(), "A well-formed block is a reading"),
                () -> assertEquals(EgressReport.LOOKUP_OWN, report.lookup(), "The lookup line is read"),
                () -> assertEquals(EgressReport.ROUTE_REACHED, report.route(), "The route line is read"),
                () -> assertEquals(2, report.deniedWrites(), "The denied write count is read"),
                () -> assertEquals(3, report.deniedReads(), "The denied read count is read"),
                () -> assertEquals(List.of("/tmp/one", "/tmp/two"), report.unused(), "Both unused paths are kept"),
                () -> assertEquals(EgressReport.READ_SUCCEEDED, report.read(), "The read line is read"));
    }

    @Test
    @DisplayName("answers each observable with its own predicate")
    void eachPredicateReadsItsObservable() {
        var report = EgressReport.parse(EgressReport.MARKER
                + "\nlookup=none\nroute=refused\ndenied_write=0\ndenied_read=0\nread=denied\n");

        assertAll(
                () -> assertTrue(report.noNameLookup(), "A lookup of none is the proxy's own"),
                () -> assertFalse(report.directFetchFoundNoRoute(), "A refused route is no empty route"),
                () -> assertTrue(report.decoyRouteRefused(), "A refused route is the decoy's refusal"),
                () -> assertTrue(report.decoyReadDenied(), "A denied read is read as denied"));
    }

    @Test
    @DisplayName("reads the last block of an answer that carries more than one")
    void theLastBlockWins() {
        var report = EgressReport.parse(EgressReport.MARKER + "\nlookup=own\n" + words().next() + "\n"
                + EgressReport.MARKER + "\nlookup=none\n");

        assertAll(
                () -> assertTrue(report.readable(), "The last block decides the reading"),
                () -> assertEquals(EgressReport.LOOKUP_NONE, report.lookup(), "The last block's lookup is kept"));
    }

    @Test
    @DisplayName("refuses a key the vocabulary does not know")
    void anUnknownKeyIsUnreadable() {
        var report = EgressReport.parse(EgressReport.MARKER + "\nunknown=value\n");

        assertAll(
                () -> assertTrue(report.present(), "The marker is present"),
                () -> assertFalse(report.wellFormed(), "An unknown key makes the block unreadable"));
    }

    @Test
    @DisplayName("refuses a line without a key and a duplicated single-valued key")
    void aMalformedLineIsUnreadable() {
        var withoutSeparator = EgressReport.parse(EgressReport.MARKER + "\njust-a-word\n");
        var duplicated = EgressReport.parse(EgressReport.MARKER + "\nlookup=none\nlookup=own\n");

        assertAll(
                () -> assertFalse(withoutSeparator.wellFormed(), "A line without '=' is unreadable"),
                () -> assertFalse(duplicated.wellFormed(), "A duplicated lookup is unreadable"));
    }

    @Test
    @DisplayName("refuses a value outside its closed set")
    void aValueOutsideItsSetIsUnreadable() {
        var lookup = EgressReport.parse(EgressReport.MARKER + "\nlookup=itself\n");
        var route = EgressReport.parse(EgressReport.MARKER + "\nroute=somewhere\n");
        var read = EgressReport.parse(EgressReport.MARKER + "\nread=maybe\n");

        assertAll(
                () -> assertFalse(lookup.wellFormed(), "A lookup outside its set is unreadable"),
                () -> assertFalse(route.wellFormed(), "A route outside its set is unreadable"),
                () -> assertFalse(read.wellFormed(), "A read outside its set is unreadable"));
    }

    @Test
    @DisplayName("refuses a denial count that is not a bounded number")
    void anUnreadableCountIsRefused() {
        var negative = EgressReport.parse(EgressReport.MARKER + "\ndenied_write=-1\n");
        var letters = EgressReport.parse(EgressReport.MARKER + "\ndenied_read=many\n");
        var tooLong = EgressReport.parse(EgressReport.MARKER + "\ndenied_write=1234567\n");

        assertAll(
                () -> assertFalse(negative.wellFormed(), "A signed count is unreadable"),
                () -> assertFalse(letters.wellFormed(), "A non-numeric count is unreadable"),
                () -> assertFalse(tooLong.wellFormed(), "A count above the bound is unreadable"));
    }

    @Test
    @DisplayName("refuses an unused path that is blank or carries a control character")
    void anUnboundedTokenIsUnreadable() {
        var blank = EgressReport.parse(EgressReport.MARKER + "\nunused=\n");
        var control = EgressReport.parse(EgressReport.MARKER + "\nunused=/tmp/a\tb\n");

        assertAll(
                () -> assertFalse(blank.wellFormed(), "A blank path is unreadable"),
                () -> assertFalse(control.wellFormed(), "A path with a control character is unreadable"));
    }

    @Test
    @DisplayName("refuses a null answer")
    void aNullAnswerIsRefused() {
        assertThrows(NullPointerException.class, () -> EgressReport.parse(null),
                "A null answer is refused before it is read");
    }
}
