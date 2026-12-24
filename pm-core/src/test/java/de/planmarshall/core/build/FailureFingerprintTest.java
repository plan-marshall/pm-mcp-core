/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The fingerprint a build diagnostic shares with the failure envelope of the same failure (Job Runtime § Evidence
 * Gathering; landing defect L3-3): the diagnostic's kind is the envelope's closed build kind, not the parser's category
 * name, and its message is bounded as the envelope's {@code message} is, so one failure has one fingerprint on both
 * sides.
 * <p>
 * The category-to-kind table and the 400-code-point bound are the contract: they are the closed kind set and the
 * {@code maxLength} of {@code failure-envelope.schema.json}, so the test states them as literals.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The failure fingerprint's envelope agreement")
class FailureFingerprintTest {

    /** {@code failure-envelope.schema.json} § {@code message}: {@code maxLength} 400, counted in code points. */
    private static final int ENVELOPE_MESSAGE_BOUND = 400;

    /** {@code failure-envelope.schema.json} § {@code kind}: the closed set of a {@code build} envelope. */
    private static final Set<String> CLOSED_BUILD_KINDS =
            Set.of("compile", "test", "quality_gate", "arch_gate", "unparsed");

    private static final Map<Category, String> ENVELOPE_KINDS = Map.ofEntries(
            Map.entry(Category.COMPILATION_ERROR, "compile"),
            Map.entry(Category.DEPENDENCY_ERROR, "compile"),
            Map.entry(Category.NPM_DEPENDENCY, "compile"),
            Map.entry(Category.NPM_ERROR, "compile"),
            Map.entry(Category.IMPORT_ERROR, "compile"),
            Map.entry(Category.TEST_FAILURE, "test"),
            Map.entry(Category.JAVADOC_WARNING, "quality_gate"),
            Map.entry(Category.DEPRECATION_WARNING, "quality_gate"),
            Map.entry(Category.UNCHECKED_WARNING, "quality_gate"),
            Map.entry(Category.OPENREWRITE_INFO, "quality_gate"),
            Map.entry(Category.LINT_ERROR, "quality_gate"),
            Map.entry(Category.TYPE_ERROR, "quality_gate"),
            Map.entry(Category.TEST_COLLECTION_ERROR, "quality_gate"),
            Map.entry(Category.UNRECOGNIZED, "unparsed"),
            Map.entry(Category.OTHER, "unparsed"));

    private static final String FILE = "src/main/java/com/example/Foo.java";

    private static final String MESSAGE = "cannot find symbol: class Bar";

