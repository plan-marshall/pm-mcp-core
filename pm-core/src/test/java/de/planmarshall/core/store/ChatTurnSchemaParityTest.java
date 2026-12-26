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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Kind;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.Finding;
import de.planmarshall.core.store.ChatTurn.Reason;
import de.planmarshall.core.store.ChatTurn.Ref;
import de.planmarshall.core.store.ChatTurn.Status;

/**
 * The codec of a chat turn keeps parity with the schema of Store Schemas § Chat Records, Chat Turn: the members in
 * schema order, every one required, the closed enumerations, the identifier patterns, the format version and the
 * conditionals of a message and of a reply.
 */
@EnableGeneratorController
@DisplayName("Chat turn schema parity")
class ChatTurnSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/chat-turn.schema.json";

    private static Map<?, ?> schema;
    private static Map<?, ?> properties;
    private static Map<?, ?> refSchema;
    private static Map<?, ?> refProperties;

    @BeforeAll
    static void readSchema() {
        schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
        refSchema = SchemaResource.object(SchemaResource.object(properties.get("refs")).get("items"));
        refProperties = SchemaResource.object(refSchema.get("properties"));
    }

    @Test
    @DisplayName("the members of the turn are the schema members in order and every one is required")
    void membersEqualSchema() {
        var expected = names(properties.keySet());

        assertAll(
                () -> assertFalse(expected.isEmpty(), "the schema should declare its members"),
                () -> assertEquals(ChatTurnCodec.MEMBERS, expected,
                        "the codec members should be the schema members"),
                () -> assertEquals(ChatTurnCodec.MEMBERS, names(SchemaResource.array(schema.get("required"))),
                        "every codec member should be required"));
    }

    @Test
    @DisplayName("the reference members match the schema in order and are all required")
    void refMembersEqualSchema() {
        assertAll(
                () -> assertEquals(ChatTurnCodec.REF_MEMBERS, names(refProperties.keySet()),
                        "the ref members should match the schema"),
                () -> assertEquals(ChatTurnCodec.REF_MEMBERS,
                        names(SchemaResource.array(refSchema.get("required"))),
                        "every ref member should be required"),
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the turn object should be closed"),
                () -> assertEquals(Boolean.FALSE, refSchema.get("additionalProperties"),
                        "the ref object should be closed"));
    }

    @Test
    @DisplayName("the enumerations and patterns are those of the schema")
    void valuesEqualSchema() {
        var kinds = enumValues(properties.get("kind"));
        var statuses = enumValues(properties.get("status"));
        var formats = enumValues(properties.get("format"));
        var reasons = enumValues(properties.get("reason")).stream().filter(value -> !"null".equals(value))
                .collect(Collectors.toUnmodifiableSet());
        var refKinds = enumValues(refProperties.get("kind"));
        var schemaKeyPattern = Pattern.compile(
                (String) SchemaResource.object(SchemaResource.object(properties.get("steps")).get("items"))
                        .get("pattern"));

        assertAll(
                () -> assertEquals(wireNames(Kind.values(), Kind::wireName), kinds,
                        "the kinds should be the schema enum"),
                () -> assertEquals(wireNames(Status.values(), Status::wireName), statuses,
                        "the statuses should be the schema enum"),
                () -> assertEquals(wireNames(Format.values(), Format::wireName), formats,
                        "the formats should be the schema enum"),
                () -> assertEquals(wireNames(Reason.values(), Reason::wireName), reasons,
                        "the reasons should be the schema enum"),
                () -> assertEquals(wireNames(Ref.Kind.values(), Ref.Kind::wireName), refKinds,
                        "the ref kinds should be the schema enum"),
                () -> assertEquals(ChatTurn.FORMAT_VERSION,
                        ((Number) SchemaResource.object(properties.get("format_version")).get("const")).intValue(),
                        "the format version should be the schema const"),
                () -> assertEquals(TurnId.MAX_LENGTH,
                        ((Number) SchemaResource.object(properties.get("turn_id")).get("maxLength")).intValue(),
                        "the turn id maximum length should match the schema"),
                () -> assertEquals("^t-[0-9]{4,}(?![\\s\\S])",
                        SchemaResource.object(properties.get("turn_id")).get("pattern"),
                        "the turn id pattern should match the schema"),
                () -> assertEquals("^[a-z][a-z0-9_-]*(\\.[a-z0-9_:-]+)+(?![\\s\\S])", schemaKeyPattern.pattern(),
                        "the step pattern should be the contract grammar"),
                () -> assertTrue(Stream
                                .of("chat.step.tool_call", "a.b.c", "onboard.link.change:language")
                                .allMatch(key -> ChatTurn.MESSAGE_KEY.matcher(key).matches()
                                        && schemaKeyPattern.matcher(key).matches()),
                        "the step patterns should accept the same keys"),
                () -> assertTrue(Stream.of("not a key", "a", "A.b")
                                .noneMatch(key -> ChatTurn.MESSAGE_KEY.matcher(key).matches()
                                        || schemaKeyPattern.matcher(key).matches()),
                        "the step patterns should refuse the same keys"),
                () -> assertFalse(schemaKeyPattern.matcher("chat.step.tool_call\n").matches(),
                        "the schema step pattern should refuse a trailing newline"),
                () -> assertFalse(Pattern.compile("^t-[0-9]{4,}(?![\\s\\S])").matcher("t-0001\n").matches(),
                        "the schema turn pattern should refuse a trailing newline"));
    }

    @Test
    @DisplayName("a written message, reply and failed reply validate against the schema")
    void writtenDocumentsValidate() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var message = ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE).status(Status.RECORDED)
                .format(Format.PLAIN).untrusted(false).model(null).text("hello").reason(null)
                .steps(List.of()).refs(List.of()).clientTurnId("client-1").lines(List.of()).build();
        var reply = ChatTurn.builder().turnId(TurnId.of(2)).kind(Kind.REPLY).status(Status.ANSWERED)
                .format(Format.MARKDOWN).untrusted(false).model("model-a").text("the reply").reason(null)
                .steps(List.of("chat.step.tool_call"))
                .refs(List.of(new Ref(Ref.Kind.ACT, "pause", "plan-x", null))).clientTurnId(null).lines(List.of()).build();
        var failed = ChatTurn.builder().turnId(TurnId.of(3)).kind(Kind.REPLY).status(Status.FAILED)
                .format(Format.PLAIN).untrusted(true).model("model-a").text("so far").reason(Reason.TOO_LONG)
                .steps(List.of()).refs(List.of(new Ref(Ref.Kind.HOLD, null, null, "hold-1")))
                .clientTurnId(null).lines(List.of()).build();

        assertAll(
                () -> assertEquals(List.of(), violations(validator, message),
                        "the written message should validate"),
                () -> assertEquals(List.of(), violations(validator, reply), "the written reply should validate"),
                () -> assertEquals(List.of(), violations(validator, failed),
                        "the written failed reply should validate"));
    }

    @Test
    @DisplayName("the schema refuses a non-plain message, an untrusted markdown reply and misplaced members")
    void conditionalsAreEnforced() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var message = new String(ChatTurnCodec.write(ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE)
                .status(Status.RECORDED).format(Format.PLAIN).untrusted(false).model(null).text("hello")
                .reason(null).steps(List.of()).refs(List.of()).clientTurnId(null).lines(List.of()).build()), UTF_8);
        var reply = new String(ChatTurnCodec.write(ChatTurn.builder().turnId(TurnId.of(2)).kind(Kind.REPLY)
                .status(Status.ANSWERED).format(Format.MARKDOWN).untrusted(false).model("model-a").text("a reply")
                .reason(null).steps(List.of()).refs(List.of()).clientTurnId(null).lines(List.of()).build()), UTF_8);
        var failed = new String(ChatTurnCodec.write(ChatTurn.builder().turnId(TurnId.of(3)).kind(Kind.REPLY)
                .status(Status.FAILED).format(Format.MARKDOWN).untrusted(false).model("model-a").text("a reply")
                .reason(Reason.LOST).steps(List.of()).refs(List.of()).clientTurnId(null).lines(List.of()).build()), UTF_8);
        var messageMarkdown = message.replace("\"format\":\"plain\"", "\"format\":\"markdown\"");
        var untrustedMarkdown = reply.replace("\"untrusted\":false", "\"untrusted\":true");
        var replyWithClient = reply.replace("\"client_turn_id\":null", "\"client_turn_id\":\"client-1\"");
        var failedWithoutReason = failed.replace("\"reason\":\"lost\"", "\"reason\":null");
        var trustedPlain = reply.replace("\"format\":\"markdown\"", "\"format\":\"plain\"");

        assertAll(
                () -> assertFalse(SchemaValidation.validate(validator, messageMarkdown).isEmpty(),
                        "a markdown message should be refused by the schema"),
                () -> assertFalse(SchemaValidation.validate(validator, untrustedMarkdown).isEmpty(),
                        "an untrusted markdown reply should be refused"),
                () -> assertFalse(SchemaValidation.validate(validator, replyWithClient).isEmpty(),
                        "a reply with a client turn id should be refused"),
                () -> assertFalse(SchemaValidation.validate(validator, failedWithoutReason).isEmpty(),
                        "a failed reply without a reason should be refused"),
                () -> assertFalse(SchemaValidation.validate(validator, trustedPlain).isEmpty(),
                        "a trusted plain reply should be refused by the schema"));
    }

    @Test
    @DisplayName("the members and values of a line and of a proposal's state are those of the schema")
    void noticeMembersEqualSchema() {
        var line = SchemaResource.object(SchemaResource.object(properties.get("lines")).get("items"));
        var lineProperties = SchemaResource.object(line.get("properties"));
        var lineRef = SchemaResource.object(SchemaResource.object(
                SchemaResource.object(lineProperties.get("refs")).get("items")).get("properties"));
        var argument = SchemaResource.object(SchemaResource.object(lineProperties.get("args"))
                .get("additionalProperties"));
        var proposal = SchemaResource.object(properties.get("proposal"));
        var proposalProperties = SchemaResource.object(proposal.get("properties"));

        assertAll(
                () -> assertEquals(ChatTurnCodec.LINE_MEMBERS, names(lineProperties.keySet()),
                        "the line members should match the schema"),
                () -> assertEquals(ChatTurnCodec.LINE_MEMBERS, names(SchemaResource.array(line.get("required"))),
                        "every line member should be required"),
                () -> assertEquals(Boolean.FALSE, line.get("additionalProperties"), "the line should be closed"),
                () -> assertEquals(wireNames(NarrativeLine.Key.values(), NarrativeLine.Key::wireName),
                        enumValues(lineProperties.get("key")), "the catalogue should be the schema enum"),
                () -> assertEquals(wireNames(NarrativeLine.Ref.Kind.values(), NarrativeLine.Ref.Kind::wireName),
                        enumValues(lineRef.get("kind")), "the line's ref kinds should be the schema enum"),
                () -> assertEquals(NarrativeLine.VALUE_BOUND, ((Number) argument.get("maxLength")).intValue(),
                        "the bound of a value should be the schema's"),
                () -> assertEquals(ChatTurnCodec.PROPOSAL_MEMBERS, names(proposalProperties.keySet()),
                        "the proposal members should match the schema"),
                () -> assertEquals(ChatTurnCodec.PROPOSAL_MEMBERS,
                        names(SchemaResource.array(proposal.get("required"))),
                        "every proposal member should be required"),
                () -> assertEquals(Boolean.FALSE, proposal.get("additionalProperties"),
                        "the proposal should be closed"),
                () -> assertEquals(wireNames(ProposalOutcome.State.values(), ProposalOutcome.State::wireName),
                        enumValues(proposalProperties.get("state")), "the states should be the schema enum"),
                () -> assertEquals(wireNames(Finding.Key.values(), Finding.Key::wireName),
                        enumValues(proposalProperties.get("finding")).stream().filter(key -> !"null".equals(key))
                                .collect(Collectors.toUnmodifiableSet()), "the findings should be the schema enum"),
                () -> assertEquals(Finding.DETAIL_BOUND, ((Number) SchemaResource
                                .object(proposalProperties.get("detail")).get("maxLength")).intValue(),
                        "the bound of a detail should be the schema's"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"TASK-001", "phase:plan", "a b", "", "line\nbreak", "-lead"})
    @DisplayName("the schema and the record accept the same argument values")
    void argumentValuesAgree(String value) {
        var args = SchemaResource.object(SchemaResource.object(SchemaResource.object(SchemaResource.object(
                properties.get("lines")).get("items")).get("properties")).get("args"));
        var pattern = Pattern.compile((String) SchemaResource.object(args.get("additionalProperties")).get("pattern"));

        assertEquals(NarrativeLine.isValue(value), pattern.matcher(value).find(),
                "both should judge the value the same");
    }

    static Stream<ChatTurn> notices() {
        var at = Instant.parse("2026-12-24T10:00:00Z");
        var turnId = TurnId.of(4);
        var line = NarrativeLine.of(NarrativeLine.Key.TASK_ENDED, at, Map.of("task_id", "TASK-001", "outcome", "done"),
                new NarrativeLine.Ref(NarrativeLine.Ref.Kind.TASK, "TASK-001"));
        return Stream.concat(Stream.of(ChatTurn.notice(turnId, List.of(line), null)),
                Stream.of(new ProposalOutcome(turnId, ProposalOutcome.State.ACCEPTED, null, at),
                        new ProposalOutcome(turnId, ProposalOutcome.State.APPLIED, null, at),
                        new ProposalOutcome(turnId, ProposalOutcome.State.REJECTED, null, at),
                        new ProposalOutcome(turnId, ProposalOutcome.State.REFUSED,
                                new Finding(Finding.Key.CHECK_FAILED, "the check failed"), at),
                        new ProposalOutcome(turnId, ProposalOutcome.State.LAPSED,
                                new Finding(Finding.Key.LAPSED, null), at),
                        new ProposalOutcome(turnId, ProposalOutcome.State.CONFLICT,
                                new Finding(Finding.Key.CHANGED_SINCE, "3"), at),
                        new ProposalOutcome(turnId, ProposalOutcome.State.CONFLICT,
                                new Finding(Finding.Key.ALREADY_QUEUED, null), at))
                        .map(outcome -> ChatTurn.notice(turnId, List.of(), outcome)));
    }

    @ParameterizedTest
    @MethodSource("notices")
    @DisplayName("a written notice validates against the schema")
    void writtenNoticeValidates(ChatTurn notice) {
        assertEquals(List.of(), violations(SchemaValidation.compile(SchemaResource.text(SCHEMA)), notice),
                "the written notice should validate");
    }

    static Stream<Arguments> brokenNotices() {
        var lines = notices().findFirst().orElseThrow();
        var lapsed = notices().filter(turn -> turn.proposal() != null
                && turn.proposal().state() == ProposalOutcome.State.LAPSED).findFirst().orElseThrow();
        return Stream.of(
                Arguments.of("a text", lines, "\"text\":\"\"", "\"text\":\"words\""),
                Arguments.of("a model", lines, "\"model\":null", "\"model\":\"model-a\""),
                Arguments.of("neither lines nor a proposal", lapsed, "\"proposal\":\\{.*", "\"proposal\":null}"),
                Arguments.of("lines of a reply", lines, "\"kind\":\"notice\"", "\"kind\":\"message\""),
                Arguments.of("a sentence as an argument", lines, "\"outcome\":\"done\"",
                        "\"outcome\":\"a sentence\""),
                Arguments.of("a key outside the catalogue", lines, "chat.line.task_ended", "chat.line.task_started"),
                Arguments.of("a finding of another state", lapsed, "\"state\":\"lapsed\"",
                        "\"state\":\"applied\""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("brokenNotices")
    @DisplayName("the schema and the reader both refuse a notice with")
    void brokenNoticeIsRefused(String name, ChatTurn notice, String pattern, String replacement) {
        var broken = new String(ChatTurnCodec.write(notice), UTF_8).replaceFirst(pattern, replacement);
        var bytes = broken.getBytes(UTF_8);
        var file = Path.of("turns.jsonl");

        assertAll(name,
                () -> assertFalse(SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)),
                        broken).isEmpty(), "the schema should refuse the notice"),
                () -> assertThrows(StoreRefusal.class, () -> ChatTurnCodec.read(file, bytes),
                        "the reader should refuse the notice"));
    }

    private static List<String> violations(Schema validator, ChatTurn turn) {
        var written = new String(ChatTurnCodec.write(turn), UTF_8);
        return SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }

    private static Set<String> enumValues(Object declaration) {
        return SchemaResource.array(SchemaResource.object(declaration).get("enum")).stream()
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private static <E extends Enum<E>> Set<String> wireNames(E[] values, Function<E, String> name) {
        return Arrays.stream(values).map(name).collect(Collectors.toUnmodifiableSet());
    }
}
