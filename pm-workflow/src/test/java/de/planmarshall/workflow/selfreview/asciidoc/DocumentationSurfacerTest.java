/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.asciidoc;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.ChangedContent;

/** The AsciiDoc text and the names of the domain, the class and the detectors are the contract. */
@DisplayName("The surfacer of the documentation domain")
class DocumentationSurfacerTest {

    private static final String TEXT = """
            = Title

            == States

            The states are:

            * one
            * two

            ----
            a

            b
            ----

            == Next

            End.
            """;

    private final DocumentationSurfacer surfacer = new DocumentationSurfacer();

    @ParameterizedTest(name = "line {0} brings {1} to {2}")
    @CsvSource({"7, 7, 8", "12, 10, 14", "5, 3, 15"})
    @DisplayName("the passage around a hunk is the list, the block or the section it stands in")
    void passages(int line, int first, int last) {
        assertEquals(new LineRange(first, last), surfacer.enclosingPassage(TEXT, new LineRange(line, line)),
                "the whole passage around the line");
    }

    @ParameterizedTest(name = "line {0} brings {1} to {2}")
    @CsvSource({"4, 3, 5", "9, 8, 10", "12, 7, 13", "15, 14, 16", "18, 1, 20"})
    @DisplayName("the passage around a hunk is the smallest block it stands in, also one that holds other blocks")
    void passagesInBlocks(int line, int first, int last) {
        var text = "== A\n\n====\ntext\n====\n\n****\n--\ntext\n--\n\nmore\n****\n====\nx\n====\n\nEnd.\n====\nopen";

        assertEquals(new LineRange(first, last), surfacer.enclosingPassage(text, new LineRange(line, line)),
                "the whole passage around the line");
    }

    @Test
    @DisplayName("it covers AsciiDoc with both detectors, says its limits, and declares no symbol")
    void registration() {
        var registration = surfacer.registration();

        assertAll(
                () -> assertEquals("documentation", registration.domainId(), "the domain it is registered for"),
                () -> assertEquals(Set.of("asciidoc"), registration.contentClasses(), "the content class it covers"),
                () -> assertEquals(List.of("stale_count", "closed_set_prose"), registration.detectors(),
                        "the detectors in their order"),
                () -> assertTrue(surfacer.changedSymbols(ChangedContent.unchanged("a.adoc", TEXT)).isEmpty(),
                        "a document declares no symbol"),
                () -> assertEquals(3, Set.of(surfacer.scopeStatement(), surfacer.structuralLimit(),
                        surfacer.deltaCoverage()).size(), "three statements about the coverage"));
    }
}
