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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.OrgTarget;
import de.planmarshall.core.store.GrantRecord.ProjectTarget;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.GrantRecordGenerator;

/**
 * The access grant record and its codec keep parity with the shipped schema {@code grant-record.schema.json} (PM-SEC-2,
 * PM-ARCH-11; Store Schemas § Access Grant Record): the members the codec writes over the three target shapes are the
 * members of the schema, the members whose removal the codec refuses are the required ones, the values of
 * {@code access} and of the operator's {@code channel} are the wire names of the enums, the format version is the
 * schema's {@code const}, the reason's bound is the schema's {@code maxLength}, every record the codec writes is valid
 * against the schema, and a line the schema calls invalid is a line the codec refuses. Two negative controls prove
 * that the member comparison fails when the schema and the type differ.
 */
@EnableGeneratorController
@DisplayName("Access grant record schema parity")
// The schema file, its member names and the literal lines are contracts; the written records are generated.
class GrantSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/grant-record.schema.json";
    private static final Path FILE = Path.of(GrantLog.FILE_NAME);

    private static Map<?, ?> schema;
    private static Schema validator;

    @BeforeAll
    static void readSchema() {
        schema = SchemaParity.load(SCHEMA);
        validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
    }

    /** One written record per target shape, the repository with its host and the operator with its device. */
    private static List<byte[]> writtenShapes() {
        var withDevice = new Operator(Channel.WEB, "dev-0123456789ab", CoreGenerators.lowerCaseWords(3, 12).next());
        return Stream.of(GrantRecordGenerator.grant(GrantRecordGenerator.project(), Access.READ_WRITE),
                GrantRecordGenerator.grant(GrantRecordGenerator.org(), Access.READ),
                GrantRecordGenerator.grant(GrantRecordGenerator.repoOnAnotherForge(), Access.READ))
                .map(grant -> GrantCodec.write(grant.toBuilder().operator(withDevice).build())).toList();
    }

    /** The members the codec writes over all shapes, in the order of the schema. */
    private static List<String> writtenMembers() {
        var written = writtenShapes().stream().flatMap(line -> SchemaParity.members(line).stream()).distinct()
                .toList();
        return SchemaParity.properties(schema).stream().filter(written::contains).toList();
    }

    @Test
    @DisplayName("the members the codec writes over the three shapes are the members of the schema")
    void membersEqualSchema() {
        var written = writtenMembers();

        assertAll(
                () -> assertEquals(SchemaParity.properties(schema), written, "the codec writes every schema member"),
                () -> assertEquals(List.of(), SchemaParity.memberDiffs(written, schema),
                        "the record and the schema should agree"));
    }

    @Test
    @DisplayName("each written line holds its members in the order of the schema")
    void membersInSchemaOrder() {
        var order = SchemaParity.properties(schema);

        for (var line : writtenShapes()) {
            var members = SchemaParity.members(line);
            assertEquals(order.stream().filter(members::contains).toList(), members,
                    "a line follows the order of the schema");
        }
    }

    @Test
    @DisplayName("the comparison fails when the schema and the type differ (negative controls)")
    void comparisonFailsOnADifference() {
        var written = writtenMembers();
        var added = "undeclared_" + CoreGenerators.lowerCaseWords(3, 12).next();

        assertAll(
                () -> assertEquals(List.of("file-only:" + added), SchemaParity.withFileOnly(written, schema, added),
                        "a member only in the schema is reported"),
                () -> assertEquals(List.of("record-only:host"), SchemaParity.withRecordOnly(written, schema, "host"),
                        "a member only in the record is reported"));
    }

    @Test
    @DisplayName("the members whose removal the codec refuses are the required members of the schema")
    void requiredEqualsSchema() {
        var org = GrantCodec.write(GrantRecordGenerator.grant(GrantRecordGenerator.org(), Access.READ));

        var required = SchemaParity.requiredByCodec(org, GrantCodec::read);

        var expected = new TreeSet<>(SchemaParity.required(schema));
        // The one target of the line: the schema requires it through its oneOf, not through the top-level list.
        expected.add("org");
        assertEquals(expected, required, "the codec requires what the schema requires");
    }

    @Test
    @DisplayName("the accesses, the channels, the format version and the reason bound are those of the schema")
    void valuesEqualSchema() {
        var operator = SchemaParity.member(schema, "operator");
        var channels = SchemaParity.values(SchemaParity.object(operator.get("properties")).get("channel"));
        var version = ((Number) SchemaParity.member(schema, "format_version").get("const")).intValue();

        assertAll(
                () -> assertEquals(SchemaParity.enumOf(schema, "access"),
                        SchemaParity.wireNames(Access.values(), Access::wireName),
                        "the accesses are the schema's enum"),
                () -> assertEquals(channels, SchemaParity.wireNames(Channel.values(), Channel::wireName),
                        "the channels are the schema's enum"),
                () -> assertEquals(GrantRecord.FORMAT_VERSION, version, "the version is the schema's const"),
                () -> assertEquals(GrantRecord.MAX_REASON_LENGTH,
                        SchemaParity.bound(SchemaParity.member(schema, "reason"), "maxLength"),
                        "the reason bound is the schema's maxLength"),
                () -> assertEquals(operatorMembersTheCodecRequires(SchemaParity.object(operator.get("properties"))
                        .keySet()), Set.copyOf(SchemaParity.required(operator)),
                        "the operator requires what the codec does"));
    }

    /** The members of the operator without which the codec refuses a line that names a device: its required ones. */
    private static Set<String> operatorMembersTheCodecRequires(Set<?> names) {
        var members = names.stream().map(String::valueOf).collect(Collectors.toSet());
        var operator = new Operator(Channel.WEB, "dev-%012x".formatted(Generators.longs(0, 0xFFFF_FFFF_FFFFL)
                .next()), CoreGenerators.lowerCaseWords(3, 12).next());
        var line = new String(GrantCodec.write(GrantRecordGenerator.grant(GrantRecordGenerator.org(), Access.READ)
                .toBuilder().operator(operator).build()), UTF_8);
        return members.stream().filter(member -> {
            var without = line.replaceFirst("\"" + member + "\":\"[^\"]*\",?", "").replace(",}", "}");
            assertNotEquals(line, without, "the line should name the member");
            return refused(without);
        }).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("every record the codec writes is valid against the schema")
    void writtenRecordsAreValid() {
        for (var line : writtenShapes()) {
            assertEquals(List.of(), SchemaValidation.validate(validator, new String(line, UTF_8)),
                    "a written record is valid");
        }
        for (var count = 0; count < 20; count++) {
            var generated = new String(GrantCodec.write(CoreGenerators.grantRecords().next()), UTF_8);
            assertEquals(List.of(), SchemaValidation.validate(validator, generated),
                    "a generated record is valid");
        }
    }

    @Test
    @DisplayName("a schema-valid line decodes to a record equal to the one encoded")
    void aValidLineDecodesToItsRecord() {
        var grant = CoreGenerators.grantRecords().next();
        var line = new String(GrantCodec.write(grant), UTF_8);

        assertAll(
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, line), "the written line is schema-valid"),
                () -> assertEquals(grant, GrantCodec.read(FILE, line.getBytes(UTF_8)),
                        "the valid line decodes to its record"));
    }

    static Stream<Arguments> mutations() {
        return Stream.of(
                Arguments.of("a second target", Map.of("org", "o")),
                Arguments.of("a host beside a project", Map.of("host", "forge.example")),
                Arguments.of("an undeclared member", Map.of("plan_id", "p")),
                Arguments.of("another format version", Map.of("format_version", 2)),
                Arguments.of("an undeclared access", Map.of("access", "write")),
                Arguments.of("an empty reason", Map.of("reason", "")),
                Arguments.of("a project id that breaks its pattern", Map.of("project_id", "Not_An_Id")),
                Arguments.of("a channel outside the two clients",
                        Map.of("operator", Map.of("channel", "mcp", "os_principal", "op"))),
                Arguments.of("an operator with an undeclared member",
                        Map.of("operator", Map.of("channel", "cli", "os_principal", "op", "role", "x"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mutations")
    @DisplayName("a line the schema calls invalid is a line the codec refuses (wire contract)")
    void schemaAndCodecRefuseTheSameLine(String defect, Map<String, Object> change) {
        var document = new LinkedHashMap<String, Object>();
        SchemaParity.document(GrantCodec.write(GrantRecordGenerator.grant(GrantRecordGenerator.project(),
                Access.READ))).forEach((name, value) -> document.put(String.valueOf(name), value));
        document.putAll(change);
        var line = SchemaParity.text(document);

        assertAll(defect,
                () -> assertFalse(SchemaValidation.validate(validator, line).isEmpty(),
                        "the schema calls the line invalid"),
                () -> assertTrue(refused(line), "the codec refuses the same line"));
    }

    @Test
    @DisplayName("read-write on a provider target violates the schema and is refused by the codec")
    void readWriteOnAProviderTarget() {
        for (var target : List.of(GrantRecordGenerator.org(), GrantRecordGenerator.repo())) {
            var line = new String(GrantCodec.write(GrantRecordGenerator.grant(target, Access.READ)), UTF_8)
                    .replace("\"access\":\"read\"", "\"access\":\"read-write\"");

            assertAll(
                    () -> assertFalse(SchemaValidation.validate(validator, line).isEmpty(),
                            "the schema refuses a provider write"),
                    () -> assertTrue(refused(line), "the codec refuses a provider write"));
        }
    }

    /** The shapes that tell the four forms apart; {@code w} stands for a generated word. */
    @ParameterizedTest(name = "the candidate ''{0}''")
    @ValueSource(strings = {"w", "w-w", "-w", "w/w", "W", "w.w:8443", "/w", "w/", "a", "ab", ""})
    @DisplayName("the patterns of the targets are the forms the record enforces")
    void patternsEqualForms(String shape) {
        var word = CoreGenerators.lowerCaseWords(3, 12).next();
        var candidate = shape.replace("w", word).replace("W", word.toUpperCase(Locale.ROOT));
        var project = Pattern.compile(String.valueOf(SchemaParity.member(schema, "project_id").get("pattern")));
        var org = Pattern.compile(String.valueOf(SchemaParity.member(schema, "org").get("pattern")));
        var repo = Pattern.compile(String.valueOf(SchemaParity.member(schema, "repo").get("pattern")));
        var host = Pattern.compile(String.valueOf(SchemaParity.member(schema, "host").get("pattern")));

        assertAll("candidate '" + candidate + "'",
                () -> assertEquals(project.matcher(candidate).matches(), builds(() -> new ProjectTarget(candidate)),
                        "the project id form is the pattern"),
                () -> assertEquals(org.matcher(candidate).matches(), builds(() -> new OrgTarget(candidate)),
                        "the organisation form is the pattern"),
                () -> assertEquals(repo.matcher(candidate).matches(),
                        builds(() -> new RepoTarget(candidate, null)), "the repository form is the pattern"),
                () -> assertEquals(host.matcher(candidate).matches(),
                        builds(() -> new RepoTarget(word + "/" + word, candidate)),
                        "the host form is the pattern"));
    }

    private static boolean builds(Runnable construction) {
        try {
            construction.run();
            return true;
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    private static boolean refused(String line) {
        try {
            GrantCodec.read(FILE, line.getBytes(UTF_8));
            return false;
        } catch (StoreRefusal _) {
            return true;
        }
    }
}
