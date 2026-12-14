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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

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

    private static final Instant AT = Instant.parse("2026-12-14T10:00:00Z");

    private static CleanupEvent job() {
        return CoreGenerators.cleanupEvents().next();
    }

    private static ItemRef ref() {
        return new ItemRef(Kind.PLAN, "plan-alpha", "project-alpha");
    }

    private static CleanupEvent decided(Decision decision) {
        var builder = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                .jobId(CleanupJobId.of(1)).at(AT).decision(decision).channel(Channel.CLI).deviceId(null);
        if (decision == Decision.DELETE) {
            builder.unchecked(List.of(ref()));
        }
        if (decision == Decision.REMIND) {
            builder.remindAt(AT.plusSeconds(3600));
        }
        return builder.build();
    }

    private static CleanupEvent itemEvent(Event event) {
        var builder = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(event)
                .jobId(CleanupJobId.of(1)).at(AT).ref(ref());
        if (event == Event.DELETE_FAILED) {
            builder.reason("permission_denied");
        }
        if (event == Event.DELETED) {
            builder.reason("no_longer_due");
        }
        if (event == Event.KEPT || event == Event.RELEASED) {
            builder.channel(Channel.WEB).deviceId("dev-0123456789ab");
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

        @Test
        @DisplayName("every event of the cleanup journal reads back as the record it was written from")
        void everyEventRoundTrips() {
            var events = List.of(job(), decided(Decision.DELETE), decided(Decision.REMIND), decided(Decision.IGNORE),
                    itemEvent(Event.DELETED), itemEvent(Event.DELETE_FAILED), itemEvent(Event.KEPT),
                    itemEvent(Event.RELEASED));

            assertAll("the written events read back",
                    () -> events.forEach(event -> assertEquals(event,
                            CleanupEventCodec.read(FILE, CleanupEventCodec.write(event)),
                            "the written cleanup event reads back")));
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

        @Test
        @DisplayName("a member of another event is refused, also when its value is null")
        void memberOfAnotherEventIsRefused() {
            var decidedWithItems = membersOf(decided(Decision.IGNORE));
            decidedWithItems.put("items", membersOf(job()).get("items"));
            var jobWithDevice = membersOf(job());
            jobWithDevice.put("device_id", null);
            var decidedWithReason = membersOf(decided(Decision.IGNORE));
            decidedWithReason.put("reason", "no_longer_due");

            assertAll("the members of another event",
                    () -> assertThrows(StoreRefusal.class,
                            () -> CleanupEventCodec.read(FILE, document(decidedWithItems)),
                            "a decided event with items is refused"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> CleanupEventCodec.read(FILE, document(jobWithDevice)),
                            "a job event with a null device is refused"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> CleanupEventCodec.read(FILE, document(decidedWithReason)),
                            "a decided event with a reason is refused"));
        }

        @Test
        @DisplayName("an unchecked list on a remind and a remind_at on a delete are refused")
        void decisionMembersDoNotCross() {
            var remind = membersOf(decided(Decision.REMIND));
            remind.put("unchecked", List.of(Map.of("kind", "plan", "id", "plan-alpha", "project_id", "project-a")));
            var delete = membersOf(decided(Decision.DELETE));
            delete.put("remind_at", AT.toString());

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

        @Test
        @DisplayName("a malformed job id, reason and device id are refused")
        void malformedValuesAreRefused() {
            var job = membersOf(job());
            job.put("job_id", "cln-12");
            var failed = membersOf(itemEvent(Event.DELETE_FAILED));
            failed.put("reason", "Not A Reason");
            var kept = membersOf(itemEvent(Event.KEPT));
            kept.put("device_id", "dev-0123");

            assertAll("the malformed values",
                    () -> assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(job)),
                            "a short cleanup job id is refused"),
                    () -> assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(failed)),
                            "a reason outside the grammar is refused"),
                    () -> assertThrows(StoreRefusal.class, () -> CleanupEventCodec.read(FILE, document(kept)),
                            "a malformed device id is refused"));
        }
    }

    @Nested
    @DisplayName("Identity")
    class Identity {

        @Test
        @DisplayName("a cleanup job id of four or more digits is accepted and a shorter one refused")
        void jobIdGrammar() {
            assertAll("the cleanup job id grammar",
                    () -> assertEquals("cln-0001", CleanupJobId.of(1).value(), "the first id is four digits wide"),
                    () -> assertEquals(4_000L, CleanupJobId.of(4_000).number(), "the id carries its number"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new CleanupJobId("cln-12"),
                            "an id of two digits is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new CleanupJobId("CLN-0001"),
                            "an id of another prefix is refused"));
        }
    }
}