    private static Diagnostic diagnostic(Category category) {
        return Diagnostic.builder().file(FILE).message(MESSAGE).category(category).severity(Severity.ERROR).build();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Category.class)
    @DisplayName("every category is fingerprinted as the envelope's build kind")
    void everyCategoryCarriesTheEnvelopeKind(Category category) {
        var kind = ENVELOPE_KINDS.get(category);

        assertAll("the kind of " + category,
                () -> assertNotNull(kind, "Every category maps to one build kind"),
                () -> assertTrue(CLOSED_BUILD_KINDS.contains(kind), "The kind is in the envelope's closed set"),
                () -> assertEquals(FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, kind, FILE, MESSAGE),
                        FailureFingerprint.of(diagnostic(category)), "The diagnostic carries the envelope's kind"));
    }

    @Test
    @DisplayName("a message above the envelope's bound yields one fingerprint on both sides")
    void aMessageAboveTheBoundAgrees() {
        var message = "x".repeat(ENVELOPE_MESSAGE_BOUND + 100);
        var above = FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "compile", FILE, message);
        var bounded = FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "compile", FILE,
                message.substring(0, ENVELOPE_MESSAGE_BOUND));
        var diagnostic = Diagnostic.builder().file(FILE).message(message)
                .category(Category.COMPILATION_ERROR).severity(Severity.ERROR).build();

        assertAll("the bounded message",
                () -> assertEquals(above, FailureFingerprint.of(diagnostic),
                        "The diagnostic fingerprint equals the envelope side"),
                () -> assertEquals(bounded, above, "A message above the bound is cut to the envelope's bound"));
    }

    @Test
    @DisplayName("the cut precedes the normalisation, so a cut run never leaves a space")
    void theCutPrecedesTheNormalisation() {
        var message = "x".repeat(ENVELOPE_MESSAGE_BOUND - 1) + "  y";
        var cutOnly = "x".repeat(ENVELOPE_MESSAGE_BOUND - 1);
        var diagnostic = Diagnostic.builder().file(FILE).message(message)
                .category(Category.COMPILATION_ERROR).severity(Severity.ERROR).build();

        assertEquals(FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "compile", FILE, cutOnly),
                FailureFingerprint.of(diagnostic), "The cut message normalises without a tail");
    }

    @Test
    @DisplayName("a supplementary character at the bound never splits the surrogate pair")
    void supplementaryCharacterAtTheBound() {
        var filler = Generators.letterStrings(1, 1).next();
        var prefix = filler.repeat(ENVELOPE_MESSAGE_BOUND - 1);
        var supplementary = Character.toChars(Generators.integers(0x10000, 0x10FFFF).next());
        var tail = Generators.letterStrings(2, 6).next();
        var atBound = prefix + new String(supplementary);
        var above = atBound + tail;
        var split = prefix + supplementary[0];

        assertAll("the code-point bound",
                () -> assertEquals(ENVELOPE_MESSAGE_BOUND, atBound.codePointCount(0, atBound.length()),
                        "the fixture's front is 400 code points"),
                () -> assertEquals(ENVELOPE_MESSAGE_BOUND + tail.codePointCount(0, tail.length()),
                        above.codePointCount(0, above.length()),
                        "the supplementary character is the 400th code point"),
                () -> assertEquals(fingerprint(atBound), fingerprint(above),
                        "the cut at the bound keeps the whole surrogate pair"),
                () -> assertNotEquals(fingerprint(split), fingerprint(above),
                        "a split pair would be a different fingerprint input"));
    }

    private static String fingerprint(String message) {
        return FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "compile", FILE, message);
    }

    @Test
    @DisplayName("an absent file is the empty line on both sides")
    void anAbsentFileAgrees() {
        var diagnostic = Diagnostic.builder().message(MESSAGE).category(Category.TEST_FAILURE)
                .severity(Severity.ERROR).build();

        assertEquals(FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, MESSAGE),
                FailureFingerprint.of(diagnostic), "An absent file is the empty line");
    }

    /**
     * The run time of a line the build tool prints itself (Job Runtime § Gate Honesty Verification, item 4). The
     * expected digests are computed here, over the framed text the rule states, and not through the class under test.
     */
    @Nested
    @DisplayName("the run time of a line the build tool prints")
    class RunTimeOfAToolLine {

        /** Recorded: the line of the failing test of {@code maven-failure-epilogue.log}, as the parser files it. */
        private static final String RECORDED_TEST_LINE = "probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!";

        private static String otherMavenTime() {
            return "0." + Generators.integers(100, 999).next();
        }

        /** The digest of a framed failure: class, kind, file and message, each on a line of its own. */
        private static String digestOf(String failureClass, String kind, String file, String message)
                throws NoSuchAlgorithmException {
            var framed = String.join("\n", failureClass, kind, file, message);
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(framed.getBytes(StandardCharsets.UTF_8)));
        }

        // Contract: a line of each closed form with its recorded or documented run time, the same line with another
        // run time, and the text the digest reads for both.
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                p.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE! | p.BTest.fails -- Time elapsed: 4.7 s  <<< FAILURE! \
                | p.BTest.fails -- Time elapsed: <<< FAILURE!
                fails(p.BTest)  Time elapsed: 0.05 sec  <<< ERROR! | fails(p.BTest)  Time elapsed: 12 sec  <<< ERROR! \
                | fails(p.BTest) Time elapsed: <<< ERROR!
                Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s <<< FAILURE! -- in p.BTest \
                | Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 2.5 s <<< FAILURE! -- in p.BTest \
                | Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: <<< FAILURE! -- in p.BTest
                BUILD FAILED in 15s | BUILD FAILED in 1m 3s | BUILD FAILED in
                BUILD FAILED in 504ms | BUILD FAILED in 2h 1m 3s | BUILD FAILED in
                """)
        @DisplayName("takes no part in the fingerprint of a build failure without a file")
        void runTimeIsNoPartOfTheFingerprint(String line, String otherRunTime, String read) throws Exception {
            var expected = digestOf(FailureFingerprint.BUILD_CLASS, "test", "", read);

            assertAll("the two runs of one line",
                    () -> assertEquals(expected, FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, line),
                            "the digest reads the line without run time"),
                    () -> assertEquals(expected,
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, otherRunTime),
                            "another run time gives the same fingerprint"));
        }

        @Test
        @DisplayName("takes no part in the fingerprint of the diagnostic the Maven parser files")
        void diagnosticOfASecondRunHasTheSameFingerprint() {
            var recorded = Diagnostic.builder().message(RECORDED_TEST_LINE).category(Category.TEST_FAILURE)
                    .severity(Severity.ERROR).build();
            var second = Diagnostic.builder().message(RECORDED_TEST_LINE.replace("0.012", otherMavenTime()))
                    .category(Category.TEST_FAILURE).severity(Severity.ERROR).build();

            assertAll("the diagnostic of a second run",
                    () -> assertNotEquals(recorded.message(), second.message(), "the two runs printed another time"),
                    () -> assertEquals(FailureFingerprint.of(recorded), FailureFingerprint.of(second),
                            "one failing test has one fingerprint"));
        }

        // Contract: every failure class of the envelope but build.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ci", "review", "analysis", "merge_conflict", "qgate"})
        @DisplayName("stays part of the fingerprint of every other failure class")
        void otherClassKeepsItsFingerprint(String failureClass) throws Exception {
            var kind = Generators.letterStrings(3, 12).next();
            var other = RECORDED_TEST_LINE.replace("0.012", otherMavenTime());

            assertAll("the fingerprint of class " + failureClass,
                    () -> assertEquals(
                            digestOf(failureClass, kind, "", "probe.b.BTest.fails -- Time elapsed: 0.012 s <<< FAILURE!"),
                            FailureFingerprint.of(failureClass, kind, null, RECORDED_TEST_LINE),
                            "the digest reads the whole normalised message"),
                    () -> assertNotEquals(FailureFingerprint.of(failureClass, kind, null, RECORDED_TEST_LINE),
                            FailureFingerprint.of(failureClass, kind, null, other),
                            "another run time is another fingerprint"),
                    () -> assertNotEquals(FailureFingerprint.of(failureClass, kind, null, "BUILD FAILED in 15s"),
                            FailureFingerprint.of(failureClass, kind, null, "BUILD FAILED in 16s"),
                            "the banner keeps its run time there"));
        }

        @Test
        @DisplayName("stays part of the fingerprint of a build failure that names a file")
        void locatedFailureKeepsItsRunTime() throws Exception {
            var other = RECORDED_TEST_LINE.replace("0.012", otherMavenTime());

            assertAll("the located failure",
                    () -> assertEquals(digestOf(FailureFingerprint.BUILD_CLASS, "test", FILE,
                                    "probe.b.BTest.fails -- Time elapsed: 0.012 s <<< FAILURE!"),
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", FILE, RECORDED_TEST_LINE),
                            "the digest reads the whole normalised message"),
                    () -> assertNotEquals(
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", FILE, RECORDED_TEST_LINE),
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", FILE, other),
                            "another run time is another fingerprint"));
        }

        @Test
        @DisplayName("is left out of a count line of a test class, whose counts stay part of the fingerprint")
        void countsOfATimedCountLineArePartOfTheFingerprint() {
            // Contract: the count line of a test class as surefire prints it.
            var line = "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 1 s -- in probe.b.BTest";
            var oneMoreTest = line.replace("Tests run: 5", "Tests run: 6");
            var otherRunTime = line.replace("1 s", otherMavenTime() + " s");

            assertAll("the count line of a test class",
                    () -> assertEquals(FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, line),
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, otherRunTime),
                            "another run time gives the same fingerprint"),
                    () -> assertNotEquals(FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, line),
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, oneMoreTest),
                            "another count is another fingerprint"));
        }

        // Contract: two lines that differ in one number that is no run time of a closed form.
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                BTest.fails:10 expected: <Time elapsed: 5 s> but was: <Time elapsed: 6 s> \
                | BTest.fails:10 expected: <Time elapsed: 5 s> but was: <Time elapsed: 7 s>
                BTest.waits:21 the job took 5 s | BTest.waits:21 the job took 6 s
                Tests run: 5, Failures: 1, Errors: 0, Skipped: 0 | Tests run: 6, Failures: 1, Errors: 0, Skipped: 0
                5 tests completed, 2 failed | 6 tests completed, 2 failed
                p.BTest.fails -- Time elapsed: 5 min <<< FAILURE! | p.BTest.fails -- Time elapsed: 6 min <<< FAILURE!
                BUILD FAILED in 15 seconds | BUILD FAILED in 16 seconds
                BTest.fails:10 expected: <1> but was: <2> | BTest.fails:10 expected: <1> but was: <3>
                """)
        @DisplayName("is the only figure left out: every other number is part of the fingerprint")
        void everyOtherNumberIsPartOfTheFingerprint(String line, String otherNumber) throws Exception {
            assertAll("the two lines",
                    () -> assertEquals(digestOf(FailureFingerprint.BUILD_CLASS, "test", "", line),
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, line),
                            "the digest reads the whole line"),
                    () -> assertNotEquals(FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, line),
                            FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "test", null, otherNumber),
                            "another number is another fingerprint"));
        }
    }
}
