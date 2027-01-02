/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.catalogue.CatalogueDescriptor.MergeMode;
import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.catalogue.ServerTemplate.EnvValue;
import de.planmarshall.core.catalogue.ServerTemplate.PackagePin;
import de.planmarshall.core.catalogue.ServerTemplate.State;
import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleClass;

/**
 * The server-template catalogue (Domain Extensions § Local MCP Server Templates): the descriptor at release and machine
 * levels only with every member sealed, the typed record, the validator with one refusing fixture per rule and their
 * matched controls, the duplicate key refusal, the schema parity and the native-image registration.
 */
@EnableGeneratorController
@SuppressWarnings({"java:S6213", "java:S1130"})
// the specification calls every catalogue entry a record
@DisplayName("Server-template catalogue")
class ServerTemplateCatalogueTest {

    private static final String FIXTURES = "src/test/resources/de/planmarshall/core/catalogue/server-templates/";
    private static final String SCHEMA = "de/planmarshall/core/catalogue/server-template-v1.schema.json";
    private static final String TEMPLATE_ID = "sample-server";

    @Test
    @DisplayName("the descriptor registers the catalogue at release and machine levels only")
    void descriptorRegistersReleaseAndMachineOnly() {
        var descriptor = ServerTemplateCatalogue.descriptor(Set.of());

        assertAll("The server-template descriptor",
                () -> assertEquals("server-templates", descriptor.catalogue(), "the catalogue name is server-templates"),
                () -> assertEquals("template_id", descriptor.keyMember(), "the key member is template_id"),
                () -> assertTrue(descriptor.teamSettableMembers().isEmpty(), "no member is team-settable"),
                () -> assertEquals(ServerTemplateCatalogue.MEMBERS, descriptor.sealedMembers(),
                        "every member is sealed on the machine file"),
                () -> assertEquals(MergeMode.PATCH, descriptor.mergeMode(), "the merge mode is patch"),
                () -> assertEquals(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE), descriptor.levels(),
                        "levels are release and machine only"),
                () -> assertNull(descriptor.implementationMember(),
                        "the descriptor carries no implementation member"),
                () -> assertTrue(descriptor.implementations().isEmpty(),
                        "the descriptor publishes no implementation ids"),
                () -> assertNotNull(descriptor.validator(), "the descriptor carries a validator"));
    }

    @Test
    @DisplayName("the shipped resource is reachable and holds no invented record")
    void shippedResourceIsReachableAndEmpty(@TempDir Path base) throws Exception {
        var release = ServerTemplateCatalogue.parseRelease(ServerTemplateCatalogue.shippedResource());
        var catalogue = ServerTemplateCatalogue.load(base, null, null, null, Set.of());

        assertAll("The shipped server-template resource",
                () -> assertTrue(release.records().isEmpty(), "the release ships no invented server record"),
                () -> assertTrue(release.retired().isEmpty(), "the release retires no template"),
                () -> assertTrue(catalogue.records().isEmpty(), "the effective catalogue is empty"),
                () -> assertTrue(catalogue.refused().isEmpty(), "the empty shipped catalogue has no finding"));
    }

    @Test
    @DisplayName("the valid package fixture loads into a typed server template")
    void validPackageFixtureLoads(@TempDir Path base) throws Exception {
        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, releaseFrom("valid-package.json"), null, null,
                CatalogueAudit.NONE, Set.of());
        var template = ServerTemplateCatalogue.find(catalogue, TEMPLATE_ID).orElseThrow();

        assertAll("The package fixture is a typed template",
                () -> assertEquals(TEMPLATE_ID, template.templateId(), "the typed template keeps the key"),
                () -> assertEquals("1.0.0", template.version(), "the typed template keeps the version"),
                () -> assertEquals(new PackagePin("package", "sample-mcp-server", "1.0.0",
                                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                        template.packagePin(), "the package pin is projected whole"),
                () -> assertEquals(List.of("--stdio", "--telemetry=off"), template.argv(),
                        "the launch arguments are projected in order"),
                () -> assertEquals(List.of("PATH", "HOME"), template.env(),
                        "the environment allowlist is projected"),
                () -> assertEquals(List.of(new EnvValue("SAMPLE_MODE", "quiet")), template.envValues(),
                        "the fixed values are projected in order"),
                () -> assertNull(template.licence(), "a licence of null reads as not stated"),
                () -> assertEquals(List.of("api.example.com:443"), template.egressHosts(),
                        "the egress hosts are projected"),
                () -> assertEquals(State.PER_WORKER, template.state(), "the state is per_worker"),
                () -> assertEquals(Map.of(RoleClass.WRITER, List.of("search"), RoleClass.READ_ONLY, List.of("search"),
                                RoleClass.ZERO_TOOL, List.of()), template.toolsByRoleClass(),
                        "the tools by role class are projected"),
                () -> assertTrue(template.enabled(), "the template is enabled by default"));
    }

    @Test
    @DisplayName("the valid executable fixture loads into a typed server template")
    void validExecutableFixtureLoads(@TempDir Path base) throws Exception {
        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, releaseFrom("valid-executable.json"), null, null,
                CatalogueAudit.NONE, Set.of());
        var template = ServerTemplateCatalogue.find(catalogue, TEMPLATE_ID).orElseThrow();

        assertAll("The executable fixture is a typed template",
                () -> assertEquals("2.0.0", template.version(), "the executable template keeps its version"),
                () -> assertEquals(new PackagePin("executable", "sample-server", null,
                                "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"),
                        template.packagePin(), "the executable pin carries no version"),
                () -> assertNull(template.packagePin().version(), "the executable pin version is absent"),
                () -> assertEquals(State.SHARED, template.state(), "the executable state is shared"),
                () -> assertEquals(List.of(), template.envValues(), "an empty env_values stays empty"),
                () -> assertEquals(new TemplateLicence("Apache-2.0", "Copyright the sample authors", null,
                        LicenceReadFrom.ARTEFACT), template.licence(), "the licence is projected whole"),
                () -> assertEquals(List.of("serve"), template.argv(), "the executable argv is projected"),
                () -> assertEquals(List.of("exec.example.com:443"), template.egressHosts(),
                        "the egress host is projected"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusingFixtures")
    @DisplayName("each refusing fixture is refused naming its member and keeps the release record")
    void refusingFixtureIsRefused(String fixture, String expectedPointer, String expectedMember, @TempDir Path base)
            throws Exception {
        var key = secret();
        writeSidecar(writeLevel(base, fixture(fixture)), key);

        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, releaseFrom("valid-package.json"), key, null,
                CatalogueAudit.NONE, Set.of());

        assertAll("The refusing fixture is refused",
                () -> assertEquals(1, catalogue.refused().size(), "one finding is reported for the fixture"),
                () -> assertEquals(Code.CATALOGUE_RECORD_INVALID, catalogue.refused().getFirst().code(),
                        "the finding is catalogue_record_invalid"),
                () -> assertTrue(catalogue.refused().getFirst().pointer() != null
                        && catalogue.refused().getFirst().pointer().endsWith(expectedPointer),
                        "the finding pointer names the member"),
                () -> assertTrue(catalogue.refused().getFirst().reason().contains(expectedMember),
                        "the finding reason names the member"),
                () -> assertEquals("1.0.0",
                        catalogue.record(TEMPLATE_ID).orElseThrow().members().get("version").text().orElseThrow(),
                        "the release record stays in force"),
                () -> assertEquals("package",
                        catalogue.record(TEMPLATE_ID).orElseThrow().members().get("package").member("kind")
                                .flatMap(JsonNode::text).orElseThrow(),
                        "the release package stays in force"));
    }

    static Stream<Arguments> refusingFixtures() {
        return Stream.of(
                Arguments.of("missing-digest.json", "/package/sha256", "sha256"),
                Arguments.of("malformed-digest.json", "/package/sha256", "sha256"),
                Arguments.of("invalid-egress-host.json", "/egress_hosts", "egress_hosts"),
                Arguments.of("invalid-env-name.json", "/env", "env"),
                Arguments.of("invalid-state.json", "/state", "state"),
                Arguments.of("invalid-role-class.json", "/tools_by_role_class/admin", "tools_by_role_class"));
    }

    @Test
    @DisplayName("a duplicate template_id within a level is refused and the first entry stays in force")
    void duplicateTemplateIdIsRefused(@TempDir Path base) throws Exception {
        var key = secret();
        writeSidecar(writeLevel(base, fixture("duplicate-template-id.json")), key);

        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, releaseFrom("valid-package.json"), key, null,
                CatalogueAudit.NONE, Set.of());

        assertAll("The duplicate template_id is refused",
                () -> assertEquals(1, catalogue.refused().size(), "one finding is reported for the duplicate"),
                () -> assertEquals(Code.CATALOGUE_RECORD_INVALID, catalogue.refused().getFirst().code(),
                        "the duplicate is catalogue_record_invalid"),
                () -> assertTrue(catalogue.refused().getFirst().pointer() != null
                        && catalogue.refused().getFirst().pointer().endsWith("/template_id"),
                        "the duplicate pointer names template_id"),
                () -> assertTrue(catalogue.refused().getFirst().reason().contains("template_id"),
                        "the duplicate reason names template_id"),
                () -> assertEquals("2.0.0",
                        catalogue.record(TEMPLATE_ID).orElseThrow().members().get("version").text().orElseThrow(),
                        "the first machine entry stays in force"));
    }

    @Test
    @DisplayName("a machine record patches the release record: a named member replaces it, an omitted one stays")
    void machineRecordPatchesTheReleaseRecord(@TempDir Path base) throws Exception {
        var key = secret();
        writeSidecar(writeLevel(base, "{\"format_version\":1,\"revision\":1,\"records\":[{\"template_id\":"
                + "\"sample-server\",\"version\":\"2.0.0\",\"argv\":[\"serve\"]}]}"), key);

        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, releaseFrom("valid-package.json"), key, null,
                CatalogueAudit.NONE, Set.of());
        var record = catalogue.record(TEMPLATE_ID);

        assertAll("The machine record is a patch",
                () -> assertTrue(catalogue.refused().isEmpty(), "the partial machine record is not refused"),
                () -> assertEquals("2.0.0", record.orElseThrow().members().get("version").text().orElseThrow(),
                        "the machine version replaces the release"),
                () -> assertEquals(List.of("serve"), record.orElseThrow().members().get("argv").elements()
                                .stream().map(node -> node.text().orElseThrow()).toList(),
                        "the machine argv replaces the array whole"),
                () -> assertEquals("package",
                        record.orElseThrow().members().get("package").member("kind").flatMap(JsonNode::text)
                                .orElseThrow(), "the omitted package keeps the release value"),
                () -> assertEquals(CatalogueLevel.MACHINE, record.orElseThrow().memberLevels().get("argv"),
                        "a named member comes from the machine"),
                () -> assertEquals(CatalogueLevel.RELEASE, record.orElseThrow().memberLevels().get("package"),
                        "an omitted member comes from the release"));
    }

    @Test
    @DisplayName("a malformed effective record is refused by the typed projection")
    void malformedEffectiveRecordIsRefusedByProjection() {
        var key = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        var record = EffectiveRecord.builder().key(key).enabled(true).members(Map.of())
                .memberLevels(Map.of()).changedLevels(Set.of()).build();

        var exception = assertThrows(IllegalArgumentException.class, () -> ServerTemplate.from(record),
                "the malformed record is refused");

        assertTrue(exception.getMessage().contains("package"), "the refusal names the missing package");
    }

    @Test
    @DisplayName("a machine file without its HMAC sidecar is refused as tampered")
    void machineFileWithoutSidecarIsRefused(@TempDir Path base) throws Exception {
        var key = secret();
        writeLevel(base, fixture("valid-package.json"));
        var audit = new ArrayList<CatalogueFinding>();

        var catalogue = ServerTemplateCatalogue.loadFrom(base, null,
                new ServerTemplateCatalogue.Release(List.of(), Set.of()), key, null, audit::add, Set.of());

        assertAll("The machine file without its sidecar is refused",
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                                finding.code() == Code.CATALOGUE_TAMPERED),
                        "the missing sidecar is reported as catalogue_tampered"),
                () -> assertTrue(catalogue.record(TEMPLATE_ID).isEmpty(), "the tampered file is not applied"),
                () -> assertEquals(1, audit.size(), "one security audit record is reported"));
    }

    @Test
    @DisplayName("a project level file is refused because the catalogue has no project level")
    void projectLevelFileIsRefused(@TempDir Path base) throws Exception {
        var projectId = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        var directory = Files.createDirectories(base.resolve("projects").resolve(projectId).resolve("catalogues"));
        Files.writeString(directory.resolve("server-templates.json"), fixture("valid-executable.json"),
                StandardCharsets.UTF_8);

        var catalogue = ServerTemplateCatalogue.loadFrom(base, projectId, releaseFrom("valid-package.json"), null,
                null, CatalogueAudit.NONE, Set.of());

        assertAll("The project level file is refused",
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                                finding.level() == CatalogueLevel.PROJECT),
                        "the project level file is refused with its level"),
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                                finding.reason().contains("no project level")),
                        "the finding names the absent project level"),
                () -> assertEquals("1.0.0",
                        catalogue.record(TEMPLATE_ID).orElseThrow().members().get("version").text().orElseThrow(),
                        "the project record does not replace the release"));
    }

    @Test
    @DisplayName("a shipped release of another format_version is refused as R13 requires")
    void otherShippedFormatVersionIsRefused() {
        var document = "{\"format_version\":2,\"records\":[],\"retired\":[]}"
                .getBytes(StandardCharsets.UTF_8);

        var exception = assertThrows(IllegalArgumentException.class,
                () -> ServerTemplateCatalogue.parseRelease(document),
                "the other format_version is refused");

        assertTrue(exception.getMessage().contains("format_version"), "the refusal names format_version");
    }

    @Test
    @DisplayName("a machine level file of another format_version is refused by the loader")
    void otherLevelFormatVersionIsRefused(@TempDir Path base) throws Exception {
        var key = secret();
        writeSidecar(writeLevel(base, "{\"format_version\":2,\"revision\":1,\"records\":[]}"), key);

        var catalogue = ServerTemplateCatalogue.loadFrom(base, null, releaseFrom("valid-package.json"), key, null,
                CatalogueAudit.NONE, Set.of());

        assertAll("The other level format_version is refused",
                () -> assertTrue(catalogue.refused().stream().anyMatch(finding ->
                                finding.code() == Code.CATALOGUE_RECORD_INVALID),
                        "the wrong level format version is refused"),
                () -> assertEquals("1.0.0",
                        catalogue.record(TEMPLATE_ID).orElseThrow().members().get("version").text().orElseThrow(),
                        "the release record stays in force"));
    }

    @Nested
    @DisplayName("The validator record shapes")
    class ValidatorShapes {

        private static final String PACKAGE_OK = "{\"kind\":\"package\",\"name\":\"sample-mcp-server\","
                + "\"version\":\"1.0.0\",\"sha256\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\"}";
        private static final String SHA256_OK = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

        @Test
        @DisplayName("the first absent required member is reported, in the order of the schema, on every run")
        void firstAbsentRequiredMemberIsReported() {
            var schema = SchemaResource.load(SCHEMA);
            var record = ordered(schema.get("required"));
            var pin = ordered(SchemaResource.object(
                    SchemaResource.object(schema.get("properties")).get("package")).get("required"));

            assertAll("The reported member",
                    () -> assertEquals(record.stream().map(name -> "/" + name).toList(),
                            reported(record, node -> ServerTemplateCatalogue.validate(node, Set.of())),
                            "the first absent record member is named"),
                    () -> assertEquals(pin.stream().map(name -> "/package/" + name).toList(),
                            reported(pin, node -> ServerTemplateCatalogue.validate(withPackage(node), Set.of())),
                            "the first absent package member is named"));
        }

        /** Reports the pointer for every record that holds the members before one of the names and none from it on. */
        private static List<String> reported(List<String> names,
                Function<JsonNode, Optional<CatalogueValidator.Violation>> validator) {
            return IntStream.range(0, names.size())
                    .mapToObj(held -> names.subList(0, held).stream()
                            .collect(Collectors.toMap(Function.identity(), name -> parsed("\"x\""))))
                    .map(members -> validator.apply(JsonNode.object(members)).orElseThrow().pointer()).toList();
        }

        private static JsonNode parsed(String json) {
            return JsonDocument.parse(json.getBytes(StandardCharsets.UTF_8), "record");
        }

        private static JsonNode withPackage(JsonNode node) {
            var members = new HashMap<>(parsed(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{}", "")).members());
            members.put("package", node);
            return JsonNode.object(members);
        }

        @ParameterizedTest(name = "{index}")
        @MethodSource("malformedRecords")
        @DisplayName("the validator refuses every malformed record shape and names the member")
        void validatorRefusesMalformedRecord(String record, String expectedPointer) {
            var violation = ServerTemplateCatalogue.validate(
                    JsonDocument.parse(record.getBytes(StandardCharsets.UTF_8), "record"), Set.of());

            assertAll("The malformed record is refused by the validator",
                    () -> assertTrue(violation.isPresent(), "the validator reports a violation"),
                    () -> assertTrue(violation.orElseThrow().pointer().endsWith(expectedPointer),
                            "the violation pointer names the member"),
                    () -> assertFalse(violation.orElseThrow().detail().isEmpty(),
                            "the violation detail is not empty"));
        }

        static Stream<Arguments> malformedRecords() {
            return Stream.of(
                    Arguments.of("[]", ""),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{}", ",\"extra\":1"), "/extra"),
                    Arguments.of("{\"template_id\":\"sample-server\"}", ""),
                    Arguments.of("{\"template_id\":\"BAD\",\"version\":\"1.0.0\",\"package\":" + PACKAGE_OK
                            + ",\"argv\":[],\"env\":[],\"env_values\":[],\"egress_hosts\":[],"
                            + "\"state\":\"shared\",\"tools_by_role_class\":{},\"licence\":null}", "/template_id"),
                    Arguments.of("{\"template_id\":\"sample-server\",\"version\":\"bad version!\",\"package\":"
                            + PACKAGE_OK + ",\"argv\":[],\"env\":[],\"env_values\":[],\"egress_hosts\":[],"
                            + "\"state\":\"shared\",\"tools_by_role_class\":{},\"licence\":null}", "/version"),
                    Arguments.of(record("\"x\"", "[]", "[]", "[]", "shared", "{}", ""), "/package"),
                    Arguments.of(record("{\"kind\":\"package\",\"name\":\"sample-mcp-server\",\"version\":\"1.0.0\","
                            + "\"sha256\":\"" + SHA256_OK + "\",\"extra\":1}", "[]", "[]", "[]", "shared", "{}",
                            ""), "/package/extra"),
                    Arguments.of(record("{\"kind\":\"zip\",\"name\":\"sample-mcp-server\",\"version\":\"1.0.0\","
                            + "\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]", "shared", "{}", ""),
                            "/package/kind"),
                    Arguments.of(record("{\"kind\":\"package\",\"name\":\"   \",\"version\":\"1.0.0\","
                            + "\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]", "shared", "{}", ""),
                            "/package/name"),
                    Arguments.of(record("{\"kind\":\"package\",\"name\":\"" + "a".repeat(257)
                            + "\",\"version\":\"1.0.0\",\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]",
                            "shared", "{}", ""), "/package/name"),
                    Arguments.of(record("{\"kind\":\"package\",\"name\":\"sample-mcp-server\","
                            + "\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]", "shared", "{}", ""),
                            "/package/version"),
                    Arguments.of(record("{\"kind\":\"package\",\"name\":\"sample-mcp-server\","
                            + "\"version\":\"bad version!\",\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]",
                            "shared", "{}", ""), "/package/version"),
                    Arguments.of(record("{\"kind\":\"executable\",\"name\":\"sample-server\","
                            + "\"version\":\"1.0.0\",\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]", "shared",
                            "{}", ""), "/package/version"),
                    Arguments.of(record(PACKAGE_OK, "\"x\"", "[]", "[]", "shared", "{}", ""), "/argv"),
                    Arguments.of(record(PACKAGE_OK, array(129, "a"), "[]", "[]", "shared", "{}", ""), "/argv"),
                    Arguments.of(record(PACKAGE_OK, "[1]", "[]", "[]", "shared", "{}", ""), "/argv"),
                    Arguments.of(record(PACKAGE_OK, "[\"" + "a".repeat(1025) + "\"]", "[]", "[]", "shared", "{}", ""),
                            "/argv"),
                    Arguments.of(record(PACKAGE_OK, "[]", "\"PATH\"", "[]", "shared", "{}", ""), "/env"),
                    Arguments.of(record(PACKAGE_OK, "[]", array(129, "PATH"), "[]", "shared", "{}", ""), "/env"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[\"PATH\",\"PATH\"]", "[]", "shared", "{}", ""), "/env"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "\"x\"", "shared", "{}", ""), "/egress_hosts"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", array(129, "api.example.com:443"), "shared", "{}", ""),
                            "/egress_hosts"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[\"api.example.com:70000\"]", "shared", "{}", ""),
                            "/egress_hosts"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]",
                            "[\"api.example.com:443\",\"api.example.com:443\"]", "shared", "{}", ""),
                            "/egress_hosts"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "[]", ""), "/tools_by_role_class"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{\"writer\":\"search\"}", ""),
                            "/tools_by_role_class/writer"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared",
                            "{\"writer\":" + array(257, "tool") + "}", ""), "/tools_by_role_class/writer"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{\"writer\":[\"   \"]}", ""),
                            "/tools_by_role_class/writer"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared",
                            "{\"writer\":[\"" + "a".repeat(257) + "\"]}", ""), "/tools_by_role_class/writer"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{\"writer\":[\"a\",\"a\"]}", ""),
                            "/tools_by_role_class/writer"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{}", ",\"bad/name\":1"),
                            "/bad~1name"),
                    Arguments.of(record("{\"kind\":\"package\",\"name\":\"sample-mcp-server\",\"version\":\"1.0.0\","
                            + "\"sha256\":\"" + SHA256_OK + "\",\"a~b\":1}", "[]", "[]", "[]", "shared", "{}", ""),
                            "/package/a~0b"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{\"a/b\":[]}", ""),
                            "/tools_by_role_class/a~1b"),
                    Arguments.of(record("{\"kind\":\"package\",\"name\":\"\u00A0\",\"version\":\"1.0.0\","
                            + "\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]", "shared", "{}", ""),
                            "/package/name"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{\"writer\":[\"\u00A0\"]}", ""),
                            "/tools_by_role_class/writer"),
                    Arguments.of(record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{}", ",\"enabled\":\"yes\""),
                            "/enabled"));
        }

        @Test
        @DisplayName("the separator controls ECMAScript sees as non-whitespace are accepted")
        void separatorControlsAreNonWhitespace() {
            var packageRecord = record("{\"kind\":\"package\",\"name\":\"\\u001c\",\"version\":\"1.0.0\","
                    + "\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]", "shared", "{}", "");
            var toolRecord = record(PACKAGE_OK, "[]", "[]", "[]", "shared", "{\"writer\":[\"\\u001c\"]}", "");

            assertAll("The separator controls match ECMAScript whitespace",
                    () -> assertTrue(value(packageRecord).isEmpty(), "U+001C in a package name is accepted"),
                    () -> assertTrue(value(toolRecord).isEmpty(), "U+001C in a tool name is accepted"));
        }

        @Test
        @DisplayName("the length bounds count Unicode code points, not UTF-16 units")
        void lengthBoundsCountCodePoints() {
            var emoji = "\uD83D\uDE00";
            var accepted = record(PACKAGE_OK, "[\"" + emoji.repeat(1024) + "\"]", "[]", "[]", "shared", "{}",
                    "");
            var rejected = record(PACKAGE_OK, "[\"" + emoji.repeat(1025) + "\"]", "[]", "[]", "shared", "{}",
                    "");
            var acceptedPackage = record("{\"kind\":\"package\",\"name\":\"" + emoji.repeat(256)
                    + "\",\"version\":\"1.0.0\",\"sha256\":\"" + SHA256_OK + "\"}", "[]", "[]", "[]", "shared", "{}",
                    "");

            assertAll("The length bounds count Unicode code points",
                    () -> assertTrue(value(accepted).isEmpty(), "1024 code points in argv are accepted"),
                    () -> assertTrue(value(rejected).isPresent(), "1025 code points in argv are refused"),
                    () -> assertTrue(value(acceptedPackage).isEmpty(), "256 code points in name are accepted"));
        }

        private static Optional<CatalogueValidator.Violation> value(String record) {
            return ServerTemplateCatalogue.validate(
                    JsonDocument.parse(record.getBytes(StandardCharsets.UTF_8), "record"), Set.of());
        }

        private static String record(String packageJson, String argv, String env, String hosts, String state,
                String tools, String suffix) {
            return "{\"template_id\":\"sample-server\",\"version\":\"1.0.0\",\"package\":" + packageJson
                    + ",\"argv\":" + argv + ",\"env\":" + env + ",\"env_values\":[],\"egress_hosts\":" + hosts
                    + ",\"state\":\"" + state + "\",\"licence\":null,\"tools_by_role_class\":" + tools + suffix + "}";
        }

        private static String array(int count, String value) {
            return "[" + String.join(",", Collections.nCopies(count, "\"" + value + "\"")) + "]";
        }
    }

    @Nested
    @DisplayName("The validator parity with server-template-v1.schema.json")
    class SchemaParity {

        @Test
        @DisplayName("the validator member and required sets equal the schema's")
        void memberAndRequiredSetsEqualSchema() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));

            assertAll("Member sets of the server-template schema",
                    () -> assertEquals(ServerTemplateCatalogue.MEMBERS, new HashSet<>(properties.keySet()),
                            "the validator members equal the schema properties"),
                    () -> assertEquals(ServerTemplateCatalogue.REQUIRED,
                            ordered(schema.get("required")),
                            "required members equal the schema list"),
                    () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                            "the record schema is closed"));
        }

        @Test
        @DisplayName("the schema patterns and closed sets match the validator")
        void patternsAndClosedSetsMatch() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));
            var packageSchema = SchemaResource.object(properties.get("package"));
            var packageProperties = SchemaResource.object(packageSchema.get("properties"));
            var toolsSchema = SchemaResource.object(properties.get("tools_by_role_class"));
            var roleClasses = Arrays.stream(RoleClass.values()).map(RoleClass::wireName)
                    .collect(Collectors.toSet());

            assertAll("Patterns and closed sets of the server-template schema",
                    () -> assertEquals(ServerTemplateCatalogue.TEMPLATE_ID.pattern(),
                            SchemaResource.object(properties.get("template_id")).get("pattern"),
                            "the template_id pattern equals the schema pattern"),
                    () -> assertEquals(ServerTemplateCatalogue.VERSION.pattern(),
                            SchemaResource.object(properties.get("version")).get("pattern"),
                            "the version pattern equals the schema pattern"),
                    () -> assertEquals(ServerTemplateCatalogue.SHA256.pattern(),
                            SchemaResource.object(packageProperties.get("sha256")).get("pattern"),
                            "the sha256 pattern equals the schema pattern"),
                    () -> assertEquals(ServerTemplateCatalogue.ENV_NAME.pattern(),
                            SchemaResource.object(SchemaResource.object(properties.get("env")).get("items"))
                                    .get("pattern"),
                            "the env name pattern equals the schema pattern"),
                    () -> assertEquals(ServerTemplateCatalogue.HOST.pattern(),
                            SchemaResource.object(SchemaResource.object(properties.get("egress_hosts")).get("items"))
                                    .get("pattern"),
                            "the egress host pattern equals the schema pattern"),
                    () -> assertEquals(ServerTemplateCatalogue.STATES,
                            strings(SchemaResource.array(SchemaResource.object(properties.get("state")).get("enum"))),
                            "the states equal the schema enum"),
                    () -> assertEquals(ServerTemplateCatalogue.PACKAGE_MEMBERS,
                            new HashSet<>(packageProperties.keySet()),
                            "the package members equal the schema properties"),
                    () -> assertEquals(ServerTemplateCatalogue.PACKAGE_REQUIRED,
                            ordered(packageSchema.get("required")),
                            "the package required members equal the schema list"),
                    () -> assertEquals(ServerTemplateCatalogue.PACKAGE_KINDS,
                            strings(SchemaResource.array(
                                    SchemaResource.object(packageProperties.get("kind")).get("enum"))),
                            "the package kinds equal the schema enum"),
                    () -> assertEquals(Boolean.FALSE, toolsSchema.get("additionalProperties"),
                            "the tools by role class map is closed"),
                    () -> assertEquals(roleClasses, new HashSet<>(
                                    SchemaResource.object(toolsSchema.get("properties")).keySet()),
                            "the tool map keys equal the RoleClass wire names"));
        }

        @Test
        @DisplayName("the schema bounds and uniqueness flags match the validator")
        void boundsAndUniquenessMatch() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));
            var packageProperties = SchemaResource.object(
                    SchemaResource.object(properties.get("package")).get("properties"));
            var tools = SchemaResource.object(SchemaResource.object(schema.get("$defs")).get("tools"));

            assertAll("Bounds and uniqueness of the server-template schema",
                    () -> assertEquals(1L,
                            ((Number) SchemaResource.object(packageProperties.get("name")).get("minLength"))
                                    .longValue(),
                            "the package name minimum equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_NAME_LENGTH,
                            ((Number) SchemaResource.object(packageProperties.get("name")).get("maxLength"))
                                    .intValue(),
                            "the package name bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_ARGV,
                            ((Number) SchemaResource.object(properties.get("argv")).get("maxItems")).intValue(),
                            "the argv bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_ARGV_LENGTH,
                            ((Number) SchemaResource.object(SchemaResource.object(properties.get("argv"))
                                    .get("items")).get("maxLength")).intValue(),
                            "the argv entry bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_ENV,
                            ((Number) SchemaResource.object(properties.get("env")).get("maxItems")).intValue(),
                            "the env bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_HOSTS,
                            ((Number) SchemaResource.object(properties.get("egress_hosts")).get("maxItems"))
                                    .intValue(),
                            "the egress hosts bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_HOST_LENGTH,
                            ((Number) SchemaResource.object(SchemaResource.object(properties.get("egress_hosts"))
                                    .get("items")).get("maxLength")).intValue(),
                            "the egress host bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_TOOLS,
                            ((Number) tools.get("maxItems")).intValue(),
                            "the tools bound equals the validator bound"),
                    () -> assertEquals(Boolean.TRUE, SchemaResource.object(properties.get("env"))
                            .get("uniqueItems"), "env entries are unique"),
                    () -> assertEquals(Boolean.TRUE, SchemaResource.object(properties.get("egress_hosts"))
                            .get("uniqueItems"), "egress host entries are unique"),
                    () -> assertEquals(Boolean.TRUE, tools.get("uniqueItems"),
                            "the allowed tools are unique"),
                    () -> assertEquals(1L,
                            ((Number) SchemaResource.object(tools.get("items")).get("minLength")).longValue(),
                            "the tool name minimum equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_TOOL_LENGTH,
                            ((Number) SchemaResource.object(tools.get("items")).get("maxLength")).intValue(),
                            "the tool name bound equals the validator bound"));
        }

        @Test
        @DisplayName("the schema of a fixed environment value matches the validator")
        void environmentValueMatches() {
            var values = property(SchemaResource.load(SCHEMA), "env_values");
            var entry = SchemaResource.object(values.get("items"));

            assertAll("The fixed environment values of the server-template schema",
                    () -> assertEquals(ServerTemplateCatalogue.ENV_VALUE_MEMBERS,
                            new HashSet<>(SchemaResource.object(entry.get("properties")).keySet()),
                            "the entry members equal the schema properties"),
                    () -> assertEquals(ServerTemplateCatalogue.ENV_VALUE_MEMBERS,
                            new HashSet<>(ordered(entry.get("required"))), "every entry member is required"),
                    () -> assertEquals(Boolean.FALSE, entry.get("additionalProperties"), "the entry schema is closed"),
                    () -> assertEquals(ServerTemplateCatalogue.ENV_NAME.pattern(), property(entry, "name").get("pattern"),
                            "the name pattern equals the schema pattern"),
                    () -> assertEquals(ServerTemplateCatalogue.ENV_VALUE.pattern(),
                            property(entry, "value").get("pattern"), "the value pattern equals the schema pattern"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_ENV_VALUES, number(values, "maxItems"),
                            "the list bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_ENV_VALUE_LENGTH,
                            number(property(entry, "value"), "maxLength"), "the value bound equals the validator bound"));
        }

        @Test
        @DisplayName("the schema of the licence matches the validator")
        void licenceMatches() {
            var licence = property(SchemaResource.load(SCHEMA), "licence");

            assertAll("The licence of the server-template schema",
                    () -> assertEquals(List.of("object", "null"), ordered(licence.get("type")),
                            "the licence is an object or null"),
                    () -> assertEquals(ServerTemplateCatalogue.LICENCE_REQUIRED, ordered(licence.get("required")),
                            "the required members equal the schema list"),
                    () -> assertEquals(new HashSet<>(ServerTemplateCatalogue.LICENCE_REQUIRED),
                            new HashSet<>(SchemaResource.object(licence.get("properties")).keySet()),
                            "the licence members equal the schema's"),
                    () -> assertEquals(Boolean.FALSE, licence.get("additionalProperties"),
                            "the licence schema is closed"),
                    () -> assertEquals(ServerTemplateCatalogue.READ_FROM,
                            strings(SchemaResource.array(property(licence, "read_from").get("enum"))),
                            "the read_from values equal the schema enum"),
                    () -> assertEquals("string", property(licence, "name").get("type"), "the name may not be null"),
                    () -> assertEquals(List.of("string", "null"), ordered(property(licence, "notice").get("type")),
                            "the notice may be null"),
                    () -> assertEquals(List.of("string", "null"),
                            ordered(property(licence, "reserved_name").get("type")), "the reserved name may be null"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_NAME_LENGTH,
                            number(property(licence, "name"), "maxLength"), "the name bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_NOTICE_LENGTH,
                            number(property(licence, "notice"), "maxLength"),
                            "the notice bound equals the validator bound"),
                    () -> assertEquals(ServerTemplateCatalogue.MAX_NAME_LENGTH,
                            number(property(licence, "reserved_name"), "maxLength"),
                            "the reserved name bound equals the validator's"));
        }

        private static Map<?, ?> property(Map<?, ?> schema, String name) {
            return SchemaResource.object(SchemaResource.object(schema.get("properties")).get(name));
        }

        private static int number(Map<?, ?> schema, String keyword) {
            return ((Number) schema.get(keyword)).intValue();
        }

        private static Set<String> strings(List<?> values) {
            return values.stream().map(String::valueOf).collect(Collectors.toSet());
        }
    }

    /** The strings of a schema array in the order of the schema. */
    private static List<String> ordered(Object array) {
        return SchemaResource.array(array).stream().map(String::valueOf).toList();
    }

    private static String fixture(String name) throws IOException {
        return Files.readString(Path.of(FIXTURES + name), StandardCharsets.UTF_8);
    }

    private static ServerTemplateCatalogue.Release releaseFrom(String fixture) throws IOException {
        var root = JsonDocument.parse(fixture(fixture).getBytes(StandardCharsets.UTF_8), fixture);
        return new ServerTemplateCatalogue.Release(root.member("records").orElseThrow().elements(), Set.of());
    }

    private static SecretKey secret() throws Exception {
        return KeyGenerator.getInstance("HmacSHA256").generateKey();
    }

    private static Path writeLevel(Path base, String content) throws IOException {
        var directory = Files.createDirectories(base.resolve("catalogues"));
        var file = directory.resolve("server-templates.json");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static void writeSidecar(Path file, SecretKey key) throws Exception {
        var bytes = Files.readAllBytes(file);
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        var hmac = HexFormat.of().formatHex(mac.doFinal(bytes));
        Files.writeString(file.resolveSibling("server-templates.json.hmac"),
                "{\"format_version\":1,\"size\":%d,\"sha256\":\"%s\",\"hmac\":\"%s\"}"
                        .formatted(bytes.length, sha, hmac), StandardCharsets.UTF_8);
    }
}
