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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.java.JavaSource.Constant;
import de.planmarshall.workflow.selfreview.java.JavaSource.Member;
import de.planmarshall.workflow.selfreview.java.JavaSource.MemberKind;
import de.planmarshall.workflow.selfreview.java.JavaSource.Parameter;

/** The Java text is the contract: it holds one declaration of each form the reader has to follow. */
@DisplayName("The declarations of a Java text")
class JavaSourceTest {

    private static final String TEXT = """
            package a.b;

            import java.util.List;

            /** A type. */
            @Deprecated(since = "1")
            public final class Outer<T extends Comparable<T>> extends Base implements One, Two {

                private static final List<String> NAMES = List.of("a;", "b{");
                int[] plain, other;

                static {
                    init();
                }

                /** Makes it. */
                public Outer(@NonNull final String name, Map<String, List<T>> map) {
                    this.name = name;
                }

                /**
                 * Reads it.
                 */
                @Override
                protected <R> List<R> read(int... values) throws IOException {
                    return new Object() { void inner() { } };
                }

                abstract void open();

                enum Kind {
                    /** One. */
                    ONE("one", 1) { @Override int of() { return 1; } }, @Deprecated TWO("two", 2), THREE;

                    int of() {
                        return 0;
                    }
                }

                interface Port {
                    int ask(String question);
                    private void hidden() { }
                }

                public record Pair(String left, @Nullable String right) {
                    public Pair {
                        check(left);
                    }
                }

                non-sealed interface Open { }
                @interface Mark { String value() default "x"; }
            }
            """;

    private final JavaSource source = JavaSource.of(TEXT);

    private Member member(String key) {
        return source.members().stream().filter(member -> member.key().equals(key)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("every type is found with its outer types and its form")
    void types() {
        assertEquals(List.of("Outer class", "Outer.Kind enum", "Outer.Port interface", "Outer.Pair record",
                        "Outer.Open interface", "Outer.Mark @interface"),
                source.types().stream().map(type -> type.name() + " " + type.keyword()).toList(),
                "the six types are read");
        assertEquals(Set.of("public", "final"), source.types().getFirst().modifiers(), "the modifiers of the type");
        assertEquals("Kind", source.types().get(1).simpleName(), "the name without its outer type");
    }

    @Test
    @DisplayName("the constants of an enum carry their first string or their name")
    void constants() {
        assertEquals(List.of(new Constant("ONE", "one", "( \"one\" , 1 )"),
                        new Constant("TWO", "two", "( \"two\" , 2 )"), new Constant("THREE", "THREE", "")),
                source.types().get(1).constants(), "a constant without a string has its name");
    }

    @Test
    @DisplayName("the members of every type are found, those of an anonymous class are not")
    void members() {
        assertEquals(List.of("Outer#NAMES", "Outer#plain", "Outer#other", "Outer#static {}", "Outer#Outer", "Outer#read",
                        "Outer#open",
                        "Outer.Kind.ONE#of", "Outer.Kind#of", "Outer.Port#ask",
                        "Outer.Port#hidden", "Outer.Pair#Pair", "Outer.Mark#value"),
                source.members().stream().map(Member::key).toList(), "one entry per declaration");
        assertEquals(MemberKind.INITIALIZER, member("Outer#static {}").kind(), "a block without a name");
        assertEquals(MemberKind.CONSTRUCTOR, member("Outer#Outer").kind(), "a member with the name of its type");
        assertFalse(member("Outer#open").hasBody(), "an abstract method has no body");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"non value;", "private final non value = new non();", "non[] value;",
            "String @Tag(name = 1) [] value = new String[0];", "@Tag(name = 1) String value = \"\";"})
    @DisplayName("a field has its name whatever its type is called and whatever annotates the type")
    void nameOfAField(String field) {
        assertEquals(List.of("A#value"), JavaSource.of("class A {\n" + field + "\n}\n").members().stream()
                .map(Member::key).toList(), "the one field of the type");
    }

    @Test
    @DisplayName("the arguments of a type written in capitals are no fields")
    void typeInCapitals() {
        var read = JavaSource.of("class A {\nprivate JSON<String, Integer> codec, other;\na.JSON<B>[] all;\n}\n");

        assertEquals(List.of("A#codec", "A#other", "A#all"), read.members().stream().map(Member::key).toList(),
                "the declarations name three fields");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"new JSON<String, Integer>(1)", "new a.JSON<String, Integer>(1)",
            "JSON<String, Integer>::new", "x instanceof JSON<String, Integer>"})
    @DisplayName("a comma between the arguments of a type written in capitals parts no fields")
    void typeInCapitalsOfAValue(String value) {
        var read = JavaSource.of("class A {\nObject a = " + value + ", b;\n}\n");

        assertEquals(List.of("A#a", "A#b"), read.members().stream().map(Member::key).toList(), "there are two fields");
    }

    @Test
    @DisplayName("a comparison of constants opens no type arguments")
    void comparisonOfConstants() {
        var read = JavaSource.of("class A {\nboolean a = LOW < B, b = C > LOW;\n}\n");

        assertEquals(List.of("A#a", "A#b"), read.members().stream().map(Member::key).toList(), "there are two fields");
    }

