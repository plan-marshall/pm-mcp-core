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
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.ReportEvent.Event;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The report event's codec reads and writes the three events of {@code report-event.schema.json} (PM-WF-21): a
 * {@code report} event with its identity, kind, origin, texts and both instants, a {@code read} event naming the ids a
 * device marked read, and a {@code deleted} event of the cleanup. Every document the codec writes reads back as the
 * same record, and a document the schema does not allow is refused.
 * <p>
 * The member names of the mutations below are the schema's own wire names, which is the contract this test pins.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Report event codec")
class ReportEventCodecTest {

    /** The file the refusals name; the test's fixture path is the contract of the refusal. */
    private static final Path FILE = Path.of("reports.jsonl");

    private static ReportEvent report() {
        return CoreGenerators.reportEvents().next();
    }

    private static ReportEvent read() {
        return ReportEvent.builder()
                .formatVersion(ReportEvent.FORMAT_VERSION)
                .event(Event.READ)
                .at(Instant.parse("2026-12-12T10:00:00Z"))
                .reportIds(List.of(ReportId.of(1), ReportId.of(2)))
                .channel(ReportChannel.CLI)
                .deviceId(null)
                .build();
    }

    private static ReportEvent unread() {
        return read().toBuilder().event(Event.UNREAD).channel(ReportChannel.WEB).deviceId("dev-0123456789ab").build();
    }

    private static ReportEvent deleted() {
        return ReportEvent.builder()
                .formatVersion(ReportEvent.FORMAT_VERSION)
                .event(Event.DELETED)
                .at(Instant.parse("2026-12-12T11:00:00Z"))
                .reportIds(List.of(ReportId.of(1), ReportId.of(2)))
                .jobId("cln-0007")
                .lastReportId(ReportId.of(5))
                .build();
    }

    private static Map<String, Object> membersOf(ReportEvent event) {
        var members = new LinkedHashMap<String, Object>();
        SchemaParity.document(ReportEventCodec.write(event))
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
        @DisplayName("a report event reads back as the record it was written from")
        void reportRoundTrips() {
            var event = report();

            var read = ReportEventCodec.read(FILE, ReportEventCodec.write(event));

            assertEquals(event, read, "the written report event reads back");
        }

        @Test
        @DisplayName("a read event reads back as the record it was written from")
        void readRoundTrips() {
            var event = read();

            var read = ReportEventCodec.read(FILE, ReportEventCodec.write(event));

            assertEquals(event, read, "the written read event reads back");
        }

        @Test
        @DisplayName("an unread event reads back as the record it was written from, with a device and without one")
        void unreadRoundTrips() {
            var web = unread();
            var cli = unread().toBuilder().channel(ReportChannel.CLI).deviceId(null).build();

            assertAll("the unread events",
                    () -> assertEquals(web, ReportEventCodec.read(FILE, ReportEventCodec.write(web)),
                            "the written web event reads back"),
                    () -> assertEquals(cli, ReportEventCodec.read(FILE, ReportEventCodec.write(cli)),
                            "the written CLI event reads back"),
                    // contract: the name of the event in the document
                    () -> assertEquals("unread", membersOf(web).get("event"), "the event has its wire name"));
        }

        @Test
        @DisplayName("a deleted event reads back as the record it was written from")
        void deletedRoundTrips() {
            var event = deleted();

            var read = ReportEventCodec.read(FILE, ReportEventCodec.write(event));

            assertEquals(event, read, "the written deleted event reads back");
        }

        @Test
        @DisplayName("a report event without a detail reads back with a null detail")
        void nullDetailRoundTrips() {
            var project = "project-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var plan = "plan-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var event = ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.REPORT)
                    .at(Instant.parse("2026-12-12T09:00:00Z"))
                    .reportId(ReportId.of(3))
                    .kind(ReportKind.PLAN_STARTED)
                    .from(ReportFrom.plan(project, plan))
                    .subject(new ReportText(ReportKind.PLAN_STARTED.subjectKey(), Map.of("plan_id", plan)))
                    .body(new ReportText(ReportKind.PLAN_STARTED.bodyKey(), Map.of()))
                    .createdAt(Instant.parse("2026-12-12T08:59:00Z"))
                    .sentAt(Instant.parse("2026-12-12T09:00:00Z"))
                    .detail(null)
                    .build();

            var read = ReportEventCodec.read(FILE, ReportEventCodec.write(event));

            assertEquals(event, read, "a null detail stays a null detail");
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("a member outside the closed schema is refused")
        void undeclaredMemberIsRefused() {
            var members = membersOf(report());
            members.put("outside", "not of the schema");

            var refusal = assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(members)),
                    "an undeclared member is refused");

