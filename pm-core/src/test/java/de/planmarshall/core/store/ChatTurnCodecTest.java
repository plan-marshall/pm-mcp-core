/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Kind;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.Finding;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.State;
import de.planmarshall.core.store.ChatTurn.Reason;
import de.planmarshall.core.store.ChatTurn.Ref;
import de.planmarshall.core.store.ChatTurn.Status;
import de.planmarshall.core.store.NarrativeLine.Key;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The codec and the record rules of a chat turn: every member round-trips, the writer emits the schema's order and
 * the reader refuses anything outside the closed shape.
 */
@EnableGeneratorController
@DisplayName("Chat turn codec")
class ChatTurnCodecTest {

    private final Path file = Path.of("chat", "turns-chat-0123456789abcdef.jsonl");

    private final Instant at = Instant.ofEpochMilli(Generators.longs(1_700_000_000_000L, 1_800_000_000_000L).next());

    private String text() {
        return CoreGenerators.lowerCaseWords(2, 5).next() + " " + CoreGenerators.lowerCaseWords(2, 5).next();
    }

    @Test
    @DisplayName("a message turn with every member round-trips through the codec")
    void messageTurnRoundTrips() {
        var clientTurnId = Generators.letterStrings(8, 20).next();
        var turn = ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE).status(Status.RECORDED)
                .format(Format.PLAIN).untrusted(false).model(null).text(text()).reason(null)
                .steps(List.of("chat.step.tool_call")).refs(List.of()).clientTurnId(clientTurnId).lines(List.of()).build();

        var read = ChatTurnCodec.read(file, ChatTurnCodec.write(turn));

