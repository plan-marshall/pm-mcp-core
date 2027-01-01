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

import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.ReviewSurface;

/** The Java texts are the contract: each pair is one of the closed list. */
@DisplayName("Two guards of one edit that differ in strength")
class PairStrengthDetectorTest {

    private final PairStrengthDetector detector = new PairStrengthDetector();

    private static String type(String first, String second) {
        return "class A {\nvoid read(String name) {\n" + first + "\n}\nvoid write(String name) {\n" + second
                + "\n}\n}\n";
    }

    private static ReviewSurface surface(String base, String head) {
        return ReviewSurface.of(List.of(new ChangedContent("src/A.java", null, base, head)));
    }

    @ParameterizedTest(name = "{0} beside {1}")
    @CsvSource(delimiter = '|', textBlock = """
            if (name.isBlank()) throw x; | if (name.isEmpty()) throw x;
            if (name.strip().isEmpty()) throw x; | if (name.isEmpty()) throw x;
            if (!name.matches(P)) throw x; | if (!name.contains(P)) throw x;
            if (name.contains(P)) throw x; | if (name.startsWith(P)) throw x;
            """)
    @DisplayName("the weaker of the two is the candidate")
    void weakerIsCandidate(String stronger, String weaker) {
        var candidates = detector.detect(surface(type("", ""), type(stronger, weaker)));

        assertEquals(1, candidates.size(), "one of the two is weaker");
        assertEquals(6, candidates.getFirst().lines().first(), "the line of the weaker one");
        assertTrue(candidates.getFirst().reason().contains("in line 3"), "the reason names the stronger one");
    }

    @Test
    @DisplayName("two guards of the same strength are none")
    void sameStrength() {
        assertTrue(detector.detect(surface(type("", ""),
                        type("if (name.isBlank()) throw x;", "if (name.isBlank()) throw x;"))).isEmpty(),
                "both guards are strong");
    }

    @Test
    @DisplayName("two guards of another subject are no pair")
    void anotherSubject() {
        var head = """
                class A {
                void read(String name) {
                if (name.isBlank()) throw x;
                }
                void write(String title) {
                if (title.isEmpty()) throw x;
                }
                }
                """;

        assertTrue(detector.detect(surface("class A {\n}\n", head)).isEmpty(),
                "the two guards have different subjects");
    }

    @Test
    @DisplayName("a guard that moved from a block to the constructor was not written in the edit")
    void movedGuard() {
        var check = "{\nif (name.isEmpty()) throw x;\n}\n";
        var added = "void write(String name) {\nif (name.isBlank()) throw x;\n}\n";

        assertTrue(detector.detect(surface("class A {\n" + check + "}\n", "class A {\nA() " + check + added + "}\n"))
                .isEmpty(), "only one of the two is new");
    }

    @Test
    @DisplayName("a pair of which one stood at the base is none, and seeding the class finds it")
    void oldPair() {
        var strong = "if (name.isBlank()) throw x;";
        var surface = surface(type(strong, ""), type(strong, "if (name.isEmpty()) throw x;"));

        assertTrue(detector.detect(surface).isEmpty(), "the two were not written in one edit");
        assertEquals(1, detector.seed(surface).size(), "the class has its place at the head");
    }
}
