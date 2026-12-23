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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.OrgTarget;
import de.planmarshall.core.store.GrantRecord.ProjectTarget;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.GrantRecord.Target;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.GrantRecordGenerator;

/**
 * The codec of the access grant record (PM-SEC-2, PM-IMPL-2; Store Schemas § Access Grant Record): each of the three
 * target shapes is written and read back as the same record, and every line that names two targets, none, a host
 * beside an organisation, another access than read on a provider target, an undeclared member, another format version
 * or a channel outside the two clients is refused. The refused lines are wire contracts and written as literals; the
 * records of the round trips are generated.
 */
@EnableGeneratorController
@DisplayName("Access grant record codec")
class GrantCodecTest {

    private static final Path FILE = Path.of(GrantLog.FILE_NAME);

    // The operator and instant members of the literal lines: a wire form, not a value a test reads back.
    private static final String TAIL = "\"operator\":{\"channel\":\"cli\",\"os_principal\":\"op\"},"
            + "\"at\":\"2026-01-01T00:00:00Z\"}";

    private static GrantRecord roundTrip(GrantRecord grant) {
        return GrantCodec.read(FILE, GrantCodec.write(grant));
    }

    private static byte[] line(String targetAndAccess) {
        return ("{\"format_version\":1," + targetAndAccess + ",\"reason\":\"r\"," + TAIL).getBytes(UTF_8);
    }

    @Nested
    @DisplayName("a written record")
    class RoundTrip {

        static Stream<Arguments> shapes() {
            return Stream.of(
                    Arguments.of("a project read", GrantRecordGenerator.project(), Access.READ),
                    Arguments.of("a project read-write", GrantRecordGenerator.project(), Access.READ_WRITE),
                    Arguments.of("an organisation", GrantRecordGenerator.org(), Access.READ),
                    Arguments.of("a repository", GrantRecordGenerator.repo(), Access.READ),
                    Arguments.of("a repository of another forge", GrantRecordGenerator.repoOnAnotherForge(),
                            Access.READ));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("shapes")
        @DisplayName("is read back as the same record, for each target shape")
        void roundTrips(String shape, Target target, Access access) {
            var grant = GrantRecordGenerator.grant(target, access);

            var read = roundTrip(grant);

            assertAll(shape,
                    () -> assertEquals(grant, read, "the read record should equal the written"),
                    () -> assertEquals(target, read.target(), "the target shape should survive"));
        }

        @Test
        @DisplayName("of a generated shape gives the same bytes when it is written again")
        void writesTheSameBytes() {
            var grant = CoreGenerators.grantRecords().next();

            var first = new String(GrantCodec.write(grant), UTF_8);
            var second = new String(GrantCodec.write(roundTrip(grant)), UTF_8);

            assertEquals(first, second, "a record always gives the same bytes");
        }

        @Test
        @DisplayName("leaves out the device of a terminal act and the host of the project's provider")
        void leavesOutAbsentMembers() {
            var grant = GrantRecord.builder().target(GrantRecordGenerator.repo()).access(Access.READ)
                    .reason(CoreGenerators.lowerCaseWords(3, 12).next())
                    .operator(new Operator(Channel.CLI, null, CoreGenerators.lowerCaseWords(3, 12).next()))
                    .at(Instant.EPOCH).build();

            var written = new String(GrantCodec.write(grant), UTF_8);

            assertAll(
                    () -> assertFalse(written.contains("device_id"), "an absent device is not written"),
                    () -> assertFalse(written.contains("\"host\""), "an absent host is not written"),
                    () -> assertTrue(written.startsWith("{\"format_version\":1,\"repo\":"),
                            "the version comes first, then the target"));
        }

        @Test
        @DisplayName("with a null device, the schema's other form of no device, is read as no device")
        void readsANullDevice() {
            var document = ("{\"format_version\":1,\"org\":\"o\",\"access\":\"read\",\"reason\":\"r\","
                    + "\"operator\":{\"channel\":\"web\",\"device_id\":null,\"os_principal\":\"op\"},"
                    + "\"at\":\"2026-01-01T00:00:00Z\"}").getBytes(UTF_8);

            var read = GrantCodec.read(FILE, document);

            assertEquals(new Operator(Channel.WEB, null, "op"), read.operator(), "a null device is no device");
        }
    }

    @Nested
    @DisplayName("a line is refused")
    class Refusals {

