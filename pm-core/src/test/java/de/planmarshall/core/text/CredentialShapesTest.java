/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.text;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.text.CredentialShapes.ProviderPrefix;

/**
 * The compiled credential pattern table. The prefixes, the PEM header and the documented examples are the contract.
 */
@EnableGeneratorController
@DisplayName("The credential pattern table")
class CredentialShapesTest {

    static Stream<ProviderPrefix> prefixes() {
        return CredentialShapes.PROVIDER_PREFIXES.stream();
    }

    static Stream<String> examples() {
        return CredentialShapes.DOCUMENTED_EXAMPLES.stream();
    }

    /** @return a generated text no pattern matches */
    private static String prose() {
        return Generators.letterStrings(3, 12).next();
    }

    @ParameterizedTest
    @MethodSource("prefixes")
    @DisplayName("a token of each provider is found inside a text and located, and a shorter value is none")
    void findsEachProvider(ProviderPrefix entry) {
        var before = prose() + " ";
        var token = entry.prefix() + "A".repeat(entry.length());
        var text = before + token + " " + prose();

        var tokens = CredentialShapes.tokens(text);
        var tooShort = before + token.substring(0, token.length() - 1);

        assertAll("The token of a provider",
                () -> assertEquals(Set.of(), CredentialShapes.find(tooShort), "one character less is no token"),
                () -> assertEquals(Set.of(entry.name()), CredentialShapes.find(text), "the pattern names the provider"),
                () -> assertEquals(1, tokens.size(), "the token is located once"),
                () -> assertEquals(before.length(), tokens.getFirst().start(), "the location starts at the token"),
                () -> assertEquals(token, tokens.getFirst().group(), "the location covers the token"),
                () -> assertEquals(Set.of(), CredentialShapes.find(text.replace(token, token.substring(1))),
                        "a value without its prefix is no token"));
    }

    @ParameterizedTest
    @MethodSource("examples")
    @DisplayName("a documented example is no credential, is located for masking, and counts once it goes on")
    void documentedExamples(String example) {
        var longer = example + "A".repeat(36);

        assertAll("The documented example",
                () -> assertEquals(Set.of(), CredentialShapes.find(example), "the example is no credential"),
                () -> assertEquals(1, CredentialShapes.tokens(example).size(), "the example is located for masking"),
                () -> assertEquals(1, CredentialShapes.find(longer).size(), "a longer token is a credential"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-----BEGIN PRIVATE KEY-----", "-----BEGIN RSA PRIVATE KEY-----",
            "-----BEGIN PGP PRIVATE KEY BLOCK-----"})
    @DisplayName("the header line of a PEM private key is found and located")
    void pemHeader(String header) {
        assertAll("The PEM header",
                () -> assertEquals(Set.of(CredentialShapes.PATTERN_PEM_PRIVATE_KEY), CredentialShapes.find(header),
                        "the header is a private key's"),
                () -> assertEquals(header, CredentialShapes.tokens(header).getFirst().group(),
                        "the location covers the header"));
    }

    @Test
    @DisplayName("matched control: a public key, an assignment and prose hold no credential")
    void harmlessText() {
        var text = "-----BEGIN PUBLIC KEY----- token=" + prose() + " ghp_" + prose();

        assertAll("The harmless text",
                () -> assertEquals(Set.of(), CredentialShapes.find(text), "the text holds no credential"),
                () -> assertTrue(CredentialShapes.tokens(text).isEmpty(), "the text has nothing to mask"));
    }
}
