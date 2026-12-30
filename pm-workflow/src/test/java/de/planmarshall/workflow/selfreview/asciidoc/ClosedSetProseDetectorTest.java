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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;

/** The wordings are the contract: the detector reads English prose. */
@DisplayName("A set called closed that has other members than its list is a candidate")
class ClosedSetProseDetectorTest {

    private static final String PATH = "doc/kinds.adoc";
    private static final String KINDS = "\n* `build`: one\n* `job`: two\n* `commit`: three\n";

    private final Detector detector = new ClosedSetProseDetector();

    private static ReviewSurface surface(String sentence) {
        return ReviewSurface.of(List.of(new ChangedContent(PATH, null, null,
                "== Kinds\n\n" + sentence + "\n" + KINDS)));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"The kinds are a closed set of four values.", "There are exactly four kinds.",
            "The closed vocabulary has these four kinds:", "The closed set `build`, `job` decides.",
            "The four closed enum values decide.", "The list of the four kinds is closed.",
            "The closed set `Kind` has four values.", "The closed vocabulary of reasons has four members.",
            "The closed set: `build` and `job`.", "The closed set: `build`, `job`, `run`.",
            "The closed set of three values: `build`, `job`, `run`.", "Exactly four kinds: `build`, `job`, `commit`."})
    @DisplayName("another number of members is a candidate")
    void anotherNumber(String sentence) {
        assertEquals(1, detector.detect(surface(sentence)).size(), "the list has three members");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"The kinds are a closed set of three values.", "There are exactly three kinds.",
            "The closed set `build`, `job`, `commit` decides.", "The closed set `red`, `green` is another one.",
            "The closed issue names two kinds.", "The set is closed.",
            "In two cases the lease is closed.", "Two callers read the closed set of three values.",
            "Two callers read a closed set.", "The three closed enum values decide.",
            "With two exceptions, the closed set below is final.",
            "The three kinds take exactly two values.", "Every kind takes exactly two values.",
            "The closed set of modes applies to two lists.",
            "Exactly three kinds: `build`, `job`, `commit`."})
    @DisplayName("the right number, another set and a sentence without a set are none")
    void noContradiction(String sentence) {
        assertTrue(detector.detect(surface(sentence)).isEmpty(), "nothing contradicts the list");
    }

    @Test
    @DisplayName("one sentence is the candidate of one detector")
    void noDoubleReport() {
        var closed = surface("The closed set has the four kinds.");

        assertEquals(List.of(ClosedSetProseDetector.DETECTOR), new DocumentationSurfacer().detectors().stream()
                        .flatMap(each -> each.detect(closed).stream()).map(SurfaceCandidate::detector).toList(),
                "the count detector leaves the closed set alone");
    }

    @Test
    @DisplayName("a count beside a closed set it does not belong to stays with the count detector")
    void otherCountInTheSentence() {
        var text = surface("The eight kinds below are read from a closed set of modes.");

        assertEquals(List.of(CountProseDetector.DETECTOR), new DocumentationSurfacer().detectors().stream()
                        .flatMap(each -> each.detect(text).stream()).map(SurfaceCandidate::detector).toList(),
                "the count is about the list");
    }

    @Test
    @DisplayName("a contradiction the base had is found by seeding only")
    void baseHadIt() {
        var text = "== Kinds\n\nThere are exactly four kinds.\n" + KINDS;
        var same = ReviewSurface.of(List.of(ChangedContent.unchanged(PATH, text)));

        assertTrue(detector.detect(same).isEmpty(), "the change brought nothing");
        assertEquals(1, detector.seed(same).size(), "the class still has its place");
    }

    @Test
    @DisplayName("the reason names the members that differ when the number is the same")
    void differingMembers() {
        var reason = detector.detect(surface("The closed set: `build`, `job`, `run`.")).getFirst().reason();

        assertTrue(reason.contains("commit") && reason.contains("run"), "one is missing and one is new");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"k10, 0", "other, 1"})
    @DisplayName("an item behind a number of two digits is a member like any other")
    void numberOfTwoDigits(String last, int expected) {
        var nine = IntStream.rangeClosed(1, 9).mapToObj(number -> "`k" + number + "`").toList();
        var items = IntStream.rangeClosed(1, 10).mapToObj(number -> number + ". `k" + number + "`\n")
                .collect(Collectors.joining());

        assertEquals(expected, detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, null,
                "== Kinds\n\nThe closed set: " + String.join(", ", nine) + ", `" + last + "`.\n\n" + items))))
                .size(), "the list has the ten names");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '~', textBlock = """
            [cols="1",options="header"] ~ `Kind` ~ `build` ~ job   ~        ~ 0
            [cols="1",options="header"] ~ `Kind` ~ `build` ~ `job` ~        ~ 0
            [cols="1",options="header"] ~ `Kind` ~ `build` ~ `run` ~        ~ 1
            [%header%footer,cols="1"]   ~ `Kind` ~ `build` ~ `job` ~ `all`  ~ 0
            [%header%footer,cols="1"]   ~ `Kind` ~ `build` ~ `run` ~ `all`  ~ 1
            [cols="1"]                  ~        ~ `build` ~ `run` ~        ~ 1
            """)
    @DisplayName("the names in the header and the footer of a table are no members")
    void headerOfATable(String attributes, String header, String first, String second, String footer, int expected) {
        var rows = Stream.of(header, first, second, footer).filter(Objects::nonNull).map(cell -> "|" + cell + "\n")
                .collect(Collectors.joining());

        assertEquals(expected, detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, null,
                "== Kinds\n\nThe closed set: `build`, `job`.\n\n" + attributes + "\n|===\n" + rows + "|===\n"))))
                .size(), "only the rows of data hold members");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '~', textBlock = """
            |`build` .2+|both #|`%s`                       ~ run ~ 1
            |`build` .2+|both #|`%s`                       ~ job ~ 0
            |`build` |both #|`%s` |both                    ~ run ~ 1
            2+|`build` #|`%s` |`other`                     ~ run ~ 1
            2+|`build` #|`%s` |`other`                     ~ job ~ 0
            """)
    @DisplayName("a member is what stands in the first column, also below a cell over two rows")
    void spannedRows(String rows, String second, int expected) {
        assertEquals(expected, detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, null,
                        "== Kinds\n\nThe closed set: `build`, `job`.\n\n[cols=\"1,1\"]\n|===\n"
                                + rows.formatted(second).replace("#", "\n") + "\n|===\n")))).size(),
                "the first column holds the two members");
    }

    @ParameterizedTest(name = "{0}, {1}")
    @CsvSource({"'', run, 1", "'', job, 0", "'[cols=\"1,1\"]', run, 1", "'[cols=\"1,1\"]', job, 0"})
    @DisplayName("only the first cell of a row is a member, however its cells are written")
    void firstColumn(String attributes, String second, int expected) {
        var table = """
                |===
                |Kind |Description

                |`build`
                |`first description`

                |`%s`
                |`second description`
                |===
                """.formatted(second);

        assertEquals(expected, detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, null,
                        "== Kinds\n\nThe closed set: `build`, `job`.\n\n" + attributes + "\n" + table)))).size(),
                "the descriptions are no members");
    }

    @Test
    @DisplayName("a comment in a table is no row of it")
    void commentInATable() {
        var table = "|===\n// kinds\n|`x` |`job`\n|===\n";

        assertEquals(1, detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, null,
                        "== Kinds\n\nThe closed set: `build`, `job`.\n\n* `build`\n* `run`\n\n" + table)))).size(),
                "the second column does not answer for the list");
    }

    @Test
    @DisplayName("a list whose items do not all begin with a name says nothing about other names")
    void unknownMembers() {
        assertTrue(detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, null,
                        "== Kinds\n\nThe closed set: `build`, `job`.\n\n* `build`: one\n* another one\n")))).isEmpty(),
                "the second member is not known");
    }
}
