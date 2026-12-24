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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;

/**
 * The register-item codec round-trips a finding, a watch, a dropped and a promoted item byte-stably, writes the members
 * in the order of the schema, omits the unset {@code drop_reason} and refuses the documents that break the record's
 * cross-member rules, naming the member.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic register item codec")
class EpicRegisterItemCodecTest {

    /** A file name a refusal names; the name is the contract of the refusal's message. */
    private static final Path FILE = Path.of("register.jsonl");

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    private static EpicRegisterItem read(String document) {
        return EpicRegisterItemCodec.read(FILE, document.getBytes(UTF_8));
    }

    private static StoreRefusal refused(String document) {
        return assertThrows(StoreRefusal.class, () -> read(document), "the document should be refused");
    }

    /** A finding document with every required member; the literals are the wire format of the schema file. */
    private static String finding() {
        return "{\"format_version\":1,\"item_id\":\"EI-1\",\"register\":\"findings\",\"statement\":\"A finding\","
                + "\"rules\":[\"PM-WF-15\"],\"origin\":{\"kind\":\"observation\",\"ref\":null},\"state\":\"open\","
                + "\"trigger\":null,\"promoted_to\":null,\"opened_at\":\"2026-12-11T09:00:00Z\","
                + "\"updated_at\":\"2026-12-11T09:00:00Z\"}";
    }

    private static EpicRegisterItem finding(String document) {
        return read(document);
    }

    private static EpicRegisterItem watch() {
        return EpicRegisterItem.builder()
                .formatVersion(1).itemId("EI-2").register(Register.WATCHES).statement("A watch")
                .rules(List.of("PM-WF-15"))
                .origin(new Origin(OriginKind.LANDING, "plan-one"))
                .state(State.OPEN)
                .trigger(new Trigger(TriggerKind.BASE_ADVANCED, null, List.of("pm-core/src/main/java")))
                .openedAt(AT).updatedAt(AT).build();
    }

    @Test
    @DisplayName("a finding round-trips byte-stably and omits its unset drop reason")
    void roundTripsAFinding() {
        var item = finding(finding());

        var first = EpicRegisterItemCodec.write(item);
        var second = EpicRegisterItemCodec.write(EpicRegisterItemCodec.read(FILE, first));

        assertAll("the finding",
                () -> assertArrayEquals(first, second, "the second write is the first one byte for byte"),
                () -> assertEquals(item, EpicRegisterItemCodec.read(FILE, first), "the item is the record written"),
                () -> assertNull(item.trigger(), "a finding has no trigger"),
                () -> assertNull(item.dropReason(), "an open item has no drop reason"));
    }

    @Test
    @DisplayName("a record a chat's disposition wrote round-trips its disposition origin")
    void dispositionOriginRoundTrips() {
        // The origin's members and id forms are the wire format of the schema file.
        var document = finding().replace("\"opened_at\":", "\"disposition_origin\":{\"kind\":\"chat\","
                + "\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\"},\"opened_at\":");
        var item = read(document);
        var written = EpicRegisterItemCodec.write(item);
        var otherKind = refused(document.replace("\"kind\":\"chat\"", "\"kind\":\"operator\""));
        var explicitNull = refused(
                finding().replace("\"opened_at\":", "\"disposition_origin\":null,\"opened_at\":"));

        assertAll("the disposition origin",
                () -> assertEquals(ChatOrigin.of("chat-0123456789abcdef", "t-0001"), item.dispositionOrigin(),
                        "the origin names the chat and the turn"),
                () -> assertEquals(item, EpicRegisterItemCodec.read(FILE, written), "the origin round-trips"),
                () -> assertEquals(new Origin(OriginKind.OBSERVATION, null), item.origin(),
                        "what opened the item is not replaced"),
                () -> assertNull(finding(finding()).dispositionOrigin(), "a record without a chat has none"),
                () -> assertFalse(new String(EpicRegisterItemCodec.write(finding(finding())), UTF_8)
                        .contains("disposition_origin"), "a record without a chat writes none"),
                () -> assertTrue(otherKind.getMessage().contains("disposition_origin.kind"),
                        "another kind is refused by its member"),
                () -> assertTrue(explicitNull.getMessage().contains("disposition_origin"),
                        "an explicit null is refused"));
    }

    @Test
    @DisplayName("the fixture document is the one shape the codec reads and writes")
    void fixtureIsTheOneShape() {
        var read = finding(finding());

        assertEquals(finding(), new String(EpicRegisterItemCodec.write(read), UTF_8),
                "the codec writes the fixture back byte for byte");
    }

    @Test
    @DisplayName("a watch, a dropped and a promoted item round-trip")
    void roundTripsTheStates() {
        var watch = watch();
        var dropped = EpicRegisterItem.builder().formatVersion(1).itemId("EI-3").register(Register.FINDINGS)
                .statement("A dropped finding").rules(List.of("PM-WF-15"))
                .origin(new Origin(OriginKind.MESSAGE, "msg-0001")).state(State.DROPPED).dropReason("fixed already")
                .openedAt(AT).updatedAt(AT).build();
        var promoted = EpicRegisterItem.builder().formatVersion(1).itemId("EI-4").register(Register.FINDINGS)
                .statement("A promoted finding").rules(List.of("PM-WF-15"))
                .origin(new Origin(OriginKind.OBSERVATION, null)).state(State.PROMOTED).promotedTo("plan-two")
                .openedAt(AT).updatedAt(AT).build();

        assertAll("the states",
                () -> assertEquals(watch, roundTrip(watch), "the watch round-trips"),
                () -> assertEquals(dropped, roundTrip(dropped), "the dropped item round-trips its reason"),
                () -> assertEquals(promoted, roundTrip(promoted), "the promoted item round-trips its row"));
    }

    private static EpicRegisterItem roundTrip(EpicRegisterItem item) {
        var written = EpicRegisterItemCodec.write(item);
        var again = EpicRegisterItemCodec.write(EpicRegisterItemCodec.read(FILE, written));
        assertArrayEquals(written, again, "the round trip is byte-stable");
        return EpicRegisterItemCodec.read(FILE, written);
    }

    @Nested
    @DisplayName("Cross-member rules")
    class CrossMemberRules {

        @Test
        @DisplayName("a trigger on a finding is refused")
        void triggerOnAFinding() {
            var refusal = refused(finding().replace("\"trigger\":null",
                    "\"trigger\":{\"kind\":\"landing\"}"));

            assertTrue(refusal.getMessage().contains("trigger"), "the refusal names the trigger");
        }

        @Test
        @DisplayName("a watch without a trigger is refused")
        void watchWithoutATrigger() {
            var refusal = refused(finding().replace("\"register\":\"findings\"", "\"register\":\"watches\""));

            assertTrue(refusal.getMessage().contains("trigger"), "the refusal names the trigger");
        }

        @Test
        @DisplayName("a promoted item without promoted_to is refused")
        void promotedWithoutARow() {
            var refusal = refused(finding().replace("\"state\":\"open\"", "\"state\":\"promoted\""));

            assertTrue(refusal.getMessage().contains("promoted_to"), "the refusal names promoted_to");
        }

        @Test
        @DisplayName("a dropped item without a reason is refused")
        void droppedWithoutAReason() {
            var refusal = refused(finding().replace("\"state\":\"open\"", "\"state\":\"dropped\""));

            assertTrue(refusal.getMessage().contains("drop_reason"), "the refusal names drop_reason");
        }

        @Test
        @DisplayName("a drop reason on an open item is refused")
        void reasonWithoutADrop() {
            var refusal = refused(finding().replace("\"state\":\"open\"",
                    "\"state\":\"open\",\"drop_reason\":\"not dropped\""));

            assertTrue(refusal.getMessage().contains("drop_reason"), "the refusal names drop_reason");
        }

        @Test
        @DisplayName("an explicit null drop reason is refused")
        void explicitNullDropReason() {
            var refusal = refused(finding().replace("\"state\":\"open\"",
                    "\"state\":\"open\",\"drop_reason\":null"));

            assertTrue(refusal.getMessage().contains("drop_reason"), "the refusal names drop_reason");
        }

        @Test
        @DisplayName("a landing trigger with paths is refused")
        void landingTriggerWithPaths() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new Trigger(TriggerKind.LANDING, "plan-one", List.of("a/path")),
                    "a landing trigger names no paths");

            assertTrue(refusal.getMessage().contains("paths"), "the refusal names the paths");
        }

        @Test
        @DisplayName("a base-advanced trigger with a plan id is refused")
        void baseAdvancedTriggerWithAPlan() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new Trigger(TriggerKind.BASE_ADVANCED, "plan-one", List.of()),
                    "a base-advanced trigger names no plan");

            assertTrue(refusal.getMessage().contains("plan_id"), "the refusal names the plan id");
        }
    }

    @Nested
    @DisplayName("Bounds and shape")
    class BoundsAndShape {

        @Test
        @DisplayName("a rule above 512 characters is refused")
        void ruleCeiling() {
            var refusal = refused(finding().replace("\"rules\":[\"PM-WF-15\"]",
                    "\"rules\":[\"" + "x".repeat(513) + "\"]"));

            assertTrue(refusal.getMessage().contains("rule"), "the refusal names the rule");
        }

        @Test
        @DisplayName("a statement above 2000 characters is refused")
        void statementCeiling() {
            var refusal = refused(finding().replace("\"statement\":\"A finding\"",
                    "\"statement\":\"" + "x".repeat(2001) + "\""));

            assertTrue(refusal.getMessage().contains("statement"), "the refusal names the statement");
        }

        @Test
        @DisplayName("a drop reason above 2000 characters is refused")
        void dropReasonCeiling() {
            var refusal = refused(finding().replace("\"state\":\"open\"",
                    "\"state\":\"dropped\",\"drop_reason\":\"" + "x".repeat(2001) + "\""));

            assertTrue(refusal.getMessage().contains("drop_reason"), "the refusal names the drop reason");
        }

        @Test
        @DisplayName("a malformed item id is refused with the member named")
        void malformedItemId() {
            var refusal = refused(finding().replace("\"item_id\":\"EI-1\"", "\"item_id\":\"EI-x\""));

            assertTrue(refusal.getMessage().contains("item_id"), "the refusal names the item id");
        }

        @Test
        @DisplayName("a missing required member is refused with the member named")
        void missingRequired() {
            var refusal = refused(finding().replace(",\"trigger\":null", ""));

            assertTrue(refusal.getMessage().contains("trigger"), "the refusal names the missing trigger");
        }

        @Test
        @DisplayName("an unknown member is refused with the member named")
        void unknownMember() {
            var refusal = refused(finding().replace("\"format_version\":1,", "\"format_version\":1,\"unknown\":1,"));

            assertTrue(refusal.getMessage().contains("unknown"), "the refusal names the member unknown");
        }

        @Test
        @DisplayName("a duplicate member is refused with the member named")
        void duplicateMember() {
            var refusal = refused(finding().replace("\"item_id\":\"EI-1\",",
                    "\"item_id\":\"EI-1\",\"item_id\":\"EI-1\","));

            assertTrue(refusal.getMessage().contains("item_id"), "the refusal names the item id");
        }

        @Test
        @DisplayName("an undeclared state value is refused with the member named")
        void undeclaredState() {
            var refusal = refused(finding().replace("\"state\":\"open\"", "\"state\":\"archived\""));

            assertTrue(refusal.getMessage().contains("state"), "the refusal names the state");
        }
    }
}
