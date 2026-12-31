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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.ProjectEnrolment.ArgumentSchema;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BooleanValue;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.store.ProjectEnrolment.ContainerEngine;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.Interpreter;
import de.planmarshall.core.store.ProjectEnrolment.NumberValue;
import de.planmarshall.core.store.ProjectEnrolment.Provider;
import de.planmarshall.core.store.ProjectEnrolment.SchemaType;
import de.planmarshall.core.store.ProjectEnrolment.TextValue;
import de.planmarshall.core.store.ProjectEnrolment.WorkerKind;
import de.planmarshall.core.store.ProjectEnrolment.WrapperName;
import de.planmarshall.core.store.StoreRefusal.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The enrolment file of a project and its integrity sidecar (PM-EXEC-2, PM-MIG-2, PM-IMPL-2): one format version, a
 * schema closed at every level of nesting, and one canonical byte sequence per enrolment, the bytes the integrity HMAC
 * is computed over.
 */
// The contract of this class is the golden and minimal wire documents, their members and values, the fragments each
// refusal mutates, the wire names and the boundary key.
@DisplayName("Enrolment codec")
class EnrolmentCodecTest {

    private static final String SHA_A = "a".repeat(64);
    private static final String SHA_B = "b".repeat(64);
    private static final String SHA_C = "c".repeat(64);
    private static final String SHA_D = "d".repeat(64);
    private static final String SHA_E = "e".repeat(64);
    private static final String SHA_F = "f".repeat(64);
    private static final String SHA_0 = "0".repeat(64);

    private static final String FULL = "{\"format_version\":1,\"project_id\":\"pm-mcp-core\","
            + "\"project_root\":\"/home/dev/git/pm-mcp-core\",\"enrolled_at\":\"2026-10-11T08:00:00Z\","
            + "\"pilot\":true,\"container_engine\":\"docker\",\"released_at\":null,"
            + "\"wrappers\":[{\"name\":\"mvnw\",\"relative_path\":\"mvnw\",\"sha256\":\"" + SHA_A + "\","
            + "\"pinned_files\":[{\"relative_path\":\".mvn/wrapper/maven-wrapper.properties\",\"sha256\":\"" + SHA_B
            + "\"},{\"relative_path\":\".mvn/jvm.config\",\"sha256\":null}],\"interpreter\":null},"
            + "{\"name\":\"pw\",\"relative_path\":\"pw\",\"sha256\":\"" + SHA_C
            + "\",\"pinned_files\":[],\"interpreter\":\"python3\"}],"
            + "\"host_tools\":[{\"name\":\"git\",\"executable_path\":\"/usr/bin/git\",\"sha256\":\"" + SHA_D
            + "\",\"interpreter\":null,\"version\":\"2.47.0\"},{\"name\":\"asciidoctor\","
            + "\"executable_path\":\"/usr/local/bin/asciidoctor\",\"sha256\":\"" + SHA_E
            + "\",\"interpreter\":\"ruby\",\"version\":null}],"
            + "\"build\":{\"canonical_templates\":{\"maven\":{\"integration-tests\":[\"verify\",\"-Pintegration-tests\","
            + "[\"-pl\",\"{module}\"]],\"verify\":[\"verify\"]}},"
            + "\"discovery_templates\":{\"maven\":{\"modules\":[\"help:evaluate\"]}}},"
            + "\"providers\":{\"github\":{\"verify_argv\":[\"gh\",\"auth\",\"status\",\"--hostname\",\"github.com\"]}},"
            + "\"project_scripts\":{\"lint-report\":{\"script_path\":\"tools/lint_report.py\",\"sha256\":\"" + SHA_F
            + "\",\"interpreter\":\"python3\",\"binding\":{\"worker_kind\":\"log_parser\",\"target\":\"maven\"},"
            + "\"argument_schema\":{\"type\":\"object\",\"properties\":{"
            + "\"level\":{\"type\":\"string\",\"enum\":[\"warn\",\"error\"]},"
            + "\"limit\":{\"type\":\"integer\",\"minimum\":1,\"maximum\":100},"
            + "\"mode\":{\"enum\":[\"fast\",2.5,true]},"
            + "\"name\":{\"type\":\"string\",\"pattern\":\"^[a-z]+$\",\"maxLength\":32}},"
            + "\"required\":[\"level\"],\"additionalProperties\":false},\"max_timeout_seconds\":120}},"
            + "\"language_servers\":{\"java\":{\"executable_path\":\"/opt/jdtls/bin/jdtls\",\"sha256\":\"" + SHA_0
            + "\",\"args\":[\"--stdio\"]}},"
            + "\"command_budgets\":{\"git:fetch\":60,\"maven:verify@pm-core\":900},"
            + "\"write_paths\":[\"/home/dev/.m2/repository\"],"
            + "\"egress_hosts\":[\"repo.example.com:443\"],\"build_network\":\"open\","
            + "\"build_credential_files\":[\"~/.m2/settings.xml\"],"
            + "\"build_environment\":{\"JAVA_HOME\":\"/opt/jdk-25\",\"MAVEN_OPTS\":\"-Xmx2g\"}}";

