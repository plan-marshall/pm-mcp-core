/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.BuildLogText;

/**
 * The redactor removes the value of an explicit credential-shaped assignment and keeps every other text
 * (Store Schemas § Activity Journal: every text and target is redacted; Job Runtime § Pipeline names `SecretRedactor`).
 */
@EnableGeneratorController
@DisplayName("Secret redactor")
class SecretRedactorTest {

    private static String redactValue(String value) {
        return SecretRedactor.redactText(value).orElseThrow();
    }

    @Test
    @DisplayName("an authorization header keeps its label and loses its value")
    void authorizationHeader() {
        assertEquals("Authorization: Bearer " + SecretRedactor.REDACTED,
                redactValue("Authorization: Bearer eyJhbGciOiJIUzI1NiJ9"),
                "the bearer value is replaced by the marker");
    }

    @Test
    @DisplayName("a bearer value is redacted whatever the header")
    void bearer() {
        assertEquals("sent Bearer " + SecretRedactor.REDACTED, redactValue("sent Bearer abcdefghijkl"),
                "a bare bearer value is redacted");
    }

    @Test
    @DisplayName("a credential-shaped assignment is redacted and keeps the label")
    void assignments() {
        assertAll(
                () -> assertEquals("api_key=" + SecretRedactor.REDACTED,
                        redactValue("api_key=abcd1234"),
                        "an api_key assignment loses its value"),
                () -> assertEquals("password: " + SecretRedactor.REDACTED,
                        redactValue("password: hunter22"),
                        "a password assignment loses its value"),
                () -> assertEquals("token=\"" + SecretRedactor.REDACTED + "\"",
                        redactValue("token=\"abcdefgh\""),
                        "a quoted token keeps its quotes around the marker"));
    }

    @Test
    @DisplayName("a credential in an environment-variable name is redacted")
    void environmentVariables() {
        assertAll(
                () -> assertEquals("DB_PASSWORD=" + SecretRedactor.REDACTED,
                        redactValue("DB_PASSWORD=hunter22"),
                        "an upper case password variable is redacted"),
                () -> assertEquals("export GITHUB_TOKEN=" + SecretRedactor.REDACTED,
                        redactValue("export GITHUB_TOKEN=abc12345"),
                        "an exported token variable is redacted"),
                () -> assertEquals("MY_API_KEY=" + SecretRedactor.REDACTED,
                        redactValue("MY_API_KEY=abcd1234"),
                        "a prefixed api key variable is redacted"),
                () -> assertEquals("AWS_SECRET_ACCESS_KEY=" + SecretRedactor.REDACTED,
                        redactValue("AWS_SECRET_ACCESS_KEY=abcd1234"),
                        "an aws secret variable is redacted"));
    }

    @Test
    @DisplayName("a quoted key and a camelCase label are redacted")
    void quotedAndCamelCase() {
        assertAll(
                () -> assertEquals("{\"password\": \"" + SecretRedactor.REDACTED + "\"}",
                        redactValue("{\"password\": \"hunter22\"}"),
                        "a quoted json password loses its value"),
                () -> assertEquals("authToken=" + SecretRedactor.REDACTED,
                        redactValue("authToken=abcd1234"),
                        "a camel case token label is redacted"),
                () -> assertEquals("clientSecret: " + SecretRedactor.REDACTED,
                        redactValue("clientSecret: abcd1234"),
                        "a camel case secret label is redacted"));
    }

    @Test
    @DisplayName("a backslash-escaped quoted assignment is masked (the escaped JSON shape)")
    void escapedJsonAssignment() {
        // a JSON object embedded as a JSON string: every quote is preceded by a backslash
        var redacted = redactValue("{\\\"password\\\":\\\"hunter2\\\"}");

        assertAll("escaped JSON assignment",
                () -> assertFalse(redacted.contains("hunter2"), "the escaped JSON value is masked"),
                () -> assertTrue(redacted.contains(SecretRedactor.REDACTED),
                        "the escaped JSON shape keeps the marker"),
                () -> assertEquals(redacted, redactValue(redacted),
                        "redacting the masked JSON shape changes nothing"));
    }

    @Test
    @DisplayName("an escaped JSON value holding spaces is masked to the end of its line")
    void escapedJsonValueWithSpaces() {
        var redacted = redactValue("{\\\"password\\\":\\\"my secret phrase\\\"}");

        assertAll("escaped JSON value with spaces",
                () -> assertFalse(redacted.contains("secret phrase"), "the multi-word escaped value is masked"),
                () -> assertTrue(redacted.contains(SecretRedactor.REDACTED),
                        "the multi-word escaped shape keeps the marker"));
    }

    @Test
    @DisplayName("a doubly escaped JSON credential is masked")
    void doublyEscapedJsonAssignment() {
        // the object embedded as a JSON string, and that string embedded again: every quote carries three backslashes
        var escapedQuote = "\\\\\\\"";
        var json = "{" + escapedQuote + "password" + escapedQuote + ":" + escapedQuote + "hunter2" + escapedQuote + "}";

        var redacted = redactValue(json);

        assertAll("doubly escaped JSON assignment",
                () -> assertFalse(redacted.contains("hunter2"), "the doubly escaped value is masked"),
                () -> assertTrue(redacted.contains(SecretRedactor.REDACTED), "the shape keeps the marker"));
    }

    @Test
    @DisplayName("a backslash-escaped key that is no credential stays readable")
    void escapedJsonNegativeControl() {
        var text = "{\\\"tokenizer\\\":\\\"wordpiece\\\"}";

        assertEquals(text, redactValue(text), "an escaped non-credential key stays readable");
    }

    @Test
    @DisplayName("ordinary build text that starts with pass is not a credential")
    void passIsNarrow() {
        assertAll(
                () -> assertEquals("passed: 7780", redactValue("passed: 7780"),
                        "plain passed text is left alone"),
                () -> assertEquals("passthrough=true", redactValue("passthrough=true"),
                        "plain passthrough text is left alone"),
                () -> assertEquals("passes=1000", redactValue("passes=1000"),
                        "a plain passes count is left alone"));
    }

    @Test
    @DisplayName("a provider token shape is redacted")
    void tokenShape() {
        assertEquals("the key is " + SecretRedactor.REDACTED,
                redactValue("the key is sk-proj-abcdefghijklmnop"),
                "a provider token shape is redacted");
    }

    @Test
    @DisplayName("an npm access token is redacted")
    void npmAccessToken() {
        // The documented shape: `npm_` plus 36 alphanumeric characters, the last six a Base62 CRC32
        // checksum (npm Registry API, "Delete npm access token"; GitHub changelog 2021-09-23).
        var token = "npm_" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8";

        assertEquals("the token is " + SecretRedactor.REDACTED, redactValue("the token is " + token),
                "the documented npm token shape is redacted");
    }

    @Test
    @DisplayName("user information in a URL keeps the scheme and the user")
    void urlUserInformation() {
        assertAll("URL user information",
                () -> assertEquals("request to https://deploy:" + SecretRedactor.REDACTED + "@registry.example/pkg failed",
                        redactValue("request to https://deploy:s3cr3t-value@registry.example/pkg failed"),
                        "a URL's password is masked and its scheme kept"),
                () -> assertEquals("https://user:" + SecretRedactor.REDACTED + "@host/x",
                        redactValue("https://user:p@ss@host/x"),
                        "a password containing @ is masked whole"));
    }

    @Test
    @DisplayName("the remaining URL user-information shapes are masked (specified example URLs)")
    void urlUserInformationShapes() {
        assertAll("URL user-information shapes",
                () -> assertEquals("https://deploy:" + SecretRedactor.REDACTED + "@registry.example/pkg",
                        redactValue("https://deploy:pa/ss@registry.example/pkg"),
                        "a password holding a raw slash is masked"),
                () -> assertEquals("https://deploy:" + SecretRedactor.REDACTED + "@registry.example/pkg",
                        redactValue("https://deploy:pa?s#s@registry.example/pkg"),
                        "a password holding ? and # is masked"),
                () -> assertEquals("https://me@corp.example:" + SecretRedactor.REDACTED + "@host/p",
                        redactValue("https://me@corp.example:s3cret@host/p"),
                        "a user holding a raw @ keeps user and host"),
                () -> assertEquals("https%3A%2F%2Fuser:" + SecretRedactor.REDACTED + "@host",
                        redactValue("https%3A%2F%2Fuser:secret@host"),
                        "a percent-encoded scheme separator is masked"),
                () -> assertEquals("https%3a%2f%2fuser:" + SecretRedactor.REDACTED + "@host",
                        redactValue("https%3a%2f%2fuser:secret@host"),
                        "a lower-case encoded separator is masked too"),
                () -> assertEquals("https://user:" + SecretRedactor.REDACTED + "@host",
                        redactValue("https://user:p%40ss%2Fw0rd@host"),
                        "a percent-encoded password stays masked"));
    }

    @Test
    @DisplayName("URL forms without user information stay readable (specified controls)")
    void urlUserInformationNegativeControls() {
        assertAll("URL user-information negative controls",
                () -> assertEquals("https://ghp_token@host/x", redactValue("https://ghp_token@host/x"),
                        "the single-user form stays readable"),
                () -> assertEquals("scheme://host:8080/path", redactValue("scheme://host:8080/path"),
                        "a host and port without @ stay readable"),
                () -> assertEquals("see src/main:java/A.java", redactValue("see src/main:java/A.java"),
                        "a path with a colon stays readable"),
                () -> assertEquals("the build: user said ok @ noon", redactValue("the build: user said ok @ noon"),
                        "a prose sentence stays readable"),
                () -> assertEquals("https://host?next=user:password@other/path",
                        redactValue("https://host?next=user:password@other/path"),
                        "ADR 006's query control stays readable"),
                () -> assertEquals("https://host/p?at=a:b@c", redactValue("https://host/p?at=a:b@c"),
                        "a query with a colon and @ stays readable"));
    }

    @Test
    @DisplayName("a host:port path followed by a raw @ is read as user information (the stated cost)")
    void urlUserInformationFalsePositiveCost() {
        assertEquals("https://host:" + SecretRedactor.REDACTED + "@mention",
                redactValue("https://host:8080/path@mention"),
                "the port and path before a later @ are masked");
    }

    @Test
    @DisplayName("a credentialed URL followed by an @scope segment masks its host (the stated cost, specified URL)")
    void urlUserInformationLaterAtFalsePositiveCost() {
        assertEquals("https://user:" + SecretRedactor.REDACTED + "@scope/pkg",
                redactValue("https://user:secret@registry.example/@scope/pkg"),
                "the secret runs to the last @ and masks the host");
    }

    @Test
    @DisplayName("a scheme-and-colon run without @ as long as a bounded line is redacted to itself")
    void urlUserInformationLongRunWithoutAt() {
        // x://y: repeated without any @ is the worst case of the shape: every scheme start is a candidate
        var run = "x://y:".repeat(BuildLogText.MAX_LINE_LENGTH / 6 + 1).substring(0, BuildLogText.MAX_LINE_LENGTH);

        var redacted = assertTimeoutPreemptively(REDACTION_BOUND, () -> redactValue(run),
                "a long run without any @ redacts within the bound");

        assertEquals(run, redacted, "a long run without any @ stays as it is");
    }

    @Test
    @DisplayName("a scheme-like run as long as a bounded line is redacted to itself")
    void urlUserInformationLongSchemeRun() {
        // a.a.a… is a run of scheme characters: every position could start a scheme, the cost case of the pattern
        var run = "a.".repeat(BuildLogText.MAX_LINE_LENGTH / 2 + 1).substring(0, BuildLogText.MAX_LINE_LENGTH);
        var withSeparator = run + "://";

        var redactedRun = assertTimeoutPreemptively(REDACTION_BOUND, () -> redactValue(run),
                "a long scheme-character run redacts within the bound");
        var redactedSeparator = assertTimeoutPreemptively(REDACTION_BOUND, () -> redactValue(withSeparator),
                "the scheme run with its separator redacts within the bound");

        assertAll("long scheme-like runs",
                () -> assertEquals(run, redactedRun, "a long scheme-character run stays as it is"),
                () -> assertEquals(withSeparator, redactedSeparator,
                        "the same run followed by :// stays as it is"));
    }

