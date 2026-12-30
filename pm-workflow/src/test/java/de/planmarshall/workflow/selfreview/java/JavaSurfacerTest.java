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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.DeclaredSymbol;
import de.planmarshall.workflow.selfreview.DeclaredSymbol.Kind;

/** The Java texts are the contract. */
@DisplayName("The surfacer of the Java domain")
class JavaSurfacerTest {

    private static final String PATH = "src/A.java";
    private static final String TEXT = """
            package a;

            import x.B;
            import x.C;

            public class A {

                public int size = 1;

                public void put(String name) {
                    write(name);
                    close();
                }

                private void write(String name) {
                }
            }
            """;

    private final JavaSurfacer surfacer = new JavaSurfacer();

    private List<DeclaredSymbol> changed(String head) {
        return surfacer.changedSymbols(new ChangedContent(PATH, null, TEXT, head));
    }

    @Test
    @DisplayName("the passage around a hunk is the member, and outside of a member the block of lines")
    void passages() {
        assertEquals(new LineRange(10, 13), surfacer.enclosingPassage(TEXT, new LineRange(11, 11)),
                "the method around the line");
        assertEquals(new LineRange(10, 16), surfacer.enclosingPassage(TEXT, new LineRange(12, 15)),
                "both methods around the lines");
        assertEquals(new LineRange(3, 4), surfacer.enclosingPassage(TEXT, new LineRange(4, 4)),
                "the paragraph of the imports");
    }

    @Test
    @DisplayName("a changed method is a symbol others can use, a private one is not")
    void changedMembers() {
        assertEquals(List.of(new DeclaredSymbol(PATH, "put", Kind.MEMBER, new LineRange(10, 12), true)),
                changed(TEXT.replace("        close();\n", "")), "the public method changed");
        var write = changed(TEXT.replace("    private void write(String name) {\n",
                "    private void write(String name) {\n        run();\n"));
        assertEquals(List.of("write"), write.stream().map(DeclaredSymbol::name).toList(), "one method has changed");
        assertFalse(write.getFirst().visible(), "a private method has no consumer outside");
    }

    @Test
    @DisplayName("a renamed method is a new symbol and one the head no longer has")
    void renamedMember() {
        var symbols = changed(TEXT.replace("void put", "void store"));

        assertEquals(List.of("store", "put"), symbols.stream().map(DeclaredSymbol::name).toList(),
                "the new and the old name");
        assertTrue(symbols.getLast().atHead().isEmpty(), "the old name is gone");
    }

    @Test
    @DisplayName("a changed declaration and a deleted file change the type, a changed field the field")
    void changedTypeAndField() {
        assertTrue(changed(TEXT.replace("class A", "class A extends B")).stream()
                .anyMatch(symbol -> symbol.kind() == Kind.TYPE && symbol.visible()), "the type itself has changed");
        assertEquals(List.of(Kind.FIELD), changed(TEXT.replace("size = 1", "size = 2")).stream()
                .map(DeclaredSymbol::kind).toList(), "the field alone has changed");
        var deleted = surfacer.changedSymbols(new ChangedContent(PATH, null, TEXT, null));
        assertEquals(List.of("A", "size", "put", "write"), deleted.stream().map(DeclaredSymbol::name).toList(),
                "every symbol is gone");
    }

    @Test
    @DisplayName("a constant an enum gained or lost is a symbol of its own")
    void enumConstants() {
        var symbols = surfacer.changedSymbols(new ChangedContent(PATH, null, "public enum E { ONE, TWO }",
                "public enum E { ONE, THREE }"));

        assertEquals(List.of("E", "THREE", "TWO"), symbols.stream().map(DeclaredSymbol::name).toList(),
                "the unchanged constant is none");
        assertEquals(List.of(Kind.TYPE, Kind.FIELD, Kind.FIELD), symbols.stream().map(DeclaredSymbol::kind).toList(),
                "a constant is referred to like a field");
        assertTrue(symbols.getLast().atHead().isEmpty(), "the lost constant is gone");
    }

    @Test
    @DisplayName("the surfacer says its scope, its limit and what a delta round of it covers")
    void limits() {
        assertFalse(surfacer.scopeStatement().isBlank(), "the scope statement is there");
        assertFalse(surfacer.structuralLimit().isBlank(), "the structural limit is there");
        assertFalse(surfacer.deltaCoverage().isBlank(), "the delta coverage is there");
        assertEquals(5, surfacer.registration().detectors().size(), "five detectors are registered");
    }

    private List<String> changedNames(String base, String head) {
        return surfacer.changedSymbols(new ChangedContent(PATH, null, base, head)).stream()
                .map(DeclaredSymbol::name).toList();
    }

    @Test
    @DisplayName("a method that is gone is one of the symbols, also when a field has its name")
    void methodBesideAField() {
        var both = "class A {\npublic int value;\npublic int value() {\nreturn value;\n}\n}\n";

        assertEquals(List.of("value"), changedNames(both, "class A {\npublic int value;\n}\n"),
                "the method itself is gone");
    }

    @Test
    @DisplayName("of two fields in one declaration the changed one is the symbol, and a new type changes both")
    void fieldsOfOneDeclaration() {
        var fields = "class A {\npublic static final int MIN = 1, MAX = 2;\n}\n";

        assertEquals(List.of("MAX"), changedNames(fields, fields.replace("2", "3")), "the second value changed");
        assertEquals(List.of("MIN", "MAX"), changedNames(fields, fields.replace("int", "long")),
                "the type of both changed");
    }

    @Test
    @DisplayName("a constant built from another value is a changed symbol")
    void changedConstant() {
        var constants = "enum E {\nONE(1), TWO(2);\nE(int value) {\n}\n}\n";

        assertEquals(List.of("E", "ONE"), changedNames(constants, constants.replace("(1)", "(3)")),
                "the value of the constant changed");
    }
}