    private static final String MINIMAL = "{\"format_version\":1,\"project_id\":\"pm-mcp-core\","
            + "\"project_root\":\"/home/dev/git/pm-mcp-core\",\"enrolled_at\":\"2026-10-11T08:00:00Z\","
            + "\"wrappers\":[],\"host_tools\":[],\"build\":{\"canonical_templates\":{},\"discovery_templates\":{}},"
            + "\"providers\":{},\"project_scripts\":{},\"language_servers\":{},\"command_budgets\":{},"
            + "\"write_paths\":[],\"build_environment\":{}}";

    private static final String MINIMAL_CANONICAL = MINIMAL
            .replace("\"enrolled_at\":\"2026-10-11T08:00:00Z\",",
                    "\"enrolled_at\":\"2026-10-11T08:00:00Z\",\"pilot\":false,\"container_engine\":null,"
                            + "\"released_at\":null,")
            .replace("\"write_paths\":[],\"build_environment\":{}",
                    "\"write_paths\":[],\"egress_hosts\":[],\"build_network\":null,\"build_credential_files\":[],"
                            + "\"build_environment\":{}");

    private static final Path FILE = Path.of("/base/enrolments/pm-mcp-core.json");

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static ProjectEnrolment read(String document) {
        return EnrolmentCodec.read(FILE, utf8(document));
    }

    /** Replaces the one occurrence of a fragment of the full document, so a mutation never silently misses. */
    private static String mutate(String document, String from, String to) {
        var at = document.indexOf(from);
        assertTrue(at >= 0 && document.indexOf(from, at + 1) < 0, "fragment occurs exactly once: " + from);
        return document.substring(0, at) + to + document.substring(at + from.length());
    }

    @Nested
    @DisplayName("round trip")
    class RoundTrip {

        @Test
        @DisplayName("a mutation template with a change group round trips byte for byte")
        void mutationTemplate() {
            var document = MINIMAL_CANONICAL.replace("\"canonical_templates\":{}",
                    "\"canonical_templates\":{\"maven\":{\"mutation\":[\"mutation\","
                            + "[\"-DtargetClasses={changed_classes}\"],\"{job_dir}\",\"{workers}\"]}}");

            var enrolment = read(document);
            var template = enrolment.build().canonicalTemplates().get(BuildSystem.MAVEN).get("mutation");

            assertAll(
                    () -> assertEquals(document, text(EnrolmentCodec.write(enrolment)),
                            "The mutation template round trips byte for byte"),
                    () -> assertInstanceOf(Argv.ChangeGroup.class, template.elements().get(1),
                            "The nested change group is read as a change group"));
        }

        @Test
        @DisplayName("a full enrolment is read into typed values and written again byte for byte")
        void full() {
            var enrolment = read(FULL);

            assertAll("the full document should round trip",
                    () -> assertEquals(FULL, text(EnrolmentCodec.write(enrolment)),
                            "The full document should be written back byte for byte"),
                    () -> assertEquals("pm-mcp-core", enrolment.projectId(),
                            "The project id should be read from the document"),
                    () -> assertTrue(enrolment.pilot(), "The pilot flag should be read as true"),
                    () -> assertEquals(ContainerEngine.DOCKER, enrolment.containerEngine(),
                            "The container engine should be read as docker"),
                    () -> assertFalse(enrolment.isReleased(),
                            "An enrolment with no release should not be released"),
                    () -> assertEquals(WrapperName.PW, enrolment.wrappers().get(1).name(),
                            "The second wrapper should keep its wire name"),
                    () -> assertEquals(Interpreter.PYTHON3, enrolment.wrappers().get(1).interpreter(),
                            "The second wrapper should keep its interpreter"),
                    () -> assertTrue(enrolment.wrappers().getFirst().pinnedFiles().get(1).mustBeAbsent(),
                            "The unpinned file should be read as absent"),
                    () -> assertEquals(HostToolName.ASCIIDOCTOR, enrolment.hostTools().get(1).name(),
                            "The second host tool should keep its wire name"),
                    () -> assertEquals(List.of(new Argv.Literal("verify"), new Argv.Literal("-Pintegration-tests"),
                                    new Argv.ModuleGroup(List.of("-pl", "{module}"))),
                            enrolment.build().canonicalTemplates().get(BuildSystem.MAVEN).get("integration-tests")
                                    .elements(),
                            "The integration-tests template should keep its argv"),
                    () -> assertEquals(Argv.of("gh", "auth", "status", "--hostname", "github.com"),
                            enrolment.providers().get(Provider.GH).verifyArgv(),
                            "The provider verification argv should be read in order"),
                    () -> assertEquals(WorkerKind.LOG_PARSER,
                            enrolment.projectScripts().get("lint-report").binding().workerKind(),
                            "The script binding should name its worker kind"),
                    () -> assertEquals(900L, enrolment.commandBudgets().get("maven:verify@pm-core"),
                            "The command budget should be read as its number"),
                    () -> assertEquals(List.of("repo.example.com:443"), enrolment.egressHosts(),
                            "The egress hosts should be read in order"),
                    () -> assertEquals(ProjectEnrolment.BuildNetwork.OPEN, enrolment.buildNetwork(),
                            "The open build network should be read as open"),
                    () -> assertEquals(List.of("~/.m2/settings.xml"), enrolment.buildCredentialFiles(),
                            "The named credential files should be read in order"),
                    () -> assertEquals("-Xmx2g", enrolment.buildEnvironment().get("MAVEN_OPTS"),
                            "The build environment should keep its value"));
        }