    @Test
    @DisplayName("an empty user in a URL is masked (the Azure DevOps and credential-helper form)")
    void urlUserInformationEmptyUser() {
        assertAll("URL with an empty user",
                () -> assertEquals("clone https://:" + SecretRedactor.REDACTED + "@host/repo",
                        redactValue("clone https://:token-value@host/repo"),
                        "an empty user does not leave the secret readable"),
                () -> assertEquals("https%3A%2F%2F:" + SecretRedactor.REDACTED + "@host",
                        redactValue("https%3A%2F%2F:token-value@host"),
                        "the percent-encoded separator accepts an empty user too"));
    }

    @Test
    @DisplayName("an unquoted assignment shorter than four characters stays readable (the deliberate minimum)")
    void shortUnquotedAssignmentStaysReadable() {
        assertEquals("token =x", redactValue("token =x"),
                "the four-character minimum is an accepted residue");
    }

    @Test
    @DisplayName("a quoted assignment whose first word is short is masked whole")
    void shortQuotedAssignment() {
        assertAll("short quoted assignments",
                () -> assertEquals("token=\"" + SecretRedactor.REDACTED + "\"",
                        redactValue("token=\"ab cd ef\""),
                        "a two-character first word no longer stops the mask"),
                () -> assertEquals("password=\"" + SecretRedactor.REDACTED + "\"",
                        redactValue("password=\"my pass phrase\""),
                        "a three-character first word no longer stops the mask"),
                () -> assertEquals("{\"token\": \"" + SecretRedactor.REDACTED + "\"}",
                        redactValue("{\"token\": \"a b\"}"),
                        "a one-character quoted JSON value is masked"));
    }

    @Test
    @DisplayName("a cross-line quoted value does not swallow the label after it")
    void crossLineQuotedValueDoesNotSwallowTheNextLabel() {
        // the close is refused when a word character follows it, so the unclosed rule stops at the first line end
        var redacted = redactValue("pass=\"abc\ntoken=\"s3cret\"");

        assertAll("cross-line quoted value",
                () -> assertFalse(redacted.contains("s3cret"), "the second credential is still masked"),
                () -> assertEquals("pass=\"" + SecretRedactor.REDACTED + "\ntoken=\""
                        + SecretRedactor.REDACTED + "\"", redacted, "each value is masked on its own line"),
                () -> assertEquals(redacted, redactValue(redacted), "redacting the masked value changes nothing"));
    }

    @Test
    @DisplayName("an escaped quote is no close, so the rest of the line is masked")
    void escapedQuoteIsNoCloseInAnAssignment() {
        var redacted = redactValue("password=\"abc\\\"def");

        assertEquals("password=\"" + SecretRedactor.REDACTED, redacted,
                "the escaped quote does not close the value");
    }

    @Test
    @DisplayName("a close followed by a word character is read as unclosed (the accepted cost)")
    void closeFollowedByAWordCharacterIsUnclosed() {
        var redacted = redactValue("password=\"my pass\"x");

        assertEquals("password=\"" + SecretRedactor.REDACTED, redacted,
                "the refused close masks the rest of the line");
    }

    @Test
    @DisplayName("an enclosing quoted assignment keeps its closing quote after an inner label is masked")
    void enclosingQuotedAssignmentSurvivesAnInnerLabel() {
        var redacted = redactValue("password=\"my secret token='abc\"");

        assertAll("nested quoted assignment",
                () -> assertFalse(redacted.contains("my secret"), "the outer value is masked whole"),
                () -> assertEquals("password=\"" + SecretRedactor.REDACTED + "\"", redacted,
                        "the outer value keeps both quotes"));
    }

    @Test
    @DisplayName("a credentialed URL is masked before an inner assignment can remove its @")
    void urlIsMaskedBeforeAnInnerAssignment() {
        var redacted = redactValue("https://user:token='abc@host/repo");

        assertAll("URL before assignment passes",
                () -> assertEquals("https://user:" + SecretRedactor.REDACTED + "@host/repo", redacted,
                        "the URL keeps its host and masks the password"),
                () -> assertFalse(redacted.contains("token='abc"), "the URL password is gone"));
    }

    @Test
    @DisplayName("a punctuation-leading value is not swallowed by a quoted assignment")
    void quotedAssignmentDoesNotSwallowAPunctuationLeadingValue() {
        var redacted = redactValue("pass=\"abc token=\"!s3cret-value\"");

        assertFalse(redacted.contains("s3cret-value"), "a refused close masks the rest of the line");
    }

    @Test
    @DisplayName("a no-break space after a credential flag does not hide the value")
    void credentialFlagWithNonAsciiSpace() {
        assertAll("Unicode whitespace after a credential flag",
                () -> assertEquals("--token\u00A0" + SecretRedactor.REDACTED,
                        redactValue("--token\u00A0abcd1234"), "an unquoted value is masked"),
                () -> assertEquals("--token\u00A0\"" + SecretRedactor.REDACTED + "\"",
                        redactValue("--token\u00A0\"abcd1234\""), "a quoted value is masked"));
    }

    @Test
    @DisplayName("a quoted assignment does not swallow a later label on its own line")
    void quotedAssignmentDoesNotSwallowALaterLabelOnItsLine() {
        var redacted = redactValue("pass=\"abc token=\"s3cret\"");

        assertAll("same-line refused close",
                () -> assertFalse(redacted.contains("s3cret"), "the later value is masked with the rest of the line"),
                () -> assertFalse(redacted.contains("abc"), "the first value is masked too"),
                () -> assertEquals(redacted, redactValue(redacted), "redacting the masked value changes nothing"));
    }

    @ParameterizedTest(name = "{0} line ends")
    @ValueSource(ints = {1, 2, 3, 12})
    @DisplayName("a quoted credential over several line ends is masked in every line, assignment and flag alike")
    void quotedCredentialOverSeveralLines(int lineEnds) {
        // longer than every letter run of the expected text, so a contains check cannot hit a label or the mask
        var line = Generators.letterStrings(12, 20).next();
        var value = String.join("\n", Collections.nCopies(lineEnds + 1, line));
        var masked = SecretRedactor.REDACTED + "\n".repeat(lineEnds);

        assertAll("a quoted credential over several lines",
                () -> assertEquals("password=\"" + masked + "\" done",
                        redactValue("password=\"" + value + "\" done"), "every line of the assignment is masked"),
                () -> assertEquals("client_secret: '" + masked + "'.",
                        redactValue("client_secret: '" + value + "'."),
                        "a full stop after the quote masks the rest of its line"),
                () -> assertEquals("--password \"" + masked + "\" done",
                        redactValue("--password \"" + value + "\" done"), "every line of the flag value is masked"));
    }

    @Test
    @DisplayName("an unclosed quote stops at its line when the next quote is no close of it (the accepted residue)")
    void unclosedQuoteBeforeAnotherQuote() {
        var prose = redactValue("password=\"first line\nsecond line said \"hello\"");
        var flag = redactValue("pass=\"abc\n--token \"s3cret value\" x");

        assertAll("a quote that closes nothing",
                () -> assertEquals("password=\"" + SecretRedactor.REDACTED + "\nsecond line said \"hello\"", prose,
                        "an opening quote of prose is no close"),
                () -> assertEquals("pass=\"" + SecretRedactor.REDACTED + "\n--token \"" + SecretRedactor.REDACTED
                        + "\" x", flag, "the quote of a later flag is no close"),
                () -> assertEquals("pass=\"" + SecretRedactor.REDACTED + "\ntoken=\"" + SecretRedactor.REDACTED + "\"",
                        redactValue("pass=\"abc\ntoken=\"!s3cret\""), "the quote of a later label is no close"),
                () -> assertEquals(prose, redactValue(prose), "redacting the masked value changes nothing"));
    }

    @ParameterizedTest(name = "{0} blanks before the separator")
    @ValueSource(ints = {0, 1, 130, 4000})
    @DisplayName("the quote of a later label closes nothing, however far its separator stands (specified shapes)")
    void laterLabelWithAWideSeparator(int blanks) {
        var secret = "!" + Generators.letterStrings(12, 20).next();
        var token = "token" + " ".repeat(blanks) + "= ";

        assertEquals("--password \"" + SecretRedactor.REDACTED + "\n" + token + "\"" + SecretRedactor.REDACTED + "\" done",
                redactValue("--password \"abc\n" + token + "\"" + secret + "\" done"), "both credentials are masked");
    }

    @ParameterizedTest(name = "text {index}")
    @ValueSource(strings = {"-----BEGIN a b c d e f g h i j k l m n o p q r s t u v w x y z a b c "
            + "d e f g h i PRIVATE KEY----- x\ny -----END PRIVATE KEY----- tail end ", "-----BEGIN of a list - and more words ",
            "--password \"abc\ntoken   = \"!hunter2secret\" done now ", "Authorization: Bearer abcdefghij and more ",
            "token = \"a b\" secret: 'it''s\nlong' end ",
            "password=\"a https://u:p\"w@h \nb c\" d ", "password=\"a authorization: https://u:p\"w@h \nb c\" d ",
            "password=\"-----BEGIN PRIVATE KEY-----\nab\"c\n-----END PRIVATE KEY----- \nb c\" d ",
            "password=\"my words token='it''s\"x' more\" z ", "password=\"my words token='x\"y' more\" z ",
            "password=\"**'Bearer token='Bearer **\"a' more ", "password=--token \n: abcdef and more ",
            "Authorization: --password \n = abcdef and more "})
    @DisplayName("what a growing text answered stays the start of every later answer (specified shapes)")
    void growingTextIsStable(String text) {
        assertEquals(redactValue(text), lastStableAnswer(text), "the last answer is the whole masked text");
    }

    /**
     * The two fixed texts of PLAN-CL-126 deliverable 1: the text of seed {@code 1911197469004562200} and the smallest
     * one with the same cause, a flag that is open in the text and closed once the key block is filled.
     */
    @ParameterizedTest(name = "text {index}")
    @ValueSource(strings = {
            "--password \"a token='-----BEGIN PRIVATE KEY----------BEGIN '\r\n\r\n-----END PRIVATE KEY-----\"Authorization: a', ",
            "--otp \"otp='-----BEGIN PRIVATE KEY-----'\n\n-----END PRIVATE KEY-----\"x ' "})
    @DisplayName("the growing answers of the fixed texts never take back what they showed (specified texts)")
    void fixedGrowingTextsGoOn(String text) {
        assertEquals(redactValue(text), lastStableAnswer(text), "the last answer is the whole masked text");
    }

    @Test
    @DisplayName("a growing text announces no character of a value the whole text masks (specified text)")
    void growingTextNeverShowsTheValueTheWholeTextMasks() {
        var secret = "hunter2secret";
        var text = "--otp \"otp='-----BEGIN PRIVATE KEY-----'\n\n-----END PRIVATE KEY-----\"x " + secret + " ' ";

        for (var end = 1; end <= text.length(); end++) {
            var position = end;
            var answered = SecretRedactor.redactGrowing(text.substring(0, position));
            assertFalse(answered.contains(secret), () -> "the value is announced at " + position + ": " + answered);
        }
        assertFalse(redactValue(text).contains(secret), "the whole text masks the value");
    }

