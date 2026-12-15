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
import java.math.BigInteger;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.Decision;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The cleanup event's codec reads and writes the six events of {@code cleanup-event.schema.json} (PM-ARCH-10): a
 * {@code job} event with its items, a {@code decided} event with its channel and decision, the {@code deleted} and
 * {@code delete_failed} item events, and the {@code kept} and {@code released} events. Every document the codec writes
 * reads back as the same record, and a document the schema does not allow is refused.
 * <p>
 * The member names of the mutations below are the schema's own wire names, which is the contract this test pins.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Cleanup event codec")
class CleanupEventCodecTest {

    /** The file the refusals name; the test's fixture path is the contract of the refusal. */
    private static final Path FILE = Path.of("cleanup.jsonl");

    private static Instant at() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    private static String deviceId() {
        return "dev-" + "%012x".formatted(Generators.longs(0L, 0xFFFF_FFFF_FFFFL).next());
    }

    private static CleanupEvent job() {
        return CoreGenerators.cleanupEvents().next();
    }

    private static ItemRef ref() {
        return new ItemRef(Kind.PLAN, "plan-" + CoreGenerators.lowerCaseWords(3, 8).next(),
                "project-" + CoreGenerators.lowerCaseWords(3, 8).next());
    }

    private static CleanupEvent decided(Decision decision) {
        var at = at();
        var builder = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                .jobId(CleanupJobId.of(Generators.longs(1, 9_999).next())).at(at).decision(decision)
                .channel(Channel.CLI).deviceId(null);
        if (decision == Decision.DELETE) {
            builder.unchecked(List.of(ref()));
        }
        if (decision == Decision.REMIND) {
            builder.remindAt(at.plusSeconds(Generators.longs(1, 86_400).next()));
        }
        return builder.build();
    }

    private static CleanupEvent itemEvent(Event event) {
        var builder = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(event)
                .jobId(CleanupJobId.of(Generators.longs(1, 9_999).next())).at(at()).ref(ref());
        if (event == Event.DELETE_FAILED) {
            builder.reason("permission_denied");
        }
        if (event == Event.DELETED) {
            builder.reason("no_longer_due");
        }
        if (event == Event.KEPT || event == Event.RELEASED) {
            builder.channel(Channel.WEB).deviceId(deviceId());
        }
        return builder.build();
    }

    private static Map<String, Object> membersOf(CleanupEvent event) {
        var members = new LinkedHashMap<String, Object>();
        SchemaParity.document(CleanupEventCodec.write(event))
                .forEach((name, value) -> members.put(String.valueOf(name), value));
        return members;
    }

    private static byte[] document(Map<String, Object> members) {
        return SchemaParity.text(members).getBytes(UTF_8);
    }

    @Nested
    @DisplayName("Round trip")
    class RoundTrip {