        @Test
        @DisplayName("the argument schema keeps its subset of keywords, enum values of every scalar kind included")
        void argumentSchema() {
            var schema = read(FULL).projectScripts().get("lint-report").argumentSchema();

            assertAll("the argument schema should keep its keywords",
                    () -> assertEquals(SchemaType.OBJECT, schema.type(),
                            "The schema type should be read as object"),
                    () -> assertTrue(schema.closed(), "The schema should be read as closed"),
                    () -> assertEquals(List.of("level"), schema.required(),
                            "The required list should hold the one name"),
                    () -> assertEquals(List.of(new TextValue("fast"), new NumberValue(new BigDecimal("2.5")),
                                    new BooleanValue(true)), schema.properties().get("mode").enumValues(),
                            "The enum should keep values of every scalar kind"),
                    () -> assertEquals(new BigDecimal("100"), schema.properties().get("limit").maximum(),
                            "The maximum should be read as its number"),
                    () -> assertEquals(32L, schema.properties().get("name").maxLength(),
                            "The maxLength should be read as its number"),
                    () -> assertNull(schema.properties().get("mode").type(),
                            "A schema without a type should read as null"));
        }

        @Test
        @DisplayName("a minimal enrolment reads its optional fields as their defaults and is written with them")
        void minimal() {
            var enrolment = read(MINIMAL);

            assertAll("the minimal document should take its defaults",
                    () -> assertFalse(enrolment.pilot(), "An absent pilot flag should default to false"),
                    () -> assertNull(enrolment.containerEngine(),
                            "An absent container engine should default to null"),
                    () -> assertNull(enrolment.releasedAt(), "An absent release instant should default to null"),
                    () -> assertEquals(MINIMAL_CANONICAL, text(EnrolmentCodec.write(enrolment)),
                            "The defaults should be written into the document"),
                    () -> assertEquals(enrolment, read(MINIMAL_CANONICAL),
                            "The canonical document should read back as the same record"));
        }

        @Test
        @DisplayName("the same enrolment built in another order is written as the same bytes")
        void canonicalOrder() {
            var budgets = new TreeMap<String, Long>(Comparator.reverseOrder());
            budgets.putAll(read(FULL).commandBudgets());
            var full = read(FULL);

            var rebuilt = new ProjectEnrolment(full.projectId(), full.projectRoot(), full.enrolledAt(), full.pilot(),
                    full.containerEngine(), full.releasedAt(), full.wrappers(), full.hostTools(), full.build(),
                    full.providers(), full.projectScripts(), full.languageServers(), budgets, full.writePaths(),
                    full.egressHosts(), full.buildNetwork(), full.buildCredentialFiles(),
                    full.buildEnvironment(), full.sshAgentSocket(), full.mark());

            assertEquals(FULL, text(EnrolmentCodec.write(rebuilt)),
                    "The same enrolment should be written as the same bytes");
        }

        @Test
        @DisplayName("a released project carries its release instant")
        void released() {
            var enrolment = read(mutate(FULL, "\"released_at\":null", "\"released_at\":\"2026-10-12T09:30:00Z\""));

            assertAll("a released enrolment should carry its instant",
                    () -> assertTrue(enrolment.isReleased(),
                            "An enrolment with a release should be released"),
                    () -> assertEquals(Instant.parse("2026-10-12T09:30:00Z"), enrolment.releasedAt(),
                            "The release instant should be read as given"));
        }
    }

    @Nested
    @DisplayName("identity mark")
    class IdentityMark {

        @Test
        @DisplayName("a marked enrolment round-trips its letters, colour and glyph")
        void markedRoundTrip() {
            var document = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"letters\":\"CR\",\"colour\":\"indigo\",\"glyph\":\"anchor\",");
            var enrolment = read(document);

            assertAll("the marked enrolment should round trip",
                    () -> assertEquals(new ProjectMark("CR", IdentityColour.INDIGO, IdentityGlyph.ANCHOR),
                            enrolment.mark(), "The mark should be read into the record"),
                    () -> assertEquals(document, text(EnrolmentCodec.write(enrolment)),
                            "The marked document should be written back byte for byte"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"star", "sun", "snowflake", "heart", "diamond", "circle", "square", "triangle",
                "hexagon", "shield", "bell"})
        @DisplayName("a glyph that left the set is refused like any other unknown name")
        void removedGlyphIsRefused(String removed) {
            var document = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"letters\":\"CR\",\"colour\":\"indigo\",\"glyph\":\"" + removed + "\",");

            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "A glyph that left the set should be refused");

