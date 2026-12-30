/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.java;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;

/** The Java texts are the contract: a set and the forms it is restated in. */
@DisplayName("A literal set that restates a declared one")
class RestatedSetDetectorTest {

    private static final String KIND = "enum Kind {\n BUILD(\"build\"), JOB(\"job\"), COMMIT(\"commit\");\n}\n";
    private static final String CONSTANT = "class Names {\n static final Set<String> ALL = Set.of(\"a\", \"b\");\n}\n";

    private final RestatedSetDetector detector = new RestatedSetDetector();

    private static String user(String statement) {
        return "class User {\n void use() {\n " + statement + "\n }\n}\n";
    }

    private List<SurfaceCandidate> added(String declaring, String using) {
        return detector.detect(ReviewSurface.of(List.of(new ChangedContent("src/Kind.java", null, declaring, declaring),
                new ChangedContent("src/User.java", null, user(""), using))));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ok(Set.of(\"build\", \"job\", \"commit\"));",
            "ok(List.of(\"BUILD\", \"JOB\", \"COMMIT\"));",
            "String[] all = {\"commit\", \"job\", \"build\"};", "ok(Set.of(\"build\", \"job\", \"commit\", \"new\"));",
            "ok(Set.of(\"build\", \"job\"));"})
    @DisplayName("a literal set beside its enum is a candidate, also when it drifted by one")
    void besideEnum(String statement) {
        var candidates = added(KIND, user(statement));

        assertEquals(1, candidates.size(), "the literals restate the enum");
        assertEquals(3, candidates.getFirst().lines().first(), "the line of the literals");
        assertTrue(candidates.getFirst().reason().contains("Kind"), "the reason names the enum");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ok(Names.ALL);", "ok(EnumSet.allOf(Kind.class));", "ok(Set.of(Kind.BUILD, Kind.JOB));",
            "ok(Set.of(\"red\", \"green\"));", "ok(\"build\");", "ok(\"build\", name);"})
    @DisplayName("a reference to the constant and another set are none")
    void reference(String statement) {
        assertTrue(added(KIND, user(statement)).isEmpty(), "no set is restated here");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"class User {\n @ValueSource(strings = {#})\n void use() {\n }\n}\n",
            "class User {\n\n void use(@OneOf({#}) String kind) {\n }\n}\n",
            "\n@OneOf({#})\nclass User {\n}\n", "class User {\n @OneOf({#})\n String kind;\n}\n",
            "enum User {\n @OneOf({#})\n RED\n}\n", "record User(\n @OneOf({#}) String kind) {\n}\n"})
    @DisplayName("a literal set in the annotation of a declaration is a candidate")
    void inAnnotation(String text) {
        var using = text.replace("#", "\"BUILD\", \"JOB\", \"COMMIT\"");
        var surface = ReviewSurface.of(List.of(new ChangedContent("src/Kind.java", null, KIND, KIND),
                new ChangedContent("src/User.java", null, null, using)));

        assertAll(() -> assertEquals(1, detector.detect(surface).size(), "the annotation restates the enum"),
                () -> assertEquals(1, detector.seed(surface).size(), "the class has its place at the head"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"enum Side { LEFT(\"left\", \"right\"), RIGHT(\"right\", \"left\"); }",
            "enum Side { LEFT(\"left\", List.of(\"left\", \"right\")), RIGHT(\"right\"); }"})
    @DisplayName("what the constants of an enum are built from restates no set")
    void argumentsOfConstants(String text) {
        assertTrue(added(KIND, text).isEmpty(), "the enum declares the set itself");
    }

    @Test
    @DisplayName("the annotation of a constant is not the set the constant declares")
    void annotationOfAConstant() {
        var constant = CONSTANT.replace(" static final", " @OneOf({\"c\", \"d\"})\n static final");

        assertEquals(1, added(constant, user("ok(Set.of(\"a\", \"b\"));")).size(), "the set of the constant");
        assertTrue(added(constant, user("ok(Set.of(\"c\", \"d\"));")).isEmpty(), "the annotation declares none");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ok(Set.of(\"\\142uild\", \"job\", \"commit\"));",
            "ok(Set.of(\"\\u0062uild\", \"job\", \"commit\"));",
            "ok(Set.of(\"\"\"\n build\\\n \"\"\", \"job\", \"commit\"));"})
    @DisplayName("a value is the same however its characters are written, and the reason keeps the source")
    void escapedValues(String statement) {
        var plain = user("ok(Set.of(\"build\", \"job\", \"commit\"));");
        var escaped = KIND.replace("\"build\"", "\"\\142uild\"");

        assertAll(() -> assertEquals(1, added(KIND, user(statement)).size(), "the literals restate the enum"),
                () -> assertEquals(1, added(escaped, plain).size(), "the enum has the same values"),
                () -> assertFalse(added(KIND, user(statement)).getFirst().reason().contains("differs"),
                        "no value differs from the declared"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"\\\\u0062uild", "\\\\142uild", "\\qbuild"})
    @DisplayName("an escaped backslash begins no escape, and an escape that is none is read as written")
    void escapedBackslash(String value) {
        assertTrue(added(KIND, user("ok(Set.of(\"" + value + "\", \"job\", \"commit\"));")).isEmpty(),
                "the value is another one");
    }

    @Test
    @DisplayName("the first string of a constant is its value, not a character in front of it")
    void characterInFrontOfTheValue() {
        var sides = "enum Side {\n A('a', \"left\"), B('b', \"right\");\n}\n";

        assertAll(() -> assertEquals(1, added(sides, user("ok(List.of(\"left\", \"right\"));")).size(),
                        "the literals restate the strings"),
                () -> assertTrue(added(sides, user("ok(List.of(\"a\", \"b\"));")).isEmpty(),
                        "the characters are no value"));
    }

    @Test
    @DisplayName("a value that differs in a control character is named so that it can be read")
    void controlCharacterInTheReason() {
        var ends = "enum End { LF(\"\\n\"), CRLF(\"\\r\\n\"), CR(\"\\r\"); }";

        assertTrue(added(ends, user("ok(Set.of(\"\\n\", \"\\r\\n\"));")).getFirst().reason()
                .endsWith("differs in \\u000d"), "the reason holds no raw character");
    }

    @Test
    @DisplayName("a literal set beside the constant that holds it is a candidate, the constant itself is none")
    void besideConstant() {
        var candidates = added(CONSTANT, user("ok(List.of(\"b\", \"a\"));"));

        assertEquals(List.of("src/User.java"), candidates.stream().map(SurfaceCandidate::path).toList(),
                "the second place restates the first");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {" ", "\n"})
    @DisplayName("a second constant with the members of the first is a candidate, also on one line")
    void twoConstants(String between) {
        var constants = "class Names { static final Set<String> A = Set.of(\"a\", \"b\");" + between
                + "static final Set<String> B = Set.of(\"a\", \"b\"); }";

        assertEquals(1, added(KIND, constants).size(), "the later one restates the earlier one");
    }

    @Test
    @DisplayName("a restatement in a file that moved is none")
    void movedFile() {
        var user = user("ok(Set.of(\"build\", \"job\", \"commit\"));");

        assertTrue(detector.detect(ReviewSurface.of(List.of(ChangedContent.unchanged("src/Kind.java", KIND),
                new ChangedContent("src/User.java", null, user, null),
                new ChangedContent("lib/User.java", null, null, user)))).isEmpty(), "the base had it elsewhere");
    }

    @Test
    @DisplayName("a restatement the base had is none until the declared set changes")
    void baseHadIt() {
        var user = user("ok(Set.of(\"build\", \"job\", \"commit\"));");
        var grown = KIND.replace("COMMIT(\"commit\")", "COMMIT(\"commit\"), RUN(\"run\")");
        var same = ReviewSurface.of(List.of(ChangedContent.unchanged("src/Kind.java", KIND),
                ChangedContent.unchanged("src/User.java", user)));
        var drifted = ReviewSurface.of(List.of(new ChangedContent("src/Kind.java", null, KIND, grown),
                ChangedContent.unchanged("src/User.java", user)));

        assertTrue(detector.detect(same).isEmpty(), "the change brought nothing");
        assertEquals(1, detector.seed(same).size(), "the class has its place at the head");
        assertTrue(detector.detect(drifted).getFirst().reason().endsWith("differs in run"),
                "the drift names the value");
    }

    @Test
    @DisplayName("a second restatement beside one the base had is a candidate")
    void secondOccurrence() {
        var set = "ok(Set.of(\"build\", \"job\", \"commit\"));";

        assertEquals(1, detector.detect(ReviewSurface.of(List.of(ChangedContent.unchanged("src/Kind.java", KIND),
                        new ChangedContent("src/User.java", null, user(set), user(set + " more(); " + set))))).size(),
                "the change wrote one of the two");
    }
}
