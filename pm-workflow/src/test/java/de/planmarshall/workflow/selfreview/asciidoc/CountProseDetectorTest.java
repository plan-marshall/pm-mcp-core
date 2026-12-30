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

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"The *eight* flags are read.", "The _eight_ flags are read.",
                "All **eight** list flags are read."})
        @DisplayName("an emphasised count is read like a plain one")
        void emphasisedCount(String sentence) {
            assertEquals(1, added("== Flags\n\n" + sentence + "\n" + items(9)).size(), "the count does not fit");
        }

        @Test
        @DisplayName("a list in the sentence belongs to the count right before it, and to no other")
        void inlineListOfAnotherNoun() {
            assertTrue(added("== A\n\nThe eight flags below apply to both commands (`add`, `remove`):\n" + items(8))
                    .isEmpty(), "the bracket names the commands");
            assertTrue(added("== A\n\nTwo modes and three kinds: `a`, `b`, `c`.\n").isEmpty(),
                    "the list names the kinds");
            assertEquals(1, added("== A\n\nThe four kinds (`a`, `b`, `c`) differ.\n").size(),
                    "three members are not four");
        }

        @Test
        @DisplayName("a paragraph attached to an item ends with its blank line, and the list with the text after it")
        void attachedParagraph() {
            var text = "== A\n\nThe two flags:\n\n* a\n* b\n+\nmore of b\n\nThe %s others:\n\n* c\n* d\n* e\n";

            assertTrue(added(text.formatted("three")).isEmpty(), "two lists of two and three items");
            assertEquals(1, added(text.formatted("four")).size(), "the text between the lists is read");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"* a\n* b\ninclude::rest.adoc[]\n", "include::flags.adoc[]\n",
                "* a\nifdef::x[]\n* b\nendif::[]\n", "[cols=\"1,1\"]\n|===\ninclude::rows.adoc[]\n|===\n",
                "[cols=\"1,1\"]\n|===\n|a |b\ninclude::rows.adoc[]\n|===\n"})
        @DisplayName("a list or a table whose rest stands in another file has no known size")
        void included(String list) {
            assertTrue(added("== A\n\nThe eight flags:\n\n" + list).isEmpty(), "nobody counted the rest");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"options=\"autowidth,header\"", "options=header", "%autowidth%header",
                "opts=\"header,footer\"", "options=\"header\""})
        @DisplayName("a header row is no row, wherever the options name it")
        void headerOption(String option) {
            var footer = option.contains("footer") ? "|x |y\n" : "";

            assertTrue(added("== A\n\nThe two rows:\n\n[" + option + ",cols=\"1,1\"]\n|===\n|Name |Text\n|a |b\n|c |d\n"
                    + footer + "|===\n").isEmpty(), "two rows stand below the header");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"[#own,cols=\"1,1\",options=\"header\"]", "[id=own,cols=\"1,1\",opts=header]",
                "[id='own',cols='1,1',options='header']",
                "[#own%header,cols=\"1,1\"]", "[[own]]\n[%header,cols=\"1,1\"]"})
        @DisplayName("a table with an id of its own keeps its other attributes")
        void idAndOptions(String attributes) {
            var table = "\n== B\n\n" + attributes + "\n|===\n|Name |Text\n|a |b\n|c |d\n|===\n";

            assertTrue(added("== A\n\nThe two rows of <<own>>.\n" + table).isEmpty(), "two rows below the header");
            assertEquals(1, added("== A\n\nThe three rows of <<own>>.\n" + table).size(), "the id leads to the table");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                [title="See options=header, here",cols="1,1"]  | three
                [title="See %header, here",cols="1,1"]         | three
                [title="See cols=1, here",cols="1,1",%header]  | three
                [title="See cols=1, here",cols="1,1",opts=header] | two
                [cols="1,1",options="header"]~[opts="footer"]     | one
                [cols="1,1",options="header"]~[options="footer"]  | one
                [cols="1,1",opts=header]~[options="autowidth"]    | two
                """)
        @DisplayName("a quoted value names no attribute of the table, and the options of several lines add up")
        void quotedValue(String attributes, String count) {
            var table = "\n\n" + attributes.replace('~', '\n') + "\n|===\n|Name |Text\n|a |b\n|c |d\n|===\n";

            assertTrue(added("== A\n\nThe " + count + " rows:" + table).isEmpty(), "the rows of data have this count");
            assertEquals(1, added("== A\n\nThe nine rows:" + table).size(), "the size of the table is known");
        }

        @Test
        @DisplayName("a term with a double colon in it is an item, and a comment line between two lists parts them")
        void termsAndPartedLists() {
            assertEquals(1, added("== A\n\nThe three terms:\n\n`A::b`:: text\n`A::c`:: text\n").size(),
                    "the list has two terms");
            assertEquals(1, added("== A\n\nThe three flags:\n\n* a\n* b\n\n//-\n\n* c\n").size(),
                    "the first list has two items");
        }

        @Test
        @DisplayName("a listing that names its language ends with its plain fence")
        void fencedListing() {
            assertEquals(1, added("== A\n\n```java\n* x\n```\n\nThe eight flags:\n" + items(9)).size(),
                    "the text behind the listing is read");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"It is a twenty-one-state vocabulary.", "Rule 8 checks:"})
        @DisplayName("a number of three words is read whole, and the number of a rule is no count")
        void numberForms(String sentence) {
            assertTrue(added("== A\n\n" + sentence + "\n" + items(21)).isEmpty(), "nothing contradicts the list");
        }

        @Test
        @DisplayName("a number of three words that does not fit is a candidate")
        void longNumber() {
            assertEquals(1, added("== A\n\nIt is a twenty-one-state vocabulary.\n" + items(20)).size(),
                    "the list has twenty items");
        }

        @Test
        @DisplayName("an open block attached to an item holds no item of the list")
        void openBlock() {
            assertTrue(added("""
                    == A

                    The two flags:

                    * a
                    +
                    --
                    text

                    * inner
                    --
                    * b
                    """).isEmpty(), "the list has two items");
        }

        @Test
        @DisplayName("a comment in an open block attached to an item leaves the list as it is")
        void commentInAnOpenBlock() {
            assertTrue(added("""
                    == A

                    The two flags:

                    * a
                    +
                    --
                    text

                    // note
                    more
                    --
                    * b
                    """).isEmpty(), "the list has two items");
        }

        @Test
        @DisplayName("an open block that is attached to nothing ends the list in front of it")
        void openBlockBehindAList() {
            assertTrue(added("""
                    == A

                    The two flags:

                    * a
                    * b
                    --
                    The three flags:

                    * c
                    * d
                    * e
                    --
                    """).isEmpty(), "each sentence fits its own list");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"====", "****", "____"})
        @DisplayName("a compound block that is attached to nothing ends the list in front of it")
        void compoundBlockBehindAList(String delimiter) {
            var text = "== A\n\nThe %s flags:\n\n* a\n* b\n#\nThe three flags:\n\n* c\n* d\n* e\n#\n"
                    .replace("#", delimiter);

            assertAll(() -> assertTrue(added(text.formatted("two")).isEmpty(), "each sentence fits its own list"),
                    () -> assertTrue(added(text.formatted("two").replace(delimiter + "\nThe", "\n" + delimiter
                            + "\nThe")).isEmpty(), "also behind a blank line"),
                    () -> assertEquals(1, added(text.formatted("five")).size(), "the first list has two items"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"====\ntext\n\n* inner\n====", "****\n--\n* inner\n--\n\n* more\n****",
                "--\n====\n* inner\n====\n\n* more\n--"})
        @DisplayName("a compound block attached to an item holds no item of the list, whatever it holds itself")
        void attachedCompoundBlock(String block) {
            var text = "== A\n\nThe %s flags:\n\n* a\n+\n" + block + "\n* b\n";

            assertAll(() -> assertTrue(added(text.formatted("two")).isEmpty(), "the list has two items"),
                    () -> assertEquals(1, added(text.formatted("three")).size(), "the inner item is none of it"));
        }

        @Test
        @DisplayName("a list in a compound block ends with the block")
        void listInACompoundBlock() {
            var text = "== A\n\nThe one flag:\n\n* z\n\n====\nThe %s flags:\n\n* a\n* b\n====\n* c\n";

            assertAll(() -> assertTrue(added(text.formatted("two")).isEmpty(), "the item behind is another list"),
                    () -> assertEquals(1, added(text.formatted("three")).size(), "the block has two of its own"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"====", "--", "----"})
        @DisplayName("a block behind the text attached to an item is attached to nothing itself")
        void blockBehindAttachedText(String delimiter) {
            var block = "\n" + delimiter + "\nx\n" + delimiter + "\n";
            var text = "== A\n\nThe %s flags:\n\n* a\n* b\n+\ntext" + block + "* c\n";

            assertAll(() -> assertTrue(added(text.formatted("two")).isEmpty(), "the list ends at the block"),
                    () -> assertEquals(1, added(text.formatted("three")).size(), "the item behind is another list"));
        }

        @Test
        @DisplayName("the end of a block is not the start of one attached to the last item in it")
        void attachedTextAtTheEndOfABlock() {
            assertTrue(added("""
                    == A

                    The two flags are final.

                    ====
                    * a
                    +
                    more text
                    ====

                    They are:

                    * c
                    * d
                    """).isEmpty(), "the second list has two items");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ifdef::x[]\n* a\nendif::[]\n* b\n* c\n", "* a\nifdef::x[]\n* b\nendif::[]\n* c\n"})
        @DisplayName("a list of which a condition holds a part has no known size")
        void conditionalItem(String list) {
            assertTrue(added("== A\n\nThe two flags:\n\n" + list).isEmpty(), "nobody knows how many there are");
        }

        @Test
        @DisplayName("a list that lies in a condition as a whole is counted")
        void conditionalList() {
            assertEquals(1, added("== A\n\nThe two flags:\n\nifdef::x[]\n* a\n* b\n* c\nendif::[]\n").size(),
                    "the list has three items");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"link:pom.xml[the build]", "link:LICENSE[the licence]", "link:../src/Foo.java[the code]"})
        @DisplayName("a link to a file that is no document leaves the count with its section")
        void linkToAnotherFile(String link) {
            assertEquals(1, added("== A\n\nThe eight flags of " + link + " exist.\n" + items(9)).size(),
                    "the section has nine items");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {" The three flags.", "\tThe three flags.", " shown\nThe three flags.",
                "[.wide]\n The three flags.", "[source]\nThe three flags.", "[listing#own]\nThe three flags.",
                "[comment]\n The three flags.", "[source,text]\n--\nThe three flags.\n--",
                "[literal]\n* The three flags.", "[\"source\"]\nThe three flags.", "['source',text]\nThe three flags.",
                "[source]\nshown\n[normal]\nThe three flags.", "====\n[listing]\nshown\n[x]\nThe three flags.\n===="})
        @DisplayName("a text that is shown as written states no count")
        void textShownAsWritten(String shown) {
            assertTrue(added("== A\n\n" + shown + "\n\n* a\n* b\n").isEmpty(), "nobody states a count here");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"The three flags.", "[normal]\n The three flags.", "[NOTE]\n The three flags.",
                "[quote]\n____\nx\n____\n\nThe three flags.", "[source]\nx\n\nThe three flags.",
                "[source]\n====\nx\n====\n\nThe three flags.", "====\n[source]\nx\n====\nThe three flags.",
                "[comment]\nx\n[normal]\nThe three flags.", "[\"two words\"]\nThe three flags."})
        @DisplayName("a text with another style or behind one shown as written states its count")
        void textWithAnotherStyle(String text) {
            assertEquals(1, added("== A\n\n" + text + "\n\n* a\n* b\n").size(), "the list has two items");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"* a\n\n  shown\n* shown\n\n* b\n", "* a\n+\n  shown\n* shown\n\n* b\n",
                "* a\n\n  shown\n+\ntext\n* b\n", "* a\n  more\n* b\n", "a:: text\n\n  shown\nb:: text\n",
                "a::\n+\n  shown\n\nb:: text\n", "a::\n\n  text\n\nb::\n\ntext\n",
                "* a\n+\n--\ntext\n\n  shown\n* shown\n--\n* b\n", "* a\n+\n[source]\nshown\n* b\n",
                ". a\n+\n[literal]\nshown\nshown\n. b\n", "* a\n** n\n+\n[source]\nshown\n** m\n* b\n",
                "* a\n+\n[source]\n- shown\n* b\n", "a:: text\n+\n[source]\nshown\nb:: text\n",
                "* a\n+\n--\n[source]\n* shown\n--\n* b\n", "* a\n+\n[source]\n./shown\n* b\n",
                "* a\n+\n[source]\n\n* b\n"})
        @DisplayName("a text of an item that is shown as written takes no item of the list and does not end it")
        void textOfAnItemShownAsWritten(String items) {
            var text = "== A\n\nThe %s flags:\n\n" + items;

            assertAll(() -> assertTrue(added(text.formatted("two")).isEmpty(), "the list goes on behind the text"),
                    () -> assertEquals(1, added(text.formatted("three")).size(), "the list has two items"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"2", " 2 ", "2*", "1,1", "1;1", "2*,", "a,", "1,>.^2e"})
        @DisplayName("each form of the columns of a table gives their number")
        void formsOfTheColumns(String columns) {
            // a plain number is that many equal columns
            var count = "2*,".equals(columns) ? 3 : 2;
            var table = "\n[cols=\"" + columns + "\"]\n|===\n" + "|a\n".repeat(2 * count) + "|===\n";

            assertTrue(added("== A\n\nThe two rows follow:\n" + table).isEmpty(), "the table has two rows");
            assertEquals(1, added("== A\n\nThe four rows follow:\n" + table).size(), "it does not have four");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '~', textBlock = """
                [cols="1",format=csv,options=noheader]  ~ |===
                [cols="1",separator=!,options=noheader] ~ |===
                [cols="1",options=noheader]             ~ ,===
                """)
        @DisplayName("a table whose cells are written in another way has no size that is known")
        void foreignCells(String attributes, String delimiter) {
            var table = attributes + "\n" + delimiter + "\na|b|c\nd|e|f\n" + delimiter + "\n";

            assertTrue(added("== A\n\nThe two rows:\n\n" + table).isEmpty(), "the line is no border of a cell here");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"[cols=\"1\",format=psv,options=noheader]",
                "[cols=\"1\",separator=|,options=noheader]"})
        @DisplayName("a table that names the usual way to write its cells is counted")
        void usualCells(String attributes) {
            assertEquals(1, added("== A\n\nThe two rows:\n\n" + attributes + "\n|===\n|a|b\n|c|d\n|===\n").size(),
                    "the table has four rows");
        }

        @Test
        @DisplayName("a cell over two rows counts as the cells it fills")
        void spannedCells() {
            var table = "\n[cols=\"1,1\"]\n|===\n.2+|a |b\n|c\n2+|d\n|===\n";

            assertTrue(added("== A\n\nThe three rows follow:\n" + table).isEmpty(), "the table has three rows");
            assertEquals(1, added("== A\n\nThe four rows follow:\n" + table).size(), "it does not have four");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"two, '', 0", "three, '', 1", "three, '\n', 0", "two, '\n', 1"})
        @DisplayName("the first row of a table is no header behind a blank line")
        void blankLineBeforeTheFirstRow(String count, String blank, int expected) {
            assertEquals(expected, added("== A\n\nThe " + count + " rows follow:\n\n|===\n" + blank
                    + "|a |b\n\n|c |d\n|e |f\n|===\n").size(), "only the row right below is a header");
        }

        @Test
        @DisplayName("a cell over two rows in the first line of a table is one of its columns")
        void spannedCellInTheFirstLine() {
            var table = "\n|===\n.2+|a |b\n|c\n|d |e\n|===\n";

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
        @DisplayName("a count with a link to a document that was not handed is held against nothing")
        void unresolvedLink() {
            assertTrue(added("== Use\n\nSee xref:gone.adoc#x[the eight flags].\n" + items(3)).isEmpty(),
                    "nothing is known about the target");
            assertEquals(1, added("== Use\n\nThe eight flags of link:https://a.example/x[RFC] exist.\n" + items(3))
                    .size(), "a page of the web is no document of the change");
        }

        @Test
        @DisplayName("a sentence that leads to a list may link to another one on its way")
        void linkBesideOwnList() {
            var text = "== Use\n\nThe eight flags below follow <<names>>:\n%s\n[#names]\n== Names\n" + items(3);

            assertTrue(added(text.formatted(items(8))).isEmpty(), "the own list has the eight");
            assertEquals(1, added(text.formatted(items(9))).size(), "neither list has eight items");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                What's new?          | _whats_new
                Input/Output flags   | _inputoutput_flags
                The `a-b.c` flags    | _the_a_b_c_flags
                Größe der Liste      | _größe_der_liste
                """)
        @DisplayName("a section is found by the id its title gives (the ids are those of Asciidoctor)")
        void generatedIds(String title, String id) {
            assertEquals(1, added("== Use\n\nRead <<" + id + ",the eight flags>>.\n\n== " + title + "\n" + items(9))
                    .size(), "the linked section has nine items");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                _flags   | == Flags~8~== Flags~9               | 0
                _flags_2 | == Flags~8~== Flags~9               | 1
                _flags_3 | == Flags~8~== Flags~8~== Flags~9    | 1
                _flags   | [#own]~== Flags~9~== Flags~8        | 0
                own      | [#own]~== Flags~9~== Flags~8        | 1
                _flags   | [#_flags]~== Kinds~8~== Flags~9     | 0
                _flags_2 | [#_flags]~== Kinds~8~== Flags~9     | 1
                _flags   | [id=own]~== Flags~9~== Flags~8      | 0
                own      | [id=own]~== Flags~9~== Flags~8      | 1
                own      | [id="own",role=x]~== Flags~9        | 1
                own      | [id='own']~== Flags~9               | 1
                _flags   | [.role#own]~== Flags~9~== Flags~8   | 0
                own      | [.role#own.other]~== Flags~9        | 1
                _flags   | == Flags [[own]]~9~== Flags~8       | 0
                own      | == Flags [[own]]~9~== Flags~8       | 1
                _flags   | [reftext="Flags, id=other"]~== Flags~9               | 1
                other    | [reftext="Flags, id=other"]~== Flags~9               | 0
                own      | [reftext="Flags, id=other", id="own"]~== Flags~9     | 1
                _flags   | [reftext="Flags #other"]~== Flags~9                  | 1
                _flags_2 | [#_flags]~----~code~----~== Flags~9                  | 1
                _flags   | [#_flags]~----~code~----~== Flags~9                  | 0
                _flags_2 | [#_flags]~Text.~~== Flags~9                          | 1
                _flags_2 | [[_flags]]~Text.~~== Flags~9                         | 1
                _flags   | [#_flags]~////~code~////~== Flags~9                  | 1
                """)
        @DisplayName("sections of one title are told apart by the number behind their id")
        void repeatedTitles(String id, String sections, int expected) {
            var text = Arrays.stream(sections.split("~"))
                    .map(part -> part.length() == 1 ? items(Integer.parseInt(part)) : part + "\n")
                    .collect(Collectors.joining());

            assertEquals(expected, added("= Flags\n\n== Use\n\nRead <<" + id + ",the eight flags>>.\n\n" + text)
                    .size(), "one of the sections has nine items");
        }

        @Test
        @DisplayName("a document that moved with the mismatch it had is none")
        void movedDocument() {
            var text = "== Flags\n\nThe eight flags.\n" + items(9);

            assertTrue(detector.detect(ReviewSurface.of(List.of(new ChangedContent(OTHER, null, text, null),
                    new ChangedContent(PATH, null, null, text)))).isEmpty(), "a move alone brings no mismatch");
        }

        @Test
        @DisplayName("\"Thirteen\" in a file the plan did not edit is a candidate when its linked table grew")
        void untouchedTableCount() {
            var stale = "== Use\n\nThirteen fields stand in <<flags.adoc#flags,the table>>.\n";
            var table = "[#flags]\n== Flags\n%s";
            var surface = new ReviewSurface(List.of(new ChangedContent("doc/guide/flags.adoc", null,
                            table.formatted(rows(13)), table.formatted(rows(15)))),
                    List.of(ChangedContent.unchanged(OTHER, stale)));

            assertEquals(List.of(OTHER), detector.detect(surface).stream().map(SurfaceCandidate::path).toList(),
                    "the untouched document is the candidate");
        }
    }

    @Test
    @DisplayName("a second section with the mismatch of the base is a candidate")
    void secondOccurrence() {
        var once = "== A\n\nThe three flags.\n" + items(2);

        assertEquals(1, detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, once,
                once + "\n== B\n\nThe three flags.\n" + items(2))))).size(), "the change wrote one of the two");
    }

    @Test
    @DisplayName("a reference without a label leads to the list of another document")
    void referenceWithoutALabel() {
        var list = new ChangedContent(PATH, null, null, "[#flags]\n== Flags\n" + items(3));

        assertEquals(1, detector.detect(ReviewSurface.of(List.of(list, new ChangedContent("doc/other.adoc", null, null,
                "= Other\n\nThe two flags of <<flags.adoc#flags>> decide.\n")))).size(), "the list has three items");
    }

    @Test
    @DisplayName("two lists that changed places are the mismatch the base had")
    void reorderedLists() {
        var text = "== Flags\n\nThe four flags.\n\n%s\n\nText.\n\n%s\n";
        var two = "* a\n* b";
        var three = "* c\n* d\n* e";
        var base = text.formatted(two, three);

        assertTrue(detector.detect(ReviewSurface.of(List.of(new ChangedContent("doc/a.adoc", null, base,
                text.formatted(three, two))))).isEmpty(), "neither the sentence nor a size changed");
        assertEquals(1, detector.detect(ReviewSurface.of(List.of(new ChangedContent("doc/a.adoc", null, base,
                text.formatted(three + "\n* f\n* g", two))))).size(), "the other list has another size now");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"----, 0", "...., 0", "////, 1", ", 1"})
    @DisplayName("the anchor of another block is not the one of the list below it")
    void anchorOfAnotherBlock(@Nullable String delimiter, int expected) {
        var block = delimiter == null ? "" : delimiter + "\nx\n" + delimiter + "\n\n";

        assertEquals(expected, detector.detect(ReviewSurface.of(List.of(new ChangedContent("doc/a.adoc", null, null,
                "== A\n\nThe three flags of <<code>> decide.\n\n== B\n\n[#code]\n" + block + "* a\n* b\n"))))
                .size(), "the anchor names the block behind it");
    }

    @Test
    @DisplayName("the anchor of a list stays with it when a section follows")
    void anchorOfAListBeforeASection() {
        var text = "== A\n\nThe three flags of <<list>> decide.\n\n== B\n\n[#list]\n* a\n* b\n\n== C\n\nText.\n";

        assertEquals(1, added(text).size(), "the anchored list has two items");
        assertEquals(1, added(text.replace("[#list]\n", "[#list]\n.Flags\n")).size(), "a caption changes nothing");
    }
}
