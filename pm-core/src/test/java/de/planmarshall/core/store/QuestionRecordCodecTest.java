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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.store.QuestionRecord.Answer;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.QuestionRecord.Decision;
import de.planmarshall.core.store.QuestionRecord.Evidence;
import de.planmarshall.core.store.QuestionRecord.EvidenceKind;
import de.planmarshall.core.store.QuestionRecord.Interpretation;
import de.planmarshall.core.store.QuestionRecord.InterpretationResult;
import de.planmarshall.core.store.QuestionRecord.Origin;
import de.planmarshall.core.store.QuestionRecord.QuestionClass;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.core.store.StoreRefusal.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The question record's own guards and the values of its schema (PM-WF-12, PM-IMPL-2): the decision's limit on the
 * evidence it carries, no member that names a deadline or an expiry, and every event and channel found by its wire
 * name. The round trip, the codec's refusals and the members of each event are tested in
 * {@link QuestionRecordRoundTripTest}, {@link QuestionRecordRefusalsTest} and
 * {@link QuestionRecordMembersOnTheirEventsTest}, which share the fixtures of this class. The member names, the event,
 * class, origin, channel and kind wire names, the envelope and the question ids of the set are wire contracts; the
 * texts, the other ids and the instant are generated within the grammar of the record.
 */
@EnableGeneratorController
@DisplayName("Question record codec")
class QuestionRecordCodecTest {

    @BeforeEach
    void reseedFixtures() {
        reseed();
    }

    // Fixture path: the file a refusal names.
    static final Path FILE = Path.of("/base/projects/pm-mcp-core/plans/a-plan/questions.jsonl");

    /** A word in a member name that names a deadline or an expiry, found anywhere in the name. */
    private static final Pattern TIMED_NAME = Pattern.compile("deadline|expir|timeout|ttl|due");

    /** The envelope of a part, kept as the exact text of one object; the space shows it is written back verbatim. */
    static final String ENVELOPE = "{\"part\": 1,\"options\":[\"keep\",\"drop\"]}";

    // The drawn fixture values are assigned by reseed(), which every test class that shares this hub calls from its
    // @BeforeEach, so they are drawn inside the seed of the running test and a replay reproduces them.
    /** The decision title, with punctuation, a quote and a backslash, so the round trip keeps its escapes. */
    static String TITLE;
    static String HEADER;
    static Instant AT;
    static String EVIDENCE_REF;
    static String SOURCE_ENTITY;
    static String PLAN_TASK_ID;
    static String ASKING_ROLE;
    static String PHASE;
    static String ADJUDICATION_ID;
    static String ANSWER_DECISION_ID;
    static String BRANCH_KEY;
    static String WITHDRAW_REASON;
    static String CANCEL_REASON;
    static String DECISION_JSON;
    static String CHOSEN_JSON;

