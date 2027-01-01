/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.DeclaredSymbol.Kind;

/** The texts are the contract: they do or do not name what changed. */
@DisplayName("The files of the footprint that name what changed")
class ReferenceClosureTest {

    private static final String CHANGED = "doc/spec/states.adoc";
    private static final DeclaredSymbol GONE = new DeclaredSymbol("src/A.java", "storeAll", Kind.MEMBER, null, true);

    private static List<SurfaceCandidate> closure(String path, String text) {
        return ReferenceClosure.of(List.of(ChangedContent.unchanged(path, text)), List.of(CHANGED), List.of(GONE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"see xref:states.adoc#x[States]", "link:../spec/states.adoc[States]",
            "the file doc/spec/states.adoc.", "it calls `storeAll()`", "{@link A#storeAll}",
            "link:{spec}/states.adoc#x[States]", "link:/doc/spec/states.adoc[States]",
            "getResource(\"/doc/spec/states.adoc\")"})
    @DisplayName("a file that names a changed path or symbol is a candidate")
    void names(String line) {
        var candidates = closure("doc/spec/other.adoc", "= Title\n\n" + line);

        assertEquals(1, candidates.size(), "the file names what changed");
        assertEquals(new LineRange(3, 3), candidates.getFirst().lines(), "it names it in line three");
    }

    @ParameterizedTest
    @ValueSource(strings = {"the states of a plan", "it calls storeAllOf()", "link:../concept/states.adoc[States]",
            "restoreAll()", "old-states.adoc"})
    @DisplayName("a longer name, a word of the prose and a path into another directory name nothing")
    void namesNothing(String line) {
        assertTrue(closure("doc/spec/other.adoc", line).isEmpty(), "nothing that changed is named");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(delimiter = '|', textBlock = """
            the state of a plan     | false
            it calls `of` first     | true
            it calls List.of(name)  | true
            """)
    @DisplayName("a name that is a word of the language names a symbol in a document only as code")
    void plainWord(String line, boolean named) {
        var symbol = new DeclaredSymbol("src/A.java", "of", Kind.MEMBER, null, true);

        var found = ReferenceClosure.of(List.of(ChangedContent.unchanged("doc/x.adoc", line)), List.of(),
                List.of(symbol));

        assertEquals(named, !found.isEmpty(), "prose is not a reference by itself");
    }

    @Test
    @DisplayName("the file that declares the symbol, the changed file itself and a deleted file are none")
    void ownFile() {
        assertTrue(closure("src/A.java", "void storeAll() {}").isEmpty(), "a declaration is no reference");
        assertTrue(closure(CHANGED, "this is states.adoc").isEmpty(), "a file does not refer to itself");
        var deleted = new ChangedContent("src/B.java", null, "storeAll();", null);
        assertTrue(ReferenceClosure.of(List.of(deleted), List.of(), List.of(GONE)).isEmpty(),
                "a deleted file names nothing");
    }

    @Test
    @DisplayName("one candidate per file lists every name with its lines")
    void oneCandidatePerFile() {
        var candidate = closure("doc/x.adoc", "storeAll\n".repeat(6) + "doc/spec/states.adoc").getFirst();

        assertEquals("doc/spec/states.adoc, storeAll", candidate.cause(), "both names are the cause");
        assertTrue(candidate.reason()
                        .endsWith("doc/spec/states.adoc in line 7; storeAll in line 1, 2, 3, 4, 5 and later"),
                "the lines of each name are listed");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(delimiter = '|', textBlock = """
            link:../scripts/deploy[Deploy]   | true
            run scripts/deploy first         | true
            run `deploy` first               | true
            link:deploy[Deploy]              | true
            we deploy first                  | false
            scripts/deployed                 | false
            """)
    @DisplayName("a path without an extension names the file where it is written as a path or as code")
    void withoutExtension(String line, boolean named) {
        var found = ReferenceClosure.of(List.of(ChangedContent.unchanged("doc/x.adoc", line)),
                List.of("scripts/deploy"), List.of());

        assertEquals(named, !found.isEmpty(), "a word of the prose is no path");
    }
}