        static Stream<Arguments> roundTripEvents() {
            return Stream.of(
                    Arguments.of(Event.JOB.wireName(), job()),
                    Arguments.of(Event.DECIDED.wireName() + " delete", decided(Decision.DELETE)),
                    Arguments.of(Event.DECIDED.wireName() + " remind", decided(Decision.REMIND)),
                    Arguments.of(Event.DECIDED.wireName() + " ignore", decided(Decision.IGNORE)),
                    Arguments.of(Event.DELETED.wireName(), itemEvent(Event.DELETED)),
                    Arguments.of(Event.DELETE_FAILED.wireName(), itemEvent(Event.DELETE_FAILED)),
                    Arguments.of(Event.KEPT.wireName(), itemEvent(Event.KEPT)),
                    Arguments.of(Event.RELEASED.wireName(), itemEvent(Event.RELEASED)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("roundTripEvents")
        @DisplayName("every event of the cleanup journal reads back as the record it was written from")
        void everyEventRoundTrips(String label, CleanupEvent event) {
            assertEquals(event, CleanupEventCodec.read(FILE, CleanupEventCodec.write(event)),
                    "the written cleanup event reads back");
        }

        @Test
        @DisplayName("a job item without a title or outcome reads back with both null")
        void nullItemMembersRoundTrip() {
            var original = job();
            var item = original.items().getFirst();
            var event = original.toBuilder().items(List.of(item.toBuilder().title(null).outcome(null).build()))
                    .build();

            var read = CleanupEventCodec.read(FILE, CleanupEventCodec.write(event));

            assertEquals(event, read, "a null title and outcome stay null");
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("a member outside the closed schema is refused")
        void undeclaredMemberIsRefused() {
            var members = membersOf(job());
            members.put("outside", "not of the schema");

            var refusal = assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(members)),
                    "an undeclared member is refused");

            assertTrue(refusal.getMessage().contains("outside"), "the refusal names the undeclared member");
        }

        @Test
        @DisplayName("a job event without items and a decided event without a decision are refused")
        void requiredMembersAreRefused() {
            var withoutItems = membersOf(job());
            withoutItems.remove("items");
            var withoutDecision = membersOf(decided(Decision.IGNORE));
            withoutDecision.remove("decision");

            assertAll("the missing required members",
                    () -> assertThrows(StoreRefusal.class,
                            () -> CleanupEventCodec.read(FILE, document(withoutItems)),
                            "a job event without items is refused"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> CleanupEventCodec.read(FILE, document(withoutDecision)),
                            "a decided event without decision is refused"));
        }

        static Stream<Arguments> foreignMembers() {
            return Stream.of(
                    Arguments.of("decided-with-items", decidedWithItems()),
                    Arguments.of("job-with-null-device", jobWithNullDevice()),
                    Arguments.of("decided-with-reason", decidedWithReason()));
        }

        private static Map<String, Object> decidedWithItems() {
            var decided = membersOf(decided(Decision.IGNORE));
            decided.put("items", membersOf(job()).get("items"));
            return decided;
        }

        private static Map<String, Object> jobWithNullDevice() {
            var job = membersOf(job());
            job.put("device_id", null);
            return job;
        }

        private static Map<String, Object> decidedWithReason() {
            var decided = membersOf(decided(Decision.IGNORE));
            decided.put("reason", "no_longer_due");
            return decided;
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("foreignMembers")
        @DisplayName("a member of another event is refused, also when its value is null")
        void memberOfAnotherEventIsRefused(String variant, Map<String, Object> members) {
            assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(members)),
                    "the foreign member is refused");
        }

        @Test
        @DisplayName("an unchecked list on a remind and a remind_at on a delete are refused")
        void decisionMembersDoNotCross() {
            var generatedRef = ref();
            var remind = membersOf(decided(Decision.REMIND));
            remind.put("unchecked", List.of(Map.of("kind", generatedRef.kind().wireName(), "id", generatedRef.id(),
                    "project_id", generatedRef.projectId())));
            var delete = membersOf(decided(Decision.DELETE));
            delete.put("remind_at", at().toString());

            assertAll("the decision members",
                    () -> assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(remind)),
                            "a remind with unchecked items is refused"),
                    () -> assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(delete)),
                            "a delete with a remind_at is refused"));
        }

        @Test
        @DisplayName("an undeclared event, decision, kind or duration source is refused")
        void undeclaredEnumerationValuesAreRefused() {
            var event = membersOf(job());
            event.put("event", "archived");
            var decision = membersOf(decided(Decision.IGNORE));
            decision.put("decision", "postpone");

            assertAll("the undeclared values",
                    () -> assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(event)),
                            "an undeclared event is refused"),
                    () -> assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(decision)),
                            "an undeclared decision is refused"));
        }

        static Stream<Arguments> malformedValues() {
            return Stream.of(
                    Arguments.of("short-job-id", jobWithShortId()),
                    Arguments.of("reason-outside-grammar", failedWithBadReason()),
                    Arguments.of("short-device-id", keptWithBadDevice()),
                    Arguments.of("duration-days-overflow", jobWithOverflowingDuration()));
        }

        private static Map<String, Object> jobWithShortId() {
            var job = membersOf(job());
            job.put("job_id", "cln-12");
            return job;
        }

        private static Map<String, Object> failedWithBadReason() {
            var failed = membersOf(itemEvent(Event.DELETE_FAILED));
            failed.put("reason", "Not A Reason");
            return failed;
        }

        private static Map<String, Object> keptWithBadDevice() {
            var kept = membersOf(itemEvent(Event.KEPT));
            kept.put("device_id", "dev-0123");
            return kept;
        }

        private static Map<String, Object> jobWithOverflowingDuration() {
            var members = membersOf(job());
            var items = new ArrayList<Map<String, Object>>();
            for (var element : SchemaParity.array(members.get("items"))) {
                var item = new LinkedHashMap<String, Object>();
                SchemaParity.object(element).forEach((name, value) -> item.put(String.valueOf(name), value));
                item.put("duration_days", 4_294_967_303L);
                items.add(item);
            }
            members.put("items", items);
            return members;
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedValues")
        @DisplayName("a malformed job id, reason, device id or duration is refused")
        void malformedValuesAreRefused(String variant, Map<String, Object> members) {
            assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(members)),
                    "the malformed wire value is refused");
        }

        @Test
        @DisplayName("an oversized item reference id or outcome is refused before writing")
        void oversizedItemFieldsAreRefused() {
            var tooLongId = "i".repeat(CleanupEvent.ItemRef.MAX_ID_LENGTH + 1);
            var item = job().items().getFirst();
            var tooLongOutcome = "o".repeat(CleanupEvent.Item.MAX_OUTCOME_LENGTH + 1);

            assertAll("the item length bounds",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ItemRef(Kind.PLAN, tooLongId, null), "an oversized item id is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> item.toBuilder().outcome(tooLongOutcome).build(),
                            "an oversized item outcome is refused"));
        }
    }

    @Nested
    @DisplayName("Identity")
    class Identity {

        static Stream<Arguments> jobIds() {
            var longId = "cln-1000000000000000000";
            var maxLengthId = "cln-" + "1".repeat(60);
            return Stream.of(
                    Arguments.of("cln-0001", BigInteger.ONE, true),
                    Arguments.of("cln-4000", BigInteger.valueOf(4_000), true),
                    Arguments.of(longId, new BigInteger("1000000000000000000"), true),
                    Arguments.of(maxLengthId, new BigInteger("1".repeat(60)), true),
                    Arguments.of("cln-12", BigInteger.ZERO, false),
                    Arguments.of("CLN-0001", BigInteger.ZERO, false),
                    Arguments.of("cln-" + "1".repeat(61), BigInteger.ZERO, false));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("jobIds")
        @DisplayName("a cleanup job id of four digits up to the length limit is accepted and a shorter one refused")
        void jobIdGrammar(String value, BigInteger number, boolean accepted) {
            if (accepted) {
                assertAll("the cleanup job id grammar",
                        () -> assertEquals(CleanupJobId.of(number).value(), value, "the id has four digits or more"),
                        () -> assertEquals(number, new CleanupJobId(value).number(), "the id carries its number"));
            } else {
                assertThrows(IllegalArgumentException.class, () -> new CleanupJobId(value),
                        "the id grammar is refused");
            }
        }
    }
}