    /** Draws the fixture values of one test, inside the seed the generator controller set for it. */
    static void reseed() {
        AT = Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next());
        TITLE = text(3);
        HEADER = text(5);
        EVIDENCE_REF = CoreGenerators.lowerCaseWords(3, 12).next() + "/"
                + CoreGenerators.lowerCaseWords(3, 12).next() + ".xml";
        SOURCE_ENTITY = id("TASK-%03d", Generators.integers(0, 999).next());
        PLAN_TASK_ID = id("TASK-%04d", Generators.integers(0, 9999).next());
        ASKING_ROLE = CoreGenerators.lowerCaseWords(2, 32).next();
        PHASE = Generators.integers(1, 6).next() + "-" + CoreGenerators.lowerCaseWords(3, 12).next();
        ADJUDICATION_ID = id("D-%04d", Generators.integers(0, 9999).next());
        ANSWER_DECISION_ID = id("D-%05d", Generators.integers(0, 99_999).next());
        BRANCH_KEY = CoreGenerators.lowerCaseWords(2, 32).next();
        WITHDRAW_REASON = CoreGenerators.lowerCaseWords(3, 20).next();
        CANCEL_REASON = CoreGenerators.lowerCaseWords(3, 20).next() + "_"
                + CoreGenerators.lowerCaseWords(3, 20).next();
        DECISION_JSON = decisionJson(json(TITLE));
        CHOSEN_JSON = "{\"kind\":\"chosen\",\"branch_keys\":[" + json(BRANCH_KEY) + "],\"value\":null,"
                + "\"own_words\":null,\"note\":null,\"interpretation\":null,\"after_chat\":false}";
    }

    /** Drops every drawn fixture value: the guard of the consumers, which must reseed before they read. */
    static void clearFixtures() {
        TITLE = null;
        HEADER = null;
        AT = null;
        EVIDENCE_REF = null;
        SOURCE_ENTITY = null;
        PLAN_TASK_ID = null;
        ASKING_ROLE = null;
        PHASE = null;
        ADJUDICATION_ID = null;
        ANSWER_DECISION_ID = null;
        BRANCH_KEY = null;
        WITHDRAW_REASON = null;
        CANCEL_REASON = null;
        DECISION_JSON = null;
        CHOSEN_JSON = null;
    }

    /** Refuses a read from a consumer that read the hub before its reseed, naming the missing call. */
    private static void requireSeeded() {
        if (AT == null) {
            throw new IllegalStateException(
                    "the question record fixture hub is unseeded: call QuestionRecordCodecTest.reseed() first");
        }
    }

    @Test
    @DisplayName("refuses to read the hub before its reseed")
    void unseededHubRefused() {
        clearFixtures();

        var refusal = assertThrows(IllegalStateException.class, () -> QuestionRecordCodecTest.asked("Q-001", "Q-001"),
                "an unseeded hub refuses a question record");

        assertTrue(refusal.getMessage().contains("call QuestionRecordCodecTest.reseed()"),
                "the refusal names the missing reseed");
    }

    /** @return the number formatted into the identifier pattern with ASCII digits, whatever the host's locale */
    static String id(String pattern, int number) {
        return String.format(Locale.ROOT, pattern, number);
    }

    /** @return generated words with spaces, punctuation, a quoted word and a backslash */
    static String text(int words) {
        var text = IntStream.range(0, words).mapToObj(index -> Generators.letterStrings(1, 8).next())
                .collect(Collectors.joining(", "));
        return text + " \"" + Generators.letterStrings(1, 8).next() + "\" \\ " + Generators.letterStrings(1, 8).next()
                + "?";
    }

    /** @return the text as a JSON string, its quotes and backslashes escaped */
    static String json(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** @return the decision as it is written, with the given JSON value as its title */
    static String decisionJson(String title) {
        requireSeeded();
        return "{\"title\":" + title + ",\"header\":" + json(HEADER) + ",\"description\":\"\",\"evidence\":[{\"kind\":"
                + "\"file\",\"ref\":" + json(EVIDENCE_REF) + "}],\"reversibility\":\"reversible\"}";
    }

    static Decision decision() {
        requireSeeded();
        return new Decision(TITLE, HEADER, "", List.of(new Evidence(EvidenceKind.FILE, EVIDENCE_REF, null)),
                Reversibility.REVERSIBLE);
    }

    /** @return the asked line of a question of the set, asked by a plan task; the decision on the first question */
    static QuestionRecord asked(String questionId, String questionSet) {
        requireSeeded();
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionClass.TASK).origin(Origin.MODEL).sourceEntity(SOURCE_ENTITY)
                .askingRole(ASKING_ROLE).phase(PHASE).questionSet(questionSet).planTaskId(PLAN_TASK_ID)
                .revision(1).decision(questionId.equals(questionSet) ? decision() : null).envelope(ENVELOPE).at(AT)
                .build();
    }

    static QuestionRecord revised(String questionId, int revision) {
        requireSeeded();
        return QuestionRecord.builder().event(QuestionEvent.REVISED).questionId(questionId).revision(revision)
                .envelope(ENVELOPE).at(AT).build();
    }

    static QuestionRecord adjudicated(String questionId, int revision) {
        requireSeeded();
        return QuestionRecord.builder().event(QuestionEvent.ADJUDICATED).questionId(questionId).revision(revision)
                .decisionId(ADJUDICATION_ID).at(AT).build();
    }

    static QuestionRecord delivered(String questionId, int revision) {
        requireSeeded();
        return QuestionRecord.builder().event(QuestionEvent.DELIVERED).questionId(questionId).revision(revision)
                .at(AT).build();
    }

    /** @return an answer from the terminal client that took the option {@link #BRANCH_KEY} */
    static QuestionRecord answered(String questionId, int revision) {
        requireSeeded();
        return QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId(questionId).revision(revision)
                .decisionId(ANSWER_DECISION_ID).answer(new Answer(AnswerKind.CHOSEN, List.of(BRANCH_KEY), null, null,
                null, null, false, null))
                .channel(QuestionChannel.CLI).at(AT).build();
    }

    static QuestionRecord withdrawn(String questionId) {
        requireSeeded();
        return QuestionRecord.builder().event(QuestionEvent.WITHDRAWN).questionId(questionId).reason(WITHDRAW_REASON)
                .at(AT).build();
    }

    static QuestionRecord cancelled(String questionId) {
        requireSeeded();
        return QuestionRecord.builder().event(QuestionEvent.CANCELLED).questionId(questionId).reason(CANCEL_REASON)
                .at(AT).build();
    }

    /** @return the members of the asked line of {@code Q-001}, each with its JSON value, in the order of the schema */
    static Map<String, String> askedMembers() {
        requireSeeded();
        var members = new LinkedHashMap<String, String>();
        members.put("format_version", "1");
        members.put("event", "\"asked\"");
        members.put("question_id", "\"Q-001\"");
        members.put("class", "\"task\"");
        members.put("origin", "\"model\"");
        members.put("source_entity", json(SOURCE_ENTITY));
        members.put("asking_role", json(ASKING_ROLE));
        members.put("phase", json(PHASE));
        members.put("question_set", "\"Q-001\"");
        members.put("plan_task_id", json(PLAN_TASK_ID));
        members.put("revision", "1");
        members.put("decision", DECISION_JSON);
        members.put("envelope", ENVELOPE);
        members.put("at", json(AT.toString()));
        return members;
    }

    /** @return the members of the answered line of {@code Q-001} at revision 1, in the order of the schema */
    static Map<String, String> answeredMembers() {
        requireSeeded();
        var members = new LinkedHashMap<String, String>();
        members.put("format_version", "1");
        members.put("event", "\"answered\"");
        members.put("question_id", "\"Q-001\"");
        members.put("revision", "1");
        members.put("decision_id", json(ANSWER_DECISION_ID));
        members.put("answer", CHOSEN_JSON);
        members.put("channel", "\"cli\"");
        members.put("device_id", "null");
        members.put("at", json(AT.toString()));
        return members;
    }

    static Map<String, String> deliveredMembers() {
        requireSeeded();
        var members = new LinkedHashMap<String, String>();
        members.put("format_version", "1");
        members.put("event", "\"delivered\"");
        members.put("question_id", "\"Q-001\"");
        members.put("revision", "1");
        members.put("at", json(AT.toString()));
        return members;
    }

    static byte[] document(Map<String, String> members) {
        return members.entrySet().stream().map(member -> "\"" + member.getKey() + "\":" + member.getValue())
                .collect(Collectors.joining(",", "{", "}")).getBytes(UTF_8);
    }

    static StoreRefusal assertRefused(Map<String, String> members) {
        var document = document(members);
        var refusal = assertThrows(StoreRefusal.class, () -> QuestionRecordCodec.read(FILE, document),
                "the codec should refuse the question line");
        assertAll(
                () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal should be unreadable"),
                () -> assertEquals(FILE, refusal.file(), "the refusal should name the file of the line"),
                () -> assertTrue(refusal.getMessage().contains(FILE.toString()), "the message names the file"));
        return refusal;
    }

    /** One event of the round trip: the discriminator the provider streams and the test builds the record from. */
    enum Event {
        ASKED_FIRST("asked, first question of the set"),
        ASKED_FURTHER("asked, a further part of the set"),
        ASKED_BY_SERVER("asked by the server, outside a plan"),
        REVISED("revised, with the decision"),
        ADJUDICATED("adjudicated"),
        DELIVERED("delivered"),
        ANSWERED_TERMINAL("answered from the terminal client"),
        ANSWERED_WEB("answered from the web, creating an amendment"),
        ANSWERED_INTERPRETED("answered by interpretation, with a number"),
        ANSWERED_QUORUM("answered with a text by the quorum"),
        WITHDRAWN_WITHOUT_REASON("withdrawn without a reason"),
        CANCELLED("cancelled");

        private final String label;

        Event(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    static Stream<Event> everyEvent() {
        return Stream.of(Event.values());
    }

    /**
     * @param event the event the provider named
     * @return the record the event names, built from the statics the consumer's {@code @BeforeEach} seeded
     */
    static QuestionRecord event(Event event) {
        return switch (event) {
            case ASKED_FIRST -> asked("Q-001", "Q-001");
            case ASKED_FURTHER -> asked("Q-002", "Q-001");
            case ASKED_BY_SERVER -> asked("Q-001", "Q-001").toBuilder()
                    .questionClass(QuestionClass.SETUP).origin(Origin.SERVER)
                    .sourceEntity(CoreGenerators.lowerCaseWords(3, 20).next())
                    .askingRole(null).phase(null).planTaskId(null).build();
            case REVISED -> revised("Q-001", 2).toBuilder().decision(decision()).build();
            case ADJUDICATED -> adjudicated("Q-001", 1);
            case DELIVERED -> delivered("Q-001", 3);
            case ANSWERED_TERMINAL -> answered("Q-001", 1);
            case ANSWERED_WEB -> answered("Q-001", 1).toBuilder()
                    .channel(QuestionChannel.WEB)
                    .deviceId("dev-%012x".formatted(Generators.longs(0, 0xFFFF_FFFF_FFFFL).next()))
                    .amendmentId("A-" + Generators.integers(1, 9999).next()).build();
            case ANSWERED_INTERPRETED -> answered("Q-001", 1).toBuilder()
                    .answer(interpretedAnswer()).build();
            case ANSWERED_QUORUM -> answered("Q-001", 1).toBuilder()
                    .channel(QuestionChannel.QUORUM).answer(new Answer(AnswerKind.CHOSEN, List.of(),
                    new AnswerValue.Text(text(2)), null, null, null, false, null)).build();
            case WITHDRAWN_WITHOUT_REASON -> withdrawn("Q-001").toBuilder().reason(null).build();
            case CANCELLED -> cancelled("Q-001");
        };
    }

    /** @return the interpreted answer of the number variant, drawn inside the consumer's seed */
    private static Answer interpretedAnswer() {
        requireSeeded();
        return new Answer(AnswerKind.INTERPRETED, List.of(BRANCH_KEY), new AnswerValue.Numeric(
                        BigDecimal.valueOf(Generators.integers(0, 100_000).next(), 2)), text(4), text(2),
                new Interpretation(InterpretationResult.OPTION_WITH_CONDITION, text(3),
                        List.of(Generators.letterStrings(1, 40).next()),
                        "qt-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next())),
                false, null);
    }

    @Test
    @DisplayName("a decision carries at most 50 pieces of evidence: 50 are kept, a list of 51 is refused"
            + " (the message is the contract)")
    void evidenceCount() {
        var fifty = IntStream.rangeClosed(1, 50)
                .mapToObj(index -> new Evidence(EvidenceKind.FILE, CoreGenerators.lowerCaseWords(1, 20).next(), null))
                .toList();
        var fiftyOne = IntStream.rangeClosed(1, 51)
                .mapToObj(index -> new Evidence(EvidenceKind.FILE, CoreGenerators.lowerCaseWords(1, 20).next(), null))
                .toList();
        var title = CoreGenerators.lowerCaseWords(1, 120).next();
        var header = CoreGenerators.lowerCaseWords(1, 300).next();

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> new Decision(title, header, "", fiftyOne, Reversibility.REVERSIBLE),
                "a decision with 51 pieces should be refused");

        assertAll(
                () -> assertEquals("A decision has at most 50 pieces of evidence, not 51", thrown.getMessage(),
                        "the refusal should name the limit and count"),
                () -> assertEquals(50, new Decision(title, header, "", fifty, Reversibility.REVERSIBLE)
                        .evidence().size(), "a decision should keep its 50 pieces"));
    }

    @Test
    @DisplayName("no member of the schema names a deadline or an expiry, and no event closes a question by time")
    void noDeadline() {
        var timed = QuestionRecordCodec.DECLARED_FIELDS.stream()
                .filter(field -> TIMED_NAME.matcher(field.toLowerCase(Locale.ROOT)).find())
                .toList();

        assertAll(
                () -> assertEquals(List.of(), timed, "no declared member should name a deadline"),
                () -> assertTrue(QuestionRecordCodec.DECLARED_FIELDS.containsAll(QuestionRecordCodec.REQUIRED_BY_EVENT
                                .values().stream().flatMap(List::stream).toList()),
                        "every required member should be declared"),
                () -> assertEquals(EnumSet.of(QuestionEvent.ANSWERED, QuestionEvent.WITHDRAWN,
                        QuestionEvent.CANCELLED), EnumSet.copyOf(Stream.of(QuestionEvent.values())
                        .filter(QuestionEvent::closes).toList()), "only the three closing events should close"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(QuestionEvent.class)
    @DisplayName("every event and channel is found by its wire name, and an unknown name by none (wire names)")
    void wireNames(QuestionEvent event) {
        assertAll(
                () -> assertEquals(event, QuestionEvent.fromWireName(event.wireName()).orElseThrow(),
                        "the event should be found by its wire name"),
                () -> assertTrue(QuestionEvent.fromWireName("expired").isEmpty(),
                        "no event should be named expired"),
                () -> assertEquals(QuestionChannel.QUORUM, QuestionChannel.fromWireName("quorum").orElseThrow(),
                        "the quorum channel should be found by name"),
                () -> assertTrue(QuestionChannel.fromWireName("mail").isEmpty(),
                        "no channel should be named mail"),
                () -> assertEquals(AnswerKind.OWN_OPTION, QuestionRecord.fromWireName(AnswerKind.class, "own_option")
                        .orElseThrow(), "the own option kind should be found by name"),
                () -> assertTrue(QuestionRecord.fromWireName(Origin.class, "MODEL").isEmpty(),
                        "a constant name is no wire name of an origin"));
    }

    @Test
    @DisplayName("refuses a stored question line of the removed class init, naming the class (wire contract)")
    void removedQuestionClassInit() {
        var members = askedMembers();
        members.remove("plan_task_id");
        members.put("class", "\"init\"");

        var refusal = assertRefused(members);

        assertTrue(refusal.getMessage().contains("init"), "the refusal should name the removed class");
    }

    @Test
    @DisplayName("reads the same line with the class review, which needs no plan task (wire contract)")
    void anotherClassWithoutPlanTaskReads() {
        var members = askedMembers();
        members.remove("plan_task_id");
        members.put("class", "\"review\"");

        var question = QuestionRecordCodec.read(FILE, document(members));

        assertEquals(QuestionClass.REVIEW, question.questionClass(),
                "the review class should read without a plan task");
    }
}
