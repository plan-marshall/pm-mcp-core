/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import static de.planmarshall.workflow.knowledge.KnowledgeFixture.START;
import static de.planmarshall.workflow.knowledge.KnowledgeFixture.decided;
import static de.planmarshall.workflow.knowledge.KnowledgeFixture.decidedByRole;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.Hit;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.Successor;

/**
 * The plan and decision ids, the choices and the ADR numbers of these tests are fixture names of the id grammars of
 * the stores; the searched words are generated.
 * <p>
 * The query of the knowledge search, its bounds, its order, the record in force ahead of the one it replaced, and
 * what an answer redacts and marks (PM-TOOL-3).
 */
@EnableGeneratorController
@DisplayName("Knowledge search")
class KnowledgeSearchTest {

    @TempDir
    Path root;

    private KnowledgeFixture fixture;
    private KnowledgeSearch search;

    @BeforeEach
    void setUp() {
        fixture = new KnowledgeFixture(root);
        search = fixture.search(createNiceMock(FactsTrust.class));
    }

    private KnowledgeAnswer ask(String q) {
        return search.search(new KnowledgeQuery(q, null, null));
    }

    private static List<String> identifiers(KnowledgeAnswer answer) {
        return answer.hits().stream().map(Hit::identifier).toList();
    }

    private String adrPath(int number) {
        return "doc/adr/%03d-%s.adoc".formatted(number, fixture.word());
    }

