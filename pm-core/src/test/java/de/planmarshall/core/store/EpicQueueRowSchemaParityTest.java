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
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Disposition;
import de.planmarshall.core.store.EpicQueueRow.FollowUp;
import de.planmarshall.core.store.EpicQueueRow.Partition;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The queue row's record and codec keep parity with the schema file {@code queue-row.schema.json} of
 * {@code store-schemas/04}: the codec's members and required members are the file's in order, every nested object's
 * members are its item's in order, every enumeration is the file's closed set, the format version is its constant,
 * every length and numeric bound of the record is asserted in both directions against the file, the patterns are the
 * file's character for character, and every document the codec writes validates.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic queue row schema parity")
class EpicQueueRowSchemaParityTest {

    /** The class-path location of the schema file is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/queue-row.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Map<?, ?> itemSchema(String member) {
        return SchemaParity.object(SchemaParity.member(schema(), member));
    }

    private static Pattern pattern(Map<?, ?> schema, String member) {
        return Pattern.compile(String.valueOf(SchemaParity.member(schema, member).get("pattern")));
    }

    private static Pattern itemPattern(Map<?, ?> schema, String member, String itemMember) {
        return Pattern.compile(String.valueOf(SchemaParity.object(
                SchemaParity.member(schema, member).get("items")).get(itemMember)));
    }

    private static EpicQueueRow row() {
        return CoreGenerators.epicQueueRows().next();
    }

    private static EpicQueueRow.EpicQueueRowBuilder copyOf(EpicQueueRow row) {
        return EpicQueueRow.builder()
                .formatVersion(row.formatVersion())
                .planId(row.planId())
                .ordinal(row.ordinal())
                .position(row.position())
                .workstreamId(row.workstreamId())
                .status(row.status())
                .held(row.held())
                .prerequisites(row.prerequisites())
                .declaredSurface(row.declaredSurface())
                .specSection(row.specSection())
                .doneWhen(row.doneWhen())
                .intake(row.intake())
                .followUp(row.followUp())
                .disposition(row.disposition())
                .origin(row.origin())
                .promotedFrom(row.promotedFrom())
                .stagedAt(row.stagedAt())
                .startedAt(row.startedAt())
                .updatedAt(row.updatedAt());
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertFalse(SchemaParity.properties(schema).isEmpty(), "the file declares its members"),
                () -> assertEquals(EpicQueueRowCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(EpicQueueRowCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(EpicQueueRowCodec.HELD_MEMBERS, SchemaParity.properties(itemSchema("held")),
                        "the hold members are the file's in order"),
                () -> assertEquals(EpicQueueRowCodec.DECLARED_SURFACE_MEMBERS,
                        SchemaParity.properties(itemSchema("declared_surface")),
                        "the declared-surface members are the file's in order"),
                () -> assertEquals(EpicQueueRowCodec.INTAKE_MEMBERS, SchemaParity.properties(itemSchema("intake")),
                        "the intake members are the file's in order"),
                () -> assertEquals(EpicQueueRowCodec.FOLLOW_UP_MEMBERS,
                        SchemaParity.properties(itemSchema("follow_up")),
                        "the follow-up members are the file's in order"),
                () -> assertEquals(EpicQueueRowCodec.DISPOSITION_MEMBERS,
                        SchemaParity.properties(itemSchema("disposition")),
                        "the disposition members are the file's in order"),
                () -> assertEquals(ChatOriginJson.MEMBERS, SchemaParity.properties(itemSchema("origin")),
                        "the origin members are the file's in order"),
                () -> assertEquals(ChatOriginJson.MEMBERS, SchemaParity.required(itemSchema("origin")),
                        "every origin member is required"),
                () -> assertEquals(EpicQueueRowCodec.PROMOTED_FROM_MEMBERS,
                        SchemaParity.properties(itemSchema("promoted_from")),
                        "the promoted-from members are the file's in order"),
                () -> assertEquals(EpicQueueRowCodec.PROMOTED_FROM_MEMBERS,
                        SchemaParity.required(itemSchema("promoted_from")),
                        "every promoted-from member is required"));
    }

    @Test
    @DisplayName("every required member is refused by the codec and every optional one is accepted")
    void requiredByTheCodecIsTheFiles() {
        var written = EpicQueueRowCodec.write(row());

        assertAll("the required members by the codec",
                () -> assertEquals(Set.copyOf(EpicQueueRowCodec.REQUIRED),
                        SchemaParity.requiredByCodec(written, EpicQueueRowCodec::read),
                        "the codec refuses exactly the required members"),
                () -> assertTrue(EpicQueueRowCodec.REQUIRED.contains("position"),
                        "the position is a required member"),
                () -> assertFalse(EpicQueueRowCodec.REQUIRED.contains("intake"), "the intake is optional"),
                () -> assertFalse(EpicQueueRowCodec.REQUIRED.contains("origin"), "the origin is optional"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = EpicQueueRowCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "ordinal")
                        .contains("record-only:ordinal"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("every enumeration is the file's closed set")
    void enumerations() {
        var schema = schema();

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(Status.values(), Status::wireName),
                        SchemaParity.enumOf(schema, "status"), "the statuses are the file's twelve"),
                () -> assertEquals(12, SchemaParity.enumOf(schema, "status").size(),
                        "the file declares twelve statuses"),
                () -> assertTrue(SchemaParity.enumOf(schema, "status").containsAll(List.of("retired", "transferred")),
                        "retired and transferred stay in the set"),
                () -> assertEquals(SchemaParity.wireNames(FollowUp.Kind.values(), FollowUp.Kind::wireName),
                        SchemaParity.enumOf(itemSchema("follow_up"), "kind"), "the follow-up kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Disposition.Kind.values(), Disposition.Kind::wireName),
                        SchemaParity.enumOf(itemSchema("disposition"), "kind"),
                        "the disposition kinds are the file's"));
    }

    @Test
    @DisplayName("the status partition is the specification's and the derived fact is its three")
    void statusPartition() {
        var live = Set.of("staged", "running", "pausing", "paused", "handed_back");

        assertAll("the status partition",
                () -> assertEquals(Set.of(Partition.LIVE, Partition.TERMINAL_SHIPPED,
                                Partition.TERMINAL_CLOSED_UNSHIPPED), Set.of(Partition.values()),
                        "the record declares the three partitions"),
                () -> assertEquals(live, Arrays.stream(Status.values())
                                .filter(status -> status.partition() == Partition.LIVE)
                                .map(Status::wireName).collect(Collectors.toUnmodifiableSet()),
                        "the live partition is the specification's"),
                () -> assertTrue(Status.RUNNING.countsTowardParallelizationScope(),
                        "a running row counts toward the scope"),
                () -> assertTrue(Status.PAUSING.countsTowardParallelizationScope(),
                        "a pausing row counts toward the scope"),
                () -> assertTrue(Status.PAUSED.countsTowardParallelizationScope(),
                        "a paused row counts toward the scope"),
                () -> assertFalse(Status.STAGED.countsTowardParallelizationScope(),
                        "a staged row counts toward no scope"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(EpicQueueRow.FORMAT_VERSION, SchemaParity.bound(
                        SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the length bounds are the file's, in both directions")
    void bounds() {
        var row = row();
        var ordinal = SchemaParity.member(schema(), "ordinal");
        var doneWhen = SchemaParity.member(schema(), "done_when");
        var position = SchemaParity.member(schema(), "position");
        var pathItem = SchemaParity.object(SchemaParity.member(itemSchema("declared_surface"), "paths").get("items"));
        var moduleItem = SchemaParity.object(
                SchemaParity.member(itemSchema("declared_surface"), "modules").get("items"));
        var surface = row.declaredSurface();

        assertAll("the bounds",
                () -> assertDoesNotThrow(() -> copyOf(row)
                                .ordinal("x".repeat(SchemaParity.bound(ordinal, "maxLength"))).build(),
                        "an ordinal at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).ordinal("x".repeat(SchemaParity.bound(ordinal, "maxLength") + 1)).build(),
                        "an ordinal above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).ordinal("x".repeat(SchemaParity.bound(ordinal, "minLength") - 1)).build(),
                        "an ordinal below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> copyOf(row)
                                .doneWhen("x".repeat(SchemaParity.bound(doneWhen, "maxLength"))).build(),
                        "a done_when at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).doneWhen("x".repeat(SchemaParity.bound(doneWhen, "maxLength") + 1)).build(),
                        "a done_when above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).doneWhen("x".repeat(SchemaParity.bound(doneWhen, "minLength") - 1)).build(),
                        "a done_when below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> copyOf(row)
                                .position(SchemaParity.bound(position, "minimum")).build(),
                        "a position at the file's floor is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).position(SchemaParity.bound(position, "minimum") - 1).build(),
                        "a position below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> copyOf(row)
                                .position(SchemaParity.bound(position, "maximum")).build(),
                        "a position at the file's ceiling is accepted"),
                () -> assertDoesNotThrow(() -> new DeclaredSurface(
                                List.of("x".repeat(SchemaParity.bound(pathItem, "minLength"))), surface.modules()),
                        "a path at the file's floor is accepted"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DeclaredSurface(
                                List.of("x".repeat(SchemaParity.bound(pathItem, "minLength") - 1)),
                                surface.modules()),
                        "a path below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> new DeclaredSurface(surface.paths(),
                                List.of("x".repeat(SchemaParity.bound(moduleItem, "minLength")))),
                        "a module at the file's floor is accepted"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DeclaredSurface(surface.paths(),
                                List.of("x".repeat(SchemaParity.bound(moduleItem, "minLength") - 1))),
                        "a module below the file's floor is refused"));
    }

    @Test
    @DisplayName("the patterns are the file's, character for character")
    void patterns() {
        var row = row();
        var schema = schema();
        var held = itemSchema("held");
        var declaredSurface = itemSchema("declared_surface");
        var intake = itemSchema("intake");
        var followUp = itemSchema("follow_up");
        var disposition = itemSchema("disposition");

        assertAll("the patterns",
                () -> assertEquals(pattern(schema, "plan_id").pattern(), EpicQueueRow.PLAN_ID.pattern(),
                        "the plan_id pattern is the file's"),
                () -> assertEquals(pattern(schema, "workstream_id").pattern(), EpicQueueRow.WORKSTREAM_ID.pattern(),
                        "the workstream_id pattern is the file's"),
                () -> assertEquals(pattern(schema, "spec_section").pattern(), EpicQueueRow.SPEC_SECTION.pattern(),
                        "the spec_section pattern is the file's"),
                () -> assertEquals(pattern(held, "reason").pattern(), EpicQueueRow.HELD_REASON.pattern(),
                        "the hold-reason pattern is the file's"),
                () -> assertEquals(itemPattern(schema, "prerequisites", "pattern").pattern(),
                        EpicQueueRow.PLAN_ID.pattern(), "the prerequisite pattern is the plan id's"),
                () -> assertEquals(pattern(intake, "source_epic").pattern(), EpicQueueRow.PLAN_ID.pattern(),
                        "the source-epic pattern is the plan id's"),
                () -> assertEquals(pattern(intake, "source_plan_id").pattern(), EpicQueueRow.PLAN_ID.pattern(),
                        "the source-plan-id pattern is the plan id's"),
                () -> assertEquals(pattern(intake, "message_id").pattern(), EpicQueueRow.MESSAGE_ID.pattern(),
                        "the intake message-id pattern is the file's"),
                () -> assertEquals(pattern(followUp, "source_plan_id").pattern(), EpicQueueRow.PLAN_ID.pattern(),
                        "the follow-up source-plan-id pattern is the plan id's"),
                () -> assertEquals(pattern(followUp, "follow_up_id").pattern(), EpicQueueRow.FOLLOW_UP_ID.pattern(),
                        "the follow-up-id pattern is the file's"),
                () -> assertEquals(pattern(disposition, "message_id").pattern(), EpicQueueRow.MESSAGE_ID.pattern(),
                        "the disposition message-id pattern is the file's"),
                () -> assertEquals(2, SchemaParity.properties(declaredSurface).size(),
                        "the declared surface holds its two members"),
                () -> assertTrue(EpicQueueRow.PLAN_ID.matcher(row.planId()).matches(),
                        "the generated plan_id matches the record's pattern"));
    }

    @Test
    @DisplayName("every document the codec writes validates")
    void writtenDocumentsAreValid() {
        var row = row();
        var withoutOptional = copyOf(row).intake(null).followUp(null).disposition(null).origin(null)
                .promotedFrom(null).build();
        var bare = copyOf(withoutOptional).workstreamId(null).held(null).startedAt(null).build();
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the written documents",
                () -> assertValid(validator, EpicQueueRowCodec.write(row)),
                () -> assertValid(validator, EpicQueueRowCodec.write(withoutOptional)),
                () -> assertValid(validator, EpicQueueRowCodec.write(bare)),
                () -> assertValid(validator,
                        EpicQueueRowCodec.write(row.withStatus(Status.RETIRED, row.updatedAt()))));
    }

    private static String withStatus(String status) {
        return new String(EpicQueueRowCodec.write(row()), UTF_8)
                .replaceFirst("\"status\":\"[a-z_]+\"", "\"status\":\"" + status + "\"");
    }

    @ParameterizedTest(name = "status {0}")
    // the four statuses no act sets, which left the closed vocabulary; their names are the contract
    @ValueSource(strings = {"parked", "superseded", "split", "resolved"})
    @DisplayName("a row with a status no act sets is refused by the schema and by the codec")
    void statusWithoutAnActIsRefused(String status) {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var document = withStatus(status);
        var file = Path.of("plan-1.json");
        var bytes = document.getBytes(UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> EpicQueueRowCodec.read(file, bytes),
                "the codec refuses the removed status");
        assertAll("the removed status",
                () -> assertTrue(document.contains("\"status\":\"" + status + "\""),
                        "the document carries the removed status"),
                () -> assertFalse(SchemaValidation.validate(validator, document).isEmpty(),
                        "the schema refuses the removed status"),
                () -> assertTrue(refusal.getMessage().contains(status), "the refusal names the status it met"));
    }

    @ParameterizedTest(name = "status {0}")
    // the two closed statuses that stay, set by the cross-epic transfer and the withdrawal of a row
    @ValueSource(strings = {"retired", "transferred"})
    @DisplayName("control: a row that is retired or transferred is still read")
    void retiredAndTransferredAreStillRead(String status) {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var document = withStatus(status);

        var read = EpicQueueRowCodec.read(Path.of("plan-1.json"), document.getBytes(UTF_8));

        assertAll("a status that stays",
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, document),
                        "the schema accepts the kept status"),
                () -> assertEquals(status, read.status().wireName(), "the codec reads the kept status"),
                () -> assertEquals(Partition.TERMINAL_CLOSED_UNSHIPPED, read.status().partition(),
                        "the kept status is closed unshipped"));
    }

    @Test
    @DisplayName("control: a follow-up of kind split is still written and read")
    void followUpOfKindSplitIsStillWritten() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        // the plan id, the follow-up id and the ref are fixture values of the row grammar
        var row = copyOf(row()).followUp(new FollowUp("plan-1", "FU-1", FollowUp.Kind.SPLIT,
                "refs/heads/feature/x")).build();

        var document = EpicQueueRowCodec.write(row);

        assertAll("the follow-up kind split",
                () -> assertValid(validator, document),
                () -> assertTrue(new String(document, UTF_8).contains("\"kind\":\"split\""),
                        "the document carries the kind split"),
                () -> assertEquals(FollowUp.Kind.SPLIT,
                        EpicQueueRowCodec.read(Path.of("plan-1.json"), document).followUp().kind(),
                        "the codec reads the kind split back"));
    }

    @Test
    @DisplayName("the schema refuses a document that holds a removed member or another status")
    void schemaRefusesRemovedMembers() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var row = row();
        var document = new String(EpicQueueRowCodec.write(row), UTF_8);
        var beyondTheCeiling = document.replaceFirst("\"position\":-?[0-9]+",
                "\"position\":" + (Integer.MAX_VALUE + 1L));

        assertAll("the schema's closed shape",
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, document),
                        "the written row validates"),
                () -> assertFalse(SchemaValidation.validate(validator,
                                document.replaceFirst("\\{", "{\"regrounded_at_sha\":null,")).isEmpty(),
                        "the schema refuses the removed re-grounding member"),
                () -> assertFalse(SchemaValidation.validate(validator,
                                document.replaceFirst("\"format_version\":1", "\"format_version\":2")).isEmpty(),
                        "the schema refuses another format version"),
                () -> assertFalse(SchemaValidation.validate(validator, beyondTheCeiling).isEmpty(),
                        "the schema refuses a position above its ceiling"),
                () -> assertTrue(assertThrows(StoreRefusal.class,
                        () -> EpicQueueRowCodec.read(Path.of("plan-1.json"),
                                beyondTheCeiling.getBytes(UTF_8)),
                        "the codec refuses a position above its ceiling")
                        .getMessage().contains("position"), "the refusal names the position"));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        var violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
