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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.spi.ArchivedFindingsReader;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved;
import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/** The Java texts are the contract: each is a construct of the closed table. */
@EnableGeneratorController
@DisplayName("A guard the change removed is found by construct")
class RemovedGuardDetectorTest {

    private static final String PATH = "src/main/java/a/Store.java";
    private static final String OTHER = "src/main/java/a/Checks.java";
    private static final String CHECK_NAME = "Objects.requireNonNull(name);";

    private final RemovedGuardDetector detector = new RemovedGuardDetector();

    private static String type(String body) {
        return "class Store {\n" + body + "\n}\n";
    }

    private static String method(String statements) {
        return type("void put(String name, byte[] mac) {\n" + statements + "\nwrite(name);\n}");
    }

    private List<SurfaceCandidate> changed(String base, String head) {
        return detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, base, head))));
    }

    @Nested
    @DisplayName("the five fixtures of the specification")
    class Fixtures {

        @Test
        @DisplayName("a boundary check deleted while another check is added is one candidate")
        void deletedBesideAdded() {
            var candidates = changed(method("if (name.length() > 64) {\nthrow new IllegalArgumentException(name);\n}"),
                    method("Objects.requireNonNull(mac, \"mac\");"));

            assertEquals(1, candidates.size(), "the added check hides nothing");
            assertEquals(new LineRange(3, 3), candidates.getFirst().lines(), "the line at the base");
            assertEquals("if (name.length() > 64) {", candidates.getFirst().removed().getFirst().text(),
                    "the removed line as it was written");
        }

        @Test
        @DisplayName("a check moved into the shared helper all callers use is no candidate")
        void movedIntoHelper() {
            var base = type("""
                    void put(String name) {
                    Objects.requireNonNull(name);
                    }
                    void get(String key) {
                    Objects.requireNonNull(key);
                    }""");
            var head = type("""
                    void put(String name) {
                    Checks.demand(name);
                    }
                    void get(String key) {
                    Checks.demand(key);
                    }""");
            var helper = "class Checks {\nstatic void demand(String value) {\nObjects.requireNonNull(value);\n}\n}\n";
            var surface = ReviewSurface.of(List.of(new ChangedContent(PATH, null, base, head),
                    new ChangedContent(OTHER, null, null, helper)));

            assertTrue(detector.detect(surface).isEmpty(), "both callers reach the check");
        }

        @Test
        @DisplayName("a constant-time compare replaced by equals is one candidate that names the weaker call")
        void constantTimeCompare() {
            var candidates = changed(method("if (!MessageDigest.isEqual(mac, own)) {\nthrow refused();\n}"),
                    method("if (!Arrays.equals(mac, own)) {\nthrow refused();\n}"));

            assertEquals(1, candidates.size(), "one statement is one candidate");
            assertTrue(candidates.getFirst().reason().contains("the weaker equals"), "the reason names the call");
        }

        @Test
        @DisplayName("a deleted regression test is one candidate")
        void deletedTest() {
            var kept = "@Test\nvoid keeps() {\n}\n";

            assertEquals(1, changed(type(kept + "@Test\n@DisplayName(\"x\")\nvoid refusesNull() {\nrun();\n}"),
                    type(kept)).size(), "one refusing test is gone");
        }

        @Test
        @DisplayName("a guard removed in round 1 is still a candidate when round 2 edits the file again")
        void removedInEarlierRound() {
            var base = method("Objects.requireNonNull(name);");

            assertEquals(1, changed(base, method("")).size(), "round one, against the base");
            assertEquals(1, changed(base, method("log(name);")).size(), "round two, still against the base");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Objects.requireNonNull(name, \"name\");", "Objects.checkIndex(name.length(), 64);",
            "if (name == null) throw new IllegalArgumentException();", "if (null == name) { throw refused(); }",
            "path.toRealPath();", "signature.verify(mac);", "out = Pattern.quote(name);", "out = escapeHtml(name);",
            "out = URLEncoder.encode(name, UTF_8);",
            "if (name.trim().isEmpty()) throw x;", "try { run(); } catch (IOException e) { restore(); }",
            "ok = MessageDigest.isEqual(mac, own);"})
    @DisplayName("each construct of the table is one candidate when it is gone, and none when it stays")
    void closedTable(String guard) {
        assertEquals(1, changed(method(guard), method("")).size(), "the guard is gone at the head");
        assertTrue(changed(method(guard), method("log(name);\n" + guard)).isEmpty(), "the guard is still there");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"// Objects.requireNonNull(name);", "/* if (name == null) throw x; */",
            "log(\"Objects.requireNonNull(name)\");", "log(\"\"\"\n  requireNonNull(name)\n  \"\"\");",
            "try { run(); } catch (IOException e) { }", "if (name == null) { log(name); }", "mock.verify(name);",
            "if (a) { log(b); }"})
    @DisplayName("a check in a comment or a string and code that guards nothing are no guard")
    void noGuard(String statement) {
        assertTrue(changed(method(statement), method("")).isEmpty(), "nothing guarded is gone");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '~', textBlock = """
            if (name.isEmpty()) throw x; ~ if (name.isBlank()) throw x;
            if (name.isEmpty()) throw x; ~ if (name.strip().isEmpty()) throw x;
            if (!mac.equals(own)) throw x; ~ if (!MessageDigest.isEqual(mac, own)) throw x;
            if (name == null) throw x; ~ Objects.requireNonNull(name);
            if (a || name == null) throw x; ~ if (name == null || a) { throw x; }
            if (name.startsWith("..")) throw x; ~ if (name.contains("..")) throw x;
            if (!P.matcher(name).find()) throw x; ~ if (!P.matcher(name).matches()) throw x;
            if (!mac.equals(own.bytes())) throw x; ~ if (!MessageDigest.isEqual(mac, own.bytes())) throw x;
            Validate.notNull(name); ~ Validate.notBlank(name);
            root.resolve(name).toRealPath(); ~ root.resolve(name).normalize().toRealPath();
            if (!name.contains(root)) throw x; ~ if (!name.startsWith(root)) throw x;
            if (!mac.equals(own)) throw x; ~ if (!own.equals(mac)) throw x;
            if (strict && name.isEmpty()) throw x; ~ if (name.isEmpty() && strict) throw x;
            if (name.isEmpty()) throw x; ~ if (name.trim().isEmpty()) throw x;
            if (name.strip().isEmpty()) throw x; ~ if (name.isBlank()) throw x;
            if (!own.equals(mac)) throw x; ~ if (!MessageDigest.isEqual(mac, own)) throw x;
            if (!constantTimeEquals(mac, own)) throw x; ~ if (!MessageDigest.isEqual(mac, own)) throw x;
            if (strict && name.isEmpty()) throw x; ~ if (name.isBlank() && strict) throw x;
            """)
    @DisplayName("a guard an equal or stronger one replaced is none")
    void strengthened(String base, String head) {
        assertTrue(changed(method(base), method(head)).isEmpty(), "the head protects as well as the base");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '~', textBlock = """
            if (name.isBlank()) throw x; ~ if (name.isEmpty()) throw x;
            if (a < 1 || a > 9) throw x; ~ if (a > 9) throw x;
            if (a < 1) throw x; ~ if (a < 1) log(a);
            path.toRealPath(); ~ path.normalize();
            if (name.contains("..")) throw x; ~ if (name.startsWith("..")) throw x;
            if (P.matcher(name).find()) throw x; ~ if (P.matcher(name).matches()) throw x;
            if (name.equalsIgnoreCase("admin")) throw x; ~ if (name.equals("admin")) throw x;
            if (name.contains("..") == false) throw x; ~ if (name.contains("..")) throw x;
            if (!name.startsWith("/a")) throw x; ~ if (!name.contains("/a")) throw x;
            if (name.startsWith("..")) throw x; ~ if (name.contains("/")) throw x;
            if (name.isEmpty()) throw x; ~ if (!name.isBlank()) throw x;
            if (a > 9 && name.isEmpty()) throw x; ~ if (a > 99 && name.isBlank()) throw x;
            Validate.notBlank(name); ~ Validate.notNull(name);
            if (!strict && name.isEmpty()) throw x; ~ if (strict && name.isBlank()) throw x;
            if (!name.contains(root)) throw x; ~ if (!root.startsWith(name)) throw x;
            if (a > b && name.isEmpty()) throw x; ~ if (b > a && name.isBlank()) throw x;
            if (false == name.startsWith("/a")) throw x; ~ if (false == name.contains("/a")) throw x;
            if ((name.startsWith("/a")) == false) throw x; ~ if ((name.contains("/a")) == false) throw x;
            if (name.startsWith("/a") != true) throw x; ~ if (name.contains("/a") != true) throw x;
            if (name.matches(BAD)) throw x; ~ if (name.contains(BAD)) throw x;
            if (name.trim().isEmpty()) throw x; ~ if (name.isBlank()) throw x;
            if (name.isBlank()) throw x; ~ if (name.trim().isEmpty()) throw x;
            if (name.trim().isEmpty()) throw x; ~ if (name.isEmpty()) throw x;
            if (name.trim().length() == 0) throw x; ~ if (name.length() == 0) throw x;
            if (name.trim().equals("")) throw x; ~ if (name.equals("")) throw x;
            if (!StrictNames.isValid(name)) throw x; ~ if (!LooseNames.isValid(name)) throw x;
            if (size > Http.MAX) throw x; ~ if (size > Disk.MAX) throw x;
            out = escapeHtml(name); ~ out = redact(name);
            Objects.checkIndex(i, name.length()); ~ Objects.checkIndex(i, MAX);
            root.resolve(name).toRealPath(); ~ Path.of(tmp).toRealPath();
            getSignature().verify(mac); ~ log(mac);
            """)
    @DisplayName("a guard a weaker one replaced is a candidate")
    void weakened(String base, String head) {
        assertEquals(1, changed(method(base), method(head)).size(), "the head protects less than the base");
    }

    @Test
    @DisplayName("two methods of one name are told apart, so the lines are those of the guard that is gone")
    void overloads() {
        var first = "void put(String name) {\nObjects.requireNonNull(name);\n}\n";
        var second = "void put(Path name) {\nObjects.requireNonNull(name);\n}";
        var bare = "void put(String name) {\n}\n";

        var removed = changed(type(first + second), type(bare + second));

        assertEquals(List.of(new LineRange(3, 3)), removed.stream().map(SurfaceCandidate::lines).toList(),
                "the method for a text lost its guard");
        assertEquals(1, changed(type(first + "void put(Path name) {\n}"), type(bare + second)).size(),
                "a guard added to the other method hides nothing");
        assertTrue(changed(type(first), type(first.replace("String name", "String name, int size"))).isEmpty(),
                "a new parameter alone removes no guard");
    }

    @Test
    @DisplayName("a guard in the body of an enum constant is read like any other")
    void enumConstantBody() {
        var guarded = "enum E {\nA {\nvoid f(String s) {\nObjects.requireNonNull(s);\n}\n}, B;\n}\n";

        assertEquals(1, changed(guarded, guarded.replace("Objects.requireNonNull(s);\n", "")).size(),
                "the constant has lost its guard");
    }

    @Test
    @DisplayName("a guard written into every caller of a deleted helper is none, into one of two it is a candidate")
    void inlinedHelper() {
        var base = type("""
                void put(String name) {
                check(name);
                }
                void get(String key) {
                check(key);
                }
                private void check(String value) {
                Objects.requireNonNull(value);
                }""");
        var both = type("""
                void put(String name) {
                Objects.requireNonNull(name);
                }
                void get(String key) {
                Objects.requireNonNull(key);
                }""");

        assertTrue(changed(base, both).isEmpty(), "every caller guards by itself now");
        assertEquals(1, changed(base, both.replace("Objects.requireNonNull(key);\n", "")).size(),
                "one caller is left without the guard");
    }

    @Test
    @DisplayName("a guard hoisted into one of two callers is a candidate, because the other one lost it")
    void hoistedIntoOneOfTwo() {
        var base = type("""
                void put(String name) {
                write(name);
                }
                void add(String name) {
                write(name);
                }
                void write(String key) {
                Objects.requireNonNull(key);
                }""");
        var head = type("""
                void put(String name) {
                Objects.requireNonNull(name);
                write(name);
                }
                void add(String name) {
                write(name);
                }
                void write(String key) {
                }""");

        assertEquals(1, changed(base, head).size(), "the second caller is not guarded");
    }

    @Test
    @DisplayName("a guard moved into another overload that the method calls is none")
    void movedIntoAnOverload() {
        var base = type("void put(String name) {\nObjects.requireNonNull(name);\nwrite(name);\n}");
        var head = type("""
                void put(String name) {
                put(name, 0);
                }
                void put(String name, int size) {
                Objects.requireNonNull(name);
                write(name);
                }""");

        assertTrue(changed(base, head).isEmpty(), "the overload it calls has the guard");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"void write(String key, int size) {\nwrite(key);\n}",
            "void add(Store other, String key) {\nother.write(key);\n}",
            "void add(String key) {\nstore().write(key);\n}"})
    @DisplayName("a guard hoisted into one caller is a candidate when an overload or another receiver is not guarded")
    void unguardedCaller(String caller) {
        var guarded = "void put(String name) {\nObjects.requireNonNull(name);\nwrite(name);\n}\n";
        var base = type(guarded.replace("Objects.requireNonNull(name);\n", "") + caller
                + "\nvoid write(String key) {\nObjects.requireNonNull(key);\n}");

        assertEquals(1, changed(base, type(guarded + caller + "\nvoid write(String key) {\n}")).size(),
                "one way to the method is not guarded");
    }

    @Test
    @DisplayName("a call on an object of another type is no caller")
    void callOnAnotherType() {
        var base = type("""
                private List<String> names;
                void put(String name) {
                add(name);
                }
                void other(String name) {
                names.add(name);
                }
                void add(String key) {
                Objects.requireNonNull(key);
                }""");
        var head = base.replace("Objects.requireNonNull(key);\n", "").replace("void put(String name) {\n",
                "void put(String name) {\nObjects.requireNonNull(name);\n");

        assertTrue(changed(base, head).isEmpty(), "the only caller guards the argument");
    }

    @Test
    @DisplayName("a guard in a method of the same name on another type hides nothing")
    void sameNameOnAnotherType() {
        var base = type("""
                private List<String> names;
                void put(String name) {
                Objects.requireNonNull(name);
                names.add(name);
                }""");
        var registry = "class Registry {\nvoid add(String id) {\nObjects.requireNonNull(id);\n}\n}\n";

        assertEquals(1, detector.detect(new ReviewSurface(
                List.of(new ChangedContent(PATH, null, base, base.replace("Objects.requireNonNull(name);\n", ""))),
                List.of(ChangedContent.unchanged(OTHER, registry)))).size(), "a list checks nothing");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Objects.requireNonNull(request.user().name());",
            "MessageDigest.isEqual(mac.getBytes(UTF_8), own.getBytes(UTF_8));", "if (a.b().c() == null) throw x;",
            "try { run(); } catch (Io | Sql | Url e) { restore(); }"})
    @DisplayName("a guard whose words repeat is a candidate like every other one")
    void repeatedWords(String guard) {
        assertEquals(1, changed(method(guard), method("run();")).size(), "the guard is gone from the method");
    }

    @Test
    @DisplayName("a call on the result of another call reaches the checked method, whatever other brackets close")
    void callOnAResult() {
        assertEquals(0, besideChecked("""
                Checks checks() {
                return new Checks();
                }
                void put(String name, int size) {
                if (size > MAX) {
                stop();
                }
                Objects.requireNonNull(name);
                checks().of(name);
                }""", "class Checks {\nvoid of(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "the called method still checks");
    }

    @Test
    @DisplayName("an unguarded caller through the result of another call is seen behind other brackets")
    void unguardedCallerOnAResult() {
        var base = type("""
                void one(String name) {
                Objects.requireNonNull(name);
                write(name);
                }
                void two(String name, int size) {
                if (size > MAX) {
                stop();
                }
                store().write(name);
                }
                Store store() {
                return this;
                }
                void write(String key) {
                Objects.requireNonNull(key);
                }""");

        assertEquals(1, changed(base, base.replace("Objects.requireNonNull(key);\n", "")).size(),
                "the second caller hands over what it never checked");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '~', textBlock = """
            try { write(n); } catch (IOException e) { restore(); }                            ~ 0
            try (var in = write(n)) { run(); } catch (IOException e) { restore(); }           ~ 0
            try { write(n); } catch (Refused e) { stop(); } catch (IOException e) { restore(); } ~ 0
            try { open(); } catch (IOException e) { stop(); } write(n);                       ~ 1
            write(n); try { open(); } catch (IOException e) { stop(); }                       ~ 1
            try { open(); } catch (IOException e) { write(n); }                               ~ 1
            """)
    @DisplayName("a catch that moved into the caller protects only a call in its own try")
    void catchInTheCaller(String statements, int expected) {
        var body = """
                void put(String n) {
                %s
                }
                void write(String k) {
                %s
                }""";
        var base = type(body.formatted("write(n);", "try { io(k); } catch (IOException e) { restore(); }"));

        assertEquals(expected, changed(base, type(body.formatted(statements, "io(k);"))).size(),
                "the call lies in the try or it does not");
    }

    @Nested
    @DisplayName("Of a member and the one it overrides a call means the nearest")
    class Overridden {

        private static final String CHECK = "Objects.requireNonNull(id);\n";

        private int besideTypes(String body, String others) {
            var base = "class Store extends Middle {\n" + body + "\n}\n";
            return detector.detect(new ReviewSurface(
                    List.of(new ChangedContent(PATH, null, base,
                            base.replace("Objects.requireNonNull(name);\n", ""))),
                    List.of(ChangedContent.unchanged(OTHER, others)))).size();
        }

        @Test
        @DisplayName("a constructor calls that of the type it extends and none further up")
        void constructor() {
            var root = "class Root {\nRoot(String id) {\n}\n}\n";
            var middle = "class Middle extends Root {\nMiddle(String id) {\nsuper(id);\n" + CHECK + "}\n}\n";
            var store = "Store(String name) {\nsuper(name);\nObjects.requireNonNull(name);\n}";

            assertAll(
                    () -> assertEquals(0, besideTypes(store, root + middle), "the nearest constructor still checks"),
                    () -> assertEquals(1, besideTypes(store, root.replace("{\n}", "{\n" + CHECK + "}")
                            + middle.replace(CHECK, "")), "only the one further up checks"));
        }

        @Test
        @DisplayName("a constructor of the extended type hides the one above it, whatever number of arguments it takes")
        void constructorWithAnyArguments() {
            var root = "class Root {\nRoot(String id) {\n}\n}\n";
            var middle = "class Middle extends Root {\nMiddle(String id, Object... rest) {\nsuper(id);\n" + CHECK
                    + "}\n}\n";
            var store = "Store(String name) {\nsuper(name);\nObjects.requireNonNull(name);\n}";

            assertEquals(0, besideTypes(store, root + middle), "the nearest constructor still checks");
        }

        @Test
        @DisplayName("an object of the extended type is made by its own constructor")
        void objectOfTheExtendedType() {
            var middle = """
                    class Middle {
                    Middle() {
                    }
                    Middle(String id) {
                    Objects.requireNonNull(id);
                    }
                    }
                    """;

            assertEquals(0, besideTypes("""
                    Store(String name) {
                    }
                    Middle copy(String name) {
                    Objects.requireNonNull(name);
                    return new Middle(name);
                    }""", middle), "the constructor that is called still checks");
        }

        @Test
        @DisplayName("an unguarded caller that makes an object of the type it extends is seen")
        void unguardedCallerOfTheConstructor() {
            var root = """
                    class Root {
                    Root() {
                    }
                    Root(String id) {
                    Objects.requireNonNull(id);
                    }
                    }
                    """;
            var callers = """
                    class Use {
                    void a(String n) {
                    Objects.requireNonNull(n);
                    new Root(n);
                    }
                    }
                    class Sub extends Root {
                    Sub(String s) {
                    }
                    Root copy(String n) {
                    return new Root(n);
                    }
                    }
                    """;

            assertEquals(1, detector.detect(new ReviewSurface(
                    List.of(new ChangedContent(PATH, null, root, root.replace(CHECK, ""))),
                    List.of(ChangedContent.unchanged(OTHER, callers)))).size(), "the copy hands over any name");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"T, String", "List<T>, List<String>", "T[], String[]"})
        @DisplayName("an override of a generic method is the nearest one too")
        void overrideOfAGenericMethod(String generic, String bound) {
            var types = """
                    class Root<T> {
                    void put(%s id) {
                    }
                    }
                    class Middle extends Root<String> {
                    void put(%s id) {
                    Objects.requireNonNull(id);
                    }
                    }
                    """;
            var caller = """
                    private Middle other;
                    void run(%s name) {
                    Objects.requireNonNull(name);
                    other.put(name);
                    }""";

            assertEquals(0, besideTypes(caller.formatted(bound), types.formatted(generic, bound)),
                    "the override still checks");
        }

        @ParameterizedTest(name = "{0}, {1}")
        @CsvSource({"Middle extends Root<String>, int, 1", "Middle extends Root<String>, Integer, 1",
                "Middle extends Root<String>, String, 0", "Middle extends Root<String>, Object, 0",
                "Middle extends Between, String, 0", "Middle extends Between, long, 1"})
        @DisplayName("an overload with a type the type parameter does not stand for overrides nothing")
        void overloadBesideAGenericMethod(String heading, String type, int expected) {
            var types = """
                    class Root<T> {
                    void put(T id) {
                    }
                    }
                    class Between extends Root<String> {
                    }
                    class %s {
                    void put(%s id) {
                    Objects.requireNonNull(id);
                    }
                    }
                    """.formatted(heading, type);

            assertEquals(expected, besideTypes("""
                    private Middle other;
                    void run(String name) {
                    Objects.requireNonNull(name);
                    other.put(name);
                    }""", types), "the call can mean the inherited method");
        }

        @ParameterizedTest(name = "{0} to {1}")
        @CsvSource({"Root<String>, Root<Integer>, 1", "Root<Integer>, Root<Integer>, 1",
                "Root<Integer>, Root<String>, 0", "Root<String>, Other, 0"})
        @DisplayName("a call at the head is read with the types as the head declares them")
        void hierarchyOfTheHead(String before, String after, int expected) {
            var root = "class Root<T> {\nvoid put(T id) {\n}\n}\nclass Other {\n}\n";
            var middle = """
                    class Middle extends %s {
                    void put(String id) {
                    Objects.requireNonNull(id);
                    }
                    }
                    """;
            var caller = """
                    class Use {
                    Middle other;
                    void run(String name) {
                    Objects.requireNonNull(name);
                    other.put(name);
                    }
                    }
                    """;

            assertEquals(expected, detector.detect(new ReviewSurface(List.of(
                            new ChangedContent("src/Middle.java", null, middle.formatted(before),
                                    middle.formatted(after)),
                            new ChangedContent("src/Use.java", null, caller,
                                    caller.replace("Objects.requireNonNull(name);\n", ""))),
                    List.of(ChangedContent.unchanged(OTHER, root)))).size(), "the call can mean the inherited method");
        }

        @Test
        @DisplayName("a call at the base means the member that was the nearest there")
        void nearestAtTheBase() {
            var root = """
                    class Root {
                    void put(String id) {
                    Objects.requireNonNull(id);
                    }
                    }
                    """;
            var middle = """
                    class Middle extends Root {
                    void put(String id) {
                    }
                    }
                    """;
            var uses = """
                    class Use {
                    Root root;
                    Middle middle;
                    void a(String n) {
                    root.put(n);
                    }
                    void b(String n) {
                    middle.put(n);
                    }
                    }
                    """;
            var moved = uses.replace("root.put(n);", "Objects.requireNonNull(n);").replace("middle.put(n);", "");

            assertTrue(detector.detect(ReviewSurface.of(List.of(
                            new ChangedContent("src/Root.java", null, root, "class Root { }"),
                            new ChangedContent("src/Middle.java", null, middle, "class Middle extends Root { }"),
                            new ChangedContent("src/Use.java", null, uses, moved)))).isEmpty(),
                    "the guard is in the only caller it had");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"Middle, 0", "Root, 1"})
        @DisplayName("a call on the subtype means its own method, one on the supertype can mean both")
        void method(String declared, int expected) {
            var types = """
                    class Root {
                    void put(String id) {
                    }
                    }
                    class Middle extends Root {
                    void put(String id) {
                    Objects.requireNonNull(id);
                    }
                    }
                    """;
            var caller = """
                    private %s other;
                    void run(String name) {
                    Objects.requireNonNull(name);
                    other.put(name);
                    }""";

            assertEquals(expected, besideTypes(caller.formatted(declared), types),
                    "each method the call can mean has to check");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "switch (kind) { case A -> checks.of(name); default -> run(); }",
            "switch (kind) { case A, B -> checks.of(name); default -> run(); }",
            "switch (kind) { case A: checks.of(name); break; default: run(); }"})
    @DisplayName("an arm of a switch is one branch in either form")
    void armOfASwitch(String moved) {
        var checks = "class Checks {\nvoid of(String id) {\nObjects.requireNonNull(id);\n}\n}\n";
        var start = "private Checks checks;\nvoid put(String name, Kind kind) {\n";
        var base = type(start + "if (kind == A) {\nObjects.requireNonNull(name);\nuse(name);\n}\n}");
        var surface = new ReviewSurface(List.of(new ChangedContent(PATH, null, base, type(start + moved + "\n}"))),
                List.of(ChangedContent.unchanged(OTHER, checks)));

        assertTrue(detector.detect(surface).isEmpty(), "the call lies in one branch as the guard did");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"later = () -> checks.of(name);", "return () -> checks.of(name);"})
    @DisplayName("a lambda in the first statement of an arm is a branch of its own")
    void lambdaInAnArm(String statement) {
        var start = "private Checks checks;\nvoid put(String name) {\nswitch (kind) {\ncase A:\n";
        var base = type(start + "Objects.requireNonNull(name);\nuse(name);\n}\n}");

        assertEquals(1, detector.detect(new ReviewSurface(
                        List.of(new ChangedContent(PATH, null, base, type(start + statement + "\n}\n}"))),
                        List.of(ChangedContent.unchanged(OTHER,
                                "class Checks {\nvoid of(String id) {\nObjects.requireNonNull(id);\n}\n}\n")))).size(),
                "the check runs only when the lambda does");
    }

    @Test
    @DisplayName("a guard in one branch is not moved by a call in two")
    void deeperThanTheArm() {
        var inAnArm = """
                private Checks checks;
                void put(String name) {
                switch (kind) {
                case A -> Objects.requireNonNull(name);
                }
                }""";
        var inTwoBranches = """
                private Checks checks;
                void put(String name) {
                if (kind == A) {
                if (strict) {
                checks.of(name);
                }
                }
                }""";

        assertEquals(1, besideChecks(inAnArm, inTwoBranches), "the second condition is a new one");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"for (String checks : names) { run(); }", "for (String checks : names) run();",
            "for (String checks = a; ok(checks); next()) { run(); }",
            "if (key instanceof String checks) { run(); }", "while (key instanceof String checks) run();",
            "try (Reader checks = open()) { run(); }", "try { run(); } catch (Refused checks) { stop(); }",
            "names.forEach((String checks) -> { run(); });", "names.forEach((String checks) -> run());",
            "bus.on(new Handler() { public void run(String checks) { stop(); } });"})
    @DisplayName("a variable declared in brackets is not in reach behind its statement")
    void variableOfAHead(String statement) {
        assertEquals(0, besideChecked("private Checks checks;\nvoid put(String name) {\n" + statement
                + "\nObjects.requireNonNull(name);\nchecks.of(name);\n}",
                "class Checks {\nvoid of(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "the call is one on the field again");
    }

    @Test
    @DisplayName("the variable of a negated pattern is in reach behind its condition")
    void variableOfANegatedPattern() {
        var body = """
                private Checks checks;
                void put(String name) {
                if (!(key instanceof String checks)) { return; }
                Objects.requireNonNull(name);
                checks.of(name);
                }""";

        assertEquals(1, besideChecks(body, body.replace("Objects.requireNonNull(name);\n", "")),
                "the call is one on the text");
    }

    /** A file that changes beside the class whose method checks its argument: how many candidates there are. */
    private int besideChecks(String base, String head) {
        return detector.detect(new ReviewSurface(List.of(new ChangedContent(PATH, null, type(base), type(head))),
                List.of(ChangedContent.unchanged(OTHER, """
                        class Checks {
                        void of(String id) {
                        Objects.requireNonNull(id);
                        }
                        }
                        """)))).size();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Handler", "Handler<String>", "Handler<String[]>", "a.Handler<Map<String, int[][]>>",
            "Handler<@Anno(1) String[]>", "Handler<@Anno String, @a.Anno({1, 2}) String>"})
    @DisplayName("a call in a method of an anonymous class is no longer made on every way")
    void anonymousClass(String handler) {
        var body = """
                private Checks checks;
                void put(String name) {
                %s
                }""";

        assertEquals(1, besideChecks(body.formatted("Objects.requireNonNull(name);"), body.formatted(
                "bus.on(new " + handler + "() { public void run() { checks.of(name); } });")),
                "the check runs only when the handler does");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"checks.of(name);, 1", "checks.<String>of(name);, 1", "'checks.<Map<String, int[]>>of(name);', 1",
            "checks.<@Tag(1 > 0) String>of(name);, 1", "checks.<@Tag(1 < 2) String>of(name);, 1",
            "of(name);, 0", "this.<String>of(name);, 0"})
    @DisplayName("a call with type arguments is made on what stands in front of them")
    void explicitTypeArguments(String call, int expected) {
        var body = """
                private Checks checks;
                void put(String name) {
                %s
                }
                void of(String id) {
                Objects.requireNonNull(id);
                }""";

        assertEquals(expected, detector.detect(new ReviewSurface(List.of(new ChangedContent(PATH, null,
                                type(body.formatted("Objects.requireNonNull(name);")), type(body.formatted(call)))),
                        List.of(ChangedContent.unchanged(OTHER, "class Checks {\nvoid of(String id) { }\n}")))).size(),
                "the own method checks and the other does not");
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource({"static, '', 1", "'', static, 1", "static, static, 0", "'', '', 0", "static, Store(), 1",
            "'', Store(), 0", "static, static void load(), 1", "'', static void load(), 1"})
    @DisplayName("a check that moved between the class and its objects is a removed one")
    void initializer(String before, String after, int expected) {
        var block = "static String name;\n%s {\nObjects.requireNonNull(name);\n}";

        assertEquals(expected, changed(type(block.formatted(before)), type(block.formatted(after))).size(),
                "the two blocks run at different times");
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource({"'', static void check(), 0", "static void check(), '', 0", "static, void check(), 1",
            "void check(), static, 1"})
    @DisplayName("a check that moved between a block and a method the constructor calls still runs for each object")
    void initializerAndHelper(String before, String after, int expected) {
        assertEquals(expected, changed(type(blockOrHelper(before)), type(blockOrHelper(after))).size(),
                "only a static block runs once for the class");
    }

    private static String blockOrHelper(String head) {
        var member = withCheck(head);
        return head.endsWith("check()") ? member + "\nStore() {\ncheck();\n}" : member;
    }

    private static String withCheck(String head) {
        return String.join("\n", "static String name;", head + " {", "Objects.requireNonNull(name);", "}");
    }

    @ParameterizedTest(name = "{0} called by {1}")
    @CsvSource(delimiter = '|', textBlock = """
            static | static { check(); }                              | 0
            static | static int size = check();                       | 0
            static | static { if (on) check(); }                      | 1
            static | { check(); }                                     | 1
            static | Store() { check(); }                             | 1
            static | static void put() { check(); }                   | 1
            ''     | { check(); }                                     | 0
            ''     | int size = check();                              | 0
            ''     | static { check(); }                              | 1
            ''     | Store() { check(); } Store(int a) { this(); }    | 0
            ''     | Store() { check(); } Store(int a) { }            | 1
            ''     | Store() { if (on) check(); }                     | 1
            ''     | void put() { check(); }                          | 1
            """)
    @DisplayName("a check that left a block for a method still runs only where each run of the block calls it")
    void helperOfABlock(String block, String caller, int expected) {
        assertEquals(expected, changed(type(withCheck(block)), type(withCheck("static void check()") + "\n" + caller))
                .size(), "the method runs when it is called");
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource(delimiter = '|', textBlock = """
            { # }                       | Store() { # } Store(int a) { # }             | 0
            { # }                       | Store() { # } Store(int a) { }               | 1
            { # }                       | Store() { # } Store(int a) { if (on) { # } } | 1
            { # }                       | Store(int a) { # }                           | 0
            { # }                       | Store(String name) { # }                     | 1
            { # } Store() { }           | Store() { # }                                | 0
            { # }                       | Store() { this(1); } Store(int a) { # }      | 0
            { # }                       | Store() { int b = 1; this(b); } Store(int a) { # } | 0
            { # }                       | Store() { class L { L() { this(1); } L(int n) { } } } Store(int a) { # } | 1
            { # }                       | Store() { class L { L() { this(name); } L(String n) { } } } \
            Store(String b) { Objects.requireNonNull(b); this.name = b; # }                  | 1
            { # } { run(); } Store() { } | { run(); } Store() { # }                    | 0
            { # }                       | String own = name(); String name() { # }     | 0
            { # } Store() { }           | Store() { of(name); } void of(T b) { Objects.requireNonNull(b); } | 0
            Store() { # } Store(int a) { # } | { # } Store() { } Store(int a) { }      | 0
            Store() { # }               | static { # } Store() { }                     | 1
            Store(String name) { # }    | { # } Store(String name) { }                 | 1
            void put() { # }            | { # } void put() { }                         | 1
            """)
    @DisplayName("a check that changed places between a block and the constructors runs for each object or is removed")
    void blockAndConstructors(String before, String after, int expected) {
        var field = "String name; boolean on;\n";

        assertEquals(expected, changed(type(field + before.replace("#", CHECK_NAME)),
                type(field + after.replace("#", CHECK_NAME))).size(), "the check runs for each object or it is gone");
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource(delimiter = '|', textBlock = """
            { # } Store() { String name = "a"; }      | Store() { String name = "a"; # }                | 1
            { # } Store() { var name = load(); }      | Store() { var name = load(); # }                | 1
            { # }                                     | Store() { List<String> name = load(); # }       | 1
            { # }                                     | Store() { String[] name = load(); # }           | 1
            { # }                                     | Store() { String a = "a", name = "b"; # }       | 1
            { # }                                     | Store() { String name = "a"; of(name); } \
            void of(T b) { Objects.requireNonNull(b); }                                                 | 1
            Store() { String name = "a"; # }          | { # } Store() { String name = "a"; }            | 1
            Store() { var name = load(); # }          | { var name = load(); # } Store() { }            | 0
            { # }                                     | Store() { { var name = load(); } # }            | 0
            { # }                                     | Store() { for (var name : all()) run(name); # } | 0
            { # }                                     | Store() { all().forEach(name -> run(name)); # } | 0
            { # }                                     | Store() { run(1, name); # }                     | 0
            { # }                                     | Store() { # var name = load(); }                | 0
            { try { a(); } catch (IOException e) { log(e); } } Store() throws IOException { b(); } | \
            Store() throws IOException { b(); try { a(); } catch (IOException e) { log(e); } }          | 0
            { try { a(); } catch (IOException e) { log(e); } } Store() throws Other, IOException, Last { b(); } | \
            Store() throws Other, IOException, Last { b(); try { a(); } catch (IOException e) { log(e); } } | 0
            { Objects.requireNonNull(Config.HOME); }  | Store() { final Config c = load(); \
            Objects.requireNonNull(Config.HOME); }                                                      | 0
            { Objects.requireNonNull(URL.HOME); }     | Store() { final URL c = load(); \
            Objects.requireNonNull(URL.HOME); }                                                         | 0
            { Objects.requireNonNull(this.name); }    | Store() { var name = load(); \
            Objects.requireNonNull(this.name); }                                                        | 0
            """)
    @DisplayName("a check of a local variable is not the one of a field, wherever it stands")
    void localVariableOfTheNewPlace(String before, String after, int expected) {
        var field = "String name;\n";

        assertEquals(expected, changed(type(field + before.replace("#", CHECK_NAME)),
                type(field + after.replace("#", CHECK_NAME))).size(), "the check asks about the field or it is gone");
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource(delimiter = '|', textBlock = """
            static { try { a(); } # try { b(); } # }          | static { try { a(); } # b(); }             | 1
            { try { a(); } # } Store() { try { b(); } # }     | { try { a(); } # } Store() { b(); }        | 1
            { try { a(); } # try { b(); } # }                 | Store() { try { a(); b(); } # }            | 1
            { try { a(); } # try { b(); } # }                 | Store() { try { a(); } # try { b(); } # }  | 0
            { try { a(); } # } { try { b(); } # }             | Store() { try { a(); } # b(); }            | 1
            { try { a(); } # } { try { b(); } # }             | Store() { try { a(); } # try { b(); } # }  | 0
            void init() { try { a(); } # } { try { a(); } # } | Store() { try { a(); } # }                 | 0
            { try { a(); } # } void init() { try { a(); } # } | Store() { try { a(); } # }                 | 0
            Store() { try { a(); } # } Store(int c) { try { a(); } # } | { try { a(); } # } Store() { }    | 0
            """)
    @DisplayName("a check beside a block answers once for each member it came from, and only where it is a new one")
    void equalChecks(String before, String after, int expected) {
        var handler = "catch (IOException e) { log(e); }";

        assertEquals(expected, changed(type(before.replace("#", handler)), type(after.replace("#", handler))).size(),
                "a check that was there says nothing about another one");
    }

    @Test
    @DisplayName("a check of a local variable is not the one of a field that a block had before")
    void localVariable() {
        var block = "String name;\n{\n" + CHECK_NAME + "\n}\nStore() {\nvar name = load();\n%s\n}";

        assertEquals(1, changed(type(block.formatted(CHECK_NAME)), type(block.formatted(""))).size(),
                "the block checks the field");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Other() { Store.check(); }", "static { Store.check(); }", "int size = Store.check();"})
    @DisplayName("a check that left a method for a block is gone for the callers in another type")
    void blockOfAHelperOfAnotherType(String caller) {
        var store = type("Store() { check(); }\nstatic int check() {\n" + CHECK_NAME + "\nreturn 1;\n}");
        var other = "class Other {\n" + caller + "\n}\n";

        assertEquals(1, detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, store,
                                type("{\n" + CHECK_NAME + "\n}\nStore() { }")),
                        new ChangedContent(OTHER, null, other, "class Other {\n}\n")))).size(),
                "the block does not run for the other type");
    }

    @Test
    @DisplayName("a method that calls itself can become a block")
    void blockOfARecursiveHelper() {
        var check = "void check() {\n" + CHECK_NAME + "\nif (on) check();\n}";

        assertTrue(changed(type(check + "\nStore() { check(); }"), type("{\n" + CHECK_NAME + "\n}\nStore() { }"))
                .isEmpty(), "the constructor alone had called it");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            Store() { check(); }                       | 0
            Store() { check(); } void put() { check(); } | 1
            void put() { check(); }                    | 1
            """)
    @DisplayName("a check that left a method for a block is gone for the other callers of the method")
    void blockOfAHelper(String caller, int expected) {
        var rest = caller.replace("check();", "");

        assertEquals(expected, changed(type(withCheck("void check()") + "\n" + caller),
                type(withCheck("") + "\n" + rest)).size(), "the block runs with the constructor alone");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"this.name, this.name, 0", "this.name, this.key, 1", "name, key, 0", "name(name), name(key), 0",
            "name(name), key(key), 1", "a ? b : name, a ? b : key, 0",
            "name.get(\"no name here\"), key.get(\"no name here\"), 0",
            "name.get(\"no name here\"), key.get(\"no key here\"), 1"})
    @DisplayName("a parameter that got another name renames no field, no method and no text of its old name")
    void renamedParameter(String before, String after, int expected) {
        var body = "void put(String %s) {\nObjects.requireNonNull(%s);\n}";

        assertEquals(expected, changed(type(body.formatted("name", before)), type(body.formatted("key", after)))
                .size(), "only the parameter has another name");
    }

    @Test
    @DisplayName("of two equal guards the first one stays when the text beside it is another one")
    void editBesideAnEqualGuard() {
        var guarded = "try {\n%s();\n} catch (IOException e) {\nlog(e);\n}";
        var both = type("void f() {\n" + guarded.formatted("first") + "\n" + guarded.formatted("second") + "\n}");
        var candidates = changed(both, type("void f() {\n" + guarded.formatted("third") + "\n}"));

        assertEquals(List.of(both.lines().toList().lastIndexOf("} catch (IOException e) {") + 1),
                candidates.stream().map(each -> each.lines().first()).toList(), "the second one is gone");
    }

    @ParameterizedTest(name = "check {1} with text {0}")
    @CsvSource({"in front, 1", "in front, 2", "behind, 1", "behind, 2", "around, 1", "around, 2"})
    @DisplayName("of two equal guards in a long method the one that is gone is the candidate")
    void equalGuardsOfALongMethod(String side, int gone) {
        var text = IntStream.range(0, 40).mapToObj(line -> "var text" + line + " = store.read(path, " + line + ");\n")
                .collect(Collectors.joining());
        var body = ("behind".equals(side) ? "" : text) + "%srun();\n%s" + ("in front".equals(side) ? "" : text);
        var check = "Objects.requireNonNull(name);\n";
        var both = method(body.formatted(check, check));
        var candidates = changed(both, method(gone == 1 ? body.formatted("", check) : body.formatted(check, "")));
        var lines = both.lines().toList();

        assertEquals(List.of((gone == 1 ? lines.indexOf(check.strip()) : lines.lastIndexOf(check.strip())) + 1),
                candidates.stream().map(each -> each.lines().first()).toList(), "the lines are those of the guard");
    }

    @ParameterizedTest(name = "{0} is left as {1}")
    @CsvSource(delimiter = '~', textBlock = """
            second();                                         ~ second(1);
            second();                                         ~ second(); more();
            second(); write(path, text, UTF_8, CREATE, SYNC); ~ second(); write(path, text, UTF_8, CREATE, SYNC);
            """)
    @DisplayName("of two equal guards the one that is gone is the candidate, also when the other one's text changed")
    void editInFrontOfAnEqualGuard(String second, String edited) {
        var guarded = "try {\n%s\n} catch (IOException e) {\nlog(e);\n}";
        var first = second.replace("second", "first");
        var both = type("void f() {\n" + guarded.formatted(first) + "\n" + guarded.formatted(second) + "\n}");
        var candidates = changed(both, type("void f() {\n" + first + "\n" + guarded.formatted(edited) + "\n}"));

        assertEquals(List.of(both.lines().toList().indexOf("} catch (IOException e) {") + 1),
                candidates.stream().map(each -> each.lines().first()).toList(), "the first one is gone");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"first", "second"})
    @DisplayName("of two equal guards of one method the one that is gone is the candidate")
    void oneOfTwoEqualGuards(String unguarded) {
        var guard = "} catch (IOException e) {";
        var body = "try {\n%s();\n" + guard + "\nlog(e);\n}";
        var both = method(body.formatted("first") + "\n" + body.formatted("second"));
        var lines = both.lines().toList();
        var candidates = changed(both, both.replace(body.formatted(unguarded), unguarded + "();"));

        assertAll(() -> assertEquals(1, candidates.size(), "the other one is still there"),
                () -> assertEquals("first".equals(unguarded) ? lines.indexOf(guard) + 1 : lines.lastIndexOf(guard) + 1,
                        candidates.getFirst().lines().first(), "the lines are those of the guard"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"{ reject: throw new Refused(); }", "reject: throw new Refused();",
            "{ stop(); outer: inner: throw new Refused(); }", "{ { throw new Refused(); } }",
            "{ reject: { stop(); throw new Refused(); } }"})
    @DisplayName("a throw behind a label or in a block of its own belongs to the branch")
    void throwBehindALabel(String branch) {
        assertEquals(1, changed(method("if (name == null) " + branch), method("run();")).size(),
                "the condition refused the value");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"record Why(String text) { }", "final class Why { }", "abstract class Why { }",
            "@Deprecated class Why { }", "@SuppressWarnings({\"a\", \"b\"}) final @java.lang.Deprecated class Why { }",
            "record Why(@OneOf({\"a\"}) String text) { }", "enum Why { A }"})
    @DisplayName("a condition that throws behind a type declared in its branch is a guard")
    void throwBehindALocalType(String type) {
        assertEquals(1, changed(method("if (name == null) { " + type + " throw new Refused(); }"),
                method("run();")).size(), "the condition refused the value");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"final class Why { void f() { throw new Refused(); } }",
            "@Deprecated class Why { void f() { throw new Refused(); } }"})
    @DisplayName("a throw in a type declared in a branch is none of the branch")
    void throwInALocalType(String type) {
        assertTrue(changed(method("if (name == null) { " + type + " stop(); }"), method("run();")).isEmpty(),
                "the condition refused no value");
    }

    /** A file whose method loses its check, beside a file with a checked method: how many candidates there are. */
    private int besideChecked(String body, String other) {
        return detector.detect(new ReviewSurface(
                List.of(new ChangedContent(PATH, null, type(body),
                        type(body.replace("Objects.requireNonNull(name);\n", "")))),
                List.of(ChangedContent.unchanged(OTHER, other)))).size();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "private Checks checks;\nvoid put(String name) {\nObjects.requireNonNull(name);\nPath.of(name);\n}",
            """
                    private Checks checks;
                    void put(String name) {
                    Objects.requireNonNull(name);
                    of(name);
                    }
                    void of(String name) {
                    }""",
            "private String text;\nvoid put(String name) {\nObjects.requireNonNull(name);\ntext.of(name);\n}"})
    @DisplayName("a method of the same name on another class, on the own one or on a text hides nothing")
    void callOfAnotherClass(String body) {
        assertEquals(1, besideChecked(body,
                "record Checks(String path) {\nstatic void of(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "the checked method is not the called one");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"private Special checks;\nvoid put(String name) {\n",
            "void other(String value) {\n}\nvoid put(String name) {\nvar checks = new Checks();\n",
            "void other(String checks) {\n}\nvoid put(String name) {\nvar checks = new Checks();\n",
            "void other(String checks) {\n}\nvoid put(Stream<Checks> all, String name) {\nall.map(checks -> 1);\n",
            "void other(String checks) {\n}\nvoid put(Map<Checks, B> all, String name) {\nall.map((b, checks) -> 1);\n",
            "<T extends Checks> void put(T checks, String name) {\n"})
    @DisplayName("a call on a subtype or on a name without a type of its own reaches the checked method")
    void callOnASubtype(String start) {
        var checks = """
                class Checks {
                void of(String id) {
                Objects.requireNonNull(id);
                }
                }
                class Special extends Base<String> implements Other, Checks {
                }
                """;

        assertEquals(0, besideChecked(start + "Objects.requireNonNull(name);\nchecks.of(name);\n}", checks),
                "the called method has the guard");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Checks.INSTANCE.of(name);", "Checks.STRICT.of(name);", "CHECKS.of(name);"})
    @DisplayName("a call on a constant reaches the checked method of the type the file names")
    void callOnAConstant(String call) {
        assertEquals(0, besideChecked("void put(String name) {\nObjects.requireNonNull(name);\n" + call + "\n}\n"
                + "Checks checks() {\nreturn null;\n}",
                "enum Checks {\nINSTANCE, STRICT;\nvoid of(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "the called method has the guard");
    }

    @Test
    @DisplayName("this(...) calls no constructor of another class")
    void constructorOfAnotherClass() {
        assertEquals(1, besideChecked("""
                private Checks checks;
                Store(String name) {
                Objects.requireNonNull(name);
                this(name, 0);
                }
                Store(String name, int size) {
                }""",
                "class Checks {\nChecks(String id, int size) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "the called constructor checks nothing");
    }

    @Test
    @DisplayName("a call of the method of the superclass does not reach the one of a subclass")
    void methodOfASubclass() {
        assertEquals(1, besideChecked("void put(String name) {\nObjects.requireNonNull(name);\nsuper.put(name);\n}",
                "class Checks extends Store {\nvoid put(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "the subclass is not the called one");
    }

    @Test
    @DisplayName("a call without a receiver reaches the method of a class two levels up")
    void inheritedOverTwoLevels() {
        var base = """
                class Store extends Middle {
                void put(String name) {
                Objects.requireNonNull(name);
                of(name);
                }
                }
                """;

        assertTrue(detector.detect(new ReviewSurface(
                        List.of(new ChangedContent(PATH, null, base,
                                base.replace("Objects.requireNonNull(name);\n", ""))),
                        List.of(ChangedContent.unchanged(OTHER, """
                                class Middle extends Checks {
                                }
                                class Checks {
                                void of(String id) {
                                Objects.requireNonNull(id);
                                }
                                }
                                """)))).isEmpty(),
                "the inherited method has the guard");
    }

    @Test
    @DisplayName("a guard moved from one constructor into the one it calls is none")
    void movedIntoAConstructor() {
        var base = type("Store(String name) {\nObjects.requireNonNull(name);\nkeep(name);\n}");
        var head = type("""
                Store(String name) {
                this(name, 0);
                }
                Store(String name, int size) {
                Objects.requireNonNull(name);
                keep(name);
                }""");

        assertTrue(changed(base, head).isEmpty(), "the called constructor has the guard");
    }

    @Test
    @DisplayName("a call on another type makes no method the new name of a deleted one")
    void callerOfAnotherType() {
        var base = type("private List<String> lines;\nvoid run(String text) {\nlines.add(text);\n}");
        var registry = "class Registry {\nvoid add(String id) {\nObjects.requireNonNull(id);\nkeep(id);\n}\n}\n";
        var audit = "class Audit {\nvoid log(String message) {\nObjects.requireNonNull(message);\n}\n}\n";
        var surface = ReviewSurface.of(List.of(
                new ChangedContent(PATH, null, base, base.replace("add(text);", "add(text);\nnew Audit().log(text);")),
                new ChangedContent(OTHER, null, registry, "class Registry {\n}\n"),
                new ChangedContent("src/main/java/a/Audit.java", null, null, audit)));

        assertEquals(1, detector.detect(surface).size(), "the list is not the registry");
    }

    @Test
    @DisplayName("a guard moved into a method of a collaborator is none")
    void movedIntoACollaborator() {
        var base = type("""
                private Checks checks;
                void put(String name) {
                Objects.requireNonNull(name);
                checks.demand(name);
                }""");
        var helper = "class Checks {\nvoid demand(String id) {\n}\n}\n";

        assertTrue(detector.detect(ReviewSurface.of(List.of(
                new ChangedContent(PATH, null, base, base.replace("Objects.requireNonNull(name);\n", "")),
                new ChangedContent(OTHER, null, helper, helper.replace("{\n}", "{\nObjects.requireNonNull(id);\n}")))))
                .isEmpty(), "the field is of the type that checks");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"void log(String message) {\nObjects.requireNonNull(message);\nsend(message);\n}",
            "void put(String name) {\nObjects.requireNonNull(name);\n}"})
    @DisplayName("an equal guard in an unrelated new method, or in one that was there before, hides nothing")
    void unrelatedMember(String other) {
        var base = type("void put(String name) {\nObjects.requireNonNull(name);\nwrite(name);\n}");
        var known = "class Checks {\nvoid put(String name) {\n}\n}\n";
        var surface = ReviewSurface.of(List.of(new ChangedContent(PATH, null, base, type("")),
                new ChangedContent(OTHER, null, known, "class Checks {\n" + other + "\n}\n")));

        assertEquals(1, detector.detect(surface).size(), "nothing connects the two methods");
    }

    @Test
    @DisplayName("a renamed method whose body changed is known by its callers")
    void renamedForItsCallers() {
        var base = type("""
                void add(String name) {
                put(name);
                }
                void put(String name) {
                Objects.requireNonNull(name);
                write(name);
                }""");
        var head = base.replace("put(", "store(").replace("write(name)", "save(name)");

        assertTrue(changed(base, head).isEmpty(), "the caller calls the method by its new name");
    }

    @Test
    @DisplayName("a method that got another name and kept its guards is none")
    void renamedMethod() {
        var base = method("Objects.requireNonNull(name);");

        assertTrue(changed(base, base.replace("void put", "void store")).isEmpty(), "the guard is still there");
        assertEquals(1, changed(base, method("").replace("void put", "void store")).size(),
                "the renamed method lost it");
    }

    @Test
    @DisplayName("a regression test that is switched off no longer refuses anything")
    void disabledTest() {
        var test = "@Test\nvoid refusesNull() {\nrun();\n}";

        assertEquals(1, changed(type(test), type("@Disabled\n" + test)).size(), "nobody runs the test");
    }

    @Test
    @DisplayName("a guard under the new name of its parameter is none")
    void renamedParameter() {
        assertTrue(changed(type("void put(String name) {\nObjects.requireNonNull(name);\n}"),
                type("void put(String key) {\nObjects.requireNonNull(key);\n}")).isEmpty(), "the guard is the same");
    }

    @Test
    @DisplayName("a guard hoisted into the caller is none, an equal one in an unrelated member hides nothing")
    void hoistedOrUnrelated() {
        var base = type("""
                void put(String name) {
                write(name);
                }
                void write(String key) {
                Objects.requireNonNull(key);
                }""");

        assertTrue(changed(base, type("""
                void put(String name) {
                Objects.requireNonNull(name);
                write(name);
                }
                void write(String key) {
                }""")).isEmpty(), "the caller guards the argument");
        assertEquals(1, changed(base, type("""
                        void put(String name) {
                        write(name);
                        }
                        void write(String key) {
                        }
                        void other(String key) {
                        Objects.requireNonNull(key);
                        }""")).size(),
                "a guard elsewhere protects nothing here");
    }

    @Test
    @DisplayName("a member that moved with its guards is none, one deleted with two guards is one candidate")
    void movedOrDeletedMember() {
        var guards = "Objects.requireNonNull(name);\nif (name.isBlank()) throw x;";
        var moved = "class Checks {\nvoid put(String name, byte[] mac) {\n" + guards + "\n}\n}\n";

        assertTrue(detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, method(guards), type("")),
                new ChangedContent(OTHER, null, null, moved)))).isEmpty(), "the member stands in the other file");
        var deleted = detector.detect(ReviewSurface.of(List.of(new ChangedContent(PATH, null, method(guards), null))));
        assertEquals(1, deleted.size(), "the member is one place");
        assertEquals(List.of(3, 4), deleted.getFirst().removed().stream()
                .map(SecurityGuardRemoved.RemovedLine::line).toList(), "both lines at the base");
    }

    @Test
    @DisplayName("a removed guard handed to the security rule is filed with its lines at the base")
    void filedWithBaseLines() {
        var base = WorkflowGenerators.commitShas().next();
        var fix = WorkflowGenerators.commitShas().next();
        var renamed = new ChangedContent(PATH, OTHER, method("Objects.requireNonNull(name);"), method(""));
        var candidate = detector.detect(ReviewSurface.of(List.of(renamed))).getFirst();
        var earlier = CoreGenerators.findings().next().toBuilder().findingId("F-1").disposition(null)
                .suppressReason(null).findingType(null).resolution(Resolution.FIXED).build();
        ArchivedFindingsReader archive = createMock(ArchivedFindingsReader.class);
        expect(archive.readArchive()).andReturn(new ArchivedFindingsReader.Archive(List.of(
                new ArchivedFindingsReader.Plan("plan-1", List.of(earlier),
                        List.of(new ArchivedFindingsReader.RoundRecord(1, List.of("F-1"), fix)))), List.of()));
        SecurityGuardRemoved.BlamePort blame = createMock(SecurityGuardRemoved.BlamePort.class);
        expect(blame.blame(base, OTHER)).andReturn(new SecurityGuardRemoved.BlameRead.Lines(
                List.of(new SecurityGuardRemoved.BlamedLine(3, fix))));
        replay(archive, blame);

        var handed = RemovedGuardDetector.forBlame(candidate, base, WorkflowGenerators.commitShas().next());
        var outcome = new SecurityGuardRemoved(archive, () -> "F-2", Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .file(handed, blame);

        assertEquals(List.of(new SecurityGuardRemoved.RemovedLine(3, "Objects.requireNonNull(name);")),
                handed.removedLines(), "the line at the base");
        assertEquals(FindingType.SECURITY_GUARD_REMOVED, assertInstanceOf(SecurityGuardRemoved.Filed.class, outcome,
                "the earlier fix added the guard").finding().findingType(), "the type of the filed finding");
    }

    @Test
    @DisplayName("a candidate of another detector has no removed guard to blame")
    void otherDetectorRefused() {
        var other = SurfaceCandidate.atHead(PairStrengthDetector.DETECTOR, PATH, new LineRange(1, 1), "a", "b");

        assertThrows(IllegalArgumentException.class, () -> RemovedGuardDetector.forBlame(other, "a", "b"),
                "only a removed guard has lines at the base");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"if (enabled) checks.of(name);", "if (enabled) {\nchecks.of(name);\n}",
            "for (var each : all) checks.of(name);", "all.forEach(each -> checks.of(name));",
            "if (enabled) run(); else checks.of(name);", "try { run(); } catch (IOException e) { checks.of(name); }",
            "switch (kind) {\ncase A -> checks.of(name);\ndefault -> run();\n}"})
    @DisplayName("a call that is not made on every way hides nothing")
    void conditionalCall(String call) {
        assertEquals(1, besideChecked("private Checks checks;\nvoid put(String name) {\n"
                + "Objects.requireNonNull(name);\n" + call + "\nuse(name);\n}",
                "class Checks {\nvoid of(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "the check can be passed by");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"try { checks.of(name); } finally { close(); }", "synchronized (this) { checks.of(name); }",
            "do { checks.of(name); } while (more());", "if (enabled) { run(); }\nchecks.of(name);",
            "if (a) run(); else if (b) stop(); else end();\nchecks.of(name);",
            "outer: for (var each : all) { run(); }\nchecks.of(name);",
            "try (var in = open()) { run(); } catch (IOException e) { stop(); } finally { end(); }\nchecks.of(name);",
            "if (checks.of(name)) { run(); }"})
    @DisplayName("a call that is made on every way has the guard")
    void unconditionalCall(String call) {
        assertEquals(0, besideChecked("private Checks checks;\nvoid put(String name) {\n"
                + "Objects.requireNonNull(name);\n" + call + "\nuse(name);\n}",
                "class Checks {\nboolean of(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "every way leads through the check");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"write(name);\nObjects.requireNonNull(name);",
            "if (enabled) {\nObjects.requireNonNull(name);\n}\nwrite(name);",
            "if (enabled) Objects.requireNonNull(name); else write(name);"})
    @DisplayName("a guard in a caller that stands behind the call or on another way hides nothing")
    void guardPassedBy(String statements) {
        var base = type("""
                void put(String name) {
                write(name);
                }
                void write(String key) {
                Objects.requireNonNull(key);
                }""");

        assertEquals(1, changed(base, type("void put(String name) {\n" + statements
                + "\n}\nvoid write(String key) {\n}")).size(), "the call is made without the check");
    }

    @Test
    @DisplayName("a guard on the way to the call protects it, also inside the same branch")
    void guardOnTheWay() {
        var base = type("""
                void put(String name) {
                if (enabled) {
                write(name);
                }
                }
                void write(String key) {
                Objects.requireNonNull(key);
                }""");

        assertTrue(changed(base, base.replace("Objects.requireNonNull(key);\n", "").replace("write(name);",
                "Objects.requireNonNull(name);\nwrite(name);")).isEmpty(), "the check stands in front of the call");
    }

    @Test
    @DisplayName("a call that can mean an overload without the guard hides nothing, an abstract one does not count")
    void severalTargets() {
        var body = """
                private Checks checks;
                void put(String name) {
                Objects.requireNonNull(name);
                checks.of(name);
                }""";
        var guarded = "class Checks {\nvoid of(Object id) {\nObjects.requireNonNull(id);\n}\n%s\n}\n";

        assertEquals(1, besideChecked(body, guarded.formatted("void of(String id) {\n}")),
                "the call can mean the method without a guard");
        assertEquals(0, besideChecked(body, guarded.formatted("abstract void of(String id);")),
                "a method without a body is not run");
    }

    @Test
    @DisplayName("a caller with more arguments for a variable number of them is a caller")
    void callWithVariableArguments() {
        var base = type("""
                void put(String[] names) {
                write(names);
                }
                void two() {
                write("a", "b");
                }
                void write(String... keys) {
                if (keys.length > 1) throw x;
                }""");
        var head = base.replace("if (keys.length > 1) throw x;\n", "").replace("write(names);",
                "if (names.length > 1) throw x;\nwrite(names);");

        assertEquals(1, changed(base, head).size(), "the call with two arguments is not guarded");
        assertTrue(changed(base.replace("write(\"a\", \"b\");\n", ""), head.replace("write(\"a\", \"b\");\n", ""))
                .isEmpty(), "the only caller guards the array");
    }

    @Test
    @DisplayName("a comma between type arguments parts no arguments")
    void callWithTypeArguments() {
        var base = type("""
                void put(Map<String, Integer> names) {
                write(names);
                }
                void none() {
                write(Collections.<String, Integer>emptyMap());
                }
                void write(Map<String, Integer> key) {
                if (key.isEmpty()) throw x;
                }""");
        var head = base.replace("if (key.isEmpty()) throw x;\n", "").replace("write(names);",
                "if (names.isEmpty()) throw x;\nwrite(names);");

        assertEquals(1, changed(base, head).size(), "the call with an empty map is not guarded");
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '~', textBlock = """
            void put(List<String> checks, String name) {          ~ checks.of(name);      ~ 1
            void put(String name) { List<String> checks = all();  ~ checks.of(name);      ~ 1
            void put(String name) { List<String> checks = all();  ~ this.checks.of(name); ~ 0
            void put(String name) { { List<String> checks = x; }  ~ checks.of(name);      ~ 0
            void put(String name) {                               ~ checks.of(name);      ~ 0
            """)
    @DisplayName("a name means the declaration in reach of the call")
    void declarationInReach(String start, String call, int expected) {
        assertEquals(expected, besideChecked("private Checks checks;\n" + start + "\nObjects.requireNonNull(name);\n"
                + call + "\n}", "class Checks {\nvoid of(String id) {\nObjects.requireNonNull(id);\n}\n}\n"),
                "a local list hides the field of the same name");
    }

    @Test
    @DisplayName("a class that is switched off switches off its tests and those of the classes in it")
    void disabledTestClass() {
        var tests = """
                @Test
                void refusesNull() {
                run();
                }
                @Nested
                class Inner {
                @Test
                void refusesBlank() {
                run();
                }
                }""";

        assertEquals(2, changed(type(tests), "@Disabled(\"later\")\n" + type(tests)).size(), "nobody runs the tests");
    }

    @Test
    @DisplayName("a throw in a branch below is no guard of the outer condition")
    void throwInABranchBelow() {
        assertTrue(changed(method("if (enabled) { if (name == null) throw x; }"), method("if (name == null) throw x;"))
                .isEmpty(), "the head refuses more than the base");
        assertTrue(changed(method("if (enabled) { for (var each : all) throw x; }"), method("")).isEmpty(),
                "the loop throws and not the condition");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '~', textBlock = """
            if (name.isBlank()) throw x; ~ log(title.isEmpty());          ~ false
            if (name.isBlank()) throw x; ~ log(name.isEmpty());           ~ false
            if (name.isBlank()) throw x; ~ if (title.isEmpty()) throw x;  ~ false
            if (name.isBlank()) throw x; ~ if (name.isEmpty()) throw x;   ~ true
            path.toRealPath();           ~ other.normalize();             ~ false
            path.toRealPath();           ~ path.normalize();              ~ true
            ok = MessageDigest.isEqual(mac, own); ~ ok = Arrays.equals(mac, own); ~ true
            """)
    @DisplayName("the reason names a weaker replacement only when it is asked about the same")
    void reasonNamesTheReplacement(String base, String head, boolean named) {
        assertEquals(named, changed(method(base), method(head)).getFirst().reason().contains("the weaker"),
                "another value has its own check");
    }

    @Test
    @DisplayName("a deleted member beside an unrelated new member of its name is a candidate")
    void unrelatedNewMemberOfTheSameName() {
        var base = "class Foo {\nvoid parse(String name) {\nObjects.requireNonNull(name);\nuse(name);\n}\n}\n";
        var other = """
                class Bar {
                void parse(String name, int size) {
                Objects.requireNonNull(name);
                store(name);
                }
                }
                """;
        var surface = new ReviewSurface(List.of(new ChangedContent(PATH, null, base, "class Foo {\n}\n"),
                new ChangedContent(OTHER, null, null, other)), List.of());

        assertEquals(1, detector.detect(surface).size(), "nothing connects the two methods");
    }

    @Test
    @DisplayName("a member of the same name moved to another type with its body is none")
    void movedWithBodyOfTheSameName() {
        var body = "void parse(String name) {\nObjects.requireNonNull(name);\nuse(name);\n}";
        var surface = new ReviewSurface(List.of(
                new ChangedContent(PATH, null, "class Foo {\n" + body + "\n}\n", "class Foo {\n}\n"),
                new ChangedContent(OTHER, null, null, "class Bar {\n" + body + "\n}\n")), List.of());

        assertTrue(detector.detect(surface).isEmpty(), "the body connects the two methods");
    }

    @Test
    @DisplayName("a member of the same name with the same parameter types and another body is none")
    void movedWithSameParameterTypes() {
        var base = "class Foo {\nvoid parse(String name) {\nObjects.requireNonNull(name);\nuse(name);\n}\n}\n";
        var other = "class Bar {\nvoid parse(String name) {\nObjects.requireNonNull(name);\nstore(name);\n}\n}\n";
        var surface = new ReviewSurface(List.of(new ChangedContent(PATH, null, base, "class Foo {\n}\n"),
                new ChangedContent(OTHER, null, null, other)), List.of());

        assertTrue(detector.detect(surface).isEmpty(), "the parameter types connect the two methods");
    }

    @Test
    @DisplayName("a member of the same name that a caller of the old one calls is none")
    void movedWithCallerOfTheSameName() {
        var baseFoo = """
                class Foo {
                void run(String name) {
                parse(name);
                }
                private void parse(String name) {
                Objects.requireNonNull(name);
                use(name);
                }
                }
                """;
        var headFoo = """
                class Foo {
                private Bar bar;
                void run(String name) {
                bar.parse(name, 0);
                }
                }
                """;
        var headBar = """
                class Bar {
                void parse(String name, int size) {
                Objects.requireNonNull(name);
                store(name);
                }
                }
                """;
        var surface = new ReviewSurface(List.of(new ChangedContent(PATH, null, baseFoo, headFoo),
                new ChangedContent(OTHER, null, "class Bar {\n}\n", headBar)), List.of());

        assertTrue(detector.detect(surface).isEmpty(), "the caller connects the two methods");
    }

    @Test
    @DisplayName("a test of another class with the same name counts as moved only with its body")
    void movedTestOfAnotherClass() {
        var base = "class FooTest {\n@Test\nvoid checks() {\nrun();\nverify();\n}\n}\n";
        var sameBody = "class BarTest {\n@Test\nvoid checks() {\nrun();\nverify();\n}\n}\n";
        var otherBody = "class BarTest {\n@Test\nvoid checks() {\nrun();\n}\n}\n";
        var moved = new ReviewSurface(List.of(new ChangedContent(PATH, null, base, "class FooTest {\n}\n"),
                new ChangedContent(OTHER, null, null, sameBody)), List.of());
        var changed = new ReviewSurface(List.of(new ChangedContent(PATH, null, base, "class FooTest {\n}\n"),
                new ChangedContent(OTHER, null, null, otherBody)), List.of());

        assertAll(() -> assertTrue(detector.detect(moved).isEmpty(), "the body connects the two tests"),
                () -> assertEquals(1, detector.detect(changed).size(), "another body hides no removed test"));
    }

    @Test
    @DisplayName("a moved test whose body names a marker-like field is no body-preserving rename")
    void movedTestWithMarkerShapedField() {
        // $0 is a valid Java identifier and the collision the parameter encoding must escape.
        var base = "class FooTest {\n@ParameterizedTest\nvoid checks(String value) {\nassertEquals(\"x\", value);\n}\n}\n";
        var same = "class BarTest {\n@ParameterizedTest\nvoid checks(String ignored) {\nassertEquals(\"x\", ignored);\n}\n}\n";
        var changedBody = "class BarTest {\nString $0 = \"x\";\n@ParameterizedTest\nvoid checks(String ignored) {\nassertEquals(\"x\", $0);\n}\n}\n";
        var moved = new ReviewSurface(List.of(new ChangedContent(PATH, null, base, "class FooTest {\n}\n"),
                new ChangedContent(OTHER, null, null, same)), List.of());
        var different = new ReviewSurface(List.of(new ChangedContent(PATH, null, base, "class FooTest {\n}\n"),
                new ChangedContent(OTHER, null, null, changedBody)), List.of());

        assertAll(() -> assertTrue(detector.detect(moved).isEmpty(), "the renamed parameter keeps the body"),
                () -> assertEquals(1, detector.detect(different).size(),
                        "a field named like a marker changes the body"));
    }

    @Test
    @DisplayName("the search for renamed tests compares once per test and reads each body once")
    void renamedTestsCompareLinearly() {
        var count = 100;
        var base = new StringBuilder("class Store {\n");
        var head = new StringBuilder("class Store {\n");
        for (var index = 0; index < count; index++) {
            base.append("@Test\nvoid old").append(index).append("() {\nrun();\n}\n");
            head.append("@Test\nvoid fresh").append(index).append("() {\nrun();\n}\n");
        }
        base.append("}\n");
        head.append("}\n");
        var surface = ReviewSurface.of(List.of(new ChangedContent(PATH, null, base.toString(), head.toString())));

        var matching = new GuardMatching(surface);

        assertAll(
                () -> assertTrue(matching.gone().isEmpty(), "every renamed test kept its body"),
                () -> assertEquals(count, matching.bodyComparisons(), "one body comparison per renamed test"),
                () -> assertEquals(2 * count, matching.computedBodies(), "each member's body is read once"));
    }

    @Test
    @DisplayName("null == name && strict is read like its mirror image")
    void mirroredNullEquality() {
        var plain = GuardConstructs.of(JavaSource.of(method("if (name == null && strict) throw x;")));
        var mirrored = GuardConstructs.of(JavaSource.of(method("if (null == name && strict) throw x;")));

        assertAll(
                () -> assertTrue(plain.stream().noneMatch(guard -> guard.kind() == GuardConstructs.GuardKind.NULL_CHECK),
                        "a condition joined with and is no plain null check"),
                () -> assertTrue(mirrored.stream().noneMatch(guard -> guard.kind() == GuardConstructs.GuardKind.NULL_CHECK),
                        "its mirror image is read the same way"),
                () -> assertTrue(GuardConstructs.of(JavaSource.of(method("if (null == name) throw x;")))
                                .stream().anyMatch(guard -> guard.kind() == GuardConstructs.GuardKind.NULL_CHECK),
                        "a bare mirrored null check is still one"));
    }

    @Test
    @DisplayName("operators inside an array index or a call argument are no part of the null condition")
    void nullCheckWithOperatorInsideBrackets() {
        var indexed = method("if (null == slots[index & mask]) throw refused();");
        var indexedCall = method("Objects.requireNonNull(slots[index & mask]);");
        var called = method("if (null == check(!ready)) throw refused();");
        var calledCall = method("Objects.requireNonNull(check(!ready));");

        assertAll(
                () -> assertTrue(GuardConstructs.of(JavaSource.of(indexed)).stream()
                                .anyMatch(guard -> guard.kind() == GuardConstructs.GuardKind.NULL_CHECK),
                        "an operator in the index leaves the null check"),
                () -> assertTrue(changed(indexed, indexedCall).isEmpty(),
                        "the required call is the same null check"),
                () -> assertTrue(changed(called, calledCall).isEmpty(),
                        "an operator in the argument leaves the null check too"));
    }

    @Test
    @DisplayName("a field of the name of a deleted method does not stand for it")
    void fieldOfTheSameName() {
        var base = type("String value;\nvoid value() {\nObjects.requireNonNull(value);\n}");

        var reason = changed(base, type("String value;")).getFirst().reason();

        assertTrue(reason.contains("no longer has Store#value with its"), "the method itself is gone");
    }
}