            assertTrue(refusal.getMessage().contains("'glyph' has the undeclared value '" + removed + "'"),
                    "The refusal names the unknown glyph");
        }

        @Test
        @DisplayName("a glyph is absent when not set and the mark is written only when set")
        void markOnlyWhenSet() {
            var noGlyphDocument = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"letters\":\"CR\",\"colour\":\"indigo\",");
            var marked = read(noGlyphDocument);
            var unmarked = read(FULL);

            assertAll("the optional mark members",
                    () -> assertNotNull(marked.mark(), "The marked record should read its mark"),
                    () -> assertNull(marked.mark().glyph(), "An absent glyph should read as null"),
                    () -> assertEquals(noGlyphDocument, text(EnrolmentCodec.write(marked)),
                            "A mark without a glyph should write no glyph field"),
                    () -> assertNull(unmarked.mark(), "An older record should read with no mark"),
                    () -> assertEquals(FULL, text(EnrolmentCodec.write(unmarked)),
                            "An unmarked record should write no mark members"));
        }

        @Test
        @DisplayName("an older enrolment document without a mark stays readable")
        void olderRecordReadsWithoutMark() {
            assertAll("the older documents",
                    () -> assertNull(read(MINIMAL).mark(), "The minimal older record reads without a mark"),
                    () -> assertNull(read(FULL).mark(), "The full older record reads without a mark"));
        }

        @Test
        @DisplayName("a partial or invalid mark is refused as unreadable")
        void invalidMarkRefused() {
            var partialLetters = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"letters\":\"CR\",");
            var partialGlyph = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"glyph\":\"anchor\",");
            var badLetters = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"letters\":\"cR\",\"colour\":\"indigo\",");
            var badColour = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"letters\":\"CR\",\"colour\":\"teal\",");
            var badGlyph = mutate(FULL, "\"released_at\":null,",
                    "\"released_at\":null,\"letters\":\"CR\",\"colour\":\"indigo\",\"glyph\":\"comet\",");

            assertAll("a partial or invalid mark is refused",
                    () -> assertThrows(StoreRefusal.class, () -> read(partialLetters),
                            "A letters field without a colour should be refused"),
                    () -> assertThrows(StoreRefusal.class, () -> read(partialGlyph),
                            "A glyph field without letters should be refused"),
                    () -> assertThrows(StoreRefusal.class, () -> read(badLetters),
                            "A lower-case pair should be refused"),
                    () -> assertThrows(StoreRefusal.class, () -> read(badColour),
                            "An undeclared colour should be refused"),
                    () -> assertThrows(StoreRefusal.class, () -> read(badGlyph),
                            "An undeclared glyph should be refused"));
        }
    }

    @Nested
    @DisplayName("egress host acceptance")
    class EgressHosts {

        static Stream<Arguments> accepted() {
            return Stream.of(
                    Arguments.of("repo.example.com:443"),
                    Arguments.of("repo.example.com.:443"),
                    Arguments.of("93.184.216.34:443"),
                    Arguments.of("100.128.0.1:443"),
                    Arguments.of("172.32.0.1:443"),
                    Arguments.of("[2606:2800:220:1:248:1893:25c8:1946]:443"),
                    Arguments.of("[2002:5db8:d822::1]:443"),
                    Arguments.of("[2001:0:0:0:0:0:a247:27dd]:443"),
                    Arguments.of("[64:ff9b::5db8:d822]:443"),
                    Arguments.of("[64:ff9b:1:5db8:d822::1]:443"),
                    Arguments.of("[::ffff:93.184.216.34]:443"),
                    Arguments.of("[::93.184.216.34]:443"),
                    Arguments.of("198.51.101.1:443"),
                    Arguments.of("REPO.Example.COM:443"),
                    Arguments.of("bücher.example:443"),
                    Arguments.of("93.184.216.34.:443"));
        }

        static Stream<Arguments> refused() {
            return Stream.of(
                    Arguments.of(":443"),
                    Arguments.of("repo.example.com:"),
                    Arguments.of("repo.example.com:abc"),
                    Arguments.of("repo.example.com:0"),
                    Arguments.of("repo.example.com:65536"),
                    Arguments.of(" :443"),
                    Arguments.of("bad:ipv6:443"),
                    Arguments.of("[fe80::1%eth0]:443"),
                    Arguments.of("0.0.0.0:443"),
                    Arguments.of("10.0.0.1:443"),
                    Arguments.of("127.0.0.1:443"),
                    Arguments.of("224.0.0.1:443"),
                    Arguments.of("100.64.0.1:443"),
                    Arguments.of("169.254.1.1:443"),
                    Arguments.of("172.16.0.1:443"),
                    Arguments.of("192.168.1.1:443"),
                    Arguments.of("[::]:443"),
                    Arguments.of("[::1]:443"),
                    Arguments.of("[fe80::1]:443"),
                    Arguments.of("[fec0::1]:443"),
                    Arguments.of("[fc00::1]:443"),
                    Arguments.of("[ff02::1]:443"),
                    Arguments.of("[64:ff9b::7f00:1]:443"),
                    Arguments.of("[2001:db8::1]:443"),
                    Arguments.of("[2002:7f00:1::443]"),
                    Arguments.of("a".repeat(253) + ".:65535"),
                    Arguments.of(".:443"),
                    Arguments.of("..:443"),
                    Arguments.of("192.0.2.1:443"),
                    Arguments.of("198.51.100.1:443"),
                    Arguments.of("203.0.113.1:443"),
                    Arguments.of("10.0.0.1.:443"),
                    Arguments.of("127.1:443"),
                    Arguments.of("2130706433:443"),
                    Arguments.of("0x7f.1:443"),
                    Arguments.of("0177.0.0.1:443"),
                    Arguments.of("user@host:443"),
                    Arguments.of("host/path:443"),
                    Arguments.of("bad\\nhost:443"),
                    Arguments.of("bad\\u0000host:443"),
                    Arguments.of("a".repeat(254) + ".example:443"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("accepted")
        @DisplayName("a public host:port is accepted")
        void acceptedHost(String host) {
            var document = mutate(FULL, "\"egress_hosts\":[\"repo.example.com:443\"]",
                    "\"egress_hosts\":[\"" + host + "\"]");

            assertEquals(List.of(host), read(document).egressHosts(), "the accepted egress host is kept");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refused")
        @DisplayName("a non-public or malformed host:port is refused")
        void refusedHost(String host) {
            var document = mutate(FULL, "\"egress_hosts\":[\"repo.example.com:443\"]",
                    "\"egress_hosts\":[\"" + host + "\"]");

            assertThrows(StoreRefusal.class, () -> read(document), "the refused egress host is rejected");
        }

        @Test
        @DisplayName("the egress host list is bounded at 64 entries")
        void hostListBounded() {
            var sixtyFour = IntStream.range(0, 64).mapToObj(index -> "\"h" + index + ".example:443\"")
                    .collect(Collectors.joining(","));
            var sixtyFive = IntStream.range(0, 65).mapToObj(index -> "\"h" + index + ".example:443\"")
                    .collect(Collectors.joining(","));
            var atBound = mutate(FULL, "\"egress_hosts\":[\"repo.example.com:443\"]",
                    "\"egress_hosts\":[" + sixtyFour + "]");
            var overBound = mutate(FULL, "\"egress_hosts\":[\"repo.example.com:443\"]",
                    "\"egress_hosts\":[" + sixtyFive + "]");

            assertAll("the egress host list is bounded at 64 entries",
                    () -> assertEquals(64, read(atBound).egressHosts().size(), "64 egress hosts are accepted"),
                    () -> assertThrows(StoreRefusal.class, () -> read(overBound), "65 egress hosts are refused"));
        }
    }

    @Nested
    @DisplayName("closed schema")
    class ClosedSchema {

        static Stream<Arguments> nestingLevels() {
            return Stream.of(
                    Arguments.of("root", "{\"format_version\":1,", "{\"format_version\":1,\"extra\":1,"),
                    Arguments.of("wrapper", "{\"name\":\"mvnw\",", "{\"extra\":1,\"name\":\"mvnw\","),
                    Arguments.of("pinned file", "{\"relative_path\":\".mvn/jvm.config\",",
                            "{\"extra\":1,\"relative_path\":\".mvn/jvm.config\","),
                    Arguments.of("host tool", "{\"name\":\"git\",", "{\"extra\":1,\"name\":\"git\","),
                    Arguments.of("build", "\"build\":{", "\"build\":{\"extra\":{},"),
                    Arguments.of("templates", "\"canonical_templates\":{", "\"canonical_templates\":{\"ant\":{},"),
                    Arguments.of("provider", "{\"verify_argv\":", "{\"extra\":1,\"verify_argv\":"),
                    Arguments.of("project script", "{\"script_path\":", "{\"extra\":1,\"script_path\":"),
                    Arguments.of("binding", "{\"worker_kind\":", "{\"extra\":1,\"worker_kind\":"),
                    Arguments.of("argument schema", "\"argument_schema\":{", "\"argument_schema\":{\"items\":{},"),
                    Arguments.of("nested argument schema", "\"level\":{", "\"level\":{\"default\":\"warn\","),
                    Arguments.of("language server", "{\"executable_path\":\"/opt/jdtls",
                            "{\"extra\":1,\"executable_path\":\"/opt/jdtls"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("nestingLevels")
        @DisplayName("an undeclared field is refused at every level of nesting")
        void undeclaredField(String level, String from, String to) {
            var document = mutate(FULL, from, to);

            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "An undeclared field should be refused");

            assertAll("an undeclared field at " + level + " is refused",
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(),
                            "The refusal should report an unreadable document"),
                    () -> assertEquals(FILE, refusal.file(), "The refusal should name the enrolment file"),
                    () -> assertTrue(refusal.getMessage().startsWith(FILE.toString()), refusal.getMessage()));
        }

        static Stream<Arguments> invalidValues() {
            return Stream.of(
                    Arguments.of("pilot a string", "\"pilot\":true", "\"pilot\":\"true\""),
                    Arguments.of("pilot twice", "\"pilot\":true", "\"pilot\":true,\"pilot\":true"),
                    Arguments.of("container_engine undeclared", "\"container_engine\":\"docker\"",
                            "\"container_engine\":\"podman\""),
                    Arguments.of("project_id outside the grammar", "\"project_id\":\"pm-mcp-core\"",
                            "\"project_id\":\"PM\""),
                    Arguments.of("project_root relative", "\"project_root\":\"/home/dev/git/pm-mcp-core\"",
                            "\"project_root\":\"git/pm-mcp-core\""),
                    Arguments.of("project_root not normalized", "\"project_root\":\"/home/dev/git/pm-mcp-core\"",
                            "\"project_root\":\"/home/dev/git/../pm-mcp-core\""),
                    Arguments.of("enrolled_at with an offset", "\"enrolled_at\":\"2026-10-11T08:00:00Z\"",
                            "\"enrolled_at\":\"2026-10-11T08:00:00+00:00\""),
                    Arguments.of("wrapper name undeclared", "{\"name\":\"mvnw\"", "{\"name\":\"ant\""),
                    Arguments.of("wrapper sha256 in upper case", "\"sha256\":\"" + SHA_A + "\"",
                            "\"sha256\":\"" + "A".repeat(64) + "\""),
                    Arguments.of("pw without its interpreter", "\"pinned_files\":[],\"interpreter\":\"python3\"",
                            "\"pinned_files\":[],\"interpreter\":null"),
                    Arguments.of("mvnw with an interpreter", "\"sha256\":null}],\"interpreter\":null",
                            "\"sha256\":null}],\"interpreter\":\"python3\""),
                    Arguments.of("host tool run by python3", "\"interpreter\":\"ruby\"",
                            "\"interpreter\":\"python3\""),
                    Arguments.of("write_paths not an array", "\"write_paths\":[\"/home/dev/.m2/repository\"]",
                            "\"write_paths\":\"/home/dev/.m2/repository\""),
                    Arguments.of("write_paths entry empty", "\"write_paths\":[\"/home/dev/.m2/repository\"]",
                            "\"write_paths\":[\"\"]"),
                    Arguments.of("verb outside its pattern", "\"verify\":[\"verify\"]", "\"Verify\":[\"verify\"]"),
                    Arguments.of("build system undeclared", "\"discovery_templates\":{\"maven\"",
                            "\"discovery_templates\":{\"make\""),
                    Arguments.of("argument vector empty", "\"verify\":[\"verify\"]", "\"verify\":[]"),
                    Arguments.of("argument a number", "\"verify\":[\"verify\"]", "\"verify\":[1]"),
                    Arguments.of("argument empty", "\"verify\":[\"verify\"]", "\"verify\":[\"\"]"),
                    Arguments.of("second module-argument group", "[\"-pl\",\"{module}\"]",
                            "[\"-pl\",\"{module}\"],[\"-am\"]"),
                    Arguments.of("module-argument group empty", "[\"-pl\",\"{module}\"]", "[]"),
                    Arguments.of("provider undeclared", "\"github\":{", "\"bitbucket\":{"),
                    Arguments.of("verify_argv missing", "{\"verify_argv\":[\"gh\",\"auth\",\"status\",\"--hostname\","
                            + "\"github.com\"]}", "{}"),
                    Arguments.of("project script id outside its pattern", "\"lint-report\":{", "\"Lint\":{"),
                    Arguments.of("project script run by ruby", "\"interpreter\":\"python3\",\"binding\"",
                            "\"interpreter\":\"ruby\",\"binding\""),
                    Arguments.of("worker kind undeclared", "\"worker_kind\":\"log_parser\"",
                            "\"worker_kind\":\"linter\""),
                    Arguments.of("binding target empty", "\"target\":\"maven\"", "\"target\":\"\""),
                    Arguments.of("max_timeout_seconds below 10", "\"max_timeout_seconds\":120",
                            "\"max_timeout_seconds\":9"),
                    Arguments.of("additionalProperties true", "\"additionalProperties\":false",
                            "\"additionalProperties\":true"),
                    Arguments.of("schema type undeclared", "\"type\":\"object\"", "\"type\":\"map\""),
                    Arguments.of("maxLength negative", "\"maxLength\":32", "\"maxLength\":-1"),
                    Arguments.of("minimum a string", "\"minimum\":1", "\"minimum\":\"1\""),
                    Arguments.of("enum value null", "\"enum\":[\"warn\",\"error\"]", "\"enum\":[null]"),
                    Arguments.of("language id outside its pattern", "\"java\":{", "\"Java\":{"),
                    Arguments.of("budget below 1", "\"git:fetch\":60", "\"git:fetch\":0"),
                    Arguments.of("budget key outside its pattern", "\"git:fetch\":60", "\"git\":60"),
                    Arguments.of("budget a string", "\"git:fetch\":60", "\"git:fetch\":\"60\""),
                    Arguments.of("environment name in lower case", "\"JAVA_HOME\"", "\"java_home\""),
                    Arguments.of("environment value a number", "\"MAVEN_OPTS\":\"-Xmx2g\"", "\"MAVEN_OPTS\":2"),
                    Arguments.of("build_network undeclared", "\"build_network\":\"open\"", "\"build_network\":\"closed\""),
                    Arguments.of("egress host outside host:port", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"repo.example.com\"]"),
                    Arguments.of("egress host port out of range", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"repo.example.com:70000\"]"),
                    Arguments.of("egress host port zero", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"repo.example.com:0\"]"),
                    Arguments.of("egress host blank", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\" :443\"]"),
                    Arguments.of("egress host private literal", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"10.0.0.1:443\"]"),
                    Arguments.of("egress host loopback literal", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"127.0.0.1:443\"]"),
                    Arguments.of("egress host malformed dotted quad", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"999.1.1.1:443\"]"),
                    Arguments.of("egress host embedded private IPv6", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"64:ff9b::7f00:1:443\"]"),
                    Arguments.of("egress host mapped loopback", "\"egress_hosts\":[\"repo.example.com:443\"]",
                            "\"egress_hosts\":[\"[::ffff:127.0.0.1]:443\"]"),
                    Arguments.of("credential file outside compiled list",
                            "\"build_credential_files\":[\"~/.m2/settings.xml\"]",
                            "\"build_credential_files\":[\"~/.ssh/id_ed25519\"]"),
                    Arguments.of("credential directory",
                            "\"build_credential_files\":[\"~/.m2/settings.xml\"]",
                            "\"build_credential_files\":[\"~/.ssh\"]"),
                    Arguments.of("required field missing", ",\"write_paths\":[\"/home/dev/.m2/repository\"]", ""),
                    Arguments.of("content after the document", "\"-Xmx2g\"}}", "\"-Xmx2g\"}}{}"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidValues")
        @DisplayName("a value outside the schema is refused as unreadable, naming the file")
        void invalidValue(String name, String from, String to) {
            var document = mutate(FULL, from, to);

            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "A value outside the schema should be refused");

            assertAll("an invalid value is refused as unreadable",
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(),
                            "The refusal should report an unreadable document"),
                    () -> assertEquals(FILE, refusal.file(), "The refusal should name the enrolment file"));
        }
    }

    @Nested
    @DisplayName("format version")
    class FormatVersion {

        static Stream<Arguments> versions() {
            return Stream.of(
                    Arguments.of(0, Outcome.FORMAT_OUTDATED),
                    Arguments.of(2, Outcome.FORMAT_NEWER));
        }

        @ParameterizedTest(name = "format_version {0}")
        @MethodSource("versions")
        @DisplayName("another format version is refused as outdated or newer, naming the enrolment file")
        void otherVersion(int version, Outcome outcome) {
            var document = mutate(FULL, "{\"format_version\":1,", "{\"format_version\":" + version + ",");

            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "Another format version should be refused");

            assertAll("another format version is refused",
                    () -> assertEquals(outcome, refusal.outcome(),
                            "The outcome should name the version relation"),
                    () -> assertEquals(OptionalInt.of(version), refusal.found(),
                            "The refusal should carry the version it found"),
                    () -> assertEquals(ProjectEnrolment.FORMAT_VERSION, refusal.current(),
                            "The refusal should carry the current version"),
                    () -> assertTrue(refusal.getMessage().startsWith(FILE + ": " + outcome.code()),
                            refusal.getMessage()));
        }

        @Test
        @DisplayName("a document without a format version is unreadable")
        void missingVersion() {
            var document = mutate(FULL, "{\"format_version\":1,", "{");

            assertEquals(Outcome.UNREADABLE, assertThrows(StoreRefusal.class, () -> read(document),
                            "A document without a version should be refused").outcome(),
                    "The refusal should report an unreadable document");
        }
    }

    @Nested
    @DisplayName("enrolment record")
    class EnrolmentRecord {

        @Test
        @DisplayName("the defaults and factories of the record hold what they name")
        void factories() {
            assertAll("the defaults and factories hold what they name",
                    () -> assertEquals(Map.of(), Build.defaults().canonicalTemplates(),
                            "The build defaults should hold no templates"),
                    () -> assertNull(ArgumentSchema.any().type(),
                            "An any schema should have no type"),
                    () -> assertFalse(ArgumentSchema.any().closed(), "An any schema should be open"),
                    () -> assertInstanceOf(Argv.Literal.class, Argv.of("verify").elements().getFirst(),
                            "The argv factory should make literal elements"));
        }

        @Test
        @DisplayName("every closed enum is found by its wire name and nothing else")
        void wireNames() {
            assertAll("every closed enum is found by its wire name",
                    () -> assertEquals(ContainerEngine.DOCKER, ContainerEngine.fromWireName("docker").orElseThrow(),
                            "The docker wire name should find its enum"),
                    () -> assertEquals(ProjectEnrolment.BuildNetwork.OPEN,
                            ProjectEnrolment.BuildNetwork.fromWireName("open").orElseThrow(),
                            "The open build network wire name should find its enum"),
                    () -> assertEquals(WrapperName.GRADLEW, WrapperName.fromWireName("gradlew").orElseThrow(),
                            "The gradlew wire name should find its enum"),
                    () -> assertEquals(HostToolName.NPX, HostToolName.fromWireName("npx").orElseThrow(),
                            "The npx wire name should find its enum"),
                    () -> assertEquals(Interpreter.RUBY, Interpreter.fromWireName("ruby").orElseThrow(),
                            "The ruby wire name should find its enum"),
                    () -> assertEquals(BuildSystem.PYPROJECT, BuildSystem.fromWireName("pyproject").orElseThrow(),
                            "The pyproject wire name should find its enum"),
                    () -> assertEquals(Provider.GLAB, Provider.fromWireName("gitlab").orElseThrow(),
                            "The gitlab wire name should find its enum"),
                    () -> assertEquals("github", Provider.GH.wireName(),
                            "The GitHub constant should write its wire name"),
                    () -> assertEquals(WorkerKind.EDGE_RESOLVER,
                            WorkerKind.fromWireName("edge_resolver").orElseThrow(),
                            "The edge_resolver wire name should find its enum"),
                    () -> assertEquals(WorkerKind.TREE_SETUP,
                            WorkerKind.fromWireName("tree_setup").orElseThrow(),
                            "The tree_setup wire name should find its enum"),
                    () -> assertEquals(SchemaType.NULL, SchemaType.fromWireName("null").orElseThrow(),
                            "The null wire name should find its enum"),
                    () -> assertTrue(SchemaType.fromWireName("OBJECT").isEmpty(),
                            "A wire name in another case should not be found"));
        }

        @Test
        @DisplayName("a hyphenated build-system command budget key is admitted")
        void hyphenatedBudgetKey() {
            assertAll("the command budget shares the record grammar",
                    () -> assertEquals(1L, budgets("mvnd-tool:compile").commandBudgets().get("mvnd-tool:compile"),
                            "The hyphenated build-system budget key is admitted"));
        }

        @Test
        @DisplayName("a budget key of the longest grammar, 155 characters, is admitted and one character more is not")
        void budgetKeyLength() {
            var longest = "m".repeat(32) + ":" + "v".repeat(64) + "@" + "M".repeat(57);
            var tooLong = "m".repeat(32) + ":" + "v".repeat(65) + "@" + "M".repeat(57);

            assertAll("the longest budget key is admitted alone",
                    () -> assertEquals(155, longest.length(),
                            "The longest key should be 155 characters"),
                    () -> assertEquals(1L, budgets(longest).commandBudgets().get(longest),
                            "A key of that length should be admitted"),
                    () -> assertThrows(IllegalArgumentException.class, () -> budgets(tooLong),
                            "One character more should be refused"));
        }

        private ProjectEnrolment budgets(String key) {
            var generated = CoreGenerators.projectEnrolments().next();
            return new ProjectEnrolment(generated.projectId(), generated.projectRoot(), generated.enrolledAt(),
                    generated.pilot(), generated.containerEngine(), generated.releasedAt(), generated.wrappers(),
                    generated.hostTools(), generated.build(), generated.providers(), generated.projectScripts(),
                    generated.languageServers(), new TreeMap<>(Map.of(key, 1L)), generated.writePaths(),
                    List.of(), null, List.of(), generated.buildEnvironment(), null, null);
        }
    }

    @Nested
    @DisplayName("integrity sidecar")
    class Sidecar {

        private static final Path SIDECAR = Path.of("/base/enrolments/pm-mcp-core.json.hmac");
        private static final String DOCUMENT = "{\"format_version\":1,\"size\":12,\"sha256\":\"" + SHA_A
                + "\",\"hmac\":\"" + SHA_B + "\"}";

        @Test
        @DisplayName("the record of size, SHA-256 and HMAC is read and written again byte for byte")
        void roundTrip() {
            var sidecar = EnrolmentSidecar.read(SIDECAR, utf8(DOCUMENT));

            assertAll("the sidecar should round trip byte for byte",
                    () -> assertEquals(new StoreDigest(12, SHA_A), sidecar.digest(),
                            "The digest should carry the recorded size and hash"),
                    () -> assertEquals(SHA_B, sidecar.hmac(), "The HMAC should be read as recorded"),
                    () -> assertEquals(DOCUMENT, text(sidecar.write()),
                            "The sidecar should be written back byte for byte"));
        }

        @Test
        @DisplayName("the recorded size and SHA-256 match the content they were taken of, and no other")
        void matches() {
            var content = utf8(FULL);
            var sidecar = new EnrolmentSidecar(StoreDigest.of(content), SHA_B);

            assertAll("the recorded digest should match its content alone",
                    () -> assertTrue(sidecar.matches(content),
                            "The digest should match the content it was taken of"),
                    () -> assertFalse(sidecar.matches(utf8(FULL.replace("\"pilot\":true", "\"pilot\":fals"))),
                            "Another content should not match the digest"));
        }

        static Stream<Arguments> invalidSidecars() {
            return Stream.of(
                    Arguments.of("an undeclared field", "\"hmac\":", "\"key\":\"k\",\"hmac\":"),
                    Arguments.of("the hmac in upper case", "\"hmac\":\"" + SHA_B, "\"hmac\":\"" + "B".repeat(64)),
                    Arguments.of("the hmac too short", "\"hmac\":\"" + SHA_B, "\"hmac\":\"" + "b".repeat(63)),
                    Arguments.of("the size negative", "\"size\":12", "\"size\":-1"),
                    Arguments.of("the hmac missing", ",\"hmac\":\"" + SHA_B + "\"", ""),
                    Arguments.of("a bare hex HMAC", DOCUMENT, SHA_B));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidSidecars")
        @DisplayName("a sidecar outside its one shape is refused as unreadable, naming the sidecar file")
        void invalid(String name, String from, String to) {
            var document = utf8(mutate(DOCUMENT, from, to));

            var refusal = assertThrows(StoreRefusal.class, () -> EnrolmentSidecar.read(SIDECAR, document),
                    "A sidecar outside its shape should be refused");

            assertAll("an invalid sidecar is refused as unreadable",
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(),
                            "The refusal should report an unreadable document"),
                    () -> assertEquals(SIDECAR, refusal.file(), "The refusal should name the sidecar file"));
        }

        @Test
        @DisplayName("another format version of the sidecar is refused as outdated or newer, naming the sidecar file")
        void otherVersion() {
            var newerDocument = utf8(mutate(DOCUMENT, "\"format_version\":1", "\"format_version\":2"));
            var outdatedDocument = utf8(mutate(DOCUMENT, "\"format_version\":1", "\"format_version\":0"));

            var newer = assertThrows(StoreRefusal.class, () -> EnrolmentSidecar.read(SIDECAR, newerDocument),
                    "A newer sidecar version should be refused");
            var outdated = assertThrows(StoreRefusal.class, () -> EnrolmentSidecar.read(SIDECAR, outdatedDocument),
                    "An outdated sidecar version should be refused");

            assertAll("another sidecar format version is refused",
                    () -> assertEquals(Outcome.FORMAT_NEWER, newer.outcome(),
                            "The newer version should be reported as newer"),
                    () -> assertEquals(Outcome.FORMAT_OUTDATED, outdated.outcome(),
                            "The outdated version should be reported as outdated"),
                    () -> assertEquals(SIDECAR, newer.file(), "The refusal should name the sidecar file"));
        }
    }
}