    @Test
    @DisplayName("a member carries its parameters, modifiers, annotations and Javadoc")
    void memberDetails() {
        var read = member("Outer#read");

        assertEquals(List.of(new Parameter("String", "name", true),
                        new Parameter("Map<String,List<T>>", "map", false)), member("Outer#Outer").parameters(),
                "a comma in a type argument splits no parameter");
        assertEquals(Set.of("protected"), read.modifiers(), "the modifier of the method");
        assertEquals(Set.of("Override"), read.annotations(), "the annotation of the method");
        assertTrue(String.valueOf(read.javadoc()).contains("Reads it."), "the Javadoc right before it");
        assertEquals("Outer#read[int...]", read.signature(), "the signature names the types");
        assertEquals(new LineRange(24, 27), source.lines(read), "the lines without the Javadoc");
        assertEquals("/** Makes it. */", member("Outer#Outer").javadoc(), "a comment belongs to the next member");
        assertNull(member("Outer#open").javadoc(), "a member without a comment has none");
    }

    @Test
    @DisplayName("a member of an interface is public unless it says private")
    void interfaceMembers() {
        assertTrue(member("Outer.Port#ask").modifiers().contains("public"), "public without the word");
        assertFalse(member("Outer.Port#hidden").modifiers().contains("public"), "private stays private");
    }

    @Test
    @DisplayName("a compact constructor has the components of its record")
    void compactConstructor() {
        assertEquals(List.of("left", "right"), member("Outer.Pair#Pair").parameters().stream().map(Parameter::name)
                .toList(), "the components are its parameters");
    }

    @Test
    @DisplayName("a text cut off at any place is read without a failure")
    void cutOff() {
        for (var end = 0; end <= TEXT.length(); end++) {
            var text = TEXT.substring(0, end);
            assertDoesNotThrow(() -> JavaSource.of(text), "the reader follows any beginning of a text");
        }
    }

    @Test
    @DisplayName("a field and a type of an interface are public and static without the words")
    void interfaceFieldsAndTypes() {
        var port = JavaSource.of("interface P { int MAX = 3; class Inner { } }");

        assertEquals(Set.of("public", "static", "final"), port.members().getFirst().modifiers(),
                "a constant of the interface");
        assertEquals(Set.of("public", "static"), port.types().getLast().modifiers(), "a type of the interface");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"", "class", "class A", "class A {", "class A { int", "class A { void a(", "enum E { A(",
            "class A { @", "record R(", "}}}", "class A { int x = ", "@", "public", "class A { ) ]",
            "enum E { A, @", "@interface",
            "class A { @interface", "class A { void f(@a.) {} }", "class A { void f(@a", "enum E { A { void f("})
    @DisplayName("a text that breaks off gives what stands before the break")
    void brokenText(String text) {
        assertDoesNotThrow(() -> JavaSource.of(text), "a broken text is read as far as it goes");
    }

    private static List<String> keys(String members) {
        return JavaSource.of("class A { " + members + " }").members().stream()
                .map(member -> member.kind() + " " + member.name()).toList();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            int a = 1, b = 2;                                  | FIELD a, FIELD b
            int a, b = 2, c;                                   | FIELD a, FIELD b, FIELD c
            Map<String, Integer> a, b[];                       | FIELD a, FIELD b
            Map<A, B> a = new HashMap<A, B>(), b = X.<A, B>c(); | FIELD a, FIELD b
            BiFunction<A, B, C> a = (x, y) -> f(x, y), b;      | FIELD a, FIELD b
            int[] a = {1, 2}, b;                               | FIELD a, FIELD b
            int a[] = {1, 2}, b[][];                           | FIELD a, FIELD b
            boolean a = MIN < MAX, b = x > y;                  | FIELD a, FIELD b
            <T> A(T value) { }                                 | CONSTRUCTOR A
            <T extends List<T>> void a(T value) { }            | METHOD a
            <@Tag(1 > 0) T> A(T value) { }                     | CONSTRUCTOR A
            List<@Tag("x") String> a(String value) { }         | METHOD a
            List<@a.Tag("x") String> a;                        | FIELD a
            Map<@Tag(1 < 2) String, String> a, b;              | FIELD a, FIELD b
            """)
    @DisplayName("each declarator is a member, and type parameters do not hide a constructor")
    void declarators(String declaration, String expected) {
        assertEquals(List.of(expected.split(", ")), keys(declaration), "every name is one member");
    }

    @Test
    @DisplayName("an annotation counts for the parameter it stands at, and the receiver is no parameter")
    void annotatedParameters() {
        var text = """
                class A { class B {
                void a(@Tag(1 > 0) B this, List<@NotNull String> b, @NotNull List<String> c, @Tag(1 > 0) int d) { }
                B(A A.this, @NonNull String e) { }
                void a(String @a.NonNull ... f) { }
                } }""";

        assertEquals(List.of(List.of(new Parameter("List<String>", "b", false),
                                new Parameter("List<String>", "c", true), new Parameter("int", "d", false)),
                        List.of(new Parameter("String", "e", true)), List.of(new Parameter("String...", "f", true))),
                JavaSource.of(text).members().stream().map(Member::parameters).toList(),
                "a caller hands over all but the receiver");
    }

    @Test
    @DisplayName("the arguments of an annotation in the head of a type are no part of it")
    void annotatedHead() {
        var annotated = JavaSource.of("record A<@Tag(1 > 0) T>(String a) implements @Tag(\"x\") B, C { A { } }");

        assertEquals(Set.of("B", "C"), annotated.types().getFirst().supertypes(), "both types are found");
        assertEquals(List.of(new Parameter("String", "a", false)), annotated.members().getFirst().parameters(),
                "the component stands in the first brackets");
    }

    @Test
    @DisplayName("the dimensions behind the name of a parameter belong to its type")
    void trailingDimensions() {
        assertEquals(List.of(new Parameter("String[]", "values", false), new Parameter("int[][]", "all", false)),
                JavaSource.of("class A { void a(String values[], final int[] all[]) { } }").members().getFirst()
                        .parameters(), "the name stands in front of them");
    }
}