        static Stream<Arguments> refused() {
            return Stream.of(
                    Arguments.of("two targets, a project and an organisation",
                            line("\"project_id\":\"other-project\",\"org\":\"o\",\"access\":\"read\"")),
                    Arguments.of("two targets, an organisation and a repository",
                            line("\"org\":\"o\",\"repo\":\"o/r\",\"access\":\"read\"")),
                    Arguments.of("no target", line("\"access\":\"read\"")),
                    Arguments.of("a host on an organisation",
                            line("\"org\":\"o\",\"host\":\"forge.example\",\"access\":\"read\"")),
                    Arguments.of("a host on a project",
                            line("\"project_id\":\"other-project\",\"host\":\"forge.example\",\"access\":\"read\"")),
                    Arguments.of("a host alone", line("\"host\":\"forge.example\",\"access\":\"read\"")),
                    Arguments.of("read-write on an organisation", line("\"org\":\"o\",\"access\":\"read-write\"")),
                    Arguments.of("read-write on a repository", line("\"repo\":\"o/r\",\"access\":\"read-write\"")),
                    Arguments.of("an undeclared access", line("\"org\":\"o\",\"access\":\"write\"")),
                    Arguments.of("an unknown key", line("\"org\":\"o\",\"access\":\"read\",\"plan_id\":\"p\"")),
                    Arguments.of("a target named twice", line("\"org\":\"o\",\"org\":\"o\",\"access\":\"read\"")),
                    Arguments.of("a project id that breaks its form",
                            line("\"project_id\":\"Other_Project\",\"access\":\"read\"")),
                    Arguments.of("a repository without an owner", line("\"repo\":\"r\",\"access\":\"read\"")),
                    Arguments.of("a wrong format version",
                            ("{\"format_version\":2,\"org\":\"o\",\"access\":\"read\",\"reason\":\"r\"," + TAIL)
                                    .getBytes(UTF_8)),
                    Arguments.of("no format version",
                            ("{\"org\":\"o\",\"access\":\"read\",\"reason\":\"r\"," + TAIL).getBytes(UTF_8)),
                    Arguments.of("an empty reason",
                            ("{\"format_version\":1,\"org\":\"o\",\"access\":\"read\",\"reason\":\"\"," + TAIL)
                                    .getBytes(UTF_8)),
                    Arguments.of("no reason",
                            ("{\"format_version\":1,\"org\":\"o\",\"access\":\"read\"," + TAIL).getBytes(UTF_8)),
                    Arguments.of("a channel outside cli and web",
                            operatorLine("{\"channel\":\"mcp\",\"os_principal\":\"op\"}")),
                    Arguments.of("an operator without a channel", operatorLine("{\"os_principal\":\"op\"}")),
                    Arguments.of("an unknown key of the operator",
                            operatorLine("{\"channel\":\"cli\",\"os_principal\":\"op\",\"role\":\"x\"}")),
                    Arguments.of("a device id that breaks its form",
                            operatorLine("{\"channel\":\"web\",\"device_id\":\"dev-1\",\"os_principal\":\"op\"}")),
                    Arguments.of("an operator that is no object", operatorLine("\"op\"")),
                    Arguments.of("an instant that is none",
                            ("{\"format_version\":1,\"org\":\"o\",\"access\":\"read\",\"reason\":\"r\","
                                    + "\"operator\":{\"channel\":\"cli\",\"os_principal\":\"op\"},\"at\":\"today\"}")
                                    .getBytes(UTF_8)),
                    Arguments.of("a line that is no object", "[]".getBytes(UTF_8)));
        }

        private static byte[] operatorLine(String operator) {
            return ("{\"format_version\":1,\"org\":\"o\",\"access\":\"read\",\"reason\":\"r\",\"operator\":"
                    + operator + ",\"at\":\"2026-01-01T00:00:00Z\"}").getBytes(UTF_8);
        }

        @ParameterizedTest(name = "with {0}")
        @MethodSource("refused")
        @DisplayName("naming the file, whatever breaks the one shape (wire contract)")
        void refuses(String defect, byte[] document) {
            var refusal = assertThrows(StoreRefusal.class, () -> GrantCodec.read(FILE, document),
                    "the line should be refused: " + defect);

            assertTrue(refusal.getMessage().contains(GrantLog.FILE_NAME), "the refusal should name the file");
        }

