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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;

/** The Java texts are the contract: the forms of a check the narrow rule knows. */
@DisplayName("A new parameter of a public method nothing checks")
class BoundaryInputDetectorTest {

    private static final String PATH = "src/Store.java";
    private static final String BASE = type("public void put(String name) {\n}");

    private final BoundaryInputDetector detector = new BoundaryInputDetector();

    private static String type(String members) {
        return "public class Store {\n" + members + "\nprivate void demand(String key, int limit) {\n"
                + "Objects.requireNonNull(key);\n}\n}\n";
    }

    private List<SurfaceCandidate> changed(String head) {
        return detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, BASE, head))));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"write(name, size);", "log(\"requireNonNull(size)\");", "// if (size < 0) throw x;",
            "demand(name, size);"})
    @DisplayName("a parameter only used, or checked in a comment or a string, is a candidate")
    void unchecked(String statement) {
        var candidates = changed(type("public void put(String name, int size) {\n" + statement + "\n}"));

        assertEquals(List.of("int size"), candidates.stream().map(SurfaceCandidate::cause).toList(),
                "the new parameter is the one candidate");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"if (size.isBlank()) throw x;", "Objects.requireNonNull(size);", "demand(size, 1);",
            "switch (size) { default -> run(); }", "assert size != null;", "if (size == null) { return; }"})
    @DisplayName("a checked parameter is none")
    void checked(String statement) {
        assertTrue(changed(type("public void put(String name, String size) {\n" + statement + "\n}")).isEmpty(),
                "a check reads the parameter");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"public void put(String name) {\nwrite(name);\n}", "public void put(String key) {\n}",
            "void put(String name, int size) {\n}", "public void put(String name, boolean all) {\n}",
            "public void put(String name, @NonNull String size) {\n}", "public abstract void put(String name, int i);"})
    @DisplayName("a parameter that was there, one of no public method and one without a value to refuse are none")
    void noBoundary(String member) {
        assertTrue(changed(type(member)).isEmpty(), "no new unchecked boundary input");
    }

    @Test
    @DisplayName("a check in a method of the same name on another class does not count, one in the called class does")
    void checkedByAnotherClass() {
        var paths = new ChangedContent("src/Paths.java", null, null,
                "class Paths {\nstatic void of(String text) {\nObjects.requireNonNull(text);\n}\n}\n");
        var head = "public void put(String name, String size) {\n%s.of(size);\n}";

        assertEquals(1, detector.detect(ReviewSurface.of(List.of(paths,
                new ChangedContent(PATH, null, BASE, type(head.formatted("List")))))).size(), "a list checks nothing");
        assertEquals(0, detector.detect(ReviewSurface.of(List.of(paths,
                        new ChangedContent(PATH, null, BASE, type(head.formatted("Paths")))))).size(),
                "the called one checks it");
    }

    @Test
    @DisplayName("a parameter of a method that moved to another file is none, a new one there is a candidate")
    void movedFile() {
        var gone = new ChangedContent(PATH, null, BASE, null);

        assertTrue(detector.detect(ReviewSurface.of(List.of(gone, new ChangedContent("lib/Store.java", null, null,
                BASE)))).isEmpty(), "the parameter was there before");
        assertEquals(1, detector.detect(ReviewSurface.of(List.of(gone, new ChangedContent("lib/Store.java", null,
                null, type("public void put(String name, int size) {\n}"))))).size(), "the second one is new");
    }

    @Test
    @DisplayName("seeding the class names the parameters of the base too")
    void seeding() {
        var surface = ReviewSurface.of(List.of(ChangedContent.unchanged(PATH, BASE)));

        assertTrue(detector.detect(surface).isEmpty(), "the change brought nothing");
        assertEquals(1, detector.seed(surface).size(), "the parameter of the base is unchecked");
    }

    @Test
    @DisplayName("an overload the head keeps is no earlier version of a new one")
    void newOverload() {
        var kept = "public void put(int size) {\n}\n";

        assertEquals(List.of("String name", "int size"), detector.detect(ReviewSurface.of(List.of(
                new ChangedContent(PATH, null, type(kept), type(kept
                        + "public void put(String name, int size) {\n}"))))).stream()
                .map(SurfaceCandidate::cause).toList(), "both parameters are new");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"String key, int size", "int size, String key", "int size, String name"})
    @DisplayName("a parameter that got another name is not new because another one was added")
    void renamedBesideANewOne(String parameters) {
        assertEquals(List.of("int size"), changed(type("public void put(" + parameters + ") {\n}")).stream()
                .map(SurfaceCandidate::cause).toList(), "only the size was added");
    }

    @Test
    @DisplayName("a parameter of the type of a gone one at another place among those that stayed is a new one")
    void sameTypeAtAnotherPlace() {
        var base = type("public void put(String name, int size) {\nrun();\n}");
        var head = type("public void put(int size, String path) {\nrun();\n}");

        assertEquals(List.of("String path"), detector.detect(ReviewSurface.of(List.of(
                new ChangedContent("src/main/java/Store.java", null, base, head)))).stream()
                .map(SurfaceCandidate::cause).toList(), "the path is no renamed name");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            void check(String value) { }                                | 1
            void check(String value, int limit) { }                     | 0
            void check(String value) { Objects.requireNonNull(value); } | 0
            """)
    @DisplayName("a method with a variable number of arguments does not stand in for an inherited one")
    void inheritedBesideVariableArguments(String inherited, int expected) {
        var head = type("""
                public void put(String name, String size) {
                check(size);
                }
                void check(String first, Object... rest) {
                Objects.requireNonNull(first);
                }""").replace("class Store {", "class Store extends Base {") + "class Base {\n" + inherited + "\n}\n";

        assertEquals(expected, changed(head).size(), "the call can mean the inherited method");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"assert true : size;", "assert (true) : size;", "assert a ? b : c : size;"})
    @DisplayName("the message of an assertion checks nothing")
    void assertionMessage(String statement) {
        assertEquals(1, changed(type("public void put(String name, String size) {\n" + statement + "\n}")).size(),
                "the message is no condition");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"assert (a) && size != null;", "assert all.stream().anyMatch(X::is) && ok(size) : name;",
            "assert a ? size.isEmpty() : b : name;", "assert a ? b : size.isEmpty();"})
    @DisplayName("the whole condition of an assertion is read")
    void assertionCondition(String statement) {
        assertTrue(changed(type("public void put(String name, String size) {\n" + statement + "\n}")).isEmpty(),
                "the condition reads the parameter");
    }

    @Test
    @DisplayName("a parameter handed twice is checked where one of the two is")
    void handedTwice() {
        var head = type("""
                public void put(String name, String size) {
                both(size, size);
                }
                private void both(String first, String second) {
                Objects.requireNonNull(second);
                }""");

        assertTrue(changed(head).isEmpty(), "the second place checks the value");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"public <T> Store(T value) {\n}", "public <K, V extends Comparable<V>> Store(V value) {\n}",
            "public void read(String values[]) {\nif (values == null) throw x;\n}"})
    @DisplayName("a constructor with type parameters and a checked array are none")
    void constructorAndArray(String member) {
        assertTrue(changed(type("public void put(String name) {\n}\n" + member)).isEmpty(),
                "no method has an unchecked parameter");
    }
}
