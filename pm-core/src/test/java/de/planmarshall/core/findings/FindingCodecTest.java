/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonToken;
import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.findings.Finding.Screen;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The strict finding codec and its schema pin (PM-IMPL-2, Store Schemas § Findings Ledger Record): every document it
 * writes validates against {@code finding-record.schema.json}, every strict refusal is a document the schema refuses,
 * and the member list is the schema's properties in schema order.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Finding codec")
class FindingCodecTest {

    // The class-path location of the schema file and its keywords are the contract.
    private static final String SCHEMA_PATH = "de/planmarshall/core/findings/finding-record.schema.json";

    private static Schema schema;
    private static String schemaText;

    @BeforeAll
    static void readSchema() {
        schemaText = SchemaResource.text(SCHEMA_PATH);
        schema = SchemaValidation.compile(schemaText);
    }

    private static List<String> violations(Schema compiled, String document) {
        return SchemaValidation.validate(compiled, document).stream()
                .map(violation -> violation + " in " + document).toList();
    }

    private static Map<?, ?> schemaProperties() {
        var schemaMap = SchemaResource.load(SCHEMA_PATH);
        return SchemaResource.object(schemaMap.get("properties"));
    }

    private static List<String> schemaRequired() {
        var schemaMap = SchemaResource.load(SCHEMA_PATH);
        return SchemaResource.array(schemaMap.get("required")).stream().map(String::valueOf).toList();
    }

