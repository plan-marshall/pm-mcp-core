/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.profile.JsonNode;

/**
 * The closed readers of the three configuration files: the root check, the version, undeclared keys, domains, the absent
 * file and the consequence class of each kind (PM-WATCH-EXT-21, PM-WATCH-STORE-25).
 */
@DisplayName("Configuration file readers")
class ConfigFileReaderTest {

    private static Stream<Arguments> nonObjectRoots() {
        return Stream.of(ConfigFileReader.Kind.values())
                .flatMap(kind -> Stream.of("null", "[]", "\"x\"")
                        .map(content -> Arguments.of(kind, content)));
    }

    @ParameterizedTest
    @MethodSource("nonObjectRoots")
    @DisplayName("Should fail a non-object root before any field access")
    void shouldFailANonObjectRoot(ConfigFileReader.Kind kind, String content) {
        var reading = ConfigFileReader.read(kind, content);

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(),
                "A non-object root should invalidate the file");
        assertTrue(reading.values().isEmpty(), "A refused file should contribute no value");
        assertEquals(1, reading.findings().size(), "A non-object root should raise one finding");
        var finding = reading.findings().getFirst();
        assertEquals(ConfigFinding.Code.CONFIG_INVALID, finding.code(), "The finding should be config_invalid");
        assertEquals("", finding.pointer(), "The root finding should name the document pointer");
        assertEquals(kind.consequenceClass(), finding.consequenceClass(),
                "The finding should carry its kind's consequence class");
    }

    @Test
    @DisplayName("Should name file and pointer of an undeclared key")
    void shouldNameFileAndPointerOfAnUndeclaredKey() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT,
                "{\"format_version\":1,\"undeclared\":true}");

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(), "An undeclared key should invalidate the file");
        assertEquals(1, reading.findings().size(), "An undeclared key should raise one finding");
        var finding = reading.findings().getFirst();
        assertEquals(ConfigFinding.Code.UNKNOWN_CONFIG_KEY, finding.code(), "The finding should be unknown_config_key");
        assertEquals("project.json", finding.file(), "The finding should name the file");
        assertEquals("/undeclared", finding.pointer(), "The finding should name the JSON pointer");
        assertTrue(reading.values().isEmpty(), "An invalid reading should expose no values");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"format_version\":1}", "{\"format_version\":1,\"revision\":-1}",
            "{\"format_version\":1,\"revision\":\"bad\"}"})
    @DisplayName("Should refuse a missing, negative or non-integer operator revision")
    void shouldRefuseAnInvalidOperatorRevision(String content) {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, content);

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(), "An invalid revision should refuse the file");
        assertEquals("/revision", reading.findings().getFirst().pointer(), "The finding should name the revision");
    }

    @Test
    @DisplayName("Should refuse a member name that contains a dot")
    void shouldRefuseAMemberNameWithADot() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT,
                "{\"format_version\":1,\"review.currency\":\"exact_sha\"}");

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(), "A dotted member should refuse the file");
        assertEquals("/review.currency", reading.findings().getFirst().pointer(),
                "The finding should name the dotted member");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "2"})
    @DisplayName("Should refuse an outdated and a newer format version with both versions")
    void shouldRefuseAnotherFormatVersion(String version) {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.WORKFLOW,
                "{\"format_version\":" + version + "}");

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(), "Another version should refuse the file");
        var finding = reading.findings().getFirst();
        var expected = "0".equals(version) ? ConfigFinding.Code.FORMAT_OUTDATED : ConfigFinding.Code.FORMAT_NEWER;
        assertEquals(expected, finding.code(), "The finding should name the version direction");
        assertTrue(finding.reason().contains(version), "The finding should name the found version");
        assertTrue(finding.reason().contains("1"), "The finding should name the current version");
    }

    @Test
    @DisplayName("Should refuse a missing or non-integer format version")
    void shouldRefuseMissingOrNonIntegerFormatVersion() {
        var missing = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, "{}");
        var nonInteger = ConfigFileReader.read(ConfigFileReader.Kind.WORKFLOW, "{\"format_version\":\"1\"}");

        assertEquals("/format_version", missing.findings().getFirst().pointer(),
                "A missing version should be named at its pointer");
        assertEquals("/format_version", nonInteger.findings().getFirst().pointer(),
                "A non-integer version should be named at its pointer");
    }

    @Test
    @DisplayName("Should read an absent file as no deviation")
    void shouldReadAnAbsentFileAsNoDeviation() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, null);

        assertEquals(ConfigFileReader.Status.ABSENT, reading.status(), "An absent file should be absent");
        assertTrue(reading.values().isEmpty(), "An absent file should yield no entry");
        assertTrue(reading.findings().isEmpty(), "An absent file should yield no finding");
    }

    @Test
    @DisplayName("Should yield the file's values by effective key, wildcard included")
    void shouldYieldValuesByEffectiveKey() {
        var project = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT,
                "{\"format_version\":1,\"branch_prefix\":\"trunk/\",\"review\":{\"optional_bots\":[\"coderabbit\"],"
                        + "\"currency\":\"exact_sha\"},\"issues\":{\"write_back\":true}}");
        var local = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG,
                "{\"format_version\":1,\"revision\":0,\"integrations\":{\"github\":{\"variant\":\"native\"}}}");

        assertEquals(ConfigFileReader.Status.VALID, project.status(), "The valid project file should be accepted");
        assertEquals("trunk/", project.values().get("project.branch_prefix").text().orElseThrow(),
                "The scalar value should be read by its effective key");
        assertEquals("native", local.values().get("local-config.integrations.github.variant").text().orElseThrow(),
                "The wildcard key should be read by its concrete form");
        assertFalse(project.values().containsKey("project.format_version"),
                "The metadata member should not be a configuration value");
    }

    @Test
    @DisplayName("Should report a value outside its domain at its pointer")
    void shouldReportAValueOutsideItsDomain() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT,
                "{\"format_version\":1,\"branch_prefix\":7}");

        var finding = reading.findings().getFirst();
        assertEquals(ConfigFinding.Code.VALUE_OUT_OF_DOMAIN, finding.code(), "The finding should name the domain");
        assertEquals("/branch_prefix", finding.pointer(), "The finding should name the value's pointer");
    }

    @Test
    @DisplayName("Should report an invalid operator file as source invalid")
    void shouldReportAnInvalidOperatorFileAsSourceInvalid() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, "{\"format_version\":1,\"revision\":0,"
                + "\"qualification\":{\"agreement_level\":101}}");

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(), "The operator file should be invalid");
        assertEquals(ConfigConsequenceClass.DEGRADE, reading.findings().getFirst().consequenceClass(),
                "The operator file should degrade, never refuse lifecycle");
        assertFalse(reading.values().containsKey("local-config.qualification.agreement_level"),
                "An invalid operator value should not be folded into defaults");
    }

    @Test
    @DisplayName("Should refuse an epic scope beyond the epic consumer's range")
    void shouldRefuseAnEpicScopeBeyondIntRange() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG,
                "{\"format_version\":1,\"revision\":0,\"epic\":{\"parallelization_scope\":2147483648}}");

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(), "An oversized scope should be refused");
        assertEquals("/epic/parallelization_scope", reading.findings().getFirst().pointer(),
                "The finding should name the oversized scope");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "\"wide\"", "false"})
    @DisplayName("Should refuse an epic scope outside the positive integer domain")
    void shouldRefuseAnEpicScopeOutsideItsDomain(String scope) {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG,
                "{\"format_version\":1,\"revision\":0,\"epic\":{\"parallelization_scope\":" + scope + "}}");

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(),
                "A scope outside the domain should refuse the file");
        assertEquals("/epic/parallelization_scope", reading.findings().getFirst().pointer(),
                "The finding should name the out-of-domain scope");
    }

    @Test
    @DisplayName("Should refuse a duplicate member as not JSON in its shape")
    void shouldRefuseADuplicateMember() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT,
                "{\"format_version\":1,\"branch_prefix\":\"feature/\",\"branch_prefix\":\"trunk/\"}");

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(), "A duplicate member should refuse the file");
        assertEquals(ConfigFinding.Code.CONFIG_INVALID, reading.findings().getFirst().code(),
                "A duplicate member should be config_invalid");
    }

    @Test
    @DisplayName("Should accept the nullable provenance credential key")
    void shouldAcceptTheNullableCredentialKey() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG,
                "{\"format_version\":1,\"revision\":0,\"integrations\":{\"provenance\":{\"url\":"
                        + "\"https://example.test\",\"credential_key\":null,\"consented_at\":\"2026-01-01T00:00:00Z\"}}}");

        assertEquals(ConfigFileReader.Status.VALID, reading.status(), "A null credential key should be admitted");
        assertEquals(JsonNode.nullValue(),
                reading.values().get("local-config.integrations.provenance.credential_key"),
                "The nullable value should keep its JSON null");
    }

    @Test
    @DisplayName("Should keep the two team kinds refusing the lifecycle")
    void shouldKeepTeamKindsRefusingTheLifecycle() {
        assertEquals(List.of(ConfigConsequenceClass.REFUSE_LIFECYCLE, ConfigConsequenceClass.REFUSE_LIFECYCLE,
                        ConfigConsequenceClass.DEGRADE),
                Stream.of(ConfigFileReader.Kind.values()).map(ConfigFileReader.Kind::consequenceClass).toList(),
                "The kinds should carry the consequence class of their row");
    }

    @Test
    @DisplayName("Should equal the open object keys the workflow schema declares")
    void shouldEqualTheOpenObjectKeysTheSchemaDeclares() {
        var schema = SchemaResource.load(ConfigFileReader.Kind.WORKFLOW.schemaResource());
        var open = new LinkedHashSet<String>();
        collectOpenObjects(schema, "workflow", open);

        assertFalse(open.isEmpty(), "The workflow schema should declare an open object node");
        assertEquals(open, ConfigFileReader.openObjectKeys(),
                "The reader's open object keys should equal the schema's");
    }

    private static void collectOpenObjects(Map<?, ?> node, String prefix, Set<String> open) {
        if (node.get("properties") instanceof Map<?, ?> properties) {
            for (var entry : properties.entrySet()) {
                if (entry.getValue() instanceof Map<?, ?> child) {
                    var key = prefix + "." + entry.getKey();
                    if (isOpenObject(child)) {
                        open.add(key);
                    }
                    collectOpenObjects(child, key, open);
                }
            }
        }
        if (node.get("additionalProperties") instanceof Map<?, ?> additional) {
            var key = prefix + ".*";
            if (isOpenObject(additional)) {
                open.add(key);
            }
            collectOpenObjects(additional, key, open);
        }
    }

    private static boolean isOpenObject(Map<?, ?> node) {
        return "object".equals(node.get("type")) && !node.containsKey("additionalProperties")
                && !node.containsKey("properties") && !node.containsKey("patternProperties");
    }

    @Test
    @DisplayName("Should keep an open object node as one value without descending")
    void shouldKeepAnOpenObjectNodeAsOneValue() {
        // the wire shape of a schema-valid workflow file with a finalize step's open params object
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.WORKFLOW,
                "{\"format_version\":1,\"plan\":{\"phase-6-finalize\":{\"steps\":{\"default:adr-propose\":{"
                        + "\"params\":{\"free\":{\"deeply\":\"nested\"}}}}}}}");

        assertEquals(ConfigFileReader.Status.VALID, reading.status(),
                "A schema-valid params member should be accepted");
        assertTrue(reading.values().containsKey(
                        "workflow.plan.phase-6-finalize.steps.default:adr-propose.params"),
                "The open params object should be kept as its registered key");
        assertFalse(reading.values().containsKey(
                        "workflow.plan.phase-6-finalize.steps.default:adr-propose.params.free"),
                "The reader should not descend into the open object");
    }
}
