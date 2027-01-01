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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The decomposition draft's codec reads and writes a row's chat origin: the closed form
 * {@code {kind: chat, chat_id, turn_id}} for a row the operator accepted from a proposal of the epic's chat, a JSON
 * {@code null} for a row no chat led to, and a refusal for a missing member and every other form.
 */
@DisplayName("Decomposition draft codec")
class DecompositionDraftCodecTest {

    /** A file name that a refusal names; the name is the contract of the refusal's message. */
    private static final Path FILE = Path.of("decomposition.json");

    /** The origin's members and id forms are the wire format of the schema file. */
    private static final String ORIGIN =
            "{\"kind\":\"chat\",\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\"}";

    /** A valid draft document of one row; the literals are the wire format of the schema file. */
    private static String document(String originMember) {
        return "{\"format_version\":1,\"revision\":3,\"run\":\"first\",\"instruction\":null,\"intent\":null,"
                + "\"rows\":[{\"plan_id\":\"plan-1\",\"replaces\":null,\"workstream_id\":null,\"prerequisites\":[],"
                + "\"declared_surface\":{\"paths\":[\"pm-core/src/main\"],\"modules\":[\"pm-core\"]},"
                + "\"spec_section\":\"plan-1\",\"done_when\":\"The row round-trips\",\"edited_by_operator\":false"
                + originMember + "}],"
                + "\"sections\":{},\"workstreams\":[],\"dropped\":[],\"operator_dropped\":[],"
                + "\"updated_at\":\"2026-12-11T09:00:00Z\"}";
    }

    private static String withOrigin(String origin) {
        return document(",\"origin\":" + origin);
    }

    private static DecompositionDraft read(String document) {
        return DecompositionDraftCodec.read(FILE, document.getBytes(UTF_8));
    }

    private static StoreRefusal refused(String document) {
        return assertThrows(StoreRefusal.class, () -> read(document), "the document should be refused");
    }

    @Test
    @DisplayName("a row accepted from a chat round-trips its origin, and a row without a chat a null")
    void chatOriginRoundTrips() {
        var accepted = read(withOrigin(ORIGIN));
        var plain = read(withOrigin("null"));

        assertAll("the row's chat origin",
                () -> assertEquals(ChatOrigin.of("chat-0123456789abcdef", "t-0001"),
                        accepted.rows().getFirst().origin(), "the origin names the chat and the turn"),
                () -> assertEquals(accepted, read(new String(DecompositionDraftCodec.write(accepted), UTF_8)),
                        "the origin round-trips"),
                () -> assertEquals(withOrigin(ORIGIN), new String(DecompositionDraftCodec.write(accepted), UTF_8),
                        "the origin is written in its wire form"),
                () -> assertNull(plain.rows().getFirst().origin(), "a row without a chat has no origin"),
                () -> assertEquals(withOrigin("null"), new String(DecompositionDraftCodec.write(plain), UTF_8),
                        "a row without a chat writes a null"));
    }

    @Test
    @DisplayName("a row without the origin member is refused with the member named")
    void missingOriginIsRefused() {
        var refusal = refused(document(""));

        assertTrue(refusal.getMessage().contains("origin"), "the refusal names the missing origin");
    }

    static Stream<Named<String>> refusedOrigins() {
        return Stream.of(
                Named.of("another kind", ORIGIN.replace("\"chat\"", "\"operator\"")),
                Named.of("a missing turn", ORIGIN.replace(",\"turn_id\":\"t-0001\"", "")),
                Named.of("a malformed chat id", ORIGIN.replace("chat-0123456789abcdef", "chat-1")),
                Named.of("a malformed turn id", ORIGIN.replace("t-0001", "turn-1")),
                Named.of("an undeclared member", ORIGIN.replace("}", ",\"subject\":\"plan\"}")),
                Named.of("a boolean", "true"));
    }

    @ParameterizedTest
    @MethodSource("refusedOrigins")
    @DisplayName("an origin that is not the closed chat form is refused with the member named")
    void originOutsideTheClosedFormIsRefused(String origin) {
        var refusal = refused(withOrigin(origin));

        assertTrue(refusal.getMessage().contains("origin") || refusal.getMessage().contains("subject"),
                "the refusal names the origin member");
    }
}
