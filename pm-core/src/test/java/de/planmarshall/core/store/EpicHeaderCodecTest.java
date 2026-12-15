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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.SourceKind;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic header codec round-trips a header byte-stably, writes every member in the order of the schema and refuses a
 * document that is not the one shape of the header, naming the member.
 */
@EnableGeneratorController
@DisplayName("Epic header codec")
class EpicHeaderCodecTest {

    /** A file name that a refusal names; the name is the contract of the refusal's message. */
    private static final Path FILE = Path.of("epic.json");

    /** The one digest of the fixture: 64 lower-case hexadecimal digits, the schema's pattern. */
    private static final String DIGEST = "0".repeat(64);

    /** A valid header document with every member; the literals are the wire format of the schema file. */
    private static String document() {
        return "{\"format_version\":1,\"epic_id\":\"epic-1\",\"title\":\"An epic\","
                + "\"created_at\":\"2026-12-10T09:00:00Z\","
                + "\"sources\":[{\"source_id\":\"s-1\",\"kind\":\"description\",\"reference\":null,\"digest\":\""
                + DIGEST + "\"}],"
                + "\"intent\":null,"
                + "\"workstreams\":[{\"workstream_id\":\"ws-1\",\"title\":\"A workstream\",\"order\":1}],"
                + "\"parallelization_scope\":1,\"auto_start\":true,\"overlap_max_files\":0,"
                + "\"lifecycle\":\"decomposing\",\"terminal_reason\":null,\"archived_at\":null,"
                + "\"completion_review\":null}";
    }

    private static EpicHeader read(String document) {
        return EpicHeaderCodec.read(FILE, document.getBytes(UTF_8));
    }

    private static StoreRefusal refused(String document) {
        return assertThrows(StoreRefusal.class, () -> read(document), "the document should be refused");
    }

    @Test
    @DisplayName("a header with every member round-trips byte-stably")
    void roundTripsByteStably() {
        var header = CoreGenerators.epicHeaders().next();

        var first = EpicHeaderCodec.write(header);
        var second = EpicHeaderCodec.write(EpicHeaderCodec.read(FILE, first));

        assertAll("the round trip",
                () -> assertArrayEquals(first, second, "the second write is the first one byte for byte"),
                () -> assertEquals(header, EpicHeaderCodec.read(FILE, first), "the header is the record written"));
    }

    @Test
    @DisplayName("an absent intent and a terminal reason round-trip")
    void roundTripsTheNullableMembers() {
        var generated = CoreGenerators.epicHeaders().next();
        var header = new EpicHeader(generated.formatVersion(), generated.epicId(), generated.title(),
                generated.createdAt(), generated.sources(), null, generated.workstreams(),
                generated.parallelizationScope(), generated.autoStart(), generated.overlapMaxFiles(),
                Lifecycle.TERMINAL, TerminalReason.COMPLETED, null, null);

        var read = read(new String(EpicHeaderCodec.write(header), UTF_8));

        assertAll("the nullable members",
                () -> assertNull(read.intent(), "the intent is absent again"),
                () -> assertEquals(TerminalReason.COMPLETED, read.terminalReason(), "the terminal reason is read"),
                () -> assertNull(read.archivedAt(), "the archive instant is absent again"),
                () -> assertEquals(header, read, "the header is the record written"));
    }

    @Test
    @DisplayName("the fixture document is the one shape the codec reads and writes")
    void fixtureIsTheOneShape() {
        var read = read(document());

        assertEquals(document(), new String(EpicHeaderCodec.write(read), UTF_8),
                "the codec writes the fixture back byte for byte");
    }

    @Test
    @DisplayName("an unknown member is refused with the member named")
    void unknownMember() {
        // The member is inserted into the outer object only, so the refusal is the header's own.
        var refusal = refused("{\"unknown\":1," + document().substring(1));

        assertTrue(refusal.getMessage().contains("unknown"), "the refusal names the member unknown");
    }

    @Test
    @DisplayName("a duplicate member is refused with the member named")
    void duplicateMember() {
        var refusal = refused(document().replace("\"title\":\"An epic\",",
                "\"title\":\"An epic\",\"title\":\"An epic\","));

        assertTrue(refusal.getMessage().contains("title"), "the refusal names the member title");
    }

    @Test
    @DisplayName("another format version is refused as outdated or newer")
    void otherFormatVersion() {
        var refusal = refused(document().replace("\"format_version\":1", "\"format_version\":2"));

        assertTrue(refusal.getMessage().contains("format_version"), "the refusal names the format version");
    }