    @ParameterizedTest(name = "a text that starts with {0}")
    @ValueSource(strings = {"password=\"", "password=\"a token='", "--password \"a token='", "token='a --password \"",
            "Authorization: Token token=\""})
    @DisplayName("a text put together from parts of credentials in any order grows stably (the parts: specified shapes)")
    void growingTextOfAnyPartsIsStable(String start) {
        var parts = Generators.fixedValues("\"", "\"", "'", "\\\"", "a", "a", " ", " ", "\n", "\r\n", "https://u:p",
                "@h ", ",", "**", "`", "token=", "--password ", "-----BEGIN ", "PRIVATE KEY-----",
                "-----END PRIVATE KEY-----", "Authorization: ", "Bearer ", "abcdefgh",
                "password: ", "--token ");

        for (var run = 0; run < 20_000; run++) {
            var text = IntStream.range(0, 12).mapToObj(_ -> parts.next()).collect(Collectors.joining("", start, " "));

            assertTrue(redactValue(text).startsWith(lastStableAnswer(text)), "the whole text goes on from the answers");
        }
    }

    /** The answer for the whole text, after a check that each answer on the way there goes on from the one before. */
    private static String lastStableAnswer(String text) {
        var answered = "";
        for (var end = 1; end <= text.length(); end++) {
            var next = SecretRedactor.redactGrowing(text.substring(0, end));
            var before = answered;
            assertAll("the text " + text.substring(0, end),
                    () -> assertTrue(next.startsWith(before), "a later answer goes on from the one before"));
            answered = next;
        }
        return answered;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"password=\"my words token='it''s\"x' more\" z", "password=\"my words token='x\"y' more\" z",
            "password=\"my words secret: 'x\"y' token='x\"y' more\" z", "password=\"my words password='x\"y' more\" z"})
    @DisplayName("a value that holds a credential with its own quote in it is masked whole (specified shapes)")
    void valueAroundACredentialThatHoldsItsQuote(String text) {
        assertEquals("password=\"" + SecretRedactor.REDACTED, redactValue(text), "no word of the outer value is readable");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Authorization: Token token=\"hunter2secret\"", "authorization: Bearer password=\"my hunter2secret\" z",
            "'Authorization': 'Token token=\"hunter2secret\"'", "Authorization: Token x-token='hunter2secret', nonce",
            "bearer password=\"my hunter2secret\" z", "token=\"abc password=\" my hunter2secret\" z",
            "password=\"abc token=\" my hunter2secret\" z", "token='abc --password ' my hunter2secret' z",
            "--password \"abc --token \" my hunter2secret\" z", "--token \"abc password=\" my hunter2secret\" z",
            "--password password: hunter2secret", "--token --password hunter2secret",
            "Authorization: --password hunter2secret", "Authorization: Token token: hunter2secret",
            "Authorization: Token token = \"my hunter2secret\"", "bearer password = hunter2secret",
            "secret: token: hunter2secret", "secret: x-token= hunter2secret", "password = --token \"my hunter2secret\"",
            "password: `--password hunter2secret`", "{\"Authorization\":\"Token token=\\\"hunter2secret\\\"\"}",
            "Authorization: \"password: hunter2secret", "api key = auth= hunter2secret", "secret: {token: hunter2secret}"})
    @DisplayName("a label, a flag or a quote that belongs to the next credential is not taken by the one before (forms)")
    void nextCredentialKeepsWhatNamesIt(String text) {
        assertFalse(redactValue(text).contains("hunter2secret"), "the credential is not readable");
        assertTrue(redactValue(text + " ").startsWith(lastStableAnswer(text + " ")), "a growing text does not show it");
    }

    @ParameterizedTest(name = "{0} becomes {1}")
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "Bearer hun/token= |Bearer # ", "password=a/token= |password=# ", "password=a/token = |password=# = ",
            "Authorization: Bearer a/token= |Authorization: Bearer # ",
            "Bearer hun/token= hunter2secret|Bearer #token= #", "password=a/token=\"x y\" z|password=#token=\"#\" z",
            "Authorization: Token x-token='x y', z|Authorization: Token #token='#', z",
            "password=hun --token x|password=hun --token #", "password=--token |password=# ", "--password --token |--password # ",
            "Bearer --password |Bearer # ", "Authorization: Bearer --token |Authorization: Bearer # ",
            "password=--token ~x|password=# ~x", "password=token= ;|password=# ;", "password=a/token= ,|password=# ,",
            "Bearer password= ;|Bearer # ;", "password=token= abc|password=# abc", "password=token => f()|password=# => f()",
            "password=token=> f()|password=# f()", "password=token= secret= ;|password=token= # ;"})
    @DisplayName("a name splits a value only before a value of its own, and its start is masked (# is the mask, ~ a line end)")
    void valueBeforeAName(String form, String masked) {
        var text = form.replace('~', '\n');

        assertEquals(masked.replace("#", SecretRedactor.REDACTED).replace('~', '\n'), redactValue(text),
                "the start of the value is masked");
        assertTrue(redactValue(text + " ").startsWith(lastStableAnswer(text + " ")), "a growing text agrees with it");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Authorization: Bearer ", "bearer ", "secret: ", "--token "})
    @DisplayName("a value as long as a whole reply is masked in one pass (bound of the reply: contract)")
    void valueAsLongAsAReply(String name) {
        var value = Generators.letterStrings(32, 33).next().repeat(2048);

        var masked = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> redactValue(name + value),
                "the cost of a long value stays bounded");

        assertEquals(name + SecretRedactor.REDACTED, masked, "the whole value is masked");
    }

    @Test
    @DisplayName("an authorization header is masked as before where no label follows its scheme (the matched control)")
    void headerWithoutALabel() {
        var value = Generators.letterStrings(12, 20).next();

        assertAll("a header with a bare credential",
                () -> assertEquals("\"Authorization\": \"Basic " + SecretRedactor.REDACTED + "\"}",
                        redactValue("\"Authorization\": \"Basic " + value + "=\"}"), "the padding is masked with it"),
                () -> assertEquals("Authorization: Bearer " + SecretRedactor.REDACTED + " z",
                        redactValue("Authorization: Bearer " + value + " z"), "the text behind it is kept"));
    }

    @Test
    @DisplayName("credentials behind each other on a line are masked one by one (the matched control, specified shapes)")
    void credentialsBehindEachOther() {
        assertEquals("token='" + SecretRedactor.REDACTED + "' and password=\"" + SecretRedactor.REDACTED + "\", done",
                redactValue("token='x y' and password=\"a token='b' c\", done"), "the text between them is kept");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"\"\"\"", "'''"})
    @DisplayName("a value between tripled quotes is masked in every line (specified quotes)")
    void tripledQuotes(String quote) {
        var line = Generators.letterStrings(12, 20).next();
        var one = quote.substring(0, 1);

        assertAll("a value between tripled quotes",
                () -> assertEquals("password = " + one + SecretRedactor.REDACTED + "\n\n\n" + one + " done",
                        redactValue("password = " + quote + "\n" + line + "\n" + line + "\n" + quote + " done"),
                        "every line of the value is masked"),
                () -> assertEquals("password = " + one + SecretRedactor.REDACTED + one + " done",
                        redactValue("password = " + quote + line + " " + one + line + quote + " done"),
                        "a single quote inside the value is no close"),
                () -> assertEquals("--password " + one + SecretRedactor.REDACTED + "\n" + one + " done",
                        redactValue("--password " + quote + line + "\n" + line + quote + " done"),
                        "the value of a flag is masked likewise"));
    }

    @Test
    @DisplayName("a doubled quote is no close of a value, and an empty value ends at once (the matched control)")
    void doubledQuotes() {
        var line = Generators.letterStrings(12, 20).next();

        assertAll("a value with a doubled quote",
                () -> assertEquals("password='" + SecretRedactor.REDACTED + "\n' done",
                        redactValue("password='it''s\n" + line + "' done"), "the lines behind it are masked"),
                () -> assertEquals("password=\"" + SecretRedactor.REDACTED + "\"\n" + line,
                        redactValue("password=\"\"\n" + line),
                        "the text behind an empty value is kept"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"token=\" ", "-----BEGIN", "-----BEGIN ", "-----BEGIN authorization: bearer ",
            "authorization: bearer token=\" "})
    @DisplayName("a growing text of many open credentials is read in one pass (bound of the reply: contract)")
    void growingTextOfOpeners(String opener) {
        var openers = opener.repeat(64 * 1024 / opener.length()) + " ";

        var certain = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> SecretRedactor.redactGrowing("said " + openers), "the cost of the openers stays bounded");

        assertTrue("said authorization: ".startsWith(certain), "the text ends before the first open credential");
        assertTrue(certain.startsWith("said "), "the text before the credentials is kept");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"sk-apiKey-----BEGIN\" ab ", "https://u:\"\"\"token='''apiKey@h "})
    @DisplayName("a growing text ends before the word an open credential is glued to (specified shapes)")
    void growingTextEndsBeforeTheWord(String glued) {
        for (var end = 1; end <= glued.length(); end++) {
            assertFalse(SecretRedactor.redactGrowing(glued.substring(0, end)).contains("apiKey"),
                    "no part of the glued secret is answered");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"password=\"ab\"*hunter2secret\" next", "pass=\"abc token=\"`hunter2secret\" x",
            "secret: \"\"*hunter2secret", "password: _\"hunter2\nhunter2secret line\"_ ok",
            "--token \"\"hunter2secret\"\" next", "\"mvn --token \"\"hunter2secret\"\"\",x",
            "API key: --token hunter2secret", "dbAccessToken = --password 'hunter2secret x'"})
    @DisplayName("what follows a quote, a mark or a flag uncovers no credential (specified forms)")
    void nothingBehindTheValueIsUncovered(String text) {
        assertFalse(redactValue(text).contains("hunter2secret"), "the credential is not readable");
    }

    @Test
    @DisplayName("a quoted value in emphasis ends at its quote (the matched control, specified marks)")
    void quotedValueInEmphasis() {
        for (var mark : new String[]{"*", "**", "_", "__", "`"}) {
            assertEquals("password: " + mark + "\"" + SecretRedactor.REDACTED + "\"" + mark + " ok next",
                    redactValue("password: " + mark + "\"x y\"" + mark + " ok next"), "the text behind the mark is kept");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"sent Bearer \"%s\" ok", "sent Bearer '%s' ok", "sent Bearer `%s` ok", "sent Bearer **%s** ok",
            "sent Bearer **`%s`** ok", "sent bearer \\\"%s\\\" ok", "Authorization: Bearer \"%s\" ok",
            "Authorization: Basic '%s' ok", "Authorization: Bearer `%s` ok", "Authorization: **Bearer** **%s** ok",
            "Authorization: Token `\"%s\"` ok", "\"Authorization\": \"Bearer '%s'\" ok"})
    @DisplayName("a credential in quotes, back quotes or marks behind a scheme is masked (specified forms)")
    void credentialBehindASchemeInQuotesOrMarks(String form) {
        var value = Generators.letterStrings(12, 20).next();
        var head = form.substring(0, form.indexOf("%s"));

        var masked = redactValue(form.formatted(value));

        assertAll("a credential behind " + head,
                () -> assertFalse(masked.contains(value), "the credential is not readable"),
                () -> assertTrue(masked.startsWith(head + SecretRedactor.REDACTED), "the scheme and its marks are kept"),
                () -> assertTrue(masked.endsWith(" ok"), "the text behind the credential is kept"),
                () -> assertEquals(masked, redactValue(masked), "redacting the masked text changes nothing"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"\"Bearer \" + token", "'Bearer ' + token.trim()", "the bearer \"token\" is sent",
            "the `bearer` scheme of a header", "a bearer `of` news", "Bearer \"$TOKEN\" is a variable",
            "headers.put(\"Authorization\", \"Bearer \" + token)"})
    @DisplayName("a scheme word before a quote that opens no credential stays readable (the matched control, prose)")
    void schemeWordBeforeAQuoteOfProse(String text) {
        assertEquals(text, redactValue(text), "the text is kept as it is written");
    }

    @ParameterizedTest(name = "{0} becomes {1}")
    @CsvSource(delimiter = '|', value = {
            "\"Bearer \"+accessToken|\"Bearer \"#",
            "\"Bearer \" + accessToken|\"Bearer \" + accessToken",
            "\"Bearer \"+tok|\"Bearer \"+tok"})
    @DisplayName("an expression right behind the literal \"Bearer \" is masked: the cost of the opener (ADR 009)")
    void expressionBehindTheBearerLiteral(String form, String masked) {
        assertEquals(masked.replace("#", SecretRedactor.REDACTED), redactValue(form),
                "the cost is as the ADR names it");
    }

    @ParameterizedTest(name = "{0} becomes {1}")
    @CsvSource(delimiter = '|', value = {
            "Authorization: Token token=\"hunter2secret\"|Authorization: # token=\"#\"",
            "Authorization: Token key=\"x\"|Authorization: Token #\"x\"",
            "Authorization: Digest abcdefgh|Authorization: # abcdefgh",
            "Authorization: Bearer abcdefgh, next|Authorization: Bearer #, next",
            "password=abcdefgh;next|password=#;next",
            "password=abcd\"efgh|password=#\"efgh"})
    @DisplayName("the forms ADR 009 names keep their words, and an unquoted value ends at , ; or a quote (# is the mask)")
    void controlWordsStayReadable(String form, String masked) {
        assertEquals(masked.replace("#", SecretRedactor.REDACTED), redactValue(form), "the named words are kept");
    }

    @ParameterizedTest(name = "text {index}")
    @ValueSource(strings = {"password=\"one two\nthree\nfour\nfive\" then more\nnext line",
            "--password 'one\ntwo\nthree\nfour' then more\nnext line",
            "password = \"\"\"\nhunter2 x\nsecond \"line\n\"\"\" then more\nand more",
            "client_secret: \"one\r\ntwo\r\nthree\" then\r\nnext line", "--token \"one\rtwo\" then\rnext line",
            "before\n-----BEGIN RSA PRIVATE KEY-----\nabc\ndef\n-----END RSA PRIVATE KEY-----\nafter\nlast",
            "secret: -----BEGIN PGP PRIVATE KEY BLOCK-----\r\n\r\nabc\r\n-----END PGP PRIVATE KEY BLOCK-----\r\nafter",
            "PRIVATE_KEY=\"-----BEGIN PRIVATE KEY-----\nabc\n-----END PRIVATE KEY-----\"\nafter",
            "-----BEGIN a\nb PRIVATE KEY-----\nabc\n-----END a\nb PRIVATE KEY-----\nafter",
            "pass=\"abc\ntoken=\"s3cret value\" then more\nand more",
            "{\\\"password\\\":\\\"hunter2\\\"}\nnext line\nlast"})
    @DisplayName("a masked value keeps the line ends it spans, so the lines of a text keep their number (specified shapes)")
    void maskedValueKeepsItsLineEnds(String text) {
        var masked = redactValue(text);

        assertAll("the lines of a masked text",
                () -> assertEquals(lineEnds(text), lineEnds(masked), "every line end is kept in its order"),
                () -> assertEquals(lineCount(text), lineCount(masked), "the number of lines is the same"),
                () -> assertEquals(text.lines().toList().getLast(), masked.lines().toList().getLast(),
                        "the last line is read as it was written"),
                () -> assertEquals(masked, redactValue(masked), "redacting the masked text changes nothing"));
    }

    @Test
    @DisplayName("a text put together from parts of credentials and line ends keeps every line end (specified parts)")
    void textOfAnyPartsKeepsItsLineEnds() {
        var parts = Generators.fixedValues("\"", "'", "\"\"\"", "\\\"", "a", " ", "\n", "\n", "\r\n", "\r",
                "https://u:p", "@h ", ",", "**", "`", "token=", "--password ", "-----BEGIN ", "PRIVATE KEY-----",
                "-----END PRIVATE KEY-----", "Authorization: ", "Bearer ", "abcdefgh", "password: ", "--token ");

        for (var run = 0; run < 20_000; run++) {
            var text = IntStream.range(0, 14).mapToObj(_ -> parts.next()).collect(Collectors.joining());

            assertEquals(lineEnds(text), lineEnds(redactValue(text)), "every line end is kept in its order");
        }
    }

    @Test
    @DisplayName("a text put together from such parts has as many lines behind the mask (specified parts)")
    void textOfAnyPartsKeepsTheNumberOfItsLines() {
        var parts = Generators.fixedValues("\"", "'", "\"\"\"", "\\\"", "a", " ", "\n", "\n", "\r\n", "\r", "\r",
                "https://u:p", "@h ", ",", "**", "`", "token=", "--password ", "-----BEGIN ", "PRIVATE KEY-----",
                "-----END PRIVATE KEY-----", "Authorization: ", "Bearer ", "abcdefgh", "password: ", "--token ");

        for (var run = 0; run < 20_000; run++) {
            var text = IntStream.range(0, 14).mapToObj(_ -> parts.next()).collect(Collectors.joining());
            var masked = redactValue(text);

            assertEquals(lineCount(text), lineCount(masked), "the masked text has as many lines");
            assertEquals(lineCount(text), lineCount(SecretRedactor.redactTextParts(List.of(text), false).getFirst()),
                    "the parts of the text keep its lines");
            assertEquals(lineCount(text), lineCount(SecretRedactor.redactKeyBlockTail(text)),
                    "the tail of a key block keeps its lines");
        }
    }

    @Test
    @DisplayName("a bare carriage return in a key block and a line feed behind it stay two line ends (PEM: contract)")
    void aCarriageReturnInAKeyBlockStaysApartFromTheLineFeedBehindIt() {
        var body = Generators.letterStrings(12, 20).next();
        var after = Generators.letterStrings(21, 30).next();
        var text = "-----BEGIN PRIVATE KEY-----\r" + body + "\r-----END PRIVATE KEY-----\n" + after;

        var masked = redactValue(text);

        assertAll(
                () -> assertFalse(masked.contains(body), "the body of the key block is masked"),
                () -> assertTrue(masked.endsWith("\n" + after), "the text behind the block is readable"),
                () -> assertEquals(lineCount(text), lineCount(masked), "the masked text has as many lines"));
    }

    @Test
    @DisplayName("the tail of a key block a window starts in keeps its line ends (the PEM markers: contract)")
    void keyBlockTailKeepsItsLineEnds() {
        var body = Generators.letterStrings(12, 20).next();
        var after = Generators.letterStrings(12, 20).next();
        var window = body + "\n" + body + "\r\n-----END PRIVATE KEY-----\n" + after;

        assertEquals(SecretRedactor.REDACTED + "\n\r\n\n" + after, SecretRedactor.redactKeyBlockTail(window),
                "the masked lines keep their line ends");
    }

    @Test
    @DisplayName("a masked value between a carriage return and a line feed joins them to no single line end")
    void maskedValueKeepsACarriageReturnApartFromALineFeed() {
        var part = Generators.letterStrings(12, 20).next();
        var text = "password=\"" + part + "\r" + part + "\n" + part + "\" done";

        var masked = redactValue(text);

        assertAll(
                () -> assertFalse(masked.contains(part), "every line of the value is masked"),
                () -> assertEquals(lineCount(text), lineCount(masked), "the masked text has as many lines"));
    }

    @Test
    @DisplayName("the texts of one key block are masked one by one up to its end (the PEM markers: contract)")
    void keyBlockContinuedOverSeveralTexts() {
        var body = Generators.letterStrings(12, 20).next();
        var after = Generators.letterStrings(21, 30).next();
        var opening = "-----BEGIN PRIVATE KEY-----\n" + body;
        var closing = body + "\n-----END PRIVATE KEY-----\n" + after;

        assertAll(
                () -> assertTrue(SecretRedactor.leavesKeyBlockOpen(opening, false), "a begin without an end opens"),
                () -> assertTrue(SecretRedactor.leavesKeyBlockOpen(body, true), "a text without a marker keeps"),
                () -> assertFalse(SecretRedactor.leavesKeyBlockOpen(body, false), "a text without a marker opens none"),
                () -> assertFalse(SecretRedactor.leavesKeyBlockOpen(closing, true), "the end marker closes"),
                () -> assertTrue(SecretRedactor.leavesKeyBlockOpen(closing + opening, true),
                        "a begin behind the end opens again"),
                () -> assertEquals(SecretRedactor.REDACTED + "\n",
                        SecretRedactor.redactTextParts(List.of(body + "\n"), true).getFirst(),
                        "a text without the end is masked whole behind an open block"),
                () -> assertEquals(SecretRedactor.REDACTED + "\n\n" + after,
                        SecretRedactor.redactTextParts(List.of(closing), true).getFirst(),
                        "the text behind the end marker stays"));
    }

    @Test
    @DisplayName("the key-block spans of several parts are read from their joined text (the PEM markers: contract)")
    void keyBlockPartsFindMarkersAcrossParts() {
        var body = Generators.letterStrings(12, 20).next();
        var after = Generators.letterStrings(21, 30).next();
        var split = SecretRedactor.redactTextParts(List.of("before -----BEGIN PRIVATE ",
                "KEY----- " + body + " -----END PRIVATE KEY----- " + after, ""), false);
        var continued = SecretRedactor.redactTextParts(List.of(body,
                "\n-----END PRIVATE KEY-----\n" + after), true);
        var openUnclosed = SecretRedactor.redactTextParts(List.of(body), true);
        var unclosed = SecretRedactor.redactTextParts(List.of("-----BEGIN PRIVATE KEY----- " + body), false);
        var twoInOne = SecretRedactor.redactTextParts(List.of(
                "a -----BEGIN PRIVATE KEY-----x-----END PRIVATE KEY----- b "
                        + "-----BEGIN PRIVATE KEY-----y-----END PRIVATE KEY----- c"), false);

        assertAll("key-block spans found in joined parts",
                () -> assertEquals(List.of("before " + SecretRedactor.REDACTED,
                                SecretRedactor.REDACTED + " " + after, ""), split,
                        "a split begin marker masks both parts and the body"),
                () -> assertEquals(List.of(SecretRedactor.REDACTED,
                                SecretRedactor.REDACTED + "\n\n" + after), continued,
                        "an open continuation masks the parts up to its end"),
                () -> assertEquals(List.of(SecretRedactor.REDACTED), openUnclosed,
                        "an open block without an end masks the rest of the parts"),
                () -> assertEquals(List.of(SecretRedactor.REDACTED), unclosed,
                        "a begin marker without an end masks the rest of its part"),
                () -> assertEquals(List.of("a " + SecretRedactor.REDACTED + " b " + SecretRedactor.REDACTED + " c"),
                        twoInOne, "two blocks in one part keep the text around them"));
    }

    @Test
    @DisplayName("a split end marker keeps the text behind it in every part")
    void splitEndMarkerKeepsTextBehindIt() {
        var splitEnd = SecretRedactor.redactTextParts(List.of("body -----END PRIVATE ", "KEY----- after"), true);
        var splitBeginEnd = SecretRedactor.redactTextParts(List.of("x -----BEGIN PRIVATE ",
                "KEY----- body -----END PRIVATE ", "KEY----- after"), false);

        assertAll("an end marker split across parts",
                () -> assertEquals(List.of(SecretRedactor.REDACTED, SecretRedactor.REDACTED + " after"),
                        splitEnd, "the text behind the split end marker stays"),
                () -> assertEquals(List.of("x " + SecretRedactor.REDACTED, SecretRedactor.REDACTED,
                                SecretRedactor.REDACTED + " after"), splitBeginEnd,
                        "the block is masked up to its split end marker only"));
    }

    @Test
    @DisplayName("growing parts keep the text behind a split end marker")
    void growingPartsKeepTextBehindSplitEndMarker() {
        var body = Generators.letterStrings(12, 20).next();
        var after = Generators.letterStrings(4, 10).next();
        var parts = List.of("before -----BEGIN PRIVATE KEY----- " + body + " -----END PRIVATE ",
                "KEY----- " + after + " ");

        var growing = SecretRedactor.redactGrowingParts(parts);

        assertAll("the growing display behind a split end marker",
                () -> assertFalse(growing.contains(body), "the key body is masked"),
                () -> assertTrue(growing.contains(after), "the text behind the split end marker stays"));
    }

    @Test
    @DisplayName("growing parts mask a split token even when the next part is held back")
    void growingPartsMaskSplitTokenBeforeHeldBackLabel() {
        var prefix = Generators.letterStrings(11, 20).next().substring(0, 11);
        var parts = List.of("ghp_" + prefix, "secret ");

        var growing = SecretRedactor.redactGrowingParts(parts);

        assertAll("the stable prefix of a split token",
                () -> assertFalse(growing.contains("ghp_" + prefix), "the token prefix is masked"),
                () -> assertTrue(growing.contains(SecretRedactor.REDACTED), "the stable prefix carries a mask"));
    }

    @Test
    @DisplayName("the key-block and credential spans of several parts are read joined (the secrets: contract)")
    void redactTextPartsMaskAcrossParts() {
        var secret = Generators.letterStrings(12, 20).next();
        var after = Generators.letterStrings(4, 10).next();
        var credential = SecretRedactor.redactTextParts(List.of("password=", "\"" + secret + "\" " + after), false);
        var unsignedEscape = SecretRedactor.redactTextParts(List.of("-----BEGIN PRIVATE \u001B[",
                "0mKEY----- body -----END PRIVATE KEY----- " + after), false);
        var literalMarker = SecretRedactor.redactTextParts(List.of("[redacted] password=" + secret + " done"), false);

        assertAll("redacting ordered parts together",
                () -> assertEquals(List.of("password=", "\"" + SecretRedactor.REDACTED + "\" " + after),
                        credential, "a credential split across parts is masked"),
                () -> assertEquals(List.of(SecretRedactor.REDACTED, SecretRedactor.REDACTED + " " + after),
                        unsignedEscape, "an escape split across parts is removed inside the marker"),
                () -> assertEquals(List.of("one", " two"), SecretRedactor.redactTextParts(List.of("one", " two"), false),
                        "plain parts stay unchanged"),
                () -> assertEquals(List.of("[redacted] password=" + SecretRedactor.REDACTED + " done"), literalMarker,
                        "only the secret beside the literal marker is masked"));
    }

    @Test
    @DisplayName("parts joined find a label at the start of a block and a label split across blocks")
    void partsFindLabelsAtBoundariesAndAcrossThem() {
        var secret = Generators.letterStrings(12, 20).next();
        var labelAtStart = SecretRedactor.redactTextParts(List.of("done", "password=" + secret), false);
        var labelSplit = SecretRedactor.redactTextParts(List.of("pass", "word=" + secret), false);

        assertAll("the boundary of two parts",
                () -> assertEquals(List.of("done", "password=" + SecretRedactor.REDACTED), labelAtStart,
                        "the label at the start of a part is masked"),
                () -> assertEquals(List.of("pass", "word=" + SecretRedactor.REDACTED), labelSplit,
                        "a label split across the parts masks its value"));
    }

    @Test
    @DisplayName("a key block over three lines masks only itself, keeping what stands before and behind in every part")
    void multiLineSecretKeepsSurroundingText() {
        var body = Generators.letterStrings(12, 20).next();
        var text = "Here:\n-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\nDone.";
        var parts = List.of("Here:\n", "-----BEGIN PRIVATE KEY-----\n", body + "\n",
                "-----END PRIVATE KEY-----\nDone.");
        var one = SecretRedactor.redactTextParts(List.of(text), false).getFirst();
        var many = SecretRedactor.redactTextParts(parts, false);

        assertAll("a key block over several lines",
                () -> assertEquals(redactValue(text), one, "one part is answered as the whole text is"),
                () -> assertTrue(one.startsWith("Here:\n"), "the text before the block stays"),
                () -> assertTrue(one.endsWith("\nDone."), "the text behind the block stays"),
                () -> assertFalse(one.contains(body), "the key body is masked"),
                () -> assertEquals("Here:\n", many.getFirst(), "the part before the block stays"),
                () -> assertTrue(many.getLast().endsWith("\nDone."), "the part behind the block keeps its tail"),
                () -> assertFalse(String.join("", many).contains(body), "the key body is masked in the parts"));
    }

    @Test
    @DisplayName("a text that holds the marker literally beside a secret masks only the secret, before and behind kept")
    void literalMarkerBesideSecretKeepsSurroundingText() {
        var secret = Generators.letterStrings(12, 20).next();
        var prefix = "[redacted] before ";
        var suffix = " after";
        var text = prefix + "password=" + secret + suffix;
        var one = SecretRedactor.redactTextParts(List.of(text), false);
        var many = SecretRedactor.redactTextParts(List.of(prefix + "password=", secret + suffix), false);

        assertAll("a literal marker beside a secret",
                () -> assertEquals(List.of(prefix + "password=" + SecretRedactor.REDACTED + suffix), one,
                        "only the secret is masked beside the literal marker"),
                () -> assertEquals(List.of(prefix + "password=", SecretRedactor.REDACTED + suffix), many,
                        "the split secret is masked in its part"));
    }

    @Test
    @DisplayName("for generated texts the one-part answer equals redactText and no secret of a split text stays readable")
    void generatedTextsMatchRedactTextAndSplitSecretsStayMasked() {
        var fragments = Generators.fixedValues("\"", "'", "\"\"\"", "\\\"", "a", " ", "\n", "\r\n", "\r",
                "https://u:p", "@h ", ",", "**", "`", "token=", "--password ", "-----BEGIN ", "PRIVATE KEY-----",
                "-----END PRIVATE KEY-----", "Authorization: ", "Bearer ", "password: ", "secret", "hunter22",
                "--token ");

        for (var run = 0; run < 2_000; run++) {
            var text = IntStream.range(0, 14).mapToObj(_ -> fragments.next()).collect(Collectors.joining());
            var onePart = SecretRedactor.redactTextParts(List.of(text), false);

            assertAll("one part answered as the whole text is",
                    () -> assertEquals(List.of(redactValue(text)), onePart, "one part equals redactText"),
                    () -> assertEquals(text.replaceAll("[^\r\n]", ""), onePart.getFirst().replaceAll("[^\r\n]", ""),
                            "every line end is kept in its order"));
        }
        for (var run = 0; run < 200; run++) {
            var secret = Generators.letterStrings(12, 20).next();
            var cut = 1 + run % (secret.length() - 1);
            var prefix = "before password=\"";
            var suffix = "\" after";
            var text = prefix + secret + suffix;
            var position = prefix.length() + cut;
            var masked = SecretRedactor.redactTextParts(List.of(text.substring(0, position),
                    text.substring(position)), false);

            assertAll("a secret split across two parts",
                    () -> assertFalse(String.join("", masked).contains(secret), "no secret of the split text stays"),
                    () -> assertTrue(String.join("", masked).startsWith("before password=\""),
                            "the text before the secret stays"));
        }
    }

    @Test
    @DisplayName("a thousand credential lines are masked within the bound as one part and as many, twice in about twice")
    void thousandCredentialLinesAreMaskedInLinearTime() {
        var line = "password=" + Generators.letterStrings(8, 12).next() + "\n";
        var warmup = line.repeat(200);
        SecretRedactor.redactTextParts(List.of(warmup), false);
        SecretRedactor.redactTextParts(warmup.lines().toList(), false);
        var thousand = line.repeat(1_000);
        var twoThousand = line.repeat(2_000);
        var thousandParts = Collections.nCopies(1_000, line);
        var twoThousandParts = Collections.nCopies(2_000, line);

        var onePart = assertTimeoutPreemptively(REDACTION_BOUND, () -> new long[]{
                        timed(() -> SecretRedactor.redactTextParts(List.of(thousand), false)),
                        timed(() -> SecretRedactor.redactTextParts(List.of(twoThousand), false))},
                "a thousand lines in one part redact within bound");
        var manyParts = assertTimeoutPreemptively(REDACTION_BOUND, () -> new long[]{
                        timed(() -> SecretRedactor.redactTextParts(thousandParts, false)),
                        timed(() -> SecretRedactor.redactTextParts(twoThousandParts, false))},
                "a thousand lines as many parts redact within bound");
        var masked = SecretRedactor.redactTextParts(List.of(thousand), false).getFirst();

        assertAll("a thousand credential lines",
                () -> assertTrue(onePart[1] < onePart[0] * 4 + 5_000_000L,
                        "twice the lines in one part cost about twice the time"),
                () -> assertTrue(manyParts[1] < manyParts[0] * 4 + 5_000_000L,
                        "twice the lines in many parts cost about twice the time"),
                () -> assertFalse(masked.contains("password=" + line.substring("password=".length(), line.length() - 1)),
                        "a line of credentials is masked"),
                () -> assertEquals(1_000, masked.lines().count(), "the masked text keeps its line count"));
    }

    /** The elapsed nanoseconds of one action. */
    private static long timed(Runnable action) {
        var start = System.nanoTime();
        action.run();
        return System.nanoTime() - start;
    }

    @Test
    @DisplayName("an end marker that begins in the dashes of the begin marker closes no block (the PEM markers: contract)")
    void overlappingMarkersLeaveTheBlockOpen() {
        var overlapping = "-----BEGIN PRIVATE KEY-----END PRIVATE KEY-----";

        assertAll(
                () -> assertTrue(SecretRedactor.leavesKeyBlockOpen(overlapping, false),
                        "the block is open as the block scan reads it"),
                () -> assertFalse(SecretRedactor.leavesKeyBlockOpen(overlapping + "-----END PRIVATE KEY-----", false),
                        "an end marker of its own closes the block"));
    }

    /** The number of lines of a text as a reader counts them that splits at every line end. */
    private static int lineCount(String text) {
        return text.split("\r\n|\r|\n", -1).length;
    }

    /** The line ends of a text in their order, every other character left out. */
    private static String lineEnds(String text) {
        return text.replaceAll("[^\r\n]", "");
    }

    @Test
    @DisplayName("a doubled quote is no close of a flag's value on one line either (specified quotes)")
    void doubledQuotesOfAFlag() {
        var masked = "\"" + SecretRedactor.REDACTED;

        assertAll("the value of a flag with quotes inside",
                () -> assertEquals("--token '" + SecretRedactor.REDACTED + "' next",
                        redactValue("--token 'it''s hunter2' next"), "a doubled quote closes nothing"),
                () -> assertEquals("--password " + masked, redactValue("--password \"\"\"hunter2 xyz"),
                        "open tripled quotes mask the rest of the line"),
                () -> assertEquals("--password " + masked + "\nxyz abc",
                        redactValue("--password \"\"\"hunter2\nxyz abc"),
                        "open tripled quotes mask the first line"),
                () -> assertEquals("--password " + masked + "\" next", redactValue("--password \"\" next"),
                        "an empty value ends at once"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"**Password:** %s", "**API key**: %s", "`password`: %s", "**`token`** = %s",
            "'password' => %s x", "password => \"%s x\"", "password: `\"%s xyz\"`", "**Password:** `\"%s xyz\"`",
            "password: **\"%s\"**", "Password: *'%s'*", "__Password:__ %s", "_Password_: %s",
            "__Authorization:__ Basic %s", "Authorization: **Basic** %s", "\"Authorization\": \"Basic %s\"", "**Authorization:** Basic %s",
            "githubAccessToken: %s", "RefreshToken=%s", "dbClientSecret=\"%s x\""})
    @DisplayName("a credential in Markdown emphasis, behind an arrow or under a longer camel-case label is masked (forms)")
    void formsOfAReply(String form) {
        var value = Generators.letterStrings(12, 20).next();

        var masked = redactValue(form.formatted(value));

        assertAll("a credential as a reply writes it",
                () -> assertFalse(masked.contains(value), "the credential is not readable"),
                () -> assertTrue(masked.contains(SecretRedactor.REDACTED), "the mask stands in its place"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"**Note:** the token is rotated", "a **password** protects it", "maxTokens=4096",
            "tokenizer => wordpiece", "map(token => token.trim())",
            "case token => println(token)", "incompatible types: token => String", "password_file=notes.txt",
            "the `token` parameter, see below"})
    @DisplayName("emphasis without a credential stays readable (the matched control, prose forms)")
    void emphasisWithoutACredential(String text) {
        assertEquals(text, redactValue(text), "the prose is kept as it is written");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"client_secret", "github_token", "accesstoken", "authtoken", "clientsecret", "otp"})
    @DisplayName("a compound or joined credential label is masked (the specified names)")
    void compoundLabels(String label) {
        var value = Generators.letterStrings(12, 20).next();

        assertAll("the forms of a compound label",
                () -> assertEquals(label + "=" + SecretRedactor.REDACTED, redactValue(label + "=" + value),
                        "the unquoted value is masked"),
                () -> assertEquals(label + ": \"" + SecretRedactor.REDACTED + "\"",
                        redactValue(label + ": \"" + value + " " + value + "\""), "the quoted value is masked"));
    }

    @Test
    @DisplayName("a word that only ends like a joined label stays readable (the matched control)")
    void wordsThatEndLikeAJoinedLabel() {
        assertAll("words that are no credential label",
                () -> assertEquals("laptop=closed", redactValue("laptop=closed"), "a word ending in top is kept"),
                () -> assertEquals("option=enabled", redactValue("option=enabled"), "an option is no credential"),
                () -> assertEquals("tokenizer=wordpiece", redactValue("tokenizer=wordpiece"),
                        "a tokenizer is no credential"));
    }

    @Test
    @DisplayName("white space is the Unicode property the shapes match, wider than Character.isWhitespace (code points)")
    void whiteSpaceIsTheUnicodeProperty() {
        // U+00A0 NO-BREAK SPACE, U+202F NARROW NO-BREAK SPACE, U+0085 NEXT LINE; U+001C is whitespace for Java only
        assertAll("the white space of the redactor",
                () -> assertTrue(SecretRedactor.isWhiteSpace(' '), "the space is white space"),
                () -> assertTrue(SecretRedactor.isWhiteSpace('\n'), "the line end is white space"),
                () -> assertTrue(SecretRedactor.isWhiteSpace('\u00A0'), "the no-break space is white space"),
                () -> assertTrue(SecretRedactor.isWhiteSpace('\u202F'), "the narrow no-break space is white space"),
                () -> assertTrue(SecretRedactor.isWhiteSpace('\u0085'), "the next-line control is white space"),
                () -> assertFalse(SecretRedactor.isWhiteSpace('\u001C'), "the file separator is no white space"),
                () -> assertFalse(SecretRedactor.isWhiteSpace('\u200B'), "the zero-width space is no white space"),
                () -> assertFalse(SecretRedactor.isWhiteSpace('x'), "a letter is no white space"));
    }

    @Test
    @DisplayName("an unclosed quoted assignment masks the rest of its line")
    void unclosedQuotedAssignmentIsMasked() {
        // `as the flag forms do`: an unclosed quote masks the rest of the line, so a short first word is not left readable
        var doubleQuoted = redactValue("password=\"my pass");

        assertAll("unclosed quoted assignment",
                () -> assertEquals("password=\"" + SecretRedactor.REDACTED, doubleQuoted,
                        "the unclosed quoted value is masked to the line end"),
                () -> assertFalse(doubleQuoted.contains("my pass"), "the value behind the quote is gone"));
    }

    @Test
    @DisplayName("a non-ASCII space in a credential assignment does not hide the value")
    void assignmentWithNonAsciiSpace() {
        // U+00A0 NO-BREAK SPACE and U+202F NARROW NO-BREAK SPACE are not matched by an ASCII-only \s
        assertAll("Unicode whitespace in a credential assignment",
                () -> assertEquals("password\u00A0=" + SecretRedactor.REDACTED,
                        redactValue("password\u00A0=abcd1234"),
                        "a no-break space before the separator is matched"),
                () -> assertEquals("token \u202F= " + SecretRedactor.REDACTED,
                        redactValue("token \u202F= abcd1234"),
                        "a narrow no-break space after the label is matched"));
    }

    @Test
    @DisplayName("invisible formatting characters do not hide a credential")
    void assignmentWithInvisibleCharacters() {
        // U+200B ZERO WIDTH SPACE inside the label; U+FEFF ZERO WIDTH NO-BREAK SPACE in the separator
        var zeroWidthLabel = redactValue("pass\u200Bword=abcd1234");
        var byteOrderMark = redactValue("token\uFEFF=abcd1234");

        assertAll("invisible characters in a credential assignment",
                () -> assertEquals("password=" + SecretRedactor.REDACTED, zeroWidthLabel,
                        "a zero-width space is removed before the match"),
                () -> assertFalse(zeroWidthLabel.contains("abcd1234"), "the value after a split label is gone"),
                () -> assertEquals("token=" + SecretRedactor.REDACTED, byteOrderMark,
                        "a byte-order mark is removed before the match"),
                () -> assertFalse(byteOrderMark.contains("\uFEFF"), "the stored text carries no invisible character"));
    }


    @Test
    @DisplayName("a credential flag with a space is redacted and keeps the flag")
    void spacedCredentialFlags() {
        assertAll("spaced credential flags",
                () -> assertEquals("npm login --password " + SecretRedactor.REDACTED,
                        redactValue("npm login --password hunter22"), "a spaced password value is masked"),
                () -> assertEquals("publish --token " + SecretRedactor.REDACTED,
                        redactValue("publish --token abc12345"), "a spaced token value is masked"),
                () -> assertEquals("publish --token \"" + SecretRedactor.REDACTED + "\"",
                        redactValue("publish --token \"abcd1234\""), "a double-quoted token value is masked"),
                () -> assertEquals("npm login --password '" + SecretRedactor.REDACTED + "'",
                        redactValue("npm login --password 'hunter22'"), "a single-quoted password is masked"),
                () -> assertEquals("publish --token \"" + SecretRedactor.REDACTED + "\"",
                        redactValue("publish --token \"correct horse battery staple\""),
                        "a quoted value with spaces is masked whole"),
                () -> assertEquals("npm login --password \"" + SecretRedactor.REDACTED,
                        redactValue("npm login --password \"correct horse"),
                        "an unclosed quoted value is masked to the line end"),
                () -> assertEquals("publish --token \"" + SecretRedactor.REDACTED,
                        redactValue("publish --token \"abc'def"),
                        "an unclosed quote masks the rest of the line"),
                () -> assertEquals("publish --token '" + SecretRedactor.REDACTED,
                        redactValue("publish --token 'abc\"def"),
                        "an unclosed single quote masks the rest of the line"),
                () -> assertEquals("publish --token \"" + SecretRedactor.REDACTED + "\"",
                        redactValue("publish --token \"abc\\\"def ghi\""),
                        "an escaped quote inside a value is not its close"),
                () -> assertEquals("npm login --password " + SecretRedactor.REDACTED,
                        redactValue("npm login --password abcdef,secret"),
                        "a comma inside an unquoted value is masked with it"),
                () -> assertEquals("publish --token " + SecretRedactor.REDACTED,
                        redactValue("publish --token abc"), "a short unquoted value is masked"),
                () -> assertEquals("--token \"" + SecretRedactor.REDACTED + "\" --name \"x\"",
                        redactValue("--token \"abc\" --name \"x\""),
                        "only the credential's quoted value is masked"));
    }

    @Test
    @DisplayName("an unclosed quote holding an escaped quote masks the rest of the line (flag and escape: contract)")
    void unclosedCredentialFlagWithEscapedQuote() {
        var head = Generators.letterStrings(4, 12).next();
        // longer than every letter run of the expected text, so a contains check cannot hit the flag or the mask
        var tail = Generators.letterStrings(12, 20).next();
        var doubleQuoted = redactValue("--password \"" + head + "\\\"" + tail);
        var singleQuoted = redactValue("--password '" + head + "\\'" + tail);

        assertAll("escaped quote inside an unclosed value",
                () -> assertEquals("--password \"" + SecretRedactor.REDACTED, doubleQuoted,
                        "an escaped double quote is no close"),
                () -> assertFalse(doubleQuoted.contains(tail), "the double-quoted tail is gone"),
                () -> assertEquals("--password '" + SecretRedactor.REDACTED, singleQuoted,
                        "an escaped single quote is no close"),
                () -> assertFalse(singleQuoted.contains(tail), "the single-quoted tail is gone"));
    }

    @Test
    @DisplayName("a credential flag is matched whatever its case")
    void credentialFlagCaseInsensitive() {
        assertAll("case-insensitive credential flags",
                () -> assertEquals("--PASSWORD " + SecretRedactor.REDACTED, redactValue("--PASSWORD x"),
                        "an upper-case password flag is masked"),
                () -> assertEquals("publish --Token " + SecretRedactor.REDACTED,
                        redactValue("publish --Token abcd1234"), "a mixed-case token flag is masked"));
    }

    @ParameterizedTest(name = "--{0}")
    @ValueSource(strings = {"auth-token", "api-key", "apikey", "access-token", "client-secret", "otp"})
    @DisplayName("each added credential flag name is masked (the specified name list)")
    void addedCredentialFlagNames(String name) {
        var value = Generators.letterStrings(4, 16).next();

        assertEquals("cli --" + name + " " + SecretRedactor.REDACTED, redactValue("cli --" + name + " " + value),
                "the value of an added credential flag is masked");
    }

    @Test
    @DisplayName("a flag value holding a semicolon, a quote or a line end is masked whole")
    void credentialFlagValueShapes() {
        assertAll("credential flag value shapes",
                () -> assertEquals("--password " + SecretRedactor.REDACTED, redactValue("--password pa;ss"),
                        "a semicolon inside a value is masked with it"),
                () -> assertEquals("--password '" + SecretRedactor.REDACTED + "'",
                        redactValue("--password 'abc\"def'"), "a quoted value holding the other quote is masked"),
                () -> assertEquals("--password " + SecretRedactor.REDACTED, redactValue("--password abc\"def"),
                        "an unquoted value holding a quote is masked"),
                () -> assertEquals("--password " + SecretRedactor.REDACTED, redactValue("--password abc'def"),
                        "an unquoted value holding an apostrophe is masked"),
                () -> assertEquals("--password \"" + SecretRedactor.REDACTED + "\n\" done",
                        redactValue("--password \"first line\nsecond line\" done"),
                        "a quoted value across one line end is masked"));
    }

    @ParameterizedTest(name = "line end #{index}")
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    @DisplayName("a quoted flag value with a backslash before its line end is masked whole (the line ends: contract)")
    void quotedCredentialFlagEscapedLineEnd(String lineEnd) {
        // longer than every letter run of the expected text, so a contains check cannot hit the flag or the mask
        var first = Generators.letterStrings(12, 20).next();
        var second = Generators.letterStrings(12, 20).next();

        var redacted = redactValue("--password \"" + first + "\\" + lineEnd + second + "\" done");

        assertAll("escaped line end inside a quoted value",
                () -> assertEquals("--password \"" + SecretRedactor.REDACTED + lineEnd + "\" done", redacted,
                        "both halves are masked and the flag is kept"),
                () -> assertFalse(redacted.contains(first), "the half before the line end is gone"),
                () -> assertFalse(redacted.contains(second), "the half after the line end is gone"),
                () -> assertEquals(redacted, redactValue(redacted), "redacting the masked value changes nothing"));
    }

    @Test
    @DisplayName("a quoted flag value is masked past its second escaped line end (backslash and LF: contract)")
    void quotedCredentialFlagTwoEscapedLineEnds() {
        // longer than every letter run of the expected text, so a contains check cannot hit the flag or the mask
        var part = Generators.letterStrings(12, 20).next();

        var redacted = redactValue("--password \"" + part + "\\\n" + part + "\\\n" + part + "\"");

        assertAll("two escaped line ends inside a quoted value",
                () -> assertEquals("--password \"" + SecretRedactor.REDACTED + "\n\n\"", redacted,
                        "every line of the value is masked"),
                () -> assertEquals(redacted, redactValue(redacted), "redacting the masked value changes nothing"));
    }

    @Test
    @DisplayName("flags and prose outside the credential flag list stay readable")
    void credentialFlagNegativeControls() {
        assertAll("credential flag negative controls",
                () -> assertEquals("--password-file notes.txt", redactValue("--password-file notes.txt"),
                        "a different flag is not a credential flag"),
                () -> assertEquals("publish --token\nnext line", redactValue("publish --token\nnext line"),
                        "a token flag at the end of a line stays"),
                () -> assertEquals("store the password in a vault", redactValue("store the password in a vault"),
                        "prose naming the word password stays"),
                () -> assertEquals("--key value", redactValue("--key value"),
                        "a flag outside the closed list stays"));
    }

    @Test
    @DisplayName("a usage line naming a credential flag masks its placeholder (the stated cost)")
    void credentialFlagFalsePositiveCost() {
        assertEquals("usage: publish --token " + SecretRedactor.REDACTED + " the access token",
                redactValue("usage: publish --token <token> the access token"),
                "the word after a credential flag is masked");
    }

    @Test
    @DisplayName("a PEM private key block is redacted")
    void pemPrivateKeyBlock() {
        var block = String.join("\n", "-----BEGIN RSA PRIVATE KEY-----", "MIIEowIBAAKCAQEA7v0x",
                "-----END RSA PRIVATE KEY-----");

        assertEquals("key:\n" + SecretRedactor.REDACTED + "\n\n", redactValue("key:\n" + block),
                "a PEM block is masked behind its line ends");
    }

    @Test
    @DisplayName("an unclosed PEM private-key block masks the rest")
    void unclosedPemPrivateKeyBlock() {
        var log = "key:\n-----BEGIN RSA PRIVATE KEY-----\nMIIEowIBAAKCAQEA7v0x";

        assertEquals("key:\n" + SecretRedactor.REDACTED + "\n", redactValue(log),
                "a block without its END line masks the rest");
    }

    @Test
    @DisplayName("a PGP private-key block is redacted (the OpenPGP armor markers)")
    void pgpPrivateKeyBlock() {
        // the armor header and tail lines are the OpenPGP wire format (RFC 4880 § 6.2)
        var block = String.join("\n", "-----BEGIN PGP PRIVATE KEY BLOCK-----", "",
                Generators.letterStrings(16, 64).next(), "-----END PGP PRIVATE KEY BLOCK-----");

        assertEquals("key:\n" + SecretRedactor.REDACTED + "\n\n\n\ndone", redactValue("key:\n" + block + "\ndone"),
                "a PGP block is masked behind its line ends");
    }

    @Test
    @DisplayName("an unclosed PGP private-key block masks the rest (the OpenPGP armor marker)")
    void unclosedPgpPrivateKeyBlock() {
        // the armor header line is the OpenPGP wire format (RFC 4880 § 6.2)
        var log = "key:\n-----BEGIN PGP PRIVATE KEY BLOCK-----\n\n" + Generators.letterStrings(16, 64).next();

        assertEquals("key:\n" + SecretRedactor.REDACTED + "\n\n", redactValue(log),
                "an unclosed PGP key block masks the rest");
    }

    @Test
    @DisplayName("a private key behind a label is masked whole, its BEGIN marker included")
    void labelledPrivateKeyBlock() {
        var block = String.join("\n", "-----BEGIN RSA PRIVATE KEY-----", "MIIEowIBAAKCAQEA7v0x",
                "-----END RSA PRIVATE KEY-----");
        var quoted = "PRIVATE_KEY=\"" + block + "\"";
        var unquoted = "secret: " + block;

        assertAll("a private key behind a label",
                () -> assertEquals("PRIVATE_KEY=\"" + SecretRedactor.REDACTED + "\n\n\"", redactValue(quoted),
                        "a quoted labelled private key is masked whole"),
                () -> assertFalse(redactValue(quoted).contains("MIIEowIBAAKCAQEA7v0x"),
                        "the key body behind a label is gone"),
                () -> assertEquals("secret: " + SecretRedactor.REDACTED + "\n\n", redactValue(unquoted),
                        "an unquoted labelled private key is masked whole"),
                () -> assertFalse(redactValue(unquoted).contains("-----END"),
                        "the END line behind a label is gone"));
    }

    @Test
    @DisplayName("a quoted labelled private key is masked whole with and without its closing quote")
    void quotedLabelledPrivateKeyBlock() {
        var block = String.join("\n", "-----BEGIN RSA PRIVATE KEY-----", "MIIEowIBAAKCAQEA7v0x",
                "-----END RSA PRIVATE KEY-----");
        var closed = "PRIVATE_KEY=\"" + block + "\"";
        var unclosed = "PRIVATE_KEY=\"" + block;

        assertAll("quoted labelled private keys",
                () -> assertEquals("PRIVATE_KEY=\"" + SecretRedactor.REDACTED + "\n\n\"", redactValue(closed),
                        "the closed quoted form keeps its closing quote"),
                () -> assertEquals("PRIVATE_KEY=\"" + SecretRedactor.REDACTED + "\n\n", redactValue(unclosed),
                        "the unclosed quoted form masks to the text end"));
    }

    @Test
    @DisplayName("a BEGIN marker in prose without an END still masks the rest (unchanged)")
    void proseBeginMarkerWithoutEndStillMasks() {
        var prose = "the docs say -----BEGIN PRIVATE KEY----- and nothing else";

        assertEquals("the docs say " + SecretRedactor.REDACTED, redactValue(prose),
                "an unclosed marker keeps its over-masking");
    }

    @Test
    @DisplayName("an unclosed BEGIN keeps the line ends of the text its mask covers")
    void unclosedBeginKeepsTheLineEndsItMasks() {
        var log = "before\n-----BEGIN PRIVATE KEY-----\nsecret body\nmore body";

        assertEquals("before\n" + SecretRedactor.REDACTED + "\n\n", redactValue(log),
                "the masked text keeps its line ends");
    }

    @Test
    @DisplayName("an unclosed BEGIN keeps CR line endings too")
    void unclosedBeginKeepsCarriageReturns() {
        var log = "before\r-----BEGIN PRIVATE KEY-----\rsecret body\rmore body";

        assertEquals("before\r" + SecretRedactor.REDACTED + "\r\r", redactValue(log),
                "a CR-only log keeps its line structure");
    }

    /** A wall-clock bound a left-to-right scan meets easily and the former lazy pattern exceeds. */
    private static final Duration REDACTION_BOUND = Duration.ofSeconds(20);

    /**
     * The bound of the key-block cost tests, and their control: the tests assert nothing else about the cost, so a
     * regression to super-linear time fails them only through this bound, never through a hang guard.
     * <p>
     * The value: the former lazy {@code .*?} under {@code (?s)} needs about 18 seconds for the 400 000-character case on
     * the development host (measured 2026-11-24 by restoring it), so the 20-second bound of the other cost tests would
     * no longer catch it, while the linear scan stays well under one second. Ten seconds leaves the linear scan more
     * than a tenfold margin on a loaded host and stays below the measured regression, which a slower host only makes
     * slower.
     */
    private static final Duration PEM_BOUND = Duration.ofSeconds(10);

    private static final String PEM_BEGIN_MARKER = "-----BEGIN PRIVATE KEY-----";

    @Test
    @DisplayName("400 000 characters of BEGIN markers without an END are redacted within the bound (the control)")
    void pemBeginMarkersWithoutEndAreLinear() {
        // the excerpt maximum of 50 lines of MAX_LINE_LENGTH characters is about 409 600 characters;
        // no END follows any marker, so every marker was scanned to the end of the text before the fix
        var markers = PEM_BEGIN_MARKER.repeat(400_000 / PEM_BEGIN_MARKER.length() + 1).substring(0, 400_000);

        var redacted = assertTimeoutPreemptively(PEM_BOUND, () -> redactValue(markers),
                "the linear redaction finishes within the bound");

        assertEquals(400_000, markers.length(), "the cost input holds 400 000 characters");
        assertEquals(SecretRedactor.REDACTED, redacted, "an unclosed block masks the whole text");
    }

    @Test
    @DisplayName("3 700 BEGIN markers without an END are redacted within the bound (the control)")
    void pemManyBeginMarkersWithoutEndAreLinear() {
        var markers = PEM_BEGIN_MARKER.repeat(3_700);

        var redacted = assertTimeoutPreemptively(PEM_BOUND, () -> redactValue(markers),
                "3 700 BEGIN markers must redact within the bound");

        assertEquals(3_700, markers.length() / PEM_BEGIN_MARKER.length(), "the input holds 3 700 markers");
        assertEquals(SecretRedactor.REDACTED, redacted, "an unclosed block masks the whole text");
    }

    @Test
    @DisplayName("a 1 000 000-character quoted flag value is masked within the bound")
    void quotedFlagValueOfOneMillionCharacters() {
        // the quoted value is one plain run: a per-character recursion would overflow the stack here
        var log = "--password \"" + "a".repeat(1_000_000) + "\"";

        var redacted = assertTimeoutPreemptively(REDACTION_BOUND, () -> redactValue(log),
                "a million-character value must redact within the bound");

        assertEquals("--password \"" + SecretRedactor.REDACTED + "\"", redacted,
                "the whole quoted value is masked");
    }

    @Test
    @DisplayName("an encoded-separator run without a colon is masked within the bound")
    void encodedSeparatorRunWithoutColonIsLinear() {
        // x%3A%2F%2F_ repeated has a valid scheme boundary at each start and no user delimiter in the text: the user scan
        // must not walk the whole suffix again for every start
        var run = "x%3A%2F%2F_".repeat(100_000);

        var redacted = assertTimeoutPreemptively(REDACTION_BOUND, () -> redactValue(run),
                "the encoded no-colon run redacts within the bound");

        assertEquals(run, redacted, "a run without a colon stays as it is");
    }

    @Test
    @DisplayName("a 1 000 000-character run of escape pairs is masked without a stack overflow")
    void quotedFlagValueOfOneMillionEscapePairs() {
        // every character pair is an escape pair, the repeated group the unrolled loop must stay iterative on
        var log = "--password \"" + "\\x".repeat(500_000) + "\"";

        var redacted = assertTimeoutPreemptively(REDACTION_BOUND, () -> redactValue(log),
                "a million-character escape run redacts within the bound");

        assertEquals("--password \"" + SecretRedactor.REDACTED + "\"", redacted,
                "the whole escape-pair value is masked");
    }

    @Test
    @DisplayName("the npm token is exactly 36 characters after npm_ (the operator's decision)")
    void npmAccessTokenExactLength() {
        // the documented shape: `npm_` plus exactly 36 alphanumeric characters (npm Registry API)
        var token = "npm_" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8";
        var longer = token + "x";
        var followedByUnderscore = token + "_tail";
        var precededByWordCharacter = "x" + token;

        assertAll("npm token exact length",
                () -> assertEquals("is " + SecretRedactor.REDACTED, redactValue("is " + token),
                        "a 36-character npm token is masked"),
                () -> assertEquals("is " + longer, redactValue("is " + longer),
                        "a 37-character run stays readable"),
                () -> assertEquals(followedByUnderscore, redactValue(followedByUnderscore),
                        "a run followed by an underscore stays"),
                () -> assertEquals(precededByWordCharacter, redactValue(precededByWordCharacter),
                        "a run preceded by a word character stays"));
    }

    @Test
    @DisplayName("an npm package name and prose naming a private key stay readable")
    void npmAndKeyBlockNegativeControls() {
        assertAll("npm token and key block negative controls",
                () -> assertEquals("installed npm_pkg", redactValue("installed npm_pkg"),
                        "a package name starting npm_ stays"),
                () -> assertEquals("rotate the PGP PRIVATE KEY BLOCK monthly",
                        redactValue("rotate the PGP PRIVATE KEY BLOCK monthly"),
                        "prose naming PRIVATE KEY stays readable"),
                () -> assertEquals("the PRIVATE KEY----- line is missing",
                        redactValue("the PRIVATE KEY----- line is missing"),
                        "a marker tail without BEGIN stays readable"));
    }

    @Test
    @DisplayName("shapes that merely resemble a credential stay readable")
    void shapeNegativeControls() {
        assertAll("shape negative controls",
                () -> assertEquals("see https://github.com/org/repo",
                        redactValue("see https://github.com/org/repo"), "a URL without user information stays"),
                () -> assertEquals("--password-file notes.txt", redactValue("--password-file notes.txt"),
                        "a different flag is not a credential flag"),
                () -> assertEquals("the word token appears here", redactValue("the word token appears here"),
                        "prose carrying the word token stays readable"),
                () -> assertEquals("npm_" + "A".repeat(20), redactValue("npm_" + "A".repeat(20)),
                        "an npm_ string shorter than a token stays"),
                () -> assertEquals("the RSA private key is rotated daily",
                        redactValue("the RSA private key is rotated daily"),
                        "prose naming a key type stays readable"),
                () -> assertEquals("https://host?next=user:password@other/path",
                        redactValue("https://host?next=user:password@other/path"),
                        "a query is not URL user information"),
                () -> assertEquals("https://host/#user:password@other",
                        redactValue("https://host/#user:password@other"),
                        "a fragment is not URL user information"));
    }

    @Test
    @DisplayName("prose, a path and a commit id are not secrets")
    void keepsOrdinaryText() {
        assertAll(
                () -> assertEquals("the token budget is 30000",
                        redactValue("the token budget is 30000"),
                        "the token budget prose stays readable"),
                () -> assertEquals("src/main/java/A.java", redactValue("src/main/java/A.java"),
                        "a source path stays readable"),
                () -> assertEquals("f4a1bd07f480bbf04c18545192e0690fbca03563",
                        redactValue("f4a1bd07f480bbf04c18545192e0690fbca03563"),
                        "a commit id stays readable"),
                () -> assertEquals("", redactValue(""), "an empty text stays empty"),
                () -> assertTrue(SecretRedactor.redactText(null).isEmpty(), "Null input yields an empty result"));
    }

    @Test
    @DisplayName("redacting is idempotent")
    void idempotent() {
        var once = redactValue("password=hunter22");
        var everyShape = redactValue("""
                npm_A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8
                https://deploy:s3cr3t-value@registry.example/pkg --password hunter22
                -----BEGIN RSA PRIVATE KEY-----
                MIIEowIBAAKCAQEA7v0x
                -----END RSA PRIVATE KEY-----""");

        assertAll("redaction is idempotent",
                () -> assertEquals(once, SecretRedactor.redactText(once).orElseThrow(),
                        "redacting a redacted assignment changes nothing"),
                () -> assertEquals(everyShape, SecretRedactor.redactText(everyShape).orElseThrow(),
                        "redacting the new shapes twice changes nothing"));
    }

    @Test
    @DisplayName("an entry's text, tool target and link target are redacted; its path is not")
    void entry() {
        var at = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var seq = Generators.integers(1, 100).next();
        var attempt = Generators.integers(1, 10).next();
        var call = ActivityEntry.builder()
                .seq(seq)
                .attempt(attempt)
                .source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_CALL)
                .tool(new ActivityEntry.Tool("bash", "curl -H 'Authorization: Bearer abcdefghijkl'"))
                .at(at)
                .build();
        var changed = ActivityEntry.builder()
                .seq(seq + 1)
                .attempt(attempt)
                .source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.FILE_CHANGED)
                .path("src/secret/config.properties")
                .at(at)
                .build();

        assertAll(
                () -> assertEquals("curl -H 'Authorization: Bearer " + SecretRedactor.REDACTED + "'",
                        SecretRedactor.redact(call).tool().target(),
                        "the tool target's bearer value is masked"),
                () -> assertEquals("src/secret/config.properties", SecretRedactor.redact(changed).path(),
                        "a path without a credential is unchanged"));
    }

    // The label form and the user information of a URL are forms the redactor masks in every text.
    @Test
    @DisplayName("the name of a tool and the path of a changed file are masked like every text of a worker's line")
    void toolNameAndPathAreMasked() {
        var secret = Generators.letterStrings(12, 20).next();
        var call = ActivityEntry.builder().seq(1).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_CALL).tool(new ActivityEntry.Tool("run password=" + secret, null))
                .at(Instant.EPOCH).build();
        var changed = ActivityEntry.builder().seq(2).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.FILE_CHANGED).path("https://deploy:" + secret + "@host.example/x")
                .at(Instant.EPOCH).build();

        var name = SecretRedactor.redact(call).tool().name();
        var path = SecretRedactor.redact(changed).path();

        assertAll(
                () -> assertFalse(name.contains(secret), "the tool name holds no credential"),
                () -> assertEquals("run password=" + SecretRedactor.REDACTED, name, "the name keeps its label"),
                () -> assertFalse(path.contains(secret), "the path holds no credential"),
                () -> assertTrue(path.contains(SecretRedactor.REDACTED), "the path shows its mask"));
    }

    @Test
    @DisplayName("a plain call id is kept and one that masking changes is left out")
    void entryCallId() {
        var plain = "call_" + Generators.letterStrings(4, 16).next();
        var entry = ActivityEntry.builder().seq(1).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_RESULT).result(new ActivityEntry.Result(0, false)).callId(plain)
                .at(Instant.parse("2026-01-02T03:04:05Z")).build();
        var labelled = entry.withCallId("password=" + Generators.letterStrings(12, 20).next());
        var invisible = entry.withCallId("\u001b[0m");

        assertAll(
                () -> assertEquals(plain, SecretRedactor.redact(entry).callId(), "a plain call id is unchanged"),
                () -> assertNull(SecretRedactor.redact(labelled).callId(), "an id that holds a secret is left out"),
                () -> assertNull(SecretRedactor.redact(invisible).callId(), "an id masking empties is left out"),
                () -> assertEquals(labelled.result(), SecretRedactor.redact(labelled).result(),
                        "the entry itself is kept"));
    }

    @Test
    @DisplayName("a model_differs entry's identifiers are masked and the entry stays valid")
    void entryModelDiffersIdentifiers() {
        var secret = Generators.letterStrings(8, 16).next();
        var published = Generators.letterStrings(8, 16).next();
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                .launchModel("api_key=" + secret)
                .servedModel("vendor-" + published)
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();

        var redacted = SecretRedactor.redact(entry);

        assertAll("model identifiers of a model_differs entry",
                () -> assertTrue(redacted.launchModel().contains(SecretRedactor.REDACTED),
                        "the secret-shaped identifier is masked"),
                () -> assertFalse(redacted.launchModel().contains(secret),
                        "the secret is gone from the launch identifier"),
                () -> assertEquals("vendor-" + published, redacted.servedModel(),
                        "an ordinary identifier stays readable"),
                () -> assertEquals(ActivityEntry.Kind.MODEL_DIFFERS, redacted.kind(),
                        "the masked entry keeps its kind"));
    }

    @Test
    @DisplayName("two identifiers that mask to the same text keep the entry valid")
    void entryModelDiffersCollision() {
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                .launchModel("api_key=a" + Generators.letterStrings(8, 16).next())
                .servedModel("api_key=b" + Generators.letterStrings(8, 16).next())
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();

        var redacted = SecretRedactor.redact(entry);

        assertAll("a model_differs pair that masks alike",
                () -> assertTrue(SecretRedactor.isRedactionOf(redacted.launchModel()),
                        "the launch identifier is masked"),
                () -> assertTrue(SecretRedactor.isRedactionOf(redacted.servedModel()),
                        "the served identifier is masked"),
                () -> assertEquals(ActivityEntry.Kind.MODEL_DIFFERS, redacted.kind(),
                        "the entry survives the masking"));
    }

    @Test
    @DisplayName("a masked pair whose launch text becomes the raw served text is built in one step")
    void entryModelDiffersIntermediateCollision() {
        var secret = "password=" + Generators.letterStrings(8, 16).next();
        // The served text is what the launch text masks to, so the pair collides halfway through the masking.
        var maskedLaunch = SecretRedactor.redactText(secret).orElseThrow();
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                .launchModel(secret)
                .servedModel(maskedLaunch)
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();

        var redacted = SecretRedactor.redact(entry);

        assertAll("a pair that collides across the two identifiers",
                () -> assertEquals(SecretRedactor.REDACTED, redacted.launchModel(),
                        "the launch identifier is masked whole"),
                () -> assertEquals(SecretRedactor.REDACTED, redacted.servedModel(),
                        "the served identifier is masked whole"));
    }

    @Test
    @DisplayName("identifiers that differ only by an invisible character become one masked pair")
    void entryModelDiffersInvisibleCollision() {
        var model = Generators.letterStrings(4, 12).next();
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                .launchModel(model)
                .servedModel(model + "\u200B")
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();

        var redacted = SecretRedactor.redact(entry);

        assertAll("a pair that masking collapses onto one text",
                () -> assertEquals(SecretRedactor.REDACTED, redacted.launchModel(),
                        "the launch identifier is masked whole"),
                () -> assertEquals(SecretRedactor.REDACTED, redacted.servedModel(),
                        "the served identifier is masked whole"));
    }

    @Test
    @DisplayName("an escape sequence between a label and its value does not hide the value (SGR codes)")
    void entryTextEscapeSplitLabel() {
        // ESC[1m and ESC[0m are the SGR bold and reset sequences of a colour-coded terminal line
        var value = Generators.letterStrings(8, 16).next();
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TEXT)
                .text("login \u001B[1mpassword\u001B[0m=" + value)
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();

        var redacted = SecretRedactor.redact(entry);

        assertAll("escape-split label in a text entry",
                () -> assertEquals("login password=" + SecretRedactor.REDACTED, redacted.text(),
                        "the escape-split password value is masked"),
                () -> assertFalse(redacted.text().contains(value), "the secret value is gone from the text"),
                () -> assertFalse(redacted.text().contains("\u001B"), "the stored text carries no escape"));
    }

    @Test
    @DisplayName("an escape sequence inside a tool target does not hide a credential flag (SGR codes)")
    void entryToolTargetEscapeSplitFlag() {
        // ESC[33m and ESC[0m are the SGR yellow and reset sequences of a colour-coded terminal line
        var value = Generators.letterStrings(8, 16).next();
        var entry = ActivityEntry.builder()
                .seq(Generators.integers(1, 100).next())
                .attempt(Generators.integers(1, 10).next())
                .source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_CALL)
                .tool(new ActivityEntry.Tool("bash", "npm login \u001B[33m--password\u001B[0m " + value))
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();

        var target = SecretRedactor.redact(entry).tool().target();

        assertAll("escape-split flag in a tool target",
                () -> assertEquals("npm login --password " + SecretRedactor.REDACTED, target,
                        "the escape-split flag value is masked"),
                () -> assertFalse(target.contains(value), "the secret value is gone from the target"));
    }
}