    private static List<String> topLevelMembers(byte[] json) throws IOException {
        var members = new ArrayList<String>();
        try (var parser = new JsonFactory().createParser(json)) {
            var depth = 0;
            while (parser.nextToken() != null) {
                var token = parser.currentToken();
                if (token == JsonToken.FIELD_NAME && depth == 1) {
                    members.add(parser.currentName());
                } else if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
                    depth++;
                } else if (token == JsonToken.END_OBJECT || token == JsonToken.END_ARRAY) {
                    depth--;
                }
            }
        }
        return members;
    }

    @Test
    @DisplayName("a record with every member round-trips through the codec")
    void roundTripOfEveryMember() {
        var finding = CoreGenerators.findings().next();

        var read = FindingCodec.read(FindingCodec.write(finding));

        assertEquals(finding, read, "the record round-trips with every member");
    }

    @Test
    @DisplayName("the codec member list is the schema's properties in schema order")
    void membersAreSchemaMembersInOrder() {
        var expected = schemaProperties().keySet().stream().map(String::valueOf).toList();

        assertAll(
                () -> assertEquals(FindingCodec.MEMBERS, expected,
                        "the codec member list matches the schema properties in order"),
                () -> assertEquals(FindingCodec.REQUIRED, schemaRequired(),
                        "the codec required list matches the schema required members"));
    }

    @Test
    @DisplayName("a written document is valid and writes every member in schema order")
    void writtenDocumentValidatesAndKeepsOrder() {
        var finding = CoreGenerators.findings().next();
        var document = new String(FindingCodec.write(finding), UTF_8);

        assertAll(
                () -> assertEquals(List.of(), violations(schema, document),
                        "the written document has no schema violation"),
                () -> assertEquals(FindingCodec.MEMBERS, topLevelMembers(FindingCodec.write(finding)),
                        "the written members are in schema order"));
    }

    static List<Arguments> schemaRefusedDocuments() {
        var finding = CoreGenerators.findings().next();
        var document = new String(FindingCodec.write(finding), UTF_8);
        var clean = finding.toBuilder().screen(new Screen(Screen.Verdict.CLEAN, false, List.of())).build();
        var cleanDocument = new String(FindingCodec.write(clean), UTF_8);
        List<Arguments> variants = new ArrayList<>();
        variants.add(Arguments.of("unknown member",
                document.substring(0, document.length() - 1) + ",\"extra\":1}"));
        variants.add(Arguments.of("missing required summary",
                document.replace("\"summary\":\"" + finding.summary() + "\",", "")));
        variants.add(Arguments.of("wrong type blocking", document.replace("\"blocking\":true", "\"blocking\":\"yes\"")));
        variants.add(Arguments.of("undeclared severity",
                document.replace("\"severity\":\"major\"", "\"severity\":\"catastrophe\"")));
        variants.add(Arguments.of("malformed finding id",
                document.replace("\"finding_id\":\"" + finding.findingId() + "\"", "\"finding_id\":\"X-1\"")));
        variants.add(Arguments.of("empty summary",
                document.replace("\"summary\":\"" + finding.summary() + "\"", "\"summary\":\"\"")));
        variants.add(Arguments.of("line below one",
                document.replace("\"line\":" + finding.line(), "\"line\":0")));
        variants.add(Arguments.of("security on another source",
                document.replace("\"source\":\"security_audit\"", "\"source\":\"qgate\"")));
        variants.add(Arguments.of("null screen spans",
                cleanDocument.replace("\"spans\":[]", "\"spans\":null")));
        variants.add(Arguments.of("malformed instant",
                document.replace(finding.createdAt().toString(), "not-an-instant")));
        variants.add(Arguments.of("impossible instant fields",
                document.replace(finding.createdAt().toString(), "2026-13-45T99:99:99Z")));
        variants.add(Arguments.of("line above the integer maximum",
                document.replace("\"line\":" + finding.line(), "\"line\":2147483648")));
        var created = finding.createdAt().toString();
        variants.add(Arguments.of("lower-case instant designators",
                document.replace(created, created.replace('T', 't').replace('Z', 'z'))));
        variants.add(Arguments.of("instant year above the schema range",
                document.replace(created, "+10000-01-01T00:00:00Z")));
        variants.add(Arguments.of("omitted transmit_outcome with a transmit reason",
                document.replace("\"transmit_outcome\":\"" + finding.transmitOutcome().wireName() + "\",", "")
                        .replace("\"transmit_reason\":null", "\"transmit_reason\":\"reply_failed\"")));
        return variants;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("schemaRefusedDocuments")
    @DisplayName("a strict refusal is a document the schema refuses")
    void strictRefusalIsSchemaRefusal(String name, String document) {
        var refusals = assertThrows(IllegalArgumentException.class, () -> FindingCodec.read(document.getBytes(UTF_8)),
                "the codec refuses " + name);

        assertAll(
                () -> assertFalse(refusals.getMessage().isBlank(), "the refusal names what is wrong"),
                () -> assertFalse(violations(schema, document).isEmpty(), "the schema refuses " + name));
    }

    @Test
    @DisplayName("a duplicate member, trailing content and malformed JSON are refused")
    void nonCanonicalContentIsRefused() {
        var finding = CoreGenerators.findings().next();
        var document = new String(FindingCodec.write(finding), UTF_8);
        var duplicate = document.replaceFirst("\\{", "{\"format_version\":1,");
        var malformedInstant = document.replace(finding.createdAt().toString(), "not-an-instant");

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> FindingCodec.read(duplicate.getBytes(UTF_8)), "a duplicate member is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> FindingCodec.read((document + "{}").getBytes(UTF_8)),
                        "content after the object is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> FindingCodec.read("{".getBytes(UTF_8)), "malformed JSON is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> FindingCodec.read(malformedInstant.getBytes(UTF_8)),
                        "a malformed instant is refused by the codec"));
    }

    @Test
    @DisplayName("schema defaults and offset instants are accepted by the codec")
    void schemaDefaultsAndOffsetInstantsAreAccepted() {
        var finding = CoreGenerators.findings().next();
        var document = new String(FindingCodec.write(finding), UTF_8);
        var withoutDefaults = document
                .replace("\"transmit_outcome\":\"" + finding.transmitOutcome().wireName() + "\",", "")
                .replace("\"resolve_state\":\"" + finding.resolveState().wireName() + "\",", "");
        var offset = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX")
                .format(finding.createdAt().atOffset(ZoneOffset.ofHours(2)));
        var withOffset = document.replace(finding.createdAt().toString(), offset);
        var expectedDefaults = finding.toBuilder().resolveState(ResolveState.NOT_APPLICABLE).build();

        assertAll(
                () -> assertEquals(List.of(), violations(schema, withoutDefaults),
                        "the schema accepts omitted defaults"),
                () -> assertEquals(expectedDefaults, FindingCodec.read(withoutDefaults.getBytes(UTF_8)),
                        "the codec reads omitted defaults with the schema defaults"),
                () -> assertEquals(List.of(), violations(schema, withOffset),
                        "the schema accepts an offset instant"),
                () -> assertEquals(finding, FindingCodec.read(withOffset.getBytes(UTF_8)),
                        "the codec reads an offset instant as the same instant"));
    }

    @Test
    @DisplayName("a mutant finding round-trips with its producer and type and validates")
    void mutantFindingRoundTrips() {
        var finding = CoreGenerators.findings().next().toBuilder()
                .source(FindingSourceKind.MUTATION)
                .findingType(FindingType.SURVIVING_MUTANT)
                .security(null)
                .submittedSeverity(null)
                .blocking(false)
                .build();
        var document = new String(FindingCodec.write(finding), UTF_8);

        assertAll(
                () -> assertEquals(finding, FindingCodec.read(document.getBytes(UTF_8)),
                        "the mutant finding round-trips with its producer and type"),
                () -> assertEquals(List.of(), violations(schema, document),
                        "the mutant finding validates against the schema"),
                () -> assertFalse(finding.blocking(), "the mutant finding is non-blocking"));
    }

    @Test
    @DisplayName("a claim_refuted suppression round-trips and validates")
    void claimRefutedSuppressedRoundTrips() {
        var finding = CoreGenerators.findings().next().toBuilder()
                .disposition(Disposition.SUPPRESS)
                .suppressReason(SuppressReason.CLAIM_REFUTED)
                .resolution(Resolution.SUPPRESSED)
                .build();
        var document = new String(FindingCodec.write(finding), UTF_8);

        assertAll(
                () -> assertEquals(finding, FindingCodec.read(document.getBytes(UTF_8)),
                        "the suppressed claim_refuted record round-trips"),
                () -> assertEquals(List.of(), violations(schema, document),
                        "the suppressed claim_refuted record validates"));
    }

    @Test
    @DisplayName("writing an instant whose normalized year is outside the schema range is refused")
    void writtenInstantOutsideSchemaRangeIsRefused() {
        var finding = CoreGenerators.findings().next().toBuilder()
                .createdAt(Instant.parse("+10000-01-01T00:00:00Z"))
                .build();

        assertThrows(IllegalArgumentException.class, () -> FindingCodec.write(finding),
                "the codec refuses a year outside the schema's four digits");
    }

    @Test
    @DisplayName("a schema change alone fails the written document and a codec-only member fails the schema")
    void oneSidedChangeIsCaught() {
        var document = new String(FindingCodec.write(CoreGenerators.findings().next()), UTF_8);
        var changedSchema = SchemaValidation.compile(schemaText.replace("\"required\": [\n    \"format_version\",",
                "\"required\": [\n    \"vendor_extra\",\n    \"format_version\","));
        var withExtraMember = document.substring(0, document.length() - 1) + ",\"vendor_extra\":1}";

        assertAll(
                () -> assertNotEquals(schemaText, schemaText.replace("\"required\": [\n    \"format_version\",",
                                "\"required\": [\n    \"vendor_extra\",\n    \"format_version\","),
                        "the schema fixture changed"),
                () -> assertFalse(violations(changedSchema, document).isEmpty(),
                        "a changed schema rejects the current document"),
                () -> assertFalse(violations(schema, withExtraMember).isEmpty(),
                        "the schema rejects a member the codec alone added"));
    }
}