    @Test
    @DisplayName("a missing required member is refused")
    void missingMember() {
        var refusal = refused(document().replace(",\"archived_at\":null", ""));

        assertTrue(refusal.getMessage().contains("archived_at"), "the refusal names the missing member");
    }

    @Test
    @DisplayName("a value out of its bound is refused with the member named")
    void outOfBoundValues() {
        assertAll("the bounds",
                () -> assertTrue(refused(document().replace("\"title\":\"An epic\"", "\"title\":\"\""))
                        .getMessage().contains("title"), "the refusal names the title"),
                () -> assertTrue(refused(document().replace("\"parallelization_scope\":1",
                        "\"parallelization_scope\":0"))
                        .getMessage().contains("parallelization_scope"), "the refusal names the scope"),
                () -> assertTrue(refused(document().replace("\"overlap_max_files\":0",
                        "\"overlap_max_files\":-1"))
                        .getMessage().contains("overlap_max_files"), "the refusal names the overlap bound"),
                () -> assertTrue(refused(document().replace("\"order\":1", "\"order\":1000"))
                        .getMessage().contains("order"), "the refusal names the workstream's order"));
    }

    @Test
    @DisplayName("a malformed instant is refused with the member named")
    void malformedInstant() {
        var refusal = refused(document().replace("2026-12-10T09:00:00Z", "2026-13-01T00:00:00Z"));

        assertTrue(refusal.getMessage().contains("created_at"), "the refusal names the member created_at");
    }

    @Test
    @DisplayName("a malformed digest is refused with the member named")
    void malformedDigest() {
        var refusal = refused(document().replace(DIGEST, "A".repeat(64)));

        assertTrue(refusal.getMessage().contains("digest"), "the refusal names the member digest");
    }

    @Test
    @DisplayName("an undeclared enumeration value is refused with the member named")
    void undeclaredEnumerations() {
        assertAll("the enumerations",
                () -> assertTrue(refused(document().replace("\"kind\":\"description\"", "\"kind\":\"unknown\""))
                        .getMessage().contains("kind"), "the refusal names the source's kind"),
                () -> assertTrue(refused(document().replace("\"lifecycle\":\"decomposing\"",
                        "\"lifecycle\":\"archived\""))
                        .getMessage().contains("lifecycle"), "the refusal names the lifecycle"),
                () -> assertTrue(refused(document().replace("\"terminal_reason\":null",
                        "\"terminal_reason\":\"released\""))
                        .getMessage().contains("terminal_reason"), "the refusal names the terminal reason"));
    }

    @Test
    @DisplayName("content after the document is refused")
    void contentAfterTheDocument() {
        var refusal = refused(document() + "{}");

        assertTrue(refusal.getMessage().contains("content after the document"),
                "the refusal names the trailing content");
    }

    @Test
    @DisplayName("several sources with a reference and an empty workstream list round-trip")
    void roundTripsSourcesAndAnEmptyDecomposition() {
        var generated = CoreGenerators.epicHeaders().next();
        var sources = List.of(
                new EpicHeader.Source("source-1", SourceKind.ISSUE, "https://example.org/issues/1",
                        StoreDigest.of("one".getBytes(UTF_8)).sha256()),
                new EpicHeader.Source("source-2", SourceKind.DESCRIPTION, null,
                        StoreDigest.of("two".getBytes(UTF_8)).sha256()));
        var header = new EpicHeader(generated.formatVersion(), generated.epicId(), generated.title(),
                generated.createdAt(), sources, generated.intent(), List.of(), generated.parallelizationScope(),
                generated.autoStart(), generated.overlapMaxFiles(), generated.lifecycle(),
                generated.terminalReason(), generated.archivedAt(), generated.completionReview());

        var first = EpicHeaderCodec.write(header);
        var read = EpicHeaderCodec.read(FILE, first);

        assertAll("the sources and the empty decomposition",
                () -> assertArrayEquals(first, EpicHeaderCodec.write(read),
                        "the second write is the first one byte for byte"),
                () -> assertEquals(header, read, "the header is the record written"),
                () -> assertEquals(2, read.sources().size(), "both sources are read"),
                () -> assertNull(read.sources().getLast().reference(), "the description has no reference"),
                () -> assertEquals(List.of(), read.workstreams(), "the workstream list is empty again"));
    }
}
