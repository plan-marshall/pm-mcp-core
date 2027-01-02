/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The registry of the two compiled mutation report parsers: the ids of {@link MutationFormat}, lookup and refusal of
 * unknown ids, and a repeated id refused at construction.
 *
 * @since 0.1
 */
@DisplayName("MutationReportParsers")
class MutationReportParsersTest {

    @Test
    @DisplayName("compiles the mutation report parsers under the format ids")
    void compilesTheTwoParsers() {
        MutationReportParsers parsers = MutationReportParsers.compiled();
        var expectedIds = Arrays.stream(MutationFormat.values()).map(MutationFormat::id).toList();

        assertAll(
                () -> assertEquals(expectedIds, List.copyOf(parsers.ids()),
                        "The compiled registry lists the format ids in order"),
                () -> assertEquals(List.of("pit-xml", "mutation-report-json"), expectedIds,
                        "The published format ids keep their spelling and order"),
                () -> assertEquals("pit-xml", parsers.require("pit-xml").id(),
                        "The pit-xml parser is found by its id"),
                () -> assertEquals("mutation-report-json", parsers.require("mutation-report-json").id(),
                        "The JSON parser is found by its id"),
                () -> assertEquals("pit-xml", parsers.find("pit-xml").orElseThrow().id(),
                        "Find returns the pit-xml parser"),
                () -> assertTrue(parsers.find("unknown-parser").isEmpty(),
                        "An unknown parser id is answered empty"));
    }

    @Test
    @DisplayName("refuses an unregistered id naming it")
    void refusesAnUnregisteredId() {
        MutationReportParsers parsers = MutationReportParsers.compiled();
        String unknown = "unknown-parser";

        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> parsers.require(unknown), "An unregistered parser id is refused");

        assertTrue(refusal.getMessage().contains(unknown), "The refusal names the unregistered id");
    }

    @Test
    @DisplayName("refuses a repeated id and null registry inputs")
    void refusesDuplicateIdsAndNulls() {
        MutationReportParsers.Parser firstPit = parser("pit-xml");
        MutationReportParsers.Parser secondPit = parser("pit-xml");
        MutationReportParsers.Parser json = parser("mutation-report-json");
        List<MutationReportParsers.Parser> duplicate = List.of(firstPit, secondPit);
        List<MutationReportParsers.Parser> withNull = Arrays.asList(firstPit, null);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MutationReportParsers(duplicate),
                        "Two parsers sharing an id are refused at construction"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationReportParsers(null),
                        "A null parser collection is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationReportParsers(withNull),
                        "A null parser in the collection is refused"),
                () -> assertEquals("mutation-report-json",
                        new MutationReportParsers(List.of(firstPit, json)).require("mutation-report-json").id(),
                        "Two distinct parser ids are both registered"),
                () -> verify(firstPit, secondPit, json));
    }

    private static MutationReportParsers.Parser parser(String id) {
        MutationReportParsers.Parser parser = createMock(MutationReportParsers.Parser.class);
        expect(parser.id()).andReturn(id).anyTimes();
        replay(parser);
        return parser;
    }
}
