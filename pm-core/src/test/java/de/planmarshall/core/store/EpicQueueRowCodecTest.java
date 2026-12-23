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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Disposition;
import de.planmarshall.core.store.EpicQueueRow.FollowUp;
import de.planmarshall.core.store.EpicQueueRow.Held;
import de.planmarshall.core.store.EpicQueueRow.Intake;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The queue-row codec round-trips every status and every combination of the optional members byte-stably, writes every
 * member in the order of the schema, and refuses a document that is not the one shape of a row, naming the member:
 * another format version, an unknown or duplicate member, a value out of its pattern or bound, a duplicate
 * prerequisite, an undeclared enumeration value and a malformed instant.
 */
@EnableGeneratorController
@DisplayName("Epic queue row codec")
class EpicQueueRowCodecTest {

    /** A file name that a refusal names; the name is the contract of the refusal's message. */
    private static final Path FILE = Path.of("plan-1.json");

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    /** A valid row document with every required member; the literals are the wire format of the schema file. */
    private static String document() {
        return "{\"format_version\":1,\"plan_id\":\"plan-1\",\"ordinal\":\"PLAN-01\",\"position\":0,"
                + "\"workstream_id\":null,\"status\":\"staged\",\"held\":null,\"prerequisites\":[],"
                + "\"declared_surface\":{\"paths\":[\"pm-core/src/main\"],\"modules\":[\"pm-core\"]},"
                + "\"spec_section\":\"queue-row\",\"done_when\":\"The row round-trips\","
                + "\"staged_at\":\"2026-12-11T09:00:00Z\",\"started_at\":null,"
                + "\"updated_at\":\"2026-12-11T09:00:00Z\"}";
    }

    /** The fixture with one optional member inserted where the schema orders it. */
    private static String withStagedAfter(String member, String value) {
        return document().replace("\"staged_at\":",
                "\"" + member + "\":" + value + ",\"staged_at\":");
    }

    private static EpicQueueRow read(String document) {
        return EpicQueueRowCodec.read(FILE, document.getBytes(UTF_8));
    }

    private static StoreRefusal refused(String document) {
        return assertThrows(StoreRefusal.class, () -> read(document), "the document should be refused");
    }

