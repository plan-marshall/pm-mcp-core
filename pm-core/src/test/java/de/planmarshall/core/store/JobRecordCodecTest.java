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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.ClampedValue;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.GitMetadata;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Seccomp;
import de.planmarshall.core.store.JobRecord.SelfReportContradiction;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.StoreRefusal.Outcome;

/**
 * The job record codec and the rules of the record (PM-EXEC-4, PM-IMPL-2): every status and fate round-trips byte for
 * byte, {@code worker} and {@code gate_facts} are copied verbatim, and every document outside the one shape of the
 * record is refused. The child wall time is recorded only for an observed exit and never exceeds the job's wall time
 * (PM-EXEC-4, bullet 7, record side; the watch hazard of child wall times without an observed exit).
 */
@EnableGeneratorController
@DisplayName("Job record codec")
class JobRecordCodecTest {

    static final JobId BUILD_ID = new JobId("b-0123456789abcdef");
    static final Scope PLAN_SCOPE = new Scope(Scope.Type.PLAN, "plan-one");
    static final Instant CREATED_AT = Instant.parse("2026-10-17T10:00:00Z");
    static final Instant SPAWNED_AT = CREATED_AT.plusSeconds(5);
    static final Instant PROCESS_STARTED_AT = SPAWNED_AT.plusMillis(20);
    static final Instant ENDED_AT = SPAWNED_AT.plusSeconds(60);
    static final long CHILD_WALL_MS = 59_000L;
    static final String ARGV_DIGEST = "0123456789abcdef".repeat(4);

    private static final Path FILE = Path.of("/pm-base/projects/sample/jobs/b-0123456789abcdef.json");

    @Test
    @DisplayName("a non-build job carrying a template source is refused")
    void nonBuildJobWithTemplateSourceRefused() {
        var ci = new JobId("c-0123456789abcdef");
        var builder = base(ci, PLAN_SCOPE).templateSource(JobRecord.TemplateSource.RELEASE);

        assertThrows(IllegalArgumentException.class, builder::build,
                "A non-build job carries no template source");
    }

    @Test
    @DisplayName("the enrolled and machine template sources round-trip through the codec")
    void enrolledAndMachineTemplateSourcesRoundTrip() {
        for (var source : List.of(JobRecord.TemplateSource.ENROLLED, JobRecord.TemplateSource.MACHINE)) {
            var job = base(BUILD_ID, PLAN_SCOPE).templateSource(source).build();
            var read = JobRecordCodec.read(FILE, JobRecordCodec.write(job));

            assertEquals(source, read.templateSource(), "The template source round-trips: " + source);
        }
    }

    @Test
    @DisplayName("the tree of a job round-trips; a git job names none, and a tree is an absolute path")
    void treeOfTheJob() {
        var tree = "/work/" + Generators.letterStrings(3, 12).next();
        var read = JobRecordCodec.read(FILE, JobRecordCodec.write(base(BUILD_ID, PLAN_SCOPE).tree(tree).build()));
        var gitJob = base(new JobId("g-0123456789abcdef"), PLAN_SCOPE).tree(tree);
        var relative = base(BUILD_ID, PLAN_SCOPE).tree("work");
        var noPath = base(BUILD_ID, PLAN_SCOPE).tree("/work/\0");

        assertAll(
                () -> assertEquals(tree, read.tree(), "the record names the tree of its build"),
                () -> assertThrows(IllegalArgumentException.class, gitJob::build, "a git job names no tree"),
                () -> assertThrows(IllegalArgumentException.class, relative::build, "a relative path is refused"),
                () -> assertThrows(IllegalArgumentException.class, noPath::build, "a text that is no path is refused"));
    }

    @Test
    @DisplayName("a build record refuses more than 64 egress hosts on construction and on decode")
    void egressHostsBounded() {
        var sixtyFour = IntStream.range(0, 64).mapToObj(index -> "h" + index + ".example:443").toList();
        var sixtyFive = IntStream.range(0, 65).mapToObj(index -> "h" + index + ".example:443").toList();
        var atBound = base(BUILD_ID, PLAN_SCOPE).egressHosts(sixtyFour).build();
        var atBoundDocument = new String(JobRecordCodec.write(atBound), StandardCharsets.UTF_8);
        var overBoundDocument = atBoundDocument.replace("\"h0.example:443\"",
                "\"h0.example:443\",\"h64.example:443\"");

        var roundTripped = JobRecordCodec.read(FILE, atBoundDocument.getBytes(StandardCharsets.UTF_8));
        assertEquals(64, roundTripped.egressHosts().size(), "the build record round-trips 64 egress hosts");
        var overBoundBuilder = base(BUILD_ID, PLAN_SCOPE).egressHosts(sixtyFive);
        assertThrows(IllegalArgumentException.class, overBoundBuilder::build,
                "constructing a record with 65 egress hosts is refused");
        var overBoundBytes = overBoundDocument.getBytes(StandardCharsets.UTF_8);
        assertThrows(StoreRefusal.class, () -> JobRecordCodec.read(FILE, overBoundBytes),
                "decoding a record with 65 egress hosts is refused");
    }

