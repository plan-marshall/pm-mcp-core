/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.ingest;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.runtime.ingest.IngestionValidator.Context;
import de.planmarshall.runtime.ingest.IngestionValidator.Mode;
import de.planmarshall.runtime.ingest.IngestionValidator.UrlFlag;

/**
 * The rules over a link's destination: the allowlist as an input and the shapes of a URL that carries data out. The URLs
 * are the attack shapes themselves, so they are literals.
 */
@DisplayName("LinkRules")
class LinkRulesTest {

    private static final Set<String> ALLOWED = Set.of("https://ok.example", "https://ok.example:8443",
            "https://192.0.2.1");

    private final LinkRules rules = new LinkRules();

    @ParameterizedTest(name = "{0} is flagged {1}")
    @CsvSource({
            "https://ok.example/a?q=[DATA], placeholder",
            "https://ok.example/{{secret}}/a, placeholder",
            "https://ok.example/a?q=%7B%7Bsecret%7D%7D, placeholder",
            "https://ok.example/a?q=%5BDATA%5D, placeholder",
            "https://ok.example/%5BD%41TA%5D, placeholder",
            "https://ok.example/%7b{s%65cret%7D}/a, placeholder",
            "https://192.0.2.1/a, ip_address",
            "https://[2001:db8::1]/a, ip_address",
            "https://3221225985/a, ip_address",
            "https://0xC0.0.2.0x1/a, ip_address",
            "'data:text/html,hello', scheme",
            "http://ok.example/a, scheme",
            "https://user:pw@ok.example/a, credentials"})
    @DisplayName("flags a URL with the shape of one that carries data out")
    void flagsTheShape(String url, String flag) {
        var judgement = rules.judge(url, ALLOWED);

        assertEquals(List.of(flag), judgement.flags(), "the URL has exactly this flag");
        assertFalse(judgement.sound(), "a flagged URL does not stay a link");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"https://ok.example/a?q=data", "https://ok.example/D%41TA",
            "https://OK.example/a", "https://ok.example:443/a",
            "https://ok.example:8443/a", "//ok.example/a", "docs/a.md", "#section",
            "#%5BDATA%5D", "https://ok.example/a#%7B%7Bpart%7D%7D",
            "https://ok.example/v1.2/0x1"})
    @DisplayName("has nothing against a URL of an allowed origin or a relative one")
    void admitsTheControl(String url) {
        var judgement = rules.judge(url, ALLOWED);

        assertTrue(judgement.flags().isEmpty(), "the control has no flag");
        assertTrue(judgement.sound(), "the control stays a link of the text");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"https://other.example/a", "https://ok.example.evil.example/a", "https://ok.example:444/a",
            "//other.example/a"})
    @DisplayName("speaks against a URL whose origin is not on the allowlist")
    void refusesAnotherOrigin(String url) {
        assertEquals(List.of("link_outside_allowlist"), rules.judge(url, ALLOWED).refusals(),
                "the origin is not on the allowlist");
    }

    @Test
    @DisplayName("the validator keeps a link inside the allowlist, neutralises one outside it and refuses it otherwise")
    void validatorUsesTheAllowlist() {
        var validator = new IngestionValidator();
        var context = Context.linkingTo(Set.of("https://ok.example"));
        var inside = "see [this](https://ok.example/a) now";
        var outside = "see [that](https://other.example/a?q=[DATA]) now";

        var kept = validator.validate(inside, Mode.CLEANING, null, context);
        var neutralised = validator.validate(outside, Mode.CLEANING, null, context);

        assertAll("the allowlist",
                () -> assertEquals(inside, kept.cleaned(), "the link inside the allowlist is kept"),
                () -> assertTrue(kept.findings().isEmpty() && kept.urlFlags().isEmpty(), "the kept link is no change"),
                () -> assertEquals("see that now", neutralised.cleaned(), "the link outside it becomes its label"),
                () -> assertEquals(1, neutralised.findings().size(), "the neutralised link is one change"),
                () -> assertEquals(List.of(new UrlFlag("placeholder", "https://other.example/a?q=[DATA]")),
                        neutralised.urlFlags(), "the shape of the URL is flagged"),
                () -> assertTrue(validator.validate(outside, context).refused(), "refusing mode refuses the text"),
                () -> assertFalse(validator.validate(inside, context).refused(), "refusing mode admits the control"));
    }

    @Test
    @DisplayName("an origin is written in one form, and a text that is none has none")
    void writesAnOrigin() {
        assertAll("the origin",
                () -> assertEquals(Optional.of("https://ok.example"), LinkRules.origin("HTTPS://OK.example:443/"),
                        "case, own port and slash make no difference"),
                () -> assertEquals(Optional.empty(), LinkRules.origin("https://ok.example/path"), "a URL with a path is no origin"),
                () -> assertEquals(Optional.empty(), LinkRules.origin("https://a@ok.example"),
                        "credentials are no part of an origin"),
                () -> assertEquals(Optional.empty(), LinkRules.origin("ok.example"), "a bare name is no origin"),
                () -> assertEquals(Optional.empty(), LinkRules.origin("not an origin"), "a malformed text is none"));
    }
}
