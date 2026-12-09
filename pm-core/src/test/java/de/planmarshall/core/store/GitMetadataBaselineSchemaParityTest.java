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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.profile.JsonDocument;

/**
 * The codec of the git-metadata baseline keeps parity with its schema (Store Schemas § Git Metadata Baseline, ADR
 * {@code runtime-job/026}): the members in schema order, every one required, the format version, the bounds of a part
 * name and digest, and the rule that a withheld baseline names no part. The schema is the file
 * {@code de/planmarshall/core/store/git-metadata-baseline.schema.json} beside the codec, read from the class path.
 * <p>
 * The contract of this class is the schema file, its part-name and digest bounds, and the withheld-baseline rule; the
 * written baseline's part key and digest, and the refused document, are chosen for their shape.
 */
@DisplayName("Git metadata baseline schema parity")
class GitMetadataBaselineSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/git-metadata-baseline.schema.json";

    private static Map<?, ?> schema;
    private static Map<?, ?> properties;

    @BeforeAll
    static void readSchema() {
        schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
    }

    @Test
    @DisplayName("the members of the document are the members of the schema in schema order, every one required")
    void membersEqualSchema() {
        var expected = names(properties.keySet());

        assertAll("The document members equal the schema's",
                () -> assertFalse(expected.isEmpty(), "the schema declares members"),
                () -> assertEquals("GitMetadataBaseline", schema.get("title"), "the title names the baseline"),
                () -> assertEquals(GitMetadataBaselineCodec.MEMBERS, expected, "the codec follows the schema order"),
                () -> assertEquals(Set.copyOf(GitMetadataBaselineCodec.MEMBERS),
                        Set.copyOf(names(SchemaResource.array(schema.get("required")))),
                        "the required members are every member"));
    }

    @Test
    @DisplayName("the format version and the bounds of a part are the schema's")
    void boundsEqualSchema() {
        var parts = SchemaResource.object(properties.get("parts"));
        var name = SchemaResource.object(parts.get("propertyNames"));
        var digest = SchemaResource.object(parts.get("additionalProperties"));

        assertAll("The format version and the bounds are the schema's",
                () -> assertEquals(GitMetadataBaseline.FORMAT_VERSION,
                        number(SchemaResource.object(properties.get("format_version")).get("const")),
                        "the format version is the schema's const"),
                () -> assertEquals(GitMetadataBaseline.MAX_PART_NAME, number(name.get("maxLength")),
                        "the part name bound is the schema's"),
                () -> assertEquals(1, number(name.get("minLength")), "a part name is never empty"),
                () -> assertEquals(GitMetadataBaseline.MAX_DIGEST, number(digest.get("maxLength")),
                        "the digest bound is the schema's"),
                () -> assertEquals(GitMetadataBaseline.DIGEST_PATTERN, digest.get("pattern"),
                        "the digest pattern is the schema's"),
                () -> assertEquals(1, number(digest.get("minLength")), "a digest is never empty"));
    }

    @Test
    @DisplayName("a withheld baseline names no part, as the schema's rule says")
    void withheldRuleEqualsSchema() {
        var rule = SchemaResource.object(SchemaResource.array(schema.get("allOf")).getFirst());
        var condition = SchemaResource.object(SchemaResource.object(rule.get("if")).get("properties"));
        var then = SchemaResource.object(rule.get("then"));

        assertAll("The withheld rule is the schema's",
                () -> assertEquals(Boolean.TRUE, booleanOf(condition, "withheld"),
                        "the rule fires on a withheld baseline"),
                () -> assertEquals(0, number(SchemaResource.object(
                        SchemaResource.object(then.get("properties")).get("parts")).get("maxProperties")),
                        "a withheld baseline names no part"),
                () -> assertTrue(GitMetadataBaseline.withholding().withheld(),
                        "the codec writes a withheld baseline without parts"));
    }

    @Test
    @DisplayName("the document the codec writes satisfies the schema's members and bounds")
    void writtenDocumentSatisfiesSchema() {
        var parts = new TreeMap<String, String>();
        parts.put(".git/config", "a".repeat(64));
        var document = JsonDocument.parse(GitMetadataBaselineCodec.write(GitMetadataBaseline.of(parts)), "baseline");
        var formatVersion = document.member("format_version").orElseThrow().integerValue().orElseThrow();
        var withheld = document.member("withheld").orElseThrow().booleanValue().orElseThrow();
        var partsNode = document.member("parts").orElseThrow();
        var writtenDigest = partsNode.member(".git/config").orElseThrow().text().orElseThrow();
        var pattern = Pattern.compile(String.valueOf(digestSchema().get("pattern")));

        assertAll("The written document satisfies the schema",
                () -> assertEquals(names(properties.keySet()), List.copyOf(document.members().keySet()),
                        "the members are the schema's, in its order"),
                () -> assertEquals(GitMetadataBaseline.FORMAT_VERSION, (int) formatVersion,
                        "the format version is the schema's const"),
                () -> assertFalse(withheld, "a recorded baseline is not withheld"),
                () -> assertTrue(partsNode.isObject(), "the parts are an object"),
                () -> assertTrue(partsNode.member(".git/config").isPresent(), "the written part is present"),
                () -> assertTrue(pattern.matcher(writtenDigest).matches(),
                        "the written digest is one the schema's pattern admits"));
    }

    private static Map<?, ?> digestSchema() {
        return SchemaResource.object(SchemaResource.object(properties.get("parts")).get("additionalProperties"));
    }

    @Test
    @DisplayName("a malformed digest is refused by the schema's pattern, not by a bound")
    void malformedDigestIsRefused() {
        var pattern = Pattern.compile(String.valueOf(digestSchema().get("pattern")));
        var malformed = "A".repeat(64);
        var admitted = "a".repeat(64);
        var refused = ("{\"format_version\": 1, \"withheld\": false, \"parts\": {\"a\": \"" + malformed + "\"}}")
                .getBytes(StandardCharsets.UTF_8);
        var accepted = ("{\"format_version\": 1, \"withheld\": false, \"parts\": {\"a\": \"" + admitted + "\"}}")
                .getBytes(StandardCharsets.UTF_8);
        var file = Path.of("baseline.json");

        assertAll("The refusal is the schema's pattern",
                () -> assertFalse(pattern.matcher(malformed).matches(), "the pattern refuses a non-lowercase digest"),
                () -> assertTrue(pattern.matcher(admitted).matches(), "the pattern admits a lower-case SHA-256"),
                () -> assertThrows(StoreRefusal.class, () -> GitMetadataBaselineCodec.read(file, refused),
                        "the codec refuses the value the pattern refuses"),
                () -> assertDoesNotThrow(() -> GitMetadataBaselineCodec.read(file, accepted),
                        "the same document with an admitted digest is read"));
    }

    private static Object booleanOf(Map<?, ?> owner, String name) {
        return SchemaResource.object(owner.get(name)).get("const");
    }

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }
}
