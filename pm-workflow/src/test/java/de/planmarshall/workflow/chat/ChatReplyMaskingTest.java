/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.BuildLogText;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.spi.ChatReplyStopPort;
import de.planmarshall.core.spi.ChatReplyStopPort.StopResult;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * What a streamed reply shows of a secret: nothing, whatever the pieces are, in the announced pieces and in the stored
 * turn alike. The credential shapes, labels and escape sequences are the contract of the redactor.
 */
@EnableGeneratorController
@DisplayName("Chat reply masking")
class ChatReplyMaskingTest {

    @TempDir
    Path root;

    private final List<String> deltas = new ArrayList<>();
    private ChatRecord chat;
    private ChatTranscriptStore store;
    private ChatReply reply;

    @BeforeEach
    void setUp() throws Exception {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        chat = ChatRecord.builder().chatId(CoreGenerators.chatIds().next())
                .subject(new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId)).role("replan")
                .scope(new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId)).state(ChatRecord.State.OPEN).build();
        store = new ChatTranscriptStore(root);
        ChatReplyStopPort stopPort = createNiceMock(ChatReplyStopPort.class);
        expect(stopPort.stop(anyObject())).andReturn(new StopResult.Stopped()).anyTimes();
        ChatReply.Events events = createNiceMock(ChatReply.Events.class);
        events.delta(anyObject(), anyObject(), anyString(), anyInt());
        expectLastCall().andAnswer(() -> deltas.add((String) getCurrentArguments()[2])).anyTimes();
        ChatActReference.OfferedActs offered = createNiceMock(ChatActReference.OfferedActs.class);
        replay(stopPort, events, offered);
        reply = new ChatReply(store, chat, events, stopPort, false, offered);
        reply.begin();
    }

    private ChatTurn stored() {
        return store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
    }

    private String streamed() {
        return String.join("", deltas);
    }

    /** The text as the redactor masks it when it sees it whole. */
    private static String masked(String text) {
        return SecretRedactor.redactText(BuildLogText.stripAnsi(text)).orElseThrow();
    }

    @ParameterizedTest(name = "shape {index}")
    @ValueSource(strings = {
            "Authorization: Bearer abcdefghijklmnop then more ",
            "Authorization: Basic abcdefghijklmnop then more ",
            "say bearer abcdefghijklmnop then more ",
            "say Bearer \"abcdefghijklmnop\" then more ",
            "Authorization: Bearer `abcdefghijklmnop` then more ",
            "password=\"one two\nthree\nfour\nfive\" then more ",
            "--password 'one\ntwo\nthree\nfour' then more ",
            "pass=\"abc\ntoken=\"s3cret value\" then more\nand more ",
            "secret: -----BEGIN RSA PRIVATE KEY-----\nabc\ndef\n-----END RSA PRIVATE KEY----- then more ",
            "-----BEGIN PGP PRIVATE KEY BLOCK-----\nabc\n-----END PGP PRIVATE KEY BLOCK----- then more ",
            "-----BEGIN CERTIFICATE-----\nabc\n-----END CERTIFICATE----- then more ",
            "password=\"my pass\"x then more\nnext line ",
            "it's a token: not 'quoted' and a \"password\" in prose, then more ",
            "see https://deploy:hunter2@registry.example/pkg then more ",
            "pass\u001b[0mword = hunter2 then more ",
            "pass\u200Bword=\"one\ntwo\nthree\" then more ",
            "password = \"\"\"\nhunter2 x\nsecond \"line\n\"\"\" then more\nand more ",
            "password='it''s\nhunter2 hunter2' then more ",
            "--token 'it''s hunter2' then more ",
            "**Password:** hunter2secret then more ",
            "{\"Authorization\": \"Basic abcdefghijkl\"} then more ",
            "\u001b]0;title one\u0007 password: hunter2 then more "})
    @DisplayName("written character by character, the pieces join to the text masked whole")
    void piecesJoinToTheMaskedText(String text) {
        text.chars().forEach(character -> reply.text(String.valueOf((char) character)));

        assertAll("a reply written character by character",
                () -> assertEquals(masked(text), streamed(), "the announced pieces join to the masked text"),
                () -> assertEquals(masked(text), stored().text(), "the stored turn holds the masked text"),
                () -> assertEquals(lineEnds(BuildLogText.stripAnsi(text)), lineEnds(stored().text()),
                        "the stored turn keeps every line end"));
    }

    /** The line ends of a text in their order, every other character left out. */
    private static String lineEnds(String text) {
        return text.replaceAll("[^\r\n]", "");
    }

    @Test
    @DisplayName("a piece that holds a quoted credential is masked in the stored turn and the delta (label: contract)")
    void aPieceWithAQuotedCredentialIsMasked() {
        var secret = Generators.letterStrings(12, 20).next();

        reply.text("use password=\"" + secret + " " + secret + "\" for it ");

        assertAll("a reply piece that holds a quoted credential",
                () -> assertEquals("use password=\"" + SecretRedactor.REDACTED + "\" for it ", streamed(),
                        "the delta holds the masked piece"),
                () -> assertEquals(streamed(), stored().text(), "the stored turn holds what was announced"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"client_secret=", "github_token: ", "accesstoken=", "authtoken = ", "clientsecret:",
            "otp=", "password\u00A0=\u00A0", "--otp ", "--client-secret "})
    @DisplayName("a quoted credential is held with its label until it closes, whatever the label (specified labels)")
    void quotedCredentialIsHeldAtEveryLabel(String label) {
        var line = Generators.letterStrings(12, 20).next();

        reply.text(label + "\"" + line + " " + line + "\n");
        reply.text(line + "\n" + line + "\n");
        var whileOpen = streamed();
        reply.text(line + "\" done ");

        assertAll("a quoted credential over three line ends",
                () -> assertEquals("", whileOpen, "neither the label nor the value is announced"),
                () -> assertEquals(label + "\"" + SecretRedactor.REDACTED + "\n\n\n\" done ", streamed(),
                        "every line of the value is masked"),
                () -> assertEquals(streamed(), stored().text(), "the stored turn holds what was announced"));
    }

    @ParameterizedTest(name = "{0} keeps <{1}>")
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {"Bearer abcdefg|Bearer ",
            "key password=abc|key ", "token sk-|", "ghp_abcde|", "password=\"one~two~thr|", "https://deploy:hunt|",
            "-----BEGIN RSA PRIVATE KEY-----~abc~de|", "Authorization: Bearer abc|Authorization: "})
    @DisplayName("a stop and a failure keep no prefix of a secret the reply was cut in (specified shapes, ~ a line end)")
    void anEndInsideASecretKeepsNoPrefix(String form, String kept) {
        var cut = form.replace('~', '\n');
        var before = Generators.letterStrings(12, 20).next() + " ";
        // the whole stored text is compared: a search for a part of the secret would also find it in the letters before
        var expected = before + (kept == null ? "" : kept);
        reply.text(before + cut);
        reply.stop();
        var stopped = stored().text();

        reply.begin();
        reply.text(before + cut);
        reply.failed("lost");
        var failed = store.turns(chat.chatId(), chat.subject(), chat.scope()).getLast().text();

        assertAll("the text of a reply that ended inside a secret",
                () -> assertEquals(expected, stopped, "the stopped turn ends before the secret"),
                () -> assertEquals(stopped, failed, "a failure keeps what a stop keeps"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Bearer abcdefg,'Bearer '", "token=abc,''", "sk-abcdefg,''"})
    @DisplayName("the cut at the reply bound keeps no prefix of a secret (secrets with a minimum length)")
    void theCutAtTheBoundKeepsNoPrefix(String cut, String kept) {
        var words = "word ".repeat(13_000);
        reply.text(words);
        reply.text(cut);

        reply.text("h".repeat(ChatReply.REPLY_BOUND_BYTES));

        assertAll("a reply cut at its bound",
                () -> assertEquals(ChatTurn.Reason.TOO_LONG, stored().reason(), "the reply failed too long"),
                () -> assertEquals(words + kept, stored().text(), "the text ends before the cut value"));
    }

    @Test
    @DisplayName("the start of a key's BEGIN line of any length is announced only once the line is decided (contract)")
    void aLongBeginLineIsAnnouncedOnceDecided() {
        var words = "word ".repeat(20);
        reply.text("said -----BEGIN " + words);
        var before = streamed();

        reply.text("PRIVATE KEY-----\nbody\n-----END PRIVATE KEY----- the tail ");
        reply.text("goes on ");

        assertAll("a stream with a long BEGIN line",
                () -> assertEquals("said ", before, "the undecided line is held back"),
                () -> assertEquals("said [redacted]\n\n the tail goes on ", streamed(), "the pieces join to the whole text"),
                () -> assertEquals(stored().text(), streamed(), "the stream and the stored turn agree"));
    }

    @Test
    @DisplayName("a BEGIN line that names no key is announced with its first dash (the matched control)")
    void aBeginLineOfProseIsAnnounced() {
        reply.text("-----BEGIN of the word- list ");

        assertEquals("-----BEGIN of the word- list ", streamed(), "prose is not held back");
    }

    @ParameterizedTest(name = "escape {index}")
    @ValueSource(strings = {"\u001b(B", "\u001b7", "\u001bc", "\u001b\u00e4", "\u001b]0;title\u001b[0m", "\u001b[1\u00e4"})
    @DisplayName("an escape the stripper leaves in the text does not hold the stream (the sequences: contract)")
    void anEscapeTheStripperLeavesDoesNotHoldTheStream(String escape) {
        var text = "before " + escape + " after and more ";

        reply.text(text);

        assertAll("a reply holding an escape that is not stripped",
                () -> assertEquals(masked(text), streamed(), "the text after the escape is announced"),
                () -> assertEquals(masked(text), stored().text(), "the stored turn holds the text"));
    }

    @ParameterizedTest(name = "escape {index}")
    @ValueSource(strings = {"\u001b[1;3 ", "\u001b]0;a title ", "\u001b]0;a title\u001b"})
    @DisplayName("the matched control: an escape that can still complete is held (the sequences: contract)")
    void anEscapeThatCanCompleteIsHeld(String escape) {
        reply.text("before pass" + escape);

        assertEquals("before ", streamed(), "the token with the open escape is held");
    }
}