    private static String fileOf(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    @Nested
    @DisplayName("the query and its bounds")
    class Bounds {

        static Stream<Arguments> refusedParameters() {
            // The members and reasons are the closed names of a refusal.
            return Stream.of(Arguments.of("", null, null, "q", "required"),
                    Arguments.of(null, null, null, "q", "required"),
                    Arguments.of("x".repeat(201), null, null, "q", "too_long"),
                    Arguments.of("text", null, "lessons", "kind", "unknown"),
                    Arguments.of("text", " ", null, "module", "blank"),
                    Arguments.of("text", "m".repeat(201), null, "module", "too_long"));
        }

        @ParameterizedTest
        @DisplayName("a query of 0 or 201 characters, an unknown kind and a module outside its bounds are refused")
        @MethodSource("refusedParameters")
        void valuesOutsideTheBoundsAreRefused(String q, String module, String kind, String member, String reason) {
            KnowledgeSource untouched = createMock(KnowledgeSource.class);
            replay(untouched);
            var strict = new KnowledgeSearch(List.of(untouched), List::of, createNiceMock(FactsTrust.class));

            var outcome = strict.search(q, module, kind);

            verify(untouched);
            assertEquals(new KnowledgeQuery.Refused(member, reason), outcome, "the value is refused by its name");
        }

        @Test
        @DisplayName("a query of 1 and of 200 characters, with a kind and a module, is accepted")
        void valuesInsideTheBoundsAreAccepted() {
            var longest = "x".repeat(200);

            var shortest = search.search("x", null, null);
            var narrowed = search.search(longest, "m".repeat(200), "decision");

            var answer = assertInstanceOf(KnowledgeAnswer.class, narrowed, "the longest query is answered");
            assertAll("queries at the bounds",
                    () -> assertInstanceOf(KnowledgeAnswer.class, shortest, "the shortest query is answered"),
                    () -> assertEquals(new KnowledgeQuery(longest, "m".repeat(200), KnowledgeKind.DECISION),
                            answer.query(), "the query is echoed with its parameters"));
        }

        @Test
        @DisplayName("the record refuses a query the parser would refuse")
        void theRecordRefusesToo() {
            assertThrows(IllegalArgumentException.class, () -> new KnowledgeQuery("", null, null),
                    "an empty query is no query");
        }

        @Test
        @DisplayName("a query with the signs of a regular expression is searched as text")
        void patternSignsAreText() {
            var first = fixture.word();
            var second = fixture.word();
            var apart = fixture.lesson(fixture.words(3), fixture.word(), first + " " + second, false, START);
            fixture.lesson(fixture.words(3), fixture.word(), first + "x" + second, false, START);

            var answer = ask(first + ".*" + second);

            // As a pattern "first.*second" would match both lessons and ".*" every record.
            assertAll("pattern signs",
                    () -> assertEquals(List.of(apart.value()), identifiers(answer), "the words are searched as words"),
                    () -> assertEquals(0, ask(".*").total(), "a query without a word matches nothing"),
                    () -> assertEquals(1, ask("(" + first + "|").total(),
                            "an unbalanced pattern is searched as its word"));
        }

        @Test
        @DisplayName("words are compared folded to lower case and NFKC")
        void wordsAreFolded() {
            var word = fixture.word();
            var lessonId = fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
            // U+FF21.. are the full-width forms NFKC folds to ASCII letters.
            var fullWidth = new StringBuilder();
            word.chars().forEach(letter -> fullWidth.appendCodePoint(letter - 'a' + 0xFF21));

            assertEquals(List.of(lessonId.value()), identifiers(ask(fullWidth.toString())),
                    "a full-width upper-case word finds the record");
        }

        @Test
        @DisplayName("a letter written with a combining mark is found by its composed form")
        void decomposedLettersAreFolded() {
            var stem = fixture.word();
            // U+0301 is the combining acute accent; NFKC composes "e" and it to U+00E9.
            var lessonId = fixture.lesson(fixture.words(3), fixture.word(), stem + "e\u0301" + stem, false, START);

            assertEquals(List.of(lessonId.value()), identifiers(ask(stem + "\u00E9" + stem)),
                    "the composed word finds the decomposed one");
        }

        @Test
        @DisplayName("a decision is found by its own id and not by the name of its scope")
        void scopeNamesAreNoTitleWords() {
            fixture.writeLog("workspace", List.of(decided("D-0042", "alpha", fixture.word(), START)));

            // "workspace" is the scope of the identifier workspace/D-0042, and 0042 the number of its own id.
            assertAll("the words of an identifier",
                    () -> assertEquals(0, ask("workspace").total(), "the scope is no word of the record"),
                    () -> assertEquals(1, ask("0042").total(), "the number of the id finds the record"));
        }

        @Test
        @DisplayName("no match is an empty list that names what was searched")
        void noMatchNamesWhatWasSearched() {
            fixture.lesson(fixture.words(3), fixture.word(), fixture.words(3), false, START);

            var answer = ask(fixture.word());

            assertAll("an answer without a hit",
                    () -> assertEquals(List.of(), answer.hits(), "no record is listed as a hit"),
                    () -> assertEquals(0, answer.total(), "the total of the answer is zero"),
                    () -> assertEquals(List.of(KnowledgeKind.values()),
                            answer.searched().stream().map(KnowledgeAnswer.Searched::kind).toList(),
                            "every kind is named as searched"),
                    () -> assertEquals(1, answer.searched().getFirst().records(), "the lesson was searched"));
        }

        @Test
        @DisplayName("kind and module narrow the hits")
        void kindAndModuleNarrow() {
            var word = fixture.word();
            var module = fixture.word();
            fixture.module(module);
            var lessonId = fixture.lesson(fixture.words(3), module, word, false, START);
            fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
            fixture.adr(adrPath(7), fixture.words(3), "Accepted", word + " in " + module + "/src/main");
            fixture.adr(adrPath(8), fixture.words(3), "Accepted", word);
            fixture.writeLog("workspace", List.of(decided("D-0001", "alpha", word, START)));

            var all = ask(word);
            var lessons = search.search(new KnowledgeQuery(word, null, KnowledgeKind.LESSON));
            var ofModule = search.search(new KnowledgeQuery(word, module, null));

            assertAll("narrowed answers",
                    () -> assertEquals(5, all.total(), "without a filter every record is found"),
                    () -> assertEquals(2, lessons.total(), "the kind narrows to the lessons"),
                    () -> assertEquals(List.of(lessonId.value(), "007"), identifiers(ofModule),
                            "the module narrows to the records that name it"),
                    () -> assertEquals(List.of(module), ofModule.hits().getLast().modules(),
                            "the ADR names the module of its text"));
        }
    }

    @Nested
    @DisplayName("the order and the excerpt")
    class Order {

        @Test
        @DisplayName("of 25 matches 20 are returned with the total 25")
        void atMostTwentyHits() {
            var word = fixture.word();
            var decisions = new ArrayList<DecisionRecord>();
            for (var index = 1; index <= 25; index++) {
                decisions.add(decided("D-%04d".formatted(index), "alpha", word, START.plusSeconds(index)));
            }
            fixture.writeLog("workspace", decisions);

            var answer = ask(word);

            assertAll("the bound of an answer",
                    () -> assertEquals(25, answer.total(), "the total counts every match"),
                    () -> assertEquals(20, answer.hits().size(), "twenty hits are returned"),
                    () -> assertEquals("workspace/D-0025", answer.hits().getFirst().identifier(),
                            "the latest decision stands first"),
                    () -> assertEquals(new KnowledgeQuery(word, null, null), answer.query(), "the query is echoed in the answer"));
        }

        @Test
        @DisplayName("a title match stands before a text match")
        void titleBeforeText() {
            var word = fixture.word();
            var inText = fixture.lesson(fixture.words(3), fixture.word(), (word + " ").repeat(5), false,
                    START.plusSeconds(60));
            var inTitle = fixture.lesson(fixture.word() + " " + word, fixture.word(), fixture.words(3), false, START);

            assertEquals(List.of(inTitle.value(), inText.value()), identifiers(ask(word)),
                    "the title outweighs five occurrences in a text");
        }

        @Test
        @DisplayName("at equal relevance the module match stands first, then the later record, then the identifier")
        void moduleThenRecencyThenIdentifier() {
            var word = fixture.word();
            var module = fixture.word();
            fixture.module(module);
            var body = word + " " + module;
            var earlier = fixture.lesson(fixture.words(3), fixture.word(), body, false, START);
            var later = fixture.lesson(fixture.words(3), fixture.word(), body, false, START.plusSeconds(3600));
            var ofModule = fixture.lesson(fixture.words(3), module, body, false, START.minusSeconds(3600));
            var sameInstant = fixture.lesson(fixture.words(3), fixture.word(), body, false, START);

            var first = ask(word + " " + module);
            var second = ask(word + " " + module);

            var tied = Stream.of(earlier.value(), sameInstant.value()).sorted().toList();
            assertAll("the order at equal relevance",
                    () -> assertEquals(List.of(ofModule.value(), later.value(), tied.getFirst(), tied.getLast()),
                            identifiers(first), "module, then recency, then identifier decide"),
                    () -> assertEquals(first, second, "two runs over the same records agree"));
        }

        @Test
        @DisplayName("an excerpt has at most 300 characters and holds the match")
        void excerptHoldsTheMatch() {
            var word = fixture.word();
            var lessonId = fixture.lesson(fixture.words(3), fixture.word(),
                    fixture.words(60) + "\n\n" + word + "\t" + fixture.words(60), false, START);

            var hit = ask(word).hits().getFirst();

            assertAll("the excerpt of a long text",
                    () -> assertEquals(lessonId.value(), hit.identifier(), "the lesson is found by the word"),
                    () -> assertTrue(hit.excerpt().length() <= 300 && hit.excerpt().length() > 200,
                            "the excerpt is cut to at most 300 characters"),
                    () -> assertTrue(hit.excerpt().contains(" " + word + " "), "the excerpt holds the match"),
                    () -> assertFalse(hit.excerpt().contains("\n"), "white space is shown as one space"));
        }

        @Test
        @DisplayName("an excerpt splits no surrogate pair at either end")
        void excerptSplitsNoSurrogatePair() {
            var word = fixture.word();
            // U+1F600 is a character outside the basic plane: two UTF-16 units that a cut must not part.
            var pairs = "\uD83D\uDE00".repeat(Generators.integers(180, 220).next());
            fixture.lesson(fixture.words(3), fixture.word(), pairs + "x " + word + " " + pairs, false, START);
            fixture.lesson(fixture.words(3), fixture.word(), "x" + pairs + " " + word + " " + pairs, false, START);

            var excerpts = ask(word).hits().stream().map(Hit::excerpt).toList();

            assertAll("excerpts of texts of surrogate pairs",
                    () -> assertEquals(2, excerpts.size(), "both lessons are found by the word"),
                    () -> assertTrue(excerpts.stream().allMatch(excerpt -> excerpt.length() <= 300),
                            "every excerpt keeps the bound"),
                    () -> assertTrue(excerpts.stream().allMatch(excerpt -> excerpt.contains(word)),
                            "every excerpt holds the match"),
                    () -> assertTrue(excerpts.stream().allMatch(excerpt -> excerpt.codePoints()
                                    .noneMatch(codePoint -> codePoint >= 0xD800 && codePoint <= 0xDFFF)),
                            "no excerpt holds half a surrogate pair"));
        }
    }

    @Nested
    @DisplayName("the record in force")
    class InForce {

        @Test
        @DisplayName("a replaced ADR is preceded by the last record of a chain of three, also past the module filter")
        void replacedAdrIsPrecededByTheRecordInForce() {
            var word = fixture.word();
            var module = fixture.word();
            fixture.module(module);
            var lastTitle = fixture.words(3);
            var last = fixture.adr(adrPath(903), lastTitle, "Accepted", fixture.words(4));
            var middle = fixture.adr(adrPath(902), fixture.words(3), "Superseded by ADR 903", fixture.words(4));
            fixture.adr(adrPath(901), fixture.words(3),
                    "Superseded by link:%s[ADR 902]".formatted(fileOf(middle)), word + " of `" + module + "`");

            var answer = search.search(new KnowledgeQuery(word, module, null));

            assertAll("a superseded ADR and its ruling in force",
                    () -> assertEquals(List.of("903", "901"), identifiers(answer),
                            "the record in force stands directly ahead"),
                    () -> assertEquals(1, answer.total(), "the total counts the match alone"),
                    () -> assertEquals(new Successor("903", lastTitle, last), answer.hits().getLast().successor(),
                            "the hit names the last record of its chain"),
                    () -> assertTrue(answer.hits().getFirst().replacedBy().isEmpty(),
                            "the record in force names no successor"),
                    () -> assertEquals(List.of(), answer.hits().getFirst().modules(),
                            "the record in force does not name the module"));
        }

        @Test
        @DisplayName("a merged lesson is preceded by the last lesson of a chain of three")
        void mergedLessonIsPrecededByTheLessonInForce() {
            var word = fixture.word();
            var lastTitle = fixture.words(3);
            var first = fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
            var middle = fixture.lesson(fixture.words(3), fixture.word(), fixture.words(3), false, START);
            var last = fixture.lesson(lastTitle, fixture.word(), fixture.words(3), false, START);
            fixture.retireInto(first, Verdict.MERGED, middle, START.plusSeconds(10));
            fixture.retireInto(middle, Verdict.SUPERSEDED, last, START.plusSeconds(20));

            var answer = ask(word);

            // The status is the lifecycle status with the verdict of the retirement, by their wire names.
            assertAll("a merged lesson and the lesson in force",
                    () -> assertEquals(List.of(last.value(), first.value()), identifiers(answer),
                            "the lesson in force stands directly ahead"),
                    () -> assertEquals("retired (merged)", answer.hits().getLast().status(),
                            "the retired lesson shows its verdict"),
                    () -> assertEquals(new Successor(last.value(), lastTitle, "lessons/" + last.value() + ".md"),
                            answer.hits().getLast().successor(), "the hit names the last lesson of its chain"));
        }

        @Test
        @DisplayName("two hits with one successor list it once, also where it matches itself")
        void oneSuccessorIsListedOnce() {
            var word = fixture.word();
            var successor = fixture.adr(adrPath(903), fixture.words(3), "Accepted", word);
            var status = "Superseded by link:%s[ADR 903]".formatted(fileOf(successor));
            fixture.adr(adrPath(901), fixture.words(2) + " " + word, status, fixture.words(4));
            fixture.adr(adrPath(902), fixture.words(2) + " " + word, status, fixture.words(4));

            var answer = ask(word);

            assertAll("two replaced ADRs of one successor",
                    () -> assertEquals(3, answer.total(), "the successor matches too"),
                    () -> assertEquals("903", answer.hits().getFirst().identifier(),
                            "the successor stands ahead of the better match"),
                    () -> assertEquals(3, answer.hits().size(), "the successor is listed once"),
                    () -> assertEquals(2, answer.hits().stream().filter(hit -> hit.successor() != null).count(),
                            "both replaced ADRs name it"));
        }

        @Test
        @DisplayName("a circle and a missing successor name none")
        void brokenChainsNameNoSuccessor() {
            var circleWord = fixture.word();
            var missingWord = fixture.word();
            var one = adrPath(901);
            var two = adrPath(902);
            fixture.adr(one, fixture.words(3), "Superseded by link:%s[ADR 902]".formatted(fileOf(two)), circleWord);
            fixture.adr(two, fixture.words(3), "Superseded by link:%s[ADR 901]".formatted(fileOf(one)),
                    fixture.words(3));
            var gone = fixture.adr(adrPath(904), fixture.words(3), "Accepted", fixture.words(3));
            fixture.adr(adrPath(903), fixture.words(3), "Superseded by ADR 904", missingWord);
            var before = ask(missingWord);
            fixture.untrack(gone);

            var circle = ask(circleWord);
            var missing = ask(missingWord);

            assertAll("chains that do not end in a record",
                    () -> assertEquals(List.of("904", "903"), identifiers(before), "a present successor is listed"),
                    () -> assertEquals(List.of("901"), identifiers(circle), "a circle lists the hit alone"),
                    () -> assertTrue(circle.hits().getFirst().replacedBy().isEmpty(), "a circle names no successor"),
                    () -> assertEquals(List.of("903"), identifiers(missing), "a missing record lists the hit alone"),
                    () -> assertTrue(missing.hits().getFirst().replacedBy().isEmpty(),
                            "a missing record names no successor"),
                    () -> assertEquals("Superseded by ADR 904", missing.hits().getFirst().status(),
                            "the hit keeps its status"));
        }

        @ParameterizedTest
        @DisplayName("a chain whose last record is replaced by something out of the project names no successor")
        // The status texts are forms an ADR names a replacement outside its project with: literals as the contract.
        @ValueSource(strings = {"Superseded by link:../../../other-project/doc/adr/036-rule.adoc[ADR 036]",
                "Superseded by ADR 777", "Superseded by the work package `removed`", "Superseded by"})
        void chainThatLeavesTheProjectNamesNoSuccessor(String status) {
            var word = fixture.word();
            var middle = fixture.adr(adrPath(902), fixture.words(3), status, fixture.words(4));
            fixture.adr(adrPath(901), fixture.words(3), "Superseded by link:%s[ADR 902]".formatted(fileOf(middle)),
                    word);

            var answer = ask(word);

            assertAll("a chain that ends in a replaced record",
                    () -> assertEquals(List.of("901"), identifiers(answer), "the hit is listed alone"),
                    () -> assertTrue(answer.hits().getFirst().replacedBy().isEmpty(),
                            "a replaced record is not named as in force"));
        }

        @Test
        @DisplayName("a successor that matches the query and ranks lower is listed ahead with its match in the excerpt")
        void matchingSuccessorIsExcerptedAroundItsMatch() {
            var word = fixture.word();
            var successor = fixture.adr(adrPath(904), fixture.words(3), "Accepted", fixture.words(80) + " " + word);
            fixture.adr(adrPath(903), fixture.words(2) + " " + word,
                    "Superseded by link:%s[ADR]".formatted(fileOf(successor)), word);

            var answer = ask(word);

            assertAll("a successor that is a match of its own",
                    () -> assertEquals(List.of("904", "903"), identifiers(answer), "it is listed ahead, ahead of the hit"),
                    () -> assertEquals(2, answer.total(), "both records match the query"),
                    () -> assertTrue(answer.hits().getFirst().excerpt().contains(word),
                            "its excerpt holds its own match"));
        }

        @Test
        @DisplayName("a successor that is tracked only later is named from the next query on")
        void successorTrackedLaterIsNamed() {
            var word = fixture.word();
            var successor = fixture.adr(adrPath(904), fixture.words(3), "Accepted", fixture.words(3));
            fixture.untrack(successor);
            fixture.adr(adrPath(903), fixture.words(3), "Superseded by ADR 904", word);
            var before = ask(word);

            fixture.track(successor);

            assertAll("a successor that appears between two queries",
                    () -> assertEquals(List.of("903"), identifiers(before), "an untracked successor is not named"),
                    () -> assertEquals(List.of("904", "903"), identifiers(ask(word)),
                            "the tracked successor stands ahead"));
        }

        @Test
        @DisplayName("a record in force that was pulled in shows the start of its text, not a late match")
        void pulledInSuccessorIsExcerptedFromItsStart() {
            var word = fixture.word();
            var module = fixture.word();
            fixture.module(module);
            var successor = fixture.adr(adrPath(904), fixture.words(3), "Accepted", fixture.words(80) + " " + word);
            fixture.adr(adrPath(903), fixture.words(3), "Superseded by link:%s[ADR]".formatted(fileOf(successor)),
                    word + " " + module);

            var answer = search.search(new KnowledgeQuery(word, module, null));

            // "= ADR 904:" is the title line the fixture writes at the start of the file.
            assertAll("a successor past the module filter",
                    () -> assertEquals(List.of("904", "903"), identifiers(answer), "the successor is pulled in"),
                    () -> assertTrue(answer.hits().getFirst().excerpt().startsWith("= ADR 904:"),
                            "its excerpt is the start of its text"));
        }

        @Test
        @DisplayName("while the listing of the tracked files is incomplete a number alone names no successor")
        void incompleteListingNamesNoSuccessorByNumber() {
            var word = fixture.word();
            fixture.adr(adrPath(904), fixture.words(3), "Accepted", fixture.words(3));
            fixture.adr(adrPath(903), fixture.words(3), "Superseded by ADR 904", word);
            var complete = ask(word);

            fixture.incompleteListing();

            assertAll("the same files behind an incomplete listing",
                    () -> assertEquals(List.of("904", "903"), identifiers(complete),
                            "a complete listing resolves the number"),
                    () -> assertEquals(List.of("903"), identifiers(ask(word)),
                            "an incomplete listing names no successor"));
        }

        @Test
        @DisplayName("the successor counts inside the 20")
        void successorCountsInsideTheBound() {
            var word = fixture.word();
            for (var index = 0; index < 12; index++) {
                var successor = fixture.adr(adrPath(500 + index), fixture.words(3), "Accepted", fixture.words(3));
                fixture.adr(adrPath(100 + index), fixture.words(3),
                        "Superseded by link:%s[ADR]".formatted(fileOf(successor)), word);
            }

            var answer = ask(word);

            assertAll("twelve replaced ADRs",
                    () -> assertEquals(12, answer.total(), "twelve records match the query"),
                    () -> assertEquals(20, answer.hits().size(), "ten pairs fill the bound"),
                    () -> assertEquals(10, answer.hits().stream().filter(hit -> hit.successor() != null).count(),
                            "every listed hit stands behind its successor"));
        }

        @Test
        @DisplayName("a hit and its successor that do not both fit end the list")
        void aPairThatDoesNotFitEndsTheList() {
            var word = fixture.word();
            var decisions = new ArrayList<DecisionRecord>();
            for (var index = 1; index <= 19; index++) {
                decisions.add(decided("D-%04d".formatted(index), word, fixture.word(), START.plusSeconds(index)));
            }
            fixture.writeLog("workspace", decisions);
            var successor = fixture.adr(adrPath(903), fixture.words(3), "Accepted", fixture.words(3));
            fixture.adr(adrPath(901), fixture.words(3), "Superseded by link:%s[ADR]".formatted(fileOf(successor)),
                    word);

            var answer = ask(word);

            assertAll("nineteen title matches ahead of a replaced ADR",
                    () -> assertEquals(20, answer.total(), "twenty records match"),
                    () -> assertEquals(19, answer.hits().size(), "the pair that does not fit is not listed"),
                    () -> assertTrue(answer.hits().stream().allMatch(hit -> hit.kind() == KnowledgeKind.DECISION),
                            "no successor stands without its hit"));
        }
    }

    @Nested
    @DisplayName("what an answer redacts and marks")
    class Marks {

        @Test
        @DisplayName("a token in a rationale does not appear in the excerpt, also when it stands across the cut")
        void secretsAreRedactedBeforeTheCut() {
            var word = fixture.word();
            var acrossWord = fixture.word();
            var secret = Generators.letterStrings(40, 40).next();
            // "password=" is the assignment shape the redactor masks: a literal as the contract.
            // The match stands so far behind the token that a cut made before the redaction would begin inside it
            // and leave eight of its letters without the assignment that marks them.
            var filler = "x".repeat(90);
            fixture.writeLog("workspace", List.of(
                    decided("D-0001", "alpha", word + " password=" + secret, START),
                    decided("D-0002", "alpha", "password=" + secret + " " + filler + " " + acrossWord + " "
                            + fixture.words(60), START.plusSeconds(1)),
                    decided("D-0003", "password=" + secret, fixture.word(), START.plusSeconds(2))));

            var plain = ask(word).hits().getFirst();
            var across = ask(acrossWord).hits().getFirst();
            var inTitle = ask("password").hits().stream().filter(hit -> hit.identifier().endsWith("D-0003"))
                    .findFirst().orElseThrow();

            assertAll("redacted excerpts",
                    () -> assertEquals(word + " password=[redacted]", plain.excerpt(), "the token is masked in the excerpt"),
                    () -> assertTrue(across.excerpt().contains(acrossWord) && across.excerpt().length() > 250,
                            "the excerpt is cut around its match"),
                    () -> assertFalse(across.excerpt().contains(secret.substring(32)),
                            "no end of the token passes the cut"),
                    () -> assertFalse(across.excerpt().contains(secret.substring(0, 8)),
                            "no start of the token passes the cut"),
                    () -> assertFalse(inTitle.title().contains(secret), "a token in a choice is masked too"));
        }

        @Test
        @DisplayName("a token in a lesson does not appear in its excerpt or its title")
        void lessonSecretsAreRedacted() {
            var word = fixture.word();
            var secret = Generators.letterStrings(40, 40).next();
            // "password=" is the assignment shape the redactor masks: a literal as the contract.
            fixture.lesson(word + " password=" + secret, fixture.word(), word + " password=" + secret, false, START);

            var hit = ask(word).hits().getFirst();

            assertAll("a lesson that holds a token",
                    () -> assertEquals(word + " password=[redacted]", hit.excerpt(), "the body is masked in the excerpt"),
                    () -> assertEquals(word + " password=[redacted]", hit.title(), "the title of the lesson is masked"));
        }

        @Test
        @DisplayName("an untrusted lesson carries the mark and a trusted one does not")
        void untrustedLessonIsMarked() {
            var word = fixture.word();
            var untrusted = fixture.lesson(fixture.words(3), fixture.word(), word, true, START.plusSeconds(60));
            fixture.lesson(fixture.words(3), fixture.word(), word, false, START);

            var answer = ask(word);

            assertAll("the mark of a lesson",
                    () -> assertEquals(untrusted.value(), answer.hits().getFirst().identifier(),
                            "the untrusted lesson is the later one"),
                    () -> assertTrue(answer.hits().getFirst().untrusted(), "the untrusted lesson is marked"),
                    () -> assertFalse(answer.hits().getLast().untrusted(), "the trusted lesson is not marked"));
        }

        @Test
        @DisplayName("a hit that names an untrusted lesson as its successor carries the mark of that title")
        void hitNamingAnUntrustedSuccessorIsMarked() {
            var word = fixture.word();
            var first = fixture.lesson(fixture.words(3), fixture.word(), word, false, START);
            var last = fixture.lesson(fixture.words(3), fixture.word(), fixture.words(3), true, START);
            fixture.retireInto(first, Verdict.SUPERSEDED, last, START.plusSeconds(10));

            var answer = ask(word);

            assertAll("a trusted lesson replaced by an untrusted one",
                    () -> assertEquals(List.of(last.value(), first.value()), identifiers(answer),
                            "the lesson in force stands ahead"),
                    () -> assertTrue(answer.hits().getLast().untrusted(), "the hit carries the successor's mark"));
        }

        @Test
        @DisplayName("a rationale over an untrusted or missing snapshot carries the mark and a trusted one does not")
        void rationaleIsMarkedByItsFacts() {
            var word = fixture.word();
            var trustedDigest = "%064x".formatted(1);
            var untrustedDigest = "%064x".formatted(2);
            var missingDigest = "%064x".formatted(3);
            fixture.writeLog("plans/plan-live", List.of(
                    decidedByRole("D-0001", word, trustedDigest, START.plusSeconds(5)),
                    decidedByRole("D-0002", word, untrustedDigest, START.plusSeconds(4)),
                    decidedByRole("D-0003", word, missingDigest, START.plusSeconds(3)),
                    decidedByRole("D-0004", word, null, START.plusSeconds(2)),
                    decided("D-0005", "alpha", word, START.plusSeconds(1))));
            FactsTrust factsTrust = createMock(FactsTrust.class);
            expect(factsTrust.of("plan:plan-live", trustedDigest)).andReturn(FactsTrust.Verdict.TRUSTED);
            expect(factsTrust.of("plan:plan-live", untrustedDigest)).andReturn(FactsTrust.Verdict.UNTRUSTED);
            expect(factsTrust.of(anyString(), eq(missingDigest))).andReturn(FactsTrust.Verdict.UNKNOWN);
            replay(factsTrust);

            var answer = fixture.search(factsTrust).search(new KnowledgeQuery(word, null, null));

            verify(factsTrust);
            assertEquals(List.of(false, true, true, true, false), answer.hits().stream().map(Hit::untrusted).toList(),
                    "only a trusted snapshot and an operator are unmarked");
        }
    }
}