        @Test
        @DisplayName("and the same line with one valid target is read (matched control)")
        void readsTheValidControl() {
            var read = GrantCodec.read(FILE, line("\"org\":\"o\",\"access\":\"read\""));

            assertEquals(new OrgTarget("o"), read.target(), "the control line should be read");
        }
    }

    @Nested
    @DisplayName("the record")
    class Record {

        @Test
        @DisplayName("refuses another access than read on an organisation and on a repository")
        void refusesAWriteOnAProviderTarget() {
            var org = GrantRecordGenerator.grant(GrantRecordGenerator.org(), Access.READ).toBuilder()
                    .access(Access.READ_WRITE);
            var repo = GrantRecordGenerator.grant(GrantRecordGenerator.repo(), Access.READ).toBuilder()
                    .access(Access.READ_WRITE);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, org::build,
                            "an organisation is granted for reading"),
                    () -> assertThrows(IllegalArgumentException.class, repo::build,
                            "a repository is granted for reading"));
        }

        @Test
        @DisplayName("refuses a reason longer than its limit and a host that breaks its form")
        void refusesBrokenValues() {
            var grant = GrantRecordGenerator.grant(GrantRecordGenerator.project(), Access.READ);
            var tooLong = grant.toBuilder().reason("r".repeat(GrantRecord.MAX_REASON_LENGTH + 1));
            var repository = GrantRecordGenerator.repo().repo();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, tooLong::build,
                            "a reason over the limit is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new RepoTarget(repository, "Forge/x"),
                            "a host that breaks its form is refused"));
        }

        @Test
        @DisplayName("admits its own target with a covered access, and no other target or kind of target")
        void admitsOnlyItsTarget() {
            var project = GrantRecordGenerator.project();
            var read = GrantRecordGenerator.grant(project, Access.READ);
            var readWrite = GrantRecordGenerator.grant(project, Access.READ_WRITE);
            var org = GrantRecordGenerator.org();
            var orgGrant = GrantRecordGenerator.grant(org, Access.READ);
            var repoInOrg = new RepoTarget(org.org() + "/" + CoreGenerators.lowerCaseWords(3, 12).next(), null);

            assertAll(
                    () -> assertTrue(read.admits(project, Access.READ, null), "a read grant admits a read"),
                    () -> assertFalse(read.admits(project, Access.READ_WRITE, null),
                            "a read grant admits no write"),
                    () -> assertTrue(readWrite.admits(project, Access.READ, null),
                            "a read-write grant admits a read"),
                    () -> assertTrue(readWrite.admits(project, Access.READ_WRITE, null),
                            "a read-write grant admits a write"),
                    () -> assertFalse(read.admits(new ProjectTarget(project.projectId() + "-x"), Access.READ, null),
                            "another project is not admitted"),
                    () -> assertFalse(orgGrant.admits(new OrgTarget(org.org() + "-other"), Access.READ, null),
                            "an org grant opens no other organisation"),
                    () -> assertFalse(orgGrant.admits(repoInOrg, Access.READ, null),
                            "an org grant opens no repository"));
        }

        @Test
        @DisplayName("matches a repository by its forge: no host means the project's provider")
        void matchesARepositoryByItsForge() {
            var repository = GrantRecordGenerator.repo().repo();
            var provider = CoreGenerators.lowerCaseWords(3, 12).next() + ".example";
            var forge = GrantRecordGenerator.repoOnAnotherForge().host();
            var here = GrantRecordGenerator.grant(new RepoTarget(repository, null), Access.READ);
            var elsewhere = GrantRecordGenerator.grant(new RepoTarget(repository, forge), Access.READ);

            assertAll(
                    () -> assertTrue(here.admits(new RepoTarget(repository, provider), Access.READ, provider),
                            "no host is the provider's host"),
                    () -> assertFalse(here.admits(new RepoTarget(repository, forge), Access.READ, provider),
                            "a provider grant opens no other forge"),
                    () -> assertTrue(elsewhere.admits(new RepoTarget(repository, forge), Access.READ, provider),
                            "a forge grant admits its forge"),
                    () -> assertFalse(elsewhere.admits(new RepoTarget(repository, null), Access.READ, provider),
                            "a forge grant opens not the provider"),
                    () -> assertFalse(here.admits(new RepoTarget(repository + "x", null), Access.READ, provider),
                            "another repository is not admitted"));
        }
    }
}