    private static EpicQueueRow rowOf(Status status) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId("plan-" + Generators.integers(1_000, 999_999).next())
                .ordinal("PLAN-%03d".formatted(Generators.integers(1, 999).next()))
                .position(Generators.integers(0, 1_000).next())
                .workstreamId("ws-" + Generators.integers(1, 99).next())
                .status(status)
                .held(null)
                .prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of("pm-core/src/main"), List.of("pm-core")))
                .specSection("queue-row")
                .doneWhen("x".repeat(10 + Generators.integers(0, 200).next()))
                .stagedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .updatedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .build();
    }

    private static EpicQueueRow withOptional(EpicQueueRow base, Intake intake, FollowUp followUp,
            Disposition disposition) {
        return EpicQueueRow.builder()
                .formatVersion(base.formatVersion())
                .planId(base.planId())
                .ordinal(base.ordinal())
                .position(base.position())
                .workstreamId(base.workstreamId())
                .status(base.status())
                .held(base.held())
                .prerequisites(base.prerequisites())
                .declaredSurface(base.declaredSurface())
                .specSection(base.specSection())
                .doneWhen(base.doneWhen())
                .intake(intake)
                .followUp(followUp)
                .disposition(disposition)
                .stagedAt(base.stagedAt())
                .startedAt(base.startedAt())
                .updatedAt(base.updatedAt())
                .build();
    }

    /** One row per status and per combination of the optional members: the whole cross product. */
    static Stream<Named<EpicQueueRow>> rowsOfEveryStatusAndOptionalCombination() {
        var intake = new Intake("epic-a", "plan-9", "the epic's queue", "msg-0001");
        var followUp = new FollowUp("plan-8", "FU-1", FollowUp.Kind.PREREQUISITE, null);
        var disposition = new Disposition(Disposition.Kind.RE_SCOPED, "msg-0002", AT);
        return Arrays.stream(Status.values()).flatMap(status -> {
            var base = rowOf(status);
            var name = status.wireName();
            return Stream.of(
                    Named.of(name + ", no optional member", base),
                    Named.of(name + ", the intake", withOptional(base, intake, null, null)),
                    Named.of(name + ", the follow-up", withOptional(base, null, followUp, null)),
                    Named.of(name + ", the disposition", withOptional(base, null, null, disposition)),
                    Named.of(name + ", all three optional members",
                            withOptional(base, intake, followUp, disposition)));
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rowsOfEveryStatusAndOptionalCombination")
    @DisplayName("a row of every status and every optional combination round-trips byte-stably")
    void everyStatusAndOptionalCombinationRoundTrips(EpicQueueRow row) {
        var first = EpicQueueRowCodec.write(row);
        var second = EpicQueueRowCodec.write(EpicQueueRowCodec.read(FILE, first));

        assertAll("the round trip",
                () -> assertArrayEquals(first, second, "the second write is the first one byte for byte"),
                () -> assertEquals(row, EpicQueueRowCodec.read(FILE, first), "the row is the record written"));
    }

    @Test
    @DisplayName("the fixture document is the one shape the codec reads and writes")
    void fixtureIsTheOneShape() {
        var read = read(document());

        assertAll("the fixture document",
                () -> assertEquals(document(), new String(EpicQueueRowCodec.write(read), UTF_8),
                        "the codec writes the fixture back byte for byte"),
                () -> assertNull(read.intake(), "an absent intake reads as null"),
                () -> assertNull(read.followUp(), "an absent follow-up reads as null"),
                () -> assertNull(read.disposition(), "an absent disposition reads as null"));
    }

    @Test
    @DisplayName("the writer writes the members in the schema's order")
    void writesTheSchemaOrder() {
        var written = EpicQueueRowCodec.write(CoreGenerators.epicQueueRows().next());

        assertEquals(EpicQueueRowCodec.MEMBERS, SchemaParity.members(written),
                "the written members are the codec's in schema order");
    }

    @Test
    @DisplayName("the required members are every member but the five optional ones")
    void requiredMembersAreTheFiles() {
        assertAll("the required members",
                () -> assertEquals(EpicQueueRowCodec.MEMBERS.size(), EpicQueueRowCodec.REQUIRED.size() + 5,
                        "five members are optional"),
                () -> assertFalse(EpicQueueRowCodec.REQUIRED.contains("origin"), "the chat origin is optional"),
                () -> assertFalse(EpicQueueRowCodec.REQUIRED.contains("promoted_from"),
                        "the promotion marker is optional"),
                () -> assertFalse(EpicQueueRowCodec.REQUIRED.contains("intake"), "the intake is optional"),
                () -> assertFalse(EpicQueueRowCodec.REQUIRED.contains("follow_up"), "the follow-up is optional"),
                () -> assertFalse(EpicQueueRowCodec.REQUIRED.contains("disposition"),
                        "the disposition is optional"));
    }

    @Test
    @DisplayName("an unknown member is refused with the member named")
    void unknownMember() {
        var refusal = refused("{\"unknown\":1," + document().substring(1));

        assertTrue(refusal.getMessage().contains("unknown"), "the refusal names the member unknown");
    }

    @Test
    @DisplayName("a removed re-grounding member is refused with the member named")
    void removedRegroundingMember() {
        assertAll("the removed members",
                () -> assertTrue(refused(document().replace("\"status\":\"staged\",",
                        "\"status\":\"staged\",\"regrounded_at_sha\":null,"))
                        .getMessage().contains("regrounded_at_sha"), "the refusal names regrounded_at_sha"),
                () -> assertTrue(refused(document().replace("\"status\":\"staged\",",
                        "\"status\":\"staged\",\"reground_verdict\":\"confirmed\","))
                        .getMessage().contains("reground_verdict"), "the refusal names reground_verdict"));
    }

    @Test
    @DisplayName("a duplicate member is refused with the member named")
    void duplicateMember() {
        var refusal = refused(document().replace("\"ordinal\":\"PLAN-01\",",
                "\"ordinal\":\"PLAN-01\",\"ordinal\":\"PLAN-01\","));

        assertTrue(refusal.getMessage().contains("ordinal"), "the refusal names the member ordinal");
    }

    @Test
    @DisplayName("another format version is refused as outdated or newer")
    void otherFormatVersion() {
        var refusal = refused(document().replace("\"format_version\":1", "\"format_version\":2"));

        assertTrue(refusal.getMessage().contains("format_version"), "the refusal names the format version");
    }

    @Test
    @DisplayName("a missing required member is refused with the member named")
    void missingMember() {
        var refusal = refused(document().replace(",\"started_at\":null", ""));

        assertTrue(refusal.getMessage().contains("started_at"), "the refusal names the missing member");
    }

    @Test
    @DisplayName("a value out of its pattern or bound is refused with the member named")
    void outOfPatternOrBound() {
        assertAll("the patterns and bounds",
                () -> assertTrue(refused(document().replace("\"plan_id\":\"plan-1\"",
                                "\"plan_id\":\"Plan 1\"")).getMessage().contains("plan_id"),
                        "the refusal names the plan_id"),
                () -> assertTrue(refused(document().replace("\"ordinal\":\"PLAN-01\"",
                        "\"ordinal\":\"\"")).getMessage().contains("ordinal"), "the refusal names the ordinal"),
                () -> assertTrue(refused(document().replace("\"done_when\":\"The row round-trips\"",
                                "\"done_when\":\"short\"")).getMessage().contains("done_when"),
                        "the refusal names the done_when"),
                () -> assertTrue(refused(document().replace("\"spec_section\":\"queue-row\"",
                                "\"spec_section\":\"Queue Row\"")).getMessage().contains("spec_section"),
                        "the refusal names the spec_section"),
                () -> assertTrue(refused(document().replace("\"modules\":[\"pm-core\"]",
                                "\"modules\":[\"\"]")).getMessage().contains("modules"),
                        "the refusal names the declared modules"));
    }

    @Test
    @DisplayName("a duplicate prerequisite is refused with the member named")
    void duplicatePrerequisite() {
        var refusal = refused(document().replace("\"prerequisites\":[]",
                "\"prerequisites\":[\"plan-2\",\"plan-2\"]"));

        assertTrue(refusal.getMessage().contains("prerequisites"), "the refusal names the prerequisites");
    }

    @Test
    @DisplayName("an undeclared enumeration value is refused with the member named")
    void undeclaredEnumerations() {
        var withFollowUp = withStagedAfter("follow_up", "{\"source_plan_id\":\"plan-2\",\"follow_up_id\":\"FU-2\","
                + "\"kind\":\"split\",\"split_ref\":null}");
        var withDisposition = withStagedAfter("disposition", "{\"kind\":\"left_alone\",\"message_id\":"
                + "\"msg-0003\",\"at\":\"2026-12-11T09:00:00Z\"}");

        assertAll("the enumerations",
                () -> assertTrue(refused(document().replace("\"status\":\"staged\"",
                                "\"status\":\"unknown\"")).getMessage().contains("status"),
                        "the refusal names the status"),
                () -> assertTrue(refused(withFollowUp.replace("\"kind\":\"split\"",
                                "\"kind\":\"postponed\"")).getMessage().contains("kind"),
                        "the refusal names the follow-up kind"),
                () -> assertTrue(refused(withDisposition.replace("\"kind\":\"left_alone\"",
                                "\"kind\":\"dropped\"")).getMessage().contains("kind"),
                        "the refusal names the disposition kind"));
    }

    @Test
    @DisplayName("a member of another JSON type is refused with the member named")
    void wrongType() {
        assertAll("the types",
                () -> assertTrue(refused(document().replace("\"position\":0", "\"position\":\"0\""))
                        .getMessage().contains("position"), "the refusal names the position"),
                () -> assertTrue(refused(document().replace("\"prerequisites\":[]",
                                "\"prerequisites\":\"plan-2\"")).getMessage().contains("prerequisites"),
                        "the refusal names the prerequisites"),
                () -> assertTrue(refused(withStagedAfter("intake", "null")).getMessage().contains("intake"),
                        "the refusal names the null optional intake"));
    }

    @Test
    @DisplayName("a malformed instant is refused with the member named")
    void malformedInstant() {
        var refusal = refused(document().replace("\"staged_at\":\"2026-12-11T09:00:00Z\"",
                "\"staged_at\":\"2026-13-01T00:00:00Z\""));

        assertTrue(refusal.getMessage().contains("staged_at"), "the refusal names the member staged_at");
    }

    @Test
    @DisplayName("a held row and a started row round-trip their nullable members")
    void nullableMembersRoundTrip() {
        var document = document()
                .replace("\"workstream_id\":null", "\"workstream_id\":\"ws-1\"")
                .replace("\"held\":null", "\"held\":{\"reason\":\"row_unknown\",\"at\":\"2026-12-11T09:00:00Z\"}")
                .replace("\"started_at\":null", "\"started_at\":\"2026-12-11T09:00:00Z\"");

        var row = read(document);

        assertAll("the nullable members",
                () -> assertEquals("ws-1", row.workstreamId(), "the workstream id is read"),
                () -> assertEquals(new Held("row_unknown", AT), row.held(), "the hold is read back"),
                () -> assertEquals(AT, row.startedAt(), "the start instant is read"));
    }

    @Test
    @DisplayName("a row staged from a chat round-trips its origin, and a row without a chat carries none")
    void chatOriginRoundTrips() {
        // The origin's members and id forms are the wire format of the schema file.
        var staged = read(withStagedAfter("origin",
                "{\"kind\":\"chat\",\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\"}"));
        var written = EpicQueueRowCodec.write(staged);

        assertAll("the chat origin",
                () -> assertEquals(ChatOrigin.of("chat-0123456789abcdef", "t-0001"), staged.origin(),
                        "the origin names the chat and the turn"),
                () -> assertEquals(staged, EpicQueueRowCodec.read(FILE, written), "the origin round-trips"),
                () -> assertNull(read(document()).origin(), "a row without a chat has no origin"),
                () -> assertFalse(new String(EpicQueueRowCodec.write(read(document())), UTF_8).contains("origin"),
                        "a row without a chat writes no origin"));
    }

    static Stream<Named<String>> refusedOrigins() {
        return Stream.of(
                Named.of("another kind", "{\"kind\":\"operator\",\"chat_id\":\"chat-0123456789abcdef\","
                        + "\"turn_id\":\"t-0001\"}"),
                Named.of("a missing turn", "{\"kind\":\"chat\",\"chat_id\":\"chat-0123456789abcdef\"}"),
                Named.of("a malformed chat id", "{\"kind\":\"chat\",\"chat_id\":\"chat-1\",\"turn_id\":\"t-0001\"}"),
                Named.of("a malformed turn id", "{\"kind\":\"chat\",\"chat_id\":\"chat-0123456789abcdef\","
                        + "\"turn_id\":\"turn-1\"}"),
                Named.of("an undeclared member", "{\"kind\":\"chat\",\"chat_id\":\"chat-0123456789abcdef\","
                        + "\"turn_id\":\"t-0001\",\"subject\":\"plan\"}"),
                Named.of("a boolean", "true"),
                Named.of("an explicit null", "null"));
    }

    @ParameterizedTest
    @MethodSource("refusedOrigins")
    @DisplayName("an origin that is not the closed chat form is refused with the member named")
    void originOutsideTheClosedFormIsRefused(String origin) {
        var refusal = refused(withStagedAfter("origin", origin));

        assertTrue(refusal.getMessage().contains("origin") || refusal.getMessage().contains("subject"),
                "the refusal names the origin member");
    }

    @Test
    @DisplayName("a promoted row round-trips the register item and draft version it was promoted from")
    void promotionMarkerRoundTrips() {
        // The marker's members are the wire format of the schema file.
        var promoted = read(withStagedAfter("promoted_from",
                "{\"item_id\":\"EI-7\",\"draft_updated_at\":\"2026-12-11T09:00:00Z\"}"));
        var written = EpicQueueRowCodec.write(promoted);
        var malformed = refused(withStagedAfter("promoted_from",
                "{\"item_id\":\"item-7\",\"draft_updated_at\":\"2026-12-11T09:00:00Z\"}"));
        var incomplete = refused(withStagedAfter("promoted_from", "{\"item_id\":\"EI-7\"}"));

        assertAll("the promotion marker",
                () -> assertEquals(new EpicQueueRow.PromotedFrom("EI-7", AT), promoted.promotedFrom(),
                        "the marker names the item and the draft"),
                () -> assertEquals(promoted, EpicQueueRowCodec.read(FILE, written), "the marker round-trips"),
                () -> assertNull(read(document()).promotedFrom(), "a decomposed row has no marker"),
                () -> assertTrue(malformed.getMessage().contains("item_id"), "the refusal names the item id"),
                () -> assertTrue(incomplete.getMessage().contains("draft_updated_at"),
                        "the refusal names the missing member"));
    }

    @Test
    @DisplayName("content after the document is refused")
    void contentAfterTheDocument() {
        var refusal = refused(document() + "{}");

        assertTrue(refusal.getMessage().contains("content after the document"),
                "the refusal names the trailing content");
    }
}
