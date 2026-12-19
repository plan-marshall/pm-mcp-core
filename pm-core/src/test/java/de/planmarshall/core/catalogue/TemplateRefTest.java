/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The kit item reference {@code template_id@version} (Domain Extensions § Local MCP Server Templates): the parse of a
 * valid reference, the printed text it was parsed from, and each refusal shape naming the side that is wrong.
 */
@EnableGeneratorController
@DisplayName("Template reference")
class TemplateRefTest {

    @Test
    @DisplayName("a valid reference parses and prints back the text it was parsed from")
    void parsesAndPrintsBackTheText() {
        var templateId = Generators.letterStrings(1, 24).next().toLowerCase(Locale.ROOT);
        var version = Generators.letterStrings(1, 24).next();
        var text = templateId + "@" + version;

        var reference = TemplateRef.parse(text);

        assertAll("The parsed template reference",
                () -> assertEquals(templateId, reference.templateId(), "the reference keeps the template_id"),
                () -> assertEquals(version, reference.version(), "the reference keeps the version"),
                () -> assertEquals(text, reference.text(), "the reference prints back the parsed text"),
                () -> assertEquals(text, reference.toString(), "the reference string form is the parsed text"));
    }

    @Nested
    @DisplayName("The refused reference shapes")
    class RefusedShapes {

        @Test
        @DisplayName("a text without the @ is refused naming the missing at-sign")
        void missingAtSignIsRefused() {
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> TemplateRef.parse("sample-server1.0.0"), "the missing at-sign is refused");

            assertTrue(exception.getMessage().contains("missing '@'"), "the refusal names the missing at-sign");
        }

        @Test
        @DisplayName("a text with two @ is refused naming the extra at-sign")
        void twoAtSignsAreRefused() {
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> TemplateRef.parse("sample-server@1.0.0@extra"), "the two at-signs are refused");

            assertTrue(exception.getMessage().contains("more than one '@'"),
                    "the refusal names the multiple at-signs");
        }

        @Test
        @DisplayName("an empty template_id side is refused naming the template_id side")
        void emptyTemplateIdSideIsRefused() {
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> TemplateRef.parse("@1.0.0"), "the empty template_id side is refused");

            assertTrue(exception.getMessage().contains("empty template_id"),
                    "the refusal names the empty template_id side");
        }

        @Test
        @DisplayName("an empty version side is refused naming the version side")
        void emptyVersionSideIsRefused() {
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> TemplateRef.parse("sample-server@"), "the empty version side is refused");

            assertTrue(exception.getMessage().contains("empty version"),
                    "the refusal names the empty version side");
        }

        @Test
        @DisplayName("a template_id outside the key grammar is refused naming the member")
        void invalidTemplateIdIsRefused() {
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> TemplateRef.parse("BAD@1.0.0"), "the invalid template_id is refused");

            assertTrue(exception.getMessage().contains("template_id"),
                    "the refusal names the template_id member");
        }

        @Test
        @DisplayName("a version outside the member grammar is refused naming the member")
        void invalidVersionIsRefused() {
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> TemplateRef.parse("sample-server@bad version!"), "the invalid version is refused");

            assertTrue(exception.getMessage().contains("version"), "the refusal names the version member");
        }
    }
}