    @Test
    @DisplayName("a hyphenated build-system id is a valid budget key prefix")
    void hyphenatedBuildSystemIdIsAValidBudgetKey() {
        var job = base(BUILD_ID, PLAN_SCOPE).budgetKey("mvnd-tool:compile").build();

        assertEquals("mvnd-tool:compile", job.budgetKey(),
                "A record id with a hyphen forms a valid budget key");
    }

    /** The builder of the record of a process job that waits for a slot. */
    static JobRecord.JobRecordBuilder base(JobId jobId, Scope scope) {
        var build = jobId.kind() == JobId.Kind.BUILD || jobId.kind() == JobId.Kind.PROJECT_SCRIPT;
        return JobRecord.builder().jobId(jobId).execution(Execution.PROCESS).scope(scope).budgetKey("build:verify")
                .budgetSeconds(600)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.LEARNED, Generators.longs(0, 20).next()))
                .argvDigest(ARGV_DIGEST).status(Status.QUEUED).confinement(Confinement.UNAVAILABLE)
                .egress(build ? Egress.UNENFORCED : null).createdAt(CREATED_AT).clampedValues(List.of());
    }

    /** The record of a job that waits for a slot. */
    static JobRecord queued(JobId jobId, Scope scope) {
        return base(jobId, scope).build();
    }

    /** The write-ahead record of a worker with its worker block. */
    static JobRecord workerAhead(JobId jobId, Scope scope, String worker) {
        return base(jobId, scope).status(Status.RUNNING).worker(worker).egress(Egress.UNENFORCED)
                .gitMetadata(GitMetadata.UNENFORCED).build();
    }

    /** The write-ahead record of the job: running, neither PID nor process start. */
    static JobRecord writeAhead(JobId jobId, Scope scope) {
        return queued(jobId, scope).withStatus(Status.RUNNING);
    }

    /** The post-spawn record of the job: PID, process start and spawn instant from the launch report. */
    static JobRecord postSpawn(JobId jobId, Scope scope) {
        return writeAhead(jobId, scope).toBuilder().pid(Generators.longs(1, 1_000_000).next())
                .processStartedAt(PROCESS_STARTED_AT).spawnedAt(SPAWNED_AT).confinement(Confinement.CONFINED)
                .landlockAbi(Generators.integers(3, 10).next()).seccomp(Seccomp.ENFORCED).build();
    }

    /** The settled record of the job, with its observed exit. */
    static JobRecord ended(JobId jobId, Scope scope, Fate fate, int outcomeRow) {
        return postSpawn(jobId, scope).toBuilder().status(Status.ENDED).fate(fate).outcomeRow(outcomeRow)
                .endedAt(ENDED_AT).childWallMs(CHILD_WALL_MS).exitCode(0L).build();
    }

    /** The only record of a job refused before spawn. */
    static JobRecord refused(JobId jobId, Scope scope) {
        return queued(jobId, scope).toBuilder().status(Status.REFUSED).fate(Fate.REFUSED).outcomeRow(1)
                .refusalReason("executable_digest_mismatch").endedAt(CREATED_AT).build();
    }

    static Stream<Arguments> records() {
        var worker = new JobId("l-00000000000000ff");
        var probe = new JobId("v-00000000000000aa");
        var git = new JobId("g-00000000000000bb");
        var script = new JobId("p-00000000000000cc");
        var speech = new JobId("s-00000000000000dd");
        return Stream.of(
                Arguments.of("queued", queued(BUILD_ID, PLAN_SCOPE)),
                Arguments.of("write-ahead", writeAhead(BUILD_ID, PLAN_SCOPE)),
                Arguments.of("post-spawn", postSpawn(BUILD_ID, PLAN_SCOPE)),
                Arguments.of("succeeded", ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7)),
                Arguments.of("failed", ended(BUILD_ID, PLAN_SCOPE, Fate.FAILED, 8)),
                Arguments.of("failed_unparsed", ended(BUILD_ID, PLAN_SCOPE, Fate.FAILED_UNPARSED, 10)),
                Arguments.of("timed_out", ended(BUILD_ID, PLAN_SCOPE, Fate.TIMED_OUT, 3).withSignal("SIGKILL")
                        .withExitCode(null)),
                Arguments.of("cancelled", ended(BUILD_ID, PLAN_SCOPE, Fate.CANCELLED, 2).withCancelBeforeGroup(true)),
                Arguments.of("killed without an observed exit", ended(BUILD_ID, PLAN_SCOPE, Fate.KILLED, 4)
                        .withChildWallMs(null).withExitCode(null)),
                Arguments.of("indeterminate", ended(BUILD_ID, PLAN_SCOPE, Fate.INDETERMINATE, 13)),
                Arguments.of("refused", refused(BUILD_ID, PLAN_SCOPE)),
                Arguments.of("in-process operation", JobRecord.builder().jobId(git).execution(Execution.IN_PROCESS)
                        .scope(new Scope(Scope.Type.WORKSPACE, null)).budgetKey("git:fetch").budgetSeconds(30)
                        .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                        .status(Status.ENDED).fate(Fate.SUCCEEDED).outcomeRow(11)
                        .confinement(Confinement.NOT_APPLICABLE).createdAt(CREATED_AT).endedAt(ENDED_AT)
                        .clampedValues(List.of()).build()),
                Arguments.of("worker", workerAhead(worker, new Scope(Scope.Type.PROJECT, null),
                        "{ \"role\" : \"implementer\",\"state\":\"waiting\" }")),
                Arguments.of("probe of an entry", ended(probe, new Scope(Scope.Type.ENTRY, "ent-00000011"),
                        Fate.SUCCEEDED, 7)),
                Arguments.of("build with gate facts", ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7)
                        .withGateFacts("{\"gate_coverage\":  \"COMPLETE\", \"degraded\":[ ]}")),
                Arguments.of("project script with contradiction and clamped values",
                        ended(script, new Scope(Scope.Type.EPIC, "epic-one"), Fate.FAILED, 6)
                                .withBudgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.OPERATOR, null))
                                .withSelfReportContradiction(new SelfReportContradiction("passed",
                                        Generators.longs(1, 10).next(), "failed"))
                                .withClampedValues(List.of(
                                        new ClampedValue("build.timeout", "5", new BigDecimal("30"),
                                                ClampedValue.Source.MACHINE_CONFIG),
                                        new ClampedValue("jobs.grace", "\"soon\"", new BigDecimal("5.5"),
                                                ClampedValue.Source.INVALID),
                                        new ClampedValue("jobs.cap", null, new BigDecimal("1"),
                                                ClampedValue.Source.UNREADABLE)))),
                Arguments.of("speech in the machine scope",
                        ended(speech, new Scope(Scope.Type.MACHINE, null), Fate.SUCCEEDED, 7)
                                .withBudgetKey("speech:transcribe").withBudgetSeconds(60)));
    }

    private static byte[] bytes(String document) {
        return document.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(JobRecord job) {
        return new String(JobRecordCodec.write(job), StandardCharsets.UTF_8);
    }

    private static StoreRefusal refusalOf(String document) {
        var content = bytes(document);
        return assertThrows(StoreRefusal.class, () -> JobRecordCodec.read(FILE, content),
                "the document is refused by the job record codec");
    }

    /** Replaces one fragment of a document, failing when the fragment is not there. */
    private static String replace(String document, String fragment, String replacement) {
        assertTrue(document.contains(fragment), "the fixture must contain " + fragment);
        return document.replace(fragment, replacement);
    }

    @Nested
    @DisplayName("round trip")
    class RoundTrip {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.JobRecordCodecTest#records")
        @DisplayName("a record is read back equal and written again byte for byte")
        void roundTrip(String name, JobRecord job) {
            var document = JobRecordCodec.write(job);

            var read = JobRecordCodec.read(FILE, document);

            assertAll("a record round-trips through the codec",
                    () -> assertEquals(job, read, "the record is read back equal to the written one"),
                    () -> assertArrayEquals(document, JobRecordCodec.write(read),
                            "the rewritten record is the document byte for byte"));
        }

        @Test
        @DisplayName("a worker's git_metadata round-trips for each value")
        void workerGitMetadataRoundTrip() {
            var worker = new JobId("l-00000000000000ff");
            var scope = new Scope(Scope.Type.PROJECT, null);
            var documents = Stream.of(GitMetadata.values()).map(value -> {
                var job = workerAhead(worker, scope, "{}").withGitMetadata(value);
                var document = JobRecordCodec.write(job);
                assertEquals(job, JobRecordCodec.read(FILE, document), "the record is read back equal");
                return new String(document, StandardCharsets.UTF_8);
            }).toList();

            assertAll("every git metadata value round-trips",
                    () -> assertEquals(2, documents.size(), "both values are covered"),
                    () -> assertTrue(documents.get(0).contains("\"git_metadata\":\"enforced\""),
                            "the enforced value is written by its wire name"),
                    () -> assertTrue(documents.get(1).contains("\"git_metadata\":\"unenforced\""),
                            "the unenforced value is written by its wire name"));
        }

        @Test
        @DisplayName("a worker's egress round-trips for enforced and unenforced")
        void workerEgressRoundTrip() {
            var worker = new JobId("l-00000000000000ff");
            var scope = new Scope(Scope.Type.PROJECT, null);
            var values = List.of(Egress.values()).stream().filter(value -> value != Egress.OPEN).toList();
            var documents = values.stream().map(value -> {
                var job = workerAhead(worker, scope, "{}").withEgress(value);
                var document = JobRecordCodec.write(job);
                assertEquals(job, JobRecordCodec.read(FILE, document), "the record is read back equal");
                return new String(document, StandardCharsets.UTF_8);
            }).toList();

            assertAll("every worker egress value round-trips",
                    () -> assertEquals(Egress.values().length - 1, documents.size(),
                            "every worker value is covered"),
                    () -> assertTrue(documents.stream().allMatch(document -> values.stream()
                                    .anyMatch(value -> document.contains("\"egress\":\"" + value.wireName() + "\""))),
                            "each worker value is written by its wire name"));
        }

        @Test
        @DisplayName("a build job's egress round-trips for each value with its admitted hosts")
        void buildEgressRoundTrip() {
            var documents = Stream.of(Egress.values()).map(value -> {
                var job = ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7).withEgress(value)
                        .withEgressHosts(List.of("repo.example.com:443"));
                var document = JobRecordCodec.write(job);
                assertEquals(job, JobRecordCodec.read(FILE, document), "the record is read back equal");
                return new String(document, StandardCharsets.UTF_8);
            }).toList();

            assertAll("every build egress value round-trips",
                    () -> assertEquals(Egress.values().length, documents.size(), "every value is covered"),
                    () -> assertTrue(documents.stream().anyMatch(doc -> doc.contains("\"egress\":\"open\"")),
                            "the open value is written by its wire name"),
                    () -> assertTrue(documents.stream().allMatch(
                                    doc -> doc.contains("\"egress_hosts\":[\"repo.example.com:443\"]")),
                            "the admitted hosts are written on the record"));
        }

        @Test
        @DisplayName("a job's seccomp round-trips for each value")
        void seccompRoundTrip() {
            var documents = Stream.of(Seccomp.values()).map(value -> {
                var job = ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7).withSeccomp(value);
                var document = JobRecordCodec.write(job);
                assertEquals(job, JobRecordCodec.read(FILE, document), "the record is read back equal");
                return new String(document, StandardCharsets.UTF_8);
            }).toList();

            assertAll("every seccomp value round-trips",
                    () -> assertEquals(Seccomp.values().length, documents.size(), "every value is covered"),
                    () -> assertTrue(documents.get(0).contains("\"seccomp\":\"enforced\""),
                            "the enforced value is written by its wire name"),
                    () -> assertTrue(documents.get(1).contains("\"seccomp\":\"unavailable\""),
                            "the unavailable value is written by its wire name"));
        }

        @Test
        @DisplayName("the members are written in the order of the schema")
        void memberOrder() {
            var document = text(ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7));

            var positions = JobRecordCodec.MEMBERS.stream().map(member -> document.indexOf("\"" + member + "\":"))
                    .toList();

            assertAll("the member positions follow the schema order",
                    () -> assertTrue(positions.stream().allMatch(position -> position >= 0), positions.toString()),
                    () -> assertEquals(positions.stream().sorted().toList(), positions,
                            "the members appear in the schema's order"));
        }

        @Test
        @DisplayName("worker and gate_facts are copied verbatim, whitespace included")
        void remainderVerbatim() {
            var workerText = "{ \"role\" : \"implementer\",\n  \"served_tasks\":[ ] }";
            var gateText = "{\"gate_coverage\" :\"PARTIAL\" ,\"degraded\":[{\"dimension\":\"tests\"}]}";
            var worker = workerAhead(new JobId("l-00000000000000ff"), new Scope(Scope.Type.MACHINE, null),
                    workerText);
            var build = ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7).withGateFacts(gateText);

            var readWorker = JobRecordCodec.read(FILE, JobRecordCodec.write(worker));
            var readBuild = JobRecordCodec.read(FILE, JobRecordCodec.write(build));

            assertAll("worker and gate facts are copied verbatim",
                    () -> assertEquals(workerText, readWorker.worker(),
                            "the worker block is copied without any change"),
                    () -> assertTrue(text(readWorker).contains("\"worker\":" + workerText),
                            "the worker block is written as the original text"),
                    () -> assertEquals(gateText, readBuild.gateFacts(),
                            "the gate facts are copied without any change"),
                    () -> assertTrue(text(readBuild).contains("\"gate_facts\":" + gateText),
                            "the gate facts are written as the original text"));
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        private final String running = text(writeAhead(BUILD_ID, PLAN_SCOPE));
        private final String settled = text(ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7));

        static Stream<Arguments> malformed() {
            var running = text(writeAhead(BUILD_ID, PLAN_SCOPE));
            var settled = text(ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7));
            return Stream.of(
                    Arguments.of("an unknown member", replace(running, "\"job_id\"", "\"extra\":1,\"job_id\"")),
                    Arguments.of("a missing member", replace(running, "\"signal\":null,", "")),
                    Arguments.of("a member twice", replace(running, "\"signal\":null,",
                            "\"signal\":null,\"signal\":null,")),
                    Arguments.of("an undeclared status", replace(running, "\"status\":\"running\"",
                            "\"status\":\"waiting\"")),
                    Arguments.of("an undeclared confinement", replace(running, "\"confinement\":\"unavailable\"",
                            "\"confinement\":\"partial\"")),
                    Arguments.of("the old ABI-1 confinement level", replace(running, "\"confinement\":\"unavailable\"",
                            "\"confinement\":\"partial(abi=1)\"")),
                    Arguments.of("an undeclared seccomp value", replace(running, "\"seccomp\":null",
                            "\"seccomp\":\"partial\"")),
                    Arguments.of("an undeclared scope type", replace(running, "\"type\":\"plan\"",
                            "\"type\":\"session\"")),
                    Arguments.of("a kind other than the one the id names", replace(running, "\"kind\":\"build\"",
                            "\"kind\":\"ci\"")),
                    Arguments.of("a fate while running", replace(running, "\"fate\":null",
                            "\"fate\":\"succeeded\"")),
                    Arguments.of("an outcome row while running", replace(running, "\"outcome_row\":null",
                            "\"outcome_row\":7")),
                    Arguments.of("an outcome row outside 1 to 13", replace(settled, "\"outcome_row\":7",
                            "\"outcome_row\":14")),
                    Arguments.of("a refusal reason without the fate refused", replace(settled,
                            "\"refusal_reason\":null", "\"refusal_reason\":\"argument_rejected\"")),
                    Arguments.of("a worker block on a build job", replace(running, "\"worker\":null",
                            "\"worker\":{}")),
                    Arguments.of("a worker block that is no object", replace(running, "\"worker\":null",
                            "\"worker\":[]")),
                    Arguments.of("a child wall time while running", replace(running, "\"child_wall_ms\":null",
                            "\"child_wall_ms\":0")),
                    Arguments.of("a child wall time beyond the job's wall time", replace(settled,
                            "\"child_wall_ms\":" + CHILD_WALL_MS, "\"child_wall_ms\":60001")),
                    Arguments.of("a PID without the process start", replace(settled,
                            "\"process_started_at\":\"" + PROCESS_STARTED_AT + "\"",
                            "\"process_started_at\":null")),
                    Arguments.of("an instant in another spelling", replace(settled,
                            "\"created_at\":\"2026-10-17T10:00:00Z\"",
                            "\"created_at\":\"2026-10-17T10:00:00+00:00\"")),
                    Arguments.of("trailing content", settled + "{}"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource
        @DisplayName("a document outside the one shape of a job record is refused as unreadable")
        void malformed(String name, String document) {
            var refusal = refusalOf(document);

            assertAll("the refusal is unreadable for the file",
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(),
                            "a document outside the record shape is unreadable"),
                    () -> assertEquals(FILE, refusal.file(), "the refusal names the file of the document"));
        }

        @Test
        @DisplayName("another format version is refused as newer or outdated")
        void otherFormatVersion() {
            var newer = refusalOf(replace(running, "\"format_version\":1", "\"format_version\":2"));
            var outdated = refusalOf(replace(running, "\"format_version\":1", "\"format_version\":0"));

            assertAll("the format version decides the refusal",
                    () -> assertEquals(Outcome.FORMAT_NEWER, newer.outcome(),
                            "a newer format version is refused as newer"),
                    () -> assertEquals(Outcome.FORMAT_OUTDATED, outdated.outcome(),
                            "an older format version is refused as outdated"));
        }

        @Test
        @DisplayName("the unchanged documents of the fixtures are read, so each refusal is caused by its change")
        void controls() {
            assertAll("both unchanged control documents are read",
                    () -> assertDoesNotThrow(() -> JobRecordCodec.read(FILE, bytes(running)),
                            "the unchanged running document is read"),
                    () -> assertDoesNotThrow(() -> JobRecordCodec.read(FILE, bytes(settled)),
                            "the unchanged settled document is read"));
        }
    }

    @Nested
    @DisplayName("rules of the record")
    class Rules {

        private final JobRecord settled = ended(BUILD_ID, PLAN_SCOPE, Fate.SUCCEEDED, 7);

        @Test
        @DisplayName("a confined record requires Landlock ABI 3 or more")
        void confinedAbiFloor() {
            var partial = settled.toBuilder().confinement(Confinement.PARTIAL_ABI_2).landlockAbi(2).build();
            var partialWithAbiThree = settled.toBuilder().confinement(Confinement.PARTIAL_ABI_2).landlockAbi(3);
            var partialWithoutAbi = settled.toBuilder().confinement(Confinement.PARTIAL_ABI_2).landlockAbi(null);

            assertAll("confined implies ABI 3, ABI 2 is the partial level",
                    () -> assertThrows(IllegalArgumentException.class, () -> settled.withLandlockAbi(2),
                            "confined with ABI 2 is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> settled.withLandlockAbi(null),
                            "confined without an ABI is refused"),
                    () -> assertThrows(IllegalArgumentException.class, partialWithAbiThree::build,
                            "partial(abi=2) with ABI 3 is refused"),
                    () -> assertThrows(IllegalArgumentException.class, partialWithoutAbi::build,
                            "partial(abi=2) without an ABI is refused"),
                    () -> assertEquals(Confinement.PARTIAL_ABI_2, partial.confinement(),
                            "an ABI-2 ruleset is the partial level"));
        }

        @Test
        @DisplayName("a child wall time equal to the job's wall time is admitted, one millisecond more is not")
        void childWallBound() {
            var wall = ENDED_AT.toEpochMilli() - SPAWNED_AT.toEpochMilli();

            assertAll("the child wall time is bounded by the job's",
                    () -> assertEquals(wall, settled.withChildWallMs(wall).childWallMs(),
                            "the child wall time equal to the job's is admitted"),
                    () -> assertThrows(IllegalArgumentException.class, () -> settled.withChildWallMs(wall + 1),
                            "one millisecond more than the job's is refused"));
        }

        @Test
        @DisplayName("a child wall time is null for an in-process operation, a refused job and an unsettled job")
        void childWallNullRules() {
            var inProcess = JobRecord.builder().jobId(new JobId("c-0000000000000001"))
                    .execution(Execution.IN_PROCESS).scope(PLAN_SCOPE).budgetKey("ci:status").budgetSeconds(30)
                    .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                    .status(Status.ENDED).fate(Fate.SUCCEEDED).outcomeRow(11).confinement(Confinement.NOT_APPLICABLE)
                    .createdAt(CREATED_AT).endedAt(ENDED_AT).clampedValues(List.of());

            var inProcessWithWall = inProcess.childWallMs(0L);
            var refusedJob = refused(BUILD_ID, PLAN_SCOPE);
            var runningJob = postSpawn(BUILD_ID, PLAN_SCOPE);

            assertAll("the child wall time is null where it does not apply",
                    () -> assertThrows(IllegalArgumentException.class, inProcessWithWall::build,
                            "an in-process operation has no child wall time"),
                    () -> assertThrows(IllegalArgumentException.class, () -> refusedJob.withChildWallMs(0L),
                            "a refused job has no child wall time"),
                    () -> assertThrows(IllegalArgumentException.class, () -> runningJob.withChildWallMs(0L),
                            "an unsettled job has no child wall time"),
                    () -> assertThrows(IllegalArgumentException.class, () -> settled.withSpawnedAt(null),
                            "a settled job keeps its spawn instant"));
        }

        @Test
        @DisplayName("a worker record without egress is refused")
        void workerWithoutEgressRefused() {
            var document = text(workerAhead(new JobId("l-00000000000000ff"),
                    new Scope(Scope.Type.PROJECT, null), "{}"));
            var without = replace(document, "\"egress\":\"unenforced\",", "");

            var refusal = refusalOf(without);

            assertTrue(refusal.getMessage().contains("egress"), refusal.getMessage());
        }

        @Test
        @DisplayName("a non-worker or build record that carries egress is refused")
        void nonWorkerWithEgressRefused() {
            var speech = ended(new JobId("s-00000000000000ff"), new Scope(Scope.Type.MACHINE, null),
                    Fate.SUCCEEDED, 7).withBudgetKey("speech:transcribe").withBudgetSeconds(60);
            var document = text(speech);
            var with = replace(document, "\"egress\":null", "\"egress\":\"unenforced\"");

            var refusal = refusalOf(with);

            assertTrue(refusal.getMessage().contains("egress"), refusal.getMessage());
        }

        @Test
        @DisplayName("a worker refuses the open egress value")
        void workerRefusesOpenEgress() {
            var worker = workerAhead(new JobId("l-00000000000000ff"),
                    new Scope(Scope.Type.PROJECT, null), "{}");
            assertThrows(IllegalArgumentException.class, () -> worker.withEgress(Egress.OPEN),
                    "a worker cannot record open egress");
        }

        @Test
        @DisplayName("a worker record without git_metadata is refused")
        void workerWithoutGitMetadataRefused() {
            var document = text(workerAhead(new JobId("l-00000000000000ff"),
                    new Scope(Scope.Type.PROJECT, null), "{}"));
            var without = replace(document, "\"git_metadata\":\"unenforced\",", "");

            var refusal = refusalOf(without);

            assertTrue(refusal.getMessage().contains("git_metadata"), refusal.getMessage());
        }

        @Test
        @DisplayName("a non-worker record that carries git_metadata is refused")
        void nonWorkerWithGitMetadataRefused() {
            var document = text(queued(BUILD_ID, PLAN_SCOPE));
            var with = replace(document, "\"git_metadata\":null", "\"git_metadata\":\"unenforced\"");

            var refusal = refusalOf(with);

            assertTrue(refusal.getMessage().contains("git_metadata"), refusal.getMessage());
        }

        @Test
        @DisplayName("a worker carries its block and a probe belongs to the machine or an entry")
        void kindRules() {
            var worker = new JobId("l-0000000000000001");
            var probe = new JobId("v-0000000000000001");
            var projectScope = new Scope(Scope.Type.PROJECT, null);
            var machineScope = new Scope(Scope.Type.MACHINE, null);
            var contradiction = new SelfReportContradiction("passed", null, "failed");
            var workerWithEgress = workerAhead(worker, projectScope, "{}");
            var hosts = List.of("repo.example.com:443");
            var shortHosts = List.of("ab");
            var buildWithHosts = queued(BUILD_ID, PLAN_SCOPE);
            var speechRecord = ended(new JobId("s-0000000000000001"), machineScope, Fate.SUCCEEDED, 7)
                    .withBudgetKey("speech:transcribe").withBudgetSeconds(60);

            assertAll("the kind decides the worker block and the scope",
                    () -> assertThrows(IllegalArgumentException.class, () -> writeAhead(worker, projectScope),
                            "a worker is no plain write-ahead job"),
                    () -> assertThrows(IllegalArgumentException.class, () -> workerAhead(worker, PLAN_SCOPE, "{}"),
                            "a worker does not belong to a plan scope"),
                    () -> assertDoesNotThrow(() -> workerAhead(worker, projectScope, "{}"),
                            "a worker belongs to a project scope"),
                    () -> assertThrows(IllegalArgumentException.class, () -> workerWithEgress.withEgress(null),
                            "a worker records whether its egress is enforced"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> speechRecord.withEgress(Egress.UNENFORCED),
                            "only a worker or build job records egress"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> speechRecord.withEgressHosts(hosts), "only a build job names admitted egress hosts"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> buildWithHosts.withEgress(null),
                            "a build job records one of the three egress values"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> buildWithHosts.withEgressHosts(shortHosts),
                            "a build egress host lies in the schema bounds"),
                    () -> assertThrows(IllegalArgumentException.class, () -> writeAhead(probe, PLAN_SCOPE),
                            "a probe is no plain write-ahead job"),
                    () -> assertDoesNotThrow(() -> writeAhead(probe, machineScope),
                            "a probe belongs to the machine scope"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> settled.withSelfReportContradiction(contradiction),
                            "a build job carries no self-report contradiction"));
        }

        @Test
        @DisplayName("a speech job runs in the machine scope and holds no audio or text")
        void speechRecord() {
            var speech = new JobId("s-0000000000000001");
            var machine = new Scope(Scope.Type.MACHINE, null);
            var jobRecord = ended(speech, machine, Fate.SUCCEEDED, 7).withBudgetKey("speech:transcribe")
                    .withBudgetSeconds(60);
            var written = text(jobRecord);

            assertAll("a speech record runs in the machine scope and keeps no audio or text",
                    () -> assertDoesNotThrow(() -> JobRecordCodec.read(FILE, bytes(written)),
                            "a speech record round-trips"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ended(speech, PLAN_SCOPE, Fate.SUCCEEDED, 7),
                            "a speech job outside the machine is refused"),
                    () -> assertFalse(written.contains("\"audio\"") || written.contains("\"text\""),
                            "the record carries no audio or text member"));
        }

        @Test
        @DisplayName("a queued or refused job was never spawned, and the status refused goes with the fate refused")
        void settlementRules() {
            var queuedJob = queued(BUILD_ID, PLAN_SCOPE);
            var refusedJob = refused(BUILD_ID, PLAN_SCOPE);

            assertAll("the settlement rules hold for a job",
                    () -> assertThrows(IllegalArgumentException.class, () -> queuedJob.withSpawnedAt(SPAWNED_AT),
                            "a queued job was never spawned"),
                    () -> assertThrows(IllegalArgumentException.class, () -> refusedJob.withStatus(Status.ENDED),
                            "a refused job is never settled as ended"),
                    () -> assertThrows(IllegalArgumentException.class, () -> settled.withFate(Fate.REFUSED),
                            "an ended job is never refused"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "{\"a\":1},\"fate\":\"succeeded\",\"x\":{}",
                "{\"a\":1}{\"b\":2}",
                "{\"a\":1} trailing",
                "{\"a\":1}}",
                "{\"a\":",
                "[1]",
                "\"text\"",
                "",
                "   "})
        @DisplayName("a worker block or gate facts that is not exactly one JSON object cannot be built")
        void rawObjectMembersAreOneObject(String raw) {
            var worker = new JobId("l-0000000000000001");
            var projectScope = new Scope(Scope.Type.PROJECT, null);

            var workerRefusal = assertThrows(IllegalArgumentException.class,
                    () -> workerAhead(worker, projectScope, raw), "a worker block must be one JSON object");
            var gateFactsRefusal = assertThrows(IllegalArgumentException.class, () -> settled.withGateFacts(raw),
                    "the gate facts must be one JSON object");

            assertAll("both raw members are refused with their name",
                    () -> assertTrue(workerRefusal.getMessage().contains("'worker'"), workerRefusal.getMessage()),
                    () -> assertTrue(gateFactsRefusal.getMessage().contains("'gate_facts'"),
                            gateFactsRefusal.getMessage()));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"{}", "{ \"a\" : [1, {\"b\": null}, \"}\"] }", " {\"a\":\"x,y\"} "})
        @DisplayName("a worker block or gate facts that is one JSON object is admitted, whatever it holds")
        void rawObjectMembersAdmitOneObject(String raw) {
            var worker = new JobId("l-0000000000000001");
            var projectScope = new Scope(Scope.Type.PROJECT, null);

            assertAll("each admitted raw member is stored unchanged",
                    () -> assertEquals(raw, workerAhead(worker, projectScope, raw).worker(),
                            "the admitted worker block keeps the raw text"),
                    () -> assertEquals(raw, settled.withGateFacts(raw).gateFacts(),
                            "the admitted gate facts keep the raw text"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "\"a\",1",
                "1 2",
                "\"a\" \"b\"",
                "\"a\"x",
                "\"unterminated",
                "{}",
                "[1]",
                "true",
                "null",
                "01",
                "1.",
                "",
                "   "})
        @DisplayName("a configured value that is not exactly one JSON number or string cannot be built")
        void configuredIsOneNumberOrString(String raw) {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new ClampedValue("build.timeout", raw, BigDecimal.ONE, ClampedValue.Source.INVALID),
                    "a configured value must be one JSON number or string");

            assertTrue(refusal.getMessage().contains("'clamped_values.configured'"), refusal.getMessage());
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"5", "-1.5e3", "0", "\"soon\"", "\"a \\\" b\"", "\"\""})
        @DisplayName("a configured value that is one JSON number or string is admitted")
        void configuredAdmitsOneNumberOrString(String raw) {
            var value = new ClampedValue("build.timeout", raw, BigDecimal.ONE, ClampedValue.Source.MACHINE_CONFIG);

            assertEquals(raw, value.configured(), "the admitted configured value keeps the raw text");
        }

        @Test
        @DisplayName("git_metadata is non-null exactly for a worker")
        void gitMetadataKindRule() {
            var worker = new JobId("l-0000000000000001");
            var projectScope = new Scope(Scope.Type.PROJECT, null);
            var workerWithoutMetadata = base(worker, projectScope).status(Status.RUNNING).worker("{}")
                    .egress(Egress.UNENFORCED);
            var buildWithMetadata = queued(BUILD_ID, PLAN_SCOPE).toBuilder()
                    .gitMetadata(GitMetadata.UNENFORCED);
            var workerWithMetadata = base(worker, projectScope).status(Status.RUNNING).worker("{}")
                    .egress(Egress.UNENFORCED).gitMetadata(GitMetadata.ENFORCED);
            var buildWithoutMetadata = base(BUILD_ID, PLAN_SCOPE);

            assertAll("the kind decides whether git_metadata is recorded",
                    () -> assertThrows(IllegalArgumentException.class, workerWithoutMetadata::build,
                            "a worker without git_metadata cannot be built"),
                    () -> assertThrows(IllegalArgumentException.class, buildWithMetadata::build,
                            "a build job with git_metadata cannot be built"),
                    () -> assertDoesNotThrow(buildWithoutMetadata::build,
                            "a build job without git_metadata is admitted"),
                    () -> assertDoesNotThrow(workerWithMetadata::build,
                            "a worker with git_metadata is admitted"));
        }

        @Test
        @DisplayName("a scope carries an id exactly for a plan, an epic and an entry")
        void scopeIds() {
            assertAll("a scope carries its id exactly by kind",
                    () -> assertThrows(IllegalArgumentException.class, () -> new Scope(Scope.Type.PLAN, null),
                            "a plan scope carries an id"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Scope(Scope.Type.MACHINE, "m-1"),
                            "a machine scope carries no id"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Scope(Scope.Type.EPIC, "../x"),
                            "an epic id must be no path"),
                    () -> assertEquals("ent-00000011", new Scope(Scope.Type.ENTRY, "ent-00000011").id(),
                            "an entry scope keeps its entry id"));
        }
    }
}