            assertTrue(refusal.getMessage().contains("outside"), "the refusal names the undeclared member");
        }

        @Test
        @DisplayName("a report event without its subject is refused")
        void missingRequiredMemberIsRefused() {
            var members = membersOf(report());
            members.remove("subject");

            assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(members)),
                    "a report event without a subject is refused");
        }

        @Test
        @DisplayName("a read event without its report ids is refused")
        void readEventWithoutIdsIsRefused() {
            var members = membersOf(read());
            members.remove("report_ids");

            assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(members)),
                    "a read event without report ids is refused");
        }

        @Test
        @DisplayName("a malformed report id is refused, wherever it stands")
        void malformedIdIsRefused() {
            var report = membersOf(report());
            report.put("report_id", "rep-12");
            var read = membersOf(read());
            read.put("report_ids", List.of("rep-0001", "REP-0002"));

            assertAll("the malformed ids",
                    () -> assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(report)),
                            "a report id of two digits is refused"),
                    () -> assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(read)),
                            "a report id of another prefix is refused"));
        }

        @Test
        @DisplayName("an event the schema does not declare is refused")
        void undeclaredEventIsRefused() {
            var members = membersOf(read());
            members.put("event", "archived");

            assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(members)),
                    "an undeclared event is refused");
        }

        @Test
        @DisplayName("a report event without its kind is refused")
        void reportWithoutKindIsRefused() {
            var members = membersOf(report());
            members.remove("kind");

            assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(members)),
                    "a report event without a kind is refused");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"report_ids", "channel", "device_id"})
        @DisplayName("an unread event without a member it requires is refused")
        void unreadWithoutAMemberIsRefused(String member) {
            var members = membersOf(unread());
            members.remove(member);
            var document = document(members);

            assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document),
                    "an unread event names reports, channel and device");
        }

        @Test
        @DisplayName("a null detail on a read event is refused, and a null device on a report")
        void nullMembersOfAnotherEventAreRefused() {
            var withDetail = membersOf(read());
            withDetail.put("detail", null);
            var withDevice = membersOf(report());
            withDevice.put("device_id", null);

            assertAll("the null members of another event",
                    () -> assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(withDetail)),
                            "a read event with a null detail is refused"),
                    () -> assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(withDevice)),
                            "a report event with a null device is refused"));
        }

        @Test
        @DisplayName("an explicit null plan id is refused, since the file allows only an absent one")
        void explicitNullPlanIdIsRefused() {
            var members = membersOf(report());
            @SuppressWarnings("unchecked")
            var from = (Map<String, Object>) members.get("from");
            from.put("plan_id", null);

            assertThrows(StoreRefusal.class, () -> ReportEventCodec.read(FILE, document(members)),
                    "an explicit null plan id is refused");
        }
    }

    @Nested
    @DisplayName("Identity")
    class Identity {

        @Test
        @DisplayName("a report id of four or more digits is accepted and a shorter one refused")
        void reportIdGrammar() {
            assertAll("the report id grammar",
                    () -> assertEquals("rep-0001", ReportId.of(1).value(), "the first id is four digits wide"),
                    () -> assertEquals(4_000L, ReportId.of(4_000).number(), "the id carries its number"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new ReportId("rep-12"),
                            "an id of two digits is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new ReportId("REP-0001"),
                            "an id of another prefix is refused"));
        }

        @Test
        @DisplayName("an id above the schema's length is refused")
        void reportIdLength() {
            var tooLong = "rep-" + "1".repeat(ReportId.MAX_LENGTH - 3);
            var uncountable = "rep-" + "1".repeat(19);

            assertAll("the report id bounds",
                    () -> assertThrows(IllegalArgumentException.class, () -> new ReportId(tooLong),
                            "an id above the schema's length is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new ReportId(uncountable),
                            "an id of more digits than a long is refused"));
        }
    }

    @Nested
    @DisplayName("Origin")
    class Origin {

        @Test
        @DisplayName("a machine report names no project, and a report names a plan or an epic")
        void origins() {
            var project = "project-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var plan = "plan-" + CoreGenerators.lowerCaseWords(4, 10).next();
            var epic = "epic-" + CoreGenerators.lowerCaseWords(4, 10).next();

            assertAll("the origins",
                    () -> assertThrows(IllegalArgumentException.class, () -> new ReportFrom(null, epic, null),
                            "the machine origin names no epic"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ReportFrom(project, epic, plan),
                            "a report names a plan or an epic, never both"),
                    () -> assertEquals(plan, ReportFrom.plan(project, plan).planId(),
                            "a plan origin names its plan"));
        }

        @Test
        @DisplayName("a project id outside the schema's grammar is refused")
        void identifierGrammar() {
            var project = "project-" + CoreGenerators.lowerCaseWords(4, 10).next();

            // 'Project' is the contract of the negative control: the schema's grammar is lower case alone.
            assertThrows(IllegalArgumentException.class, () -> ReportFrom.plan("Project", project),
                    "a project id outside the grammar is refused");
        }
    }

    @Nested
    @DisplayName("Texts")
    class Texts {

        @Test
        @DisplayName("a subject key outside the schema's grammar is refused")
        void keyGrammar() {
            var args = Map.of("plan_id", Generators.nonEmptyStrings().next());

            assertAll("the key grammar",
                    () -> assertThrows(IllegalArgumentException.class, () -> new ReportText("Report.Subject", args),
                            "a key outside the grammar is refused"),
                    () -> assertEquals("report.subject.plan_started",
                            new ReportText("report.subject.plan_started", args).key(),
                            "a key of the grammar is kept verbatim"));
        }
    }
}
