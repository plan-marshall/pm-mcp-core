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

/** The Java texts are the contract: a method with and without its Javadoc. */
@DisplayName("A changed body under an unchanged Javadoc")
class StaleDescriptionDetectorTest {

    private static final String DOC = "/** Answers the first one. */";

    private final StaleDescriptionDetector detector = new StaleDescriptionDetector();

    private static String type(String javadoc, String body) {
        return "class A {\n" + javadoc + "\nint first(int a) {\n" + body + "\n}\n}\n";
    }

    private List<SurfaceCandidate> changed(String base, String head) {
        return detector.detect(ReviewSurface.of(List.of(new ChangedContent("src/A.java", null, base, head))));
    }

    @Test
    @DisplayName("the body changed and the Javadoc did not: a candidate")
    void bodyChangedAlone() {
        var candidates = changed(type(DOC, "return a;"), type(DOC, "return a + 1;"));

        assertEquals(List.of("A#first"), candidates.stream().map(SurfaceCandidate::cause).toList(),
                "the method is the one candidate");
        assertEquals(3, candidates.getFirst().lines().first(), "the method starts behind its Javadoc");
    }

    @Test
    @DisplayName("the Javadoc changed with the body: none")
    void javadocChangedToo() {
        assertTrue(changed(type(DOC, "return a;"), type("/** Answers the next one. */", "return a + 1;")).isEmpty(),
                "the description was written again");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"return a; // the first", "return\n        a;"})
    @DisplayName("a new comment and another layout are no change of the body")
    void layoutOnly(String body) {
        assertTrue(changed(type(DOC, "return a;"), type(DOC, body)).isEmpty(), "the tokens are the same");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"", "/* no Javadoc */", "/** {@inheritDoc} */"})
    @DisplayName("a method without a description of its own is none")
    void noDescription(String javadoc) {
        assertTrue(changed(type(javadoc, "return a;"), type(javadoc, "return a + 1;")).isEmpty(),
                "there is nothing to go stale");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"1, 1", "2, 0"})
    @DisplayName("a Javadoc on the line of two methods describes the one behind it")
    void twoMethodsOnOneLine(String changed, int expected) {
        var text = "class A { " + DOC + " int first() { return 1; } int second() { return 2; } }";

        assertEquals(expected, changed(text, text.replace("return " + changed, "return 3")).size(),
                "only the first method has a description");
    }

    @Test
    @DisplayName("a body that changed with its parameters is a candidate, an equal one and a kept overload are none")
    void changedParameters() {
        var base = type(DOC, "return a;");

        assertEquals(1, changed(base, type(DOC, "return b;").replace("int a)", "int a, int b)")).size(),
                "the Javadoc still describes the old body");
        assertTrue(changed(base, base.replace("int a)", "int a, int b)")).isEmpty(), "the body is the same");
        assertTrue(changed(base, base.replace("\n}\n}\n", "\n}\n" + DOC + "\nint first(long a) {\nreturn 1;\n}\n}\n"))
                .isEmpty(), "the overload is a new method");
    }
}
