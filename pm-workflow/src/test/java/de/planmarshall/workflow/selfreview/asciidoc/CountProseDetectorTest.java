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
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;

/** The wordings are the contract: the detector reads English prose, and PM-EXT-5 names these. */
@DisplayName("A count in prose that does not fit its list is a candidate")
class CountProseDetectorTest {

    private static final String PATH = "doc/flags.adoc";
    private static final String OTHER = "doc/guide/other.adoc";

    private final CountProseDetector detector = new CountProseDetector();

    private static String items(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(index -> "* `--flag" + index + "`: what it does")
                .collect(Collectors.joining("\n", "\n", "\n"));
    }

    private static String rows(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(index -> "|`f" + index + "`\n|text")
                .collect(Collectors.joining("\n\n", "\n[cols=\"1,3\"]\n|===\n|Field |Meaning\n\n", "\n|===\n"));
    }

    private List<SurfaceCandidate> added(String text) {
        return detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, null, text))));
    }

    @Nested
    @DisplayName("in the section of the list")
    class InSection {

        @Test
        @DisplayName("\"the eight list flags\" over nine items is a candidate with its line and its words")
        void adjectiveSeparatedCount() {
            var candidates = added("== Flags\n\nThe command reads the eight list flags.\n" + items(9));

            assertEquals(1, candidates.size(), "the stale count is the one candidate");
            assertEquals("eight list flags", candidates.getFirst().cause(), "the words that state the count");
            assertEquals(new LineRange(3, 3), candidates.getFirst().lines(), "the line of the sentence");
            assertEquals(PATH, candidates.getFirst().path(), "the document that states it");
            assertTrue(candidates.getFirst().reason().contains("states 8 where the enumeration has 9"),
                    "the reason names both numbers");
        }

        @Test
        @DisplayName("\"Thirteen\" over a table of fifteen rows is a candidate, the header row not counted")
        void countOverTable() {
            assertEquals(1, added("== Fields\n\nThirteen fields describe a finding:\n" + rows(15)).size(),
                    "thirteen is not fifteen");
            assertTrue(added("== Fields\n\nFifteen fields describe a finding:\n" + rows(15)).isEmpty(),
                    "the right count is no candidate");
        }

        @Test
        @DisplayName("\"Thirteen\" over fifteen members written in the sentence is a candidate")
        void countOverInlineMembers() {
            var members = IntStream.rangeClosed(1, 15).mapToObj(index -> "`m" + index + "`")
                    .collect(Collectors.joining(", "));

            assertEquals(1, added("Thirteen members exist: " + members + ".\n").size(), "the sentence lists fifteen");
            assertTrue(added("Fifteen members exist: " + members + ".\n").isEmpty(), "the right count is none");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".The eight list flags", ".Eight flags", ".8 flags of the command"})
        @DisplayName("a wrong caption is a candidate")
        void wrongCaption(String caption) {
            assertEquals(1, added("== Flags\n\nText.\n\n" + caption + items(9)).size(), "the caption is stale");
            assertTrue(added("== Flags\n\nText.\n\n" + caption + items(8)).isEmpty(), "a right caption is none");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"The third item wins.", "The 3rd rule wins.", "It is a 3-state vocabulary.",
                "These three states exist.", "The three `new` states exist."})
        @DisplayName("an ordinal past the end and a compound count are candidates")
        void ordinalAndCompound(String sentence) {
            assertEquals(1, added("== States\n\n" + sentence + "\n" + items(2)).size(), "the list has two items");
            assertTrue(added("== States\n\n" + sentence + "\n" + items(3)).isEmpty(), "three items fit the count");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"It works in two ways.", "It waits for the 30 seconds.", "One of the flags is new.",
                "Version 25 is the baseline.", "The `eight` flags.", "The first two flags are old."})
        @DisplayName("a number that says nothing about the list is no candidate")
        void unrelatedNumbers(String sentence) {
            assertTrue(added("== Flags\n\n" + sentence + "\n" + items(9)).isEmpty(), "no count of the list");
        }

        @Test
        @DisplayName("a count that fits one of two lists, the nested items or the subsections is none")
        void countThatFitsSomething() {
            assertTrue(added("== A\n\nThe three flags.\n" + items(5) + "\nText.\n" + items(3)).isEmpty(),
                    "one of the two lists has three items");
            assertTrue(added("== A\n\nThe three flags.\n\n* a\n** b\n** c\n").isEmpty(), "three items of all levels");
            assertTrue(added("== The two parts\n" + items(5) + "\n=== One\n\nText.\n\n=== Two\n").isEmpty(),
                    "the section has two subsections");
        }

        @Test
        @DisplayName("a listing is no list, and a table that does not fill its rows has no count")
        void verbatimAndUncountable() {
            assertTrue(added("== A\n\nThe three flags.\n\n----\n* a\n* b\n----\n").isEmpty(),
                    "a listing is verbatim text");
            assertTrue(added("== A\n\nThe three flags.\n\n[cols=\"1,1\"]\n|===\n|a |b\n|c\n|===\n").isEmpty(),
                    "the rows cannot be counted");
        }

        @Test
        @DisplayName("a cell over two rows counts as the cells it fills")
        void spannedCells() {
            var table = "\n[cols=\"1,1\"]\n|===\n.2+|a |b\n|c\n2+|d\n|===\n";

            assertTrue(added("== A\n\nThe three rows follow:\n" + table).isEmpty(), "the table has three rows");
            assertEquals(1, added("== A\n\nThe four rows follow:\n" + table).size(), "it does not have four");
        }
    }

    @Nested
    @DisplayName("against the base")
    class AgainstBase {

        private final String guide = "== Use\n\nSee xref:../flags.adoc#flags[the eight list flags] first.\n";

        private String flags(int count) {
            return "= Command\n\n[#flags]\n== Flags\n" + items(count);
        }

        @Test
        @DisplayName("a file the plan did not edit is a candidate when its linked list grew")
        void untouchedFileGoesStale() {
            var surface = new ReviewSurface(List.of(new ChangedContent(PATH, null, flags(8), flags(9))),
                    List.of(ChangedContent.unchanged(OTHER, guide)));

            var candidates = detector.detect(surface);

            assertEquals(List.of(OTHER), candidates.stream().map(SurfaceCandidate::path).toList(),
                    "the untouched document is the candidate");
        }

        @Test
        @DisplayName("content equal to the base is no candidate, and seeding the class names it all the same")
        void contentEqualToBase() {
            var surface = ReviewSurface.of(List.of(ChangedContent.unchanged(PATH, flags(9)),
                    ChangedContent.unchanged(OTHER, guide)));

            assertTrue(detector.detect(surface).isEmpty(), "the change brought nothing");
            assertEquals(1, detector.seed(surface).size(), "the class still has its place");
        }

        @Test
        @DisplayName("a renamed document with the mismatch it had is no candidate")
        void renamedDocument() {
            var text = "== Flags\n\nThe eight flags.\n" + items(9);

            assertTrue(detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, OTHER, text, text))))
                    .isEmpty(), "a rename alone brings no mismatch");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"<<list,the eight flags>>", "the eight flags of <<list>>",
                "the eight flags (link:flags.adoc#list[here])"})
        @DisplayName("a link to the list itself decides over the section of the sentence")
        void linkToBlock(String wording) {
            var text = "== Use\n\nRead " + wording + ".\n" + items(8) + "\n== Flags\n\n[#list]\n" + items(9).strip();

            assertEquals(1, added(text).size(), "the linked list has nine items");
        }

        @Test
        @DisplayName("a link to a document that was not handed is held against the own section")
        void unresolvedLink() {
            assertTrue(added("== Use\n\nSee xref:gone.adoc#x[the eight flags].\n").isEmpty(),
                    "nothing is known about the target");
        }
    }
}