        assertEquals(turn, read, "the message turn should round-trip unchanged");
    }

    @Test
    @DisplayName("a reply turn with steps, refs and a model round-trips through the codec")
    void replyTurnRoundTrips() {
        var model = CoreGenerators.lowerCaseWords(2, 6).next();
        var turn = ChatTurn.builder().turnId(TurnId.of(12)).kind(Kind.REPLY).status(Status.ANSWERED)
                .format(Format.MARKDOWN).untrusted(false).model(model).text(text()).reason(null)
                .steps(List.of("chat.step.tool_call", "chat.step.file_changed"))
                .refs(List.of(new Ref(Ref.Kind.ACT, "pause", "plan-x", null),
                        new Ref(Ref.Kind.HOLD, null, null, "hold-1")))
                .clientTurnId(null).lines(List.of()).build();

        var read = ChatTurnCodec.read(file, ChatTurnCodec.write(turn));

        assertEquals(turn, read, "the reply turn should round-trip unchanged");
    }

    @Test
    @DisplayName("a failed untrusted reply keeps its reason and plain text through the codec")
    void failedTurnRoundTrips() {
        var turn = ChatTurn.builder().turnId(TurnId.of(3)).kind(Kind.REPLY).status(Status.FAILED)
                .format(Format.PLAIN).untrusted(true).model(null).text(text()).reason(Reason.TOO_LONG)
                .steps(List.of()).refs(List.of()).clientTurnId(null).lines(List.of()).build();

        var read = ChatTurnCodec.read(file, ChatTurnCodec.write(turn));

        assertAll(
                () -> assertEquals(turn, read, "the failed turn should round-trip unchanged"),
                () -> assertEquals(Reason.TOO_LONG, read.reason(), "the failed turn should keep its reason"));
    }

    @Test
    @DisplayName("a notice keeps its lines, their arguments and references through the codec")
    void noticeOfLinesRoundTrips() {
        var line = NarrativeLine.of(Key.DECISION_ANSWERED, at, Map.of("id", "Q-001", "channel", "web", "device",
                "dev-0123456789ab"), new NarrativeLine.Ref(NarrativeLine.Ref.Kind.DECISION, "Q-001"));
        var turn = ChatTurn.notice(TurnId.of(4), List.of(line, phaseChanged()), null);

        assertEquals(turn, ChatTurnCodec.read(file, ChatTurnCodec.write(turn)),
                "the notice of lines should round-trip");
    }

    static Stream<Arguments> outcomes() {
        return Stream.of(Arguments.of(State.ACCEPTED, null), Arguments.of(State.APPLIED, null),
                Arguments.of(State.REJECTED, null),
                Arguments.of(State.REFUSED, new Finding(Finding.Key.CHECK_FAILED, "the \"check\" failed")),
                Arguments.of(State.LAPSED, new Finding(Finding.Key.LAPSED, null)),
                Arguments.of(State.CONFLICT, new Finding(Finding.Key.CHANGED_SINCE, "3")),
                Arguments.of(State.CONFLICT, new Finding(Finding.Key.ALREADY_QUEUED, null)));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("outcomes")
    @DisplayName("a notice keeps the state of a proposal and its finding through the codec")
    void noticeOfAProposalRoundTrips(State state, Finding finding) {
        var turn = ChatTurn.notice(TurnId.of(4), List.of(), new ProposalOutcome(TurnId.of(2), state, finding, at));

        assertEquals(turn, ChatTurnCodec.read(file, ChatTurnCodec.write(turn)),
                "the notice of a proposal should round-trip");
    }

    static Stream<Arguments> malformed() {
        return Stream.of(
                Arguments.of("another version", "\"format_version\":1", "\"format_version\":2"),
                Arguments.of("an undeclared field", "\"kind\":", "\"extra\":1,\"kind\":"),
                Arguments.of("a duplicate field", "\"kind\":\"message\",", "\"kind\":\"message\",\"kind\":\"reply\","),
                Arguments.of("a status outside the schema", "\"recorded\"", "\"weird\""),
                Arguments.of("a missing member", "\"steps\":\\[],", ""),
                Arguments.of("a text that is no string", "\"text\":\"[^\"]*\"", "\"text\":7"),
                Arguments.of("a text that is null", "\"text\":\"[^\"]*\"", "\"text\":null"),
                Arguments.of("content after the document", "$", "{}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformed")
    @DisplayName("the reader refuses a document with")
    void readerRefusesMalformedDocuments(String name, String pattern, String replacement) {
        var valid = new String(ChatTurnCodec.write(valid().build()), UTF_8).strip();
        var broken = valid.replaceFirst(pattern, replacement).getBytes(UTF_8);

        assertDoesNotThrow(() -> ChatTurnCodec.read(file, valid.getBytes(UTF_8)), "the control should be read");
        assertThrows(StoreRefusal.class, () -> ChatTurnCodec.read(file, broken), "it should be refused: " + name);
    }

    static Stream<Arguments> refusedTurns() {
        var message = valid();
        return Stream.of(
                Arguments.of("a markdown message", valid().format(Format.MARKDOWN)),
                Arguments.of("an untrusted message", valid().untrusted(true)),
                Arguments.of("a model on a message", valid().model("model-x")),
                Arguments.of("a step that is no message key", valid().steps(List.of("not a key"))),
                Arguments.of("an untrusted markdown reply", reply().untrusted(true)),
                Arguments.of("a trusted plain reply", reply().format(Format.PLAIN)),
                Arguments.of("a failed reply without its reason", reply().status(Status.FAILED)),
                Arguments.of("a reason on an answered reply", reply().reason(Reason.LOST)),
                Arguments.of("a client turn id on a reply", reply().clientTurnId("client-1")),
                Arguments.of("lines on a message", message.lines(List.of(phaseChanged()))),
                Arguments.of("a proposal on a reply", reply().proposal(applied())),
                Arguments.of("nothing in a notice", notice().lines(List.of())),
                Arguments.of("lines and a proposal in a notice", notice().proposal(applied())),
                Arguments.of("a text in a notice", notice().text("words")),
                Arguments.of("a model on a notice", notice().model("model-x")),
                Arguments.of("steps in a notice", notice().steps(List.of("chat.step.tool_call"))),
                Arguments.of("references in a notice", notice().refs(List.of(new Ref(Ref.Kind.HOLD, null, null, "h")))),
                Arguments.of("an untrusted notice", notice().untrusted(true)),
                Arguments.of("a markdown notice", notice().format(Format.MARKDOWN)),
                Arguments.of("a notice being written", notice().status(Status.STREAMING)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedTurns")
    @DisplayName("the record refuses")
    void recordRefuses(String name, ChatTurn.ChatTurnBuilder turn) {
        assertThrows(IllegalArgumentException.class, turn::build, "it should be refused: " + name);
    }

    static Stream<Arguments> misplacedRefMembers() {
        return Stream.of(Arguments.of(Ref.Kind.ACT, "pause", "plan-x", "hold-1"),
                Arguments.of(Ref.Kind.HOLD, null, null, null), Arguments.of(Ref.Kind.HOLD, "pause", null, "hold-1"));
    }

    @ParameterizedTest
    @MethodSource("misplacedRefMembers")
    @DisplayName("a reference refuses the members of the other kind and a missing one of its own")
    void refRefusesMisplacedMembers(Ref.Kind kind, String act, String subject, String id) {
        assertThrows(IllegalArgumentException.class, () -> new Ref(kind, act, subject, id),
                "the reference should be refused");
    }

    static Stream<Arguments> misplacedFindings() {
        return Stream.of(Arguments.of(State.APPLIED, new Finding(Finding.Key.LAPSED, null)),
                Arguments.of(State.REFUSED, null), Arguments.of(State.LAPSED, null),
                Arguments.of(State.LAPSED, new Finding(Finding.Key.ALREADY_QUEUED, null)),
                Arguments.of(State.CONFLICT, new Finding(Finding.Key.CHECK_FAILED, "a check failed")));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("misplacedFindings")
    @DisplayName("a proposal's state refuses a finding that is not its own")
    void outcomeRefusesForeignFinding(State state, Finding finding) {
        var turnId = TurnId.of(2);
        assertThrows(IllegalArgumentException.class, () -> new ProposalOutcome(turnId, state, finding, at),
                "the finding should be refused");
    }

    @Test
    @DisplayName("a finding refuses a missing, a blank, a too long and a needless detail")
    void findingRefusesItsDetail() {
        var tooLong = "x".repeat(Finding.DETAIL_BOUND + 1);
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new Finding(Finding.Key.CHECK_FAILED, null),
                        "a failed check should need its detail"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Finding(Finding.Key.CHECK_FAILED, " "),
                        "a blank detail should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Finding(Finding.Key.CHECK_FAILED, tooLong), "a longer detail should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Finding(Finding.Key.LAPSED, "detail"),
                        "a lapse should take no detail"));
    }

    private static ProposalOutcome applied() {
        return new ProposalOutcome(TurnId.of(2), State.APPLIED, null, Instant.EPOCH);
    }

    private static NarrativeLine phaseChanged() {
        return NarrativeLine.of(Key.PHASE_CHANGED, Instant.EPOCH, Map.of("phase", "execute"));
    }

    private static ChatTurn.ChatTurnBuilder valid() {
        return ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE).status(Status.RECORDED)
                .format(Format.PLAIN).untrusted(false).text("message").steps(List.of()).refs(List.of())
                .lines(List.of());
    }

    private static ChatTurn.ChatTurnBuilder reply() {
        return valid().kind(Kind.REPLY).status(Status.ANSWERED).format(Format.MARKDOWN);
    }

    private static ChatTurn.ChatTurnBuilder notice() {
        return ChatTurn.notice(TurnId.of(1), List.of(phaseChanged()), null).toBuilder();
    }
}
