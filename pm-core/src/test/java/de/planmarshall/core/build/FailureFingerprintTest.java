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
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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
}
