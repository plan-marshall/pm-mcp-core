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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.SourceKind;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic header codec and record keep parity with the schema files {@code epic.schema.json} and
 * {@code epic-intent-v1.schema.json} of {@code store-schemas/04}: the codec's members and required members are the
 * header file's in order, the members of a source and a workstream are its items', every enumeration is the file's
 * closed set, the format version is the file's constant, the length and numeric bounds are the file's, and every
 * document the codec writes validates — the intent through the cross-file {@code $ref}, which the registry resolves
 * from the compiled intent schema.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic header schema parity")
class EpicHeaderSchemaParityTest {

    /** The class-path locations of the schema files are the contract. */
    private static final String HEADER = "de/planmarshall/core/store/epic.schema.json";
    private static final String INTENT = "de/planmarshall/core/store/epic-intent-v1.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(HEADER);
    }

    private static Map<?, ?> itemSchema(String member) {
        return SchemaParity.object(SchemaParity.member(schema(), member).get("items"));
    }

    private static EpicHeader header() {
        return CoreGenerators.epicHeaders().next();
    }

    private static EpicHeader.EpicHeaderBuilder copyOf(EpicHeader header) {
        return EpicHeader.builder()
                .formatVersion(header.formatVersion())
                .epicId(header.epicId())
                .title(header.title())
                .createdAt(header.createdAt())
                .sources(header.sources())
                .intent(header.intent())
                .workstreams(header.workstreams())
                .parallelizationScope(header.parallelizationScope())
                .autoStart(header.autoStart())
                .overlapMaxFiles(header.overlapMaxFiles())
                .lifecycle(header.lifecycle())
                .terminalReason(header.terminalReason())
                .archivedAt(header.archivedAt());
    }

    private static Pattern pattern(Map<?, ?> schema, String member) {
        return Pattern.compile(String.valueOf(SchemaParity.member(schema, member).get("pattern")));
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertFalse(SchemaParity.properties(schema).isEmpty(), "the file declares its members"),
                () -> assertEquals(EpicHeaderCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(EpicHeaderCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(EpicHeaderCodec.MEMBERS.size(), EpicHeaderCodec.REQUIRED.size(),
                        "the header requires every member"),
                () -> assertEquals(EpicHeaderCodec.SOURCE_MEMBERS,
                        SchemaParity.properties(itemSchema("sources")),
                        "the source members are the file's in order"),
                () -> assertEquals(EpicHeaderCodec.WORKSTREAM_MEMBERS,
                        SchemaParity.properties(itemSchema("workstreams")),
                        "the workstream members are the file's in order"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = EpicHeaderCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "title")
                        .contains("record-only:title"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("every enumeration is the file's closed set")
    void enumerations() {
        var schema = schema();
        var sources = itemSchema("sources");

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(SourceKind.values(), SourceKind::wireName),
                        SchemaParity.enumOf(sources, "kind"), "the source kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Lifecycle.values(), Lifecycle::wireName),
                        SchemaParity.enumOf(schema, "lifecycle"), "the lifecycles are the file's"),
                () -> assertEquals(SchemaParity.wireNames(TerminalReason.values(), TerminalReason::wireName),
                        SchemaParity.enumOf(schema, "terminal_reason"), "the terminal reasons are the file's"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(EpicHeader.FORMAT_VERSION, SchemaParity.bound(
                        SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the length and numeric bounds are the file's")
    void bounds() {
        var header = header();
        var title = SchemaParity.member(schema(), "title");
        var workstreamTitle = SchemaParity.member(itemSchema("workstreams"), "title");
        var order = SchemaParity.member(itemSchema("workstreams"), "order");
        var parallelizationScope = SchemaParity.member(schema(), "parallelization_scope");
        var overlapMaxFiles = SchemaParity.member(schema(), "overlap_max_files");
        var reference = SchemaParity.member(itemSchema("sources"), "reference");
        var workstream = header.workstreams().getFirst();
        var source = header.sources().getFirst();
        var referenceLength = SchemaParity.bound(reference, "maxLength");

        assertAll("the bounds",
                () -> assertDoesNotThrow(() -> copyOf(header)
                                .title("x".repeat(SchemaParity.bound(title, "maxLength"))).build(),
                        "a title at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).title("x".repeat(SchemaParity.bound(title, "maxLength") + 1)).build(),
                        "a title above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).title("x".repeat(SchemaParity.bound(title, "minLength") - 1)).build(),
                        "a title below the file's floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).workstreams(List.of(new EpicHeader.Workstream(workstream.workstreamId(),
                                "x".repeat(SchemaParity.bound(workstreamTitle, "maxLength") + 1),
                                workstream.order()))).build(),
                        "a workstream title above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).workstreams(List.of(new EpicHeader.Workstream(workstream.workstreamId(),
                                workstream.title(), SchemaParity.bound(order, "maximum") + 1))).build(),
                        "a workstream order above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).parallelizationScope(
                                SchemaParity.bound(parallelizationScope, "minimum") - 1).build(),
                        "a scope below the file's floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).overlapMaxFiles(
                                SchemaParity.bound(overlapMaxFiles, "minimum") - 1).build(),
                        "an overlap bound below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> new EpicHeader.Source(source.sourceId(), source.kind(),
                                "x".repeat(referenceLength), source.digest()),
                        "a reference at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicHeader.Source(source.sourceId(), source.kind(),
                                "x".repeat(referenceLength + 1), source.digest()),
                        "a reference above the file's ceiling is refused"));
    }

    @Test
    @DisplayName("the identifier and digest patterns are the file's")
    void patterns() {
        var header = header();
        var source = header.sources().getFirst();
        var workstream = header.workstreams().getFirst();
        var epicIdPattern = pattern(schema(), "epic_id");
        var workstreamIdPattern = pattern(itemSchema("workstreams"), "workstream_id");
        var digestPattern = pattern(itemSchema("sources"), "digest");

        assertAll("the patterns",
                () -> assertTrue(epicIdPattern.matcher(header.epicId()).matches(),
                        "the generated epic_id matches the file's pattern"),
                () -> assertFalse(epicIdPattern.matcher("Epic Id").matches(),
                        "a value outside the file's epic_id pattern is refused"),
                () -> assertTrue(workstreamIdPattern.matcher(workstream.workstreamId()).matches(),
                        "the generated workstream_id matches the file's pattern"),
                () -> assertTrue(digestPattern.matcher(source.digest()).matches(),
                        "the generated digest matches the file's pattern"),
                () -> assertFalse(digestPattern.matcher("A".repeat(64)).matches(),
                        "an upper-case digest is outside the pattern"));
    }

    @Test
    @DisplayName("the intent reference names the intent file's id")
    void intentReference() {
        var intent = SchemaParity.object(SchemaParity.member(schema(), "intent"));
        var reference = SchemaParity.array(intent.get("oneOf")).getLast();

        assertEquals(SchemaParity.load(INTENT).get("$id"),
                SchemaParity.object(reference).get("$ref"), "the intent reference is the intent file's id");
    }

    @Test
    @DisplayName("every document the codec writes validates, the intent through its reference")
    void writtenDocumentsAreValid() {
        var header = header();
        var terminal = header.terminated(TerminalReason.COMPLETED, Instant.parse("2026-12-10T09:00:00Z"));
        var withoutIntent = copyOf(header).intent(null).lifecycle(Lifecycle.DECOMPOSING).build();
        var validator = validator();

        assertAll("the written documents",
                () -> assertValid(validator, EpicHeaderCodec.write(header)),
                () -> assertValid(validator, EpicHeaderCodec.write(terminal)),
                () -> assertValid(validator, EpicHeaderCodec.write(withoutIntent)),
                () -> assertValid(intentValidator(), EpicIntentCodec.write(CoreGenerators.epicIntents().next())));
    }

    /** The intent schema is registered under its id, so the registry resolves the header's {@code $ref} from it. */
    private static Schema validator() {
        return SchemaValidation.compileResolving(Map.of(intentId(), SchemaResource.text(INTENT)),
                SchemaResource.text(HEADER));
    }

    private static Schema intentValidator() {
        return SchemaValidation.compile(SchemaResource.text(INTENT));
    }

    private static String intentId() {
        return String.valueOf(SchemaParity.load(INTENT).get("$id"));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        var violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
