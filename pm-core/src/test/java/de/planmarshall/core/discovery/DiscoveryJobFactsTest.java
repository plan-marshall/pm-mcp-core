/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.DiscoveryJobOutput;
import de.planmarshall.core.domain.DiscoveryJobOutput.ExternalDependency;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.DerivedFactKey;
import de.planmarshall.core.store.DerivedFactKind;
import de.planmarshall.core.store.DerivedFactKinds;
import de.planmarshall.core.store.DerivedFactReading;
import de.planmarshall.core.store.DerivedFactStore;
import de.planmarshall.core.store.DerivedFacts;
import de.planmarshall.core.store.DerivedFactsCodec;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The write of a discovery job's result into the {@code module_discovery} derived fact (Domain Extensions §
 * Server-Owned Module Discovery): the value reads back from {@code derived-facts.json} and validates against the fact
 * schema, a job that could not run is recorded with its outcome and no dependency, a second write of the same key is
 * the store's no-op, and a module the crawl no longer finds drops its job facts. The fact schema fixes the entry shape,
 * so the member names are the contract; the digests are generated.
 */
@EnableGeneratorController
@DisplayName("Discovery job facts")
class DiscoveryJobFactsTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final Instant NOW = Instant.parse("2026-12-13T12:00:00Z");
    private static final DerivedFactKey KEY = new DerivedFactKey(DerivedFactKind.MODULE_DISCOVERY, null);
    private static final String TEMPLATE = DiscoveryTemplates.TEMPLATE;
    private static final String RECORDING_KEY = "maven.modules";
    private static final String JOB_ID = "b-0123456789abcdef";
    private static final String FACT_SCHEMA = "de/planmarshall/core/store/fact-module-discovery.schema.json";
    private static final ProjectEnrolment.BuildSystem MAVEN = ProjectEnrolment.BuildSystem.MAVEN;

    @TempDir
    Path base;

    private Path file;

    private static String digest() {
        var digits = Generators.integers(0, 15);
        var builder = new StringBuilder(64);
        for (var index = 0; index < 64; index++) {
            builder.append(Character.forDigit(digits.next(), 16));
        }
        return builder.toString();
    }

    /** @return an arbitrary module id: the module identity is no contract value */
    private static String moduleId() {
        return Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
    }

    /** @return an arbitrary Maven coordinate: its {@code groupId:artifactId} shape is the contract */
    private static String coordinate() {
        return moduleId() + ":" + moduleId();
    }

    private static DerivedFactStore store(Path base) {
        LockTransaction transaction = mock(LockTransaction.class);
        transaction.acquire(anyObject());
        expectLastCall().anyTimes();
        expect(transaction.holds(anyObject())).andReturn(true).anyTimes();
        transaction.close();
        expectLastCall().anyTimes();
        LockManager manager = mock(LockManager.class);
        expect(manager.openTransaction()).andReturn(transaction).anyTimes();
        replay(manager, transaction);
        var kinds = new DerivedFactKinds();
        kinds.register(DerivedFactKind.MODULE_DISCOVERY, ModuleDiscoveryFact.kindSpec());
        return new DerivedFactStore(new AtomicStoreFile(base.resolve("derived-facts.json"),
                LockKey.derivedFacts(base, PROJECT)), manager, kinds);
    }

    private static DiscoveredModuleFacts module(String moduleId, String mavenCoordinate) {
        return DiscoveredModuleFacts.builder()
                .moduleId(moduleId)
                .path(moduleId)
                .buildSystems(Set.of("maven"))
                .declaredDependencies(List.of())
                .testDirectoryPresent(false)
                .files(Set.of())
                .coordinates(Map.of("maven", mavenCoordinate))
                .componentRefs(List.of())
                .descriptorHash(digest())
                .build();
    }

    private static ModuleDiscoverySnapshot snapshot(String treeHash, DiscoveredModuleFacts... modules) {
        return new ModuleDiscoverySnapshot(treeHash, List.of(modules), List.of());
    }

    private static DiscoveredModuleFacts gradleModule(String moduleId, String path, String coordinate) {
        return DiscoveredModuleFacts.builder()
                .moduleId(moduleId)
                .path(path)
                .buildSystems(Set.of("gradle"))
                .declaredDependencies(List.of())
                .testDirectoryPresent(false)
                .files(Set.of())
                .coordinates(Map.of("gradle", coordinate))
                .componentRefs(List.of())
                .descriptorHash(digest())
                .build();
    }

    private static DiscoveryJobKey key() {
        return new DiscoveryJobKey(digest(), digest(), digest(), digest());
    }

    private static DiscoveryJobOutput output(String... moduleDependencies) {
        return DiscoveryJobOutput.builder()
                .outcome(DiscoveryJobOutput.Outcome.RAN)
                .reported(true)
                .activeProfiles(List.of("plan-marshall"))
                .optionalProfiles(List.of("coverage"))
                .plugins(List.of("dependency"))
                .sourceSets(List.of("main", "test"))
                .moduleDependencies(List.of(moduleDependencies))
                .externalDependencies(List.of(new ExternalDependency("org.slf4j:slf4j-api:2.0.18", "compile")))
                .diagnostics(List.of())
                .build();
    }

    private static DiscoveryJobFacts.JobOutcome ran(String template, Map<String, DiscoveryJobOutput> modules) {
        return DiscoveryJobFacts.JobOutcome.builder()
                .buildSystem(MAVEN)
                .template(template)
                .jobId(JOB_ID)
                .key(key())
                .outcome(DiscoveryJobOutput.Outcome.RAN)
                .modules(modules)
                .build();
    }

    private static DiscoveryJobFacts.JobOutcome outcome(DiscoveryJobOutput.Outcome outcome, DiscoveryJobKey key) {
        return DiscoveryJobFacts.JobOutcome.builder()
                .buildSystem(MAVEN)
                .template(TEMPLATE)
                .jobId(JOB_ID)
                .key(key)
                .outcome(outcome)
                .diagnostic(outcome == DiscoveryJobOutput.Outcome.RAN ? null : "the job did not complete")
                .modules(outcome == DiscoveryJobOutput.Outcome.RAN ? Map.of("app", output()) : Map.of())
                .build();
    }

    private static JsonObject module(JsonValue value, String moduleId) {
        var modules = ((JsonValue.JsonList) ((JsonObject) value).get("modules").orElseThrow()).elements();
        return modules.stream()
                .map(JsonObject.class::cast)
                .filter(entry -> moduleId.equals(text(entry, "module_id")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("The value holds no module " + moduleId));
    }

    private static JsonObject jobFacts(JsonValue value, String moduleId) {
        return (JsonObject) module(value, moduleId).get("job_facts").orElseThrow();
    }

    private static JsonObject jobFact(JsonValue value, String moduleId, String template) {
        return (JsonObject) jobFacts(value, moduleId).get(template).orElseThrow();
    }

    private static JsonObject jobValue(JsonValue value, String moduleId, String template) {
        return (JsonObject) jobFact(value, moduleId, template).get("value").orElseThrow();
    }

    private static String text(JsonObject object, String name) {
        return ((JsonValue.JsonString) object.get(name).orElseThrow()).value();
    }

    private static List<String> strings(JsonObject object, String name) {
        return ((JsonValue.JsonList) object.get(name).orElseThrow()).elements().stream()
                .map(JsonValue.JsonString.class::cast)
                .map(JsonValue.JsonString::value)
                .toList();
    }

    private static DerivedFacts readBack(Path file) throws Exception {
        return DerivedFactsCodec.read(file, Files.readAllBytes(file));
    }

    /** @return the recorded output of a discovery job, as its build tool printed it */
    private static String fixture(String path) {
        try (var stream = DiscoveryJobFactsTest.class.getResourceAsStream(path)) {
            return new String(Objects.requireNonNull(stream, path).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void createFile() {
        file = base.resolve("derived-facts.json");
    }

    @Nested
    @DisplayName("the write path")
    class WritePath {

        @Test
        @DisplayName("writes a ran result that reads back and validates against the schema")
        void writesARanResultThatValidates() throws Exception {
            var snap = snapshot(digest(), module("app", "de.example:app"), module("child", "de.example:child"));
            var modules = new LinkedHashMap<String, DiscoveryJobOutput>();
            modules.put("app", output("de.example:child"));
            modules.put("child", output());
            var derivedFacts = store(base);

            var reading = DiscoveryJobFacts.write(derivedFacts, snap, ran(TEMPLATE, modules), NOW);

            var stored = readBack(file).fact(KEY).orElseThrow();
            assertAll(
                    () -> assertInstanceOf(DerivedFactReading.Value.class, reading, "The job result is written"),
                    () -> assertEquals(List.of(), ModuleDiscoveryFact.kinds()
                                    .validate(DerivedFactKind.MODULE_DISCOVERY, stored.value()),
                            "The stored value satisfies the fact schema"),
                    () -> assertEquals(JOB_ID, text(jobFact(stored.value(), "app", RECORDING_KEY), "job_id"),
                            "The job facts carry the job id"),
                    () -> assertEquals("ran", text(jobValue(stored.value(), "app", RECORDING_KEY), "outcome"),
                            "The job facts carry the outcome"),
                    () -> assertEquals(List.of("de.example:child"),
                            strings(jobValue(stored.value(), "app", RECORDING_KEY), "module_dependencies"),
                            "The job facts carry the inter-module dependency"),
                    () -> assertEquals(List.of("plan-marshall"),
                            strings(jobValue(stored.value(), "app", RECORDING_KEY), "active_profiles"),
                            "The job facts carry the profiles"),
                    () -> assertTrue(jobValue(stored.value(), "app", RECORDING_KEY).get("reported")
                                    .map(value -> value instanceof JsonValue.JsonBoolean flag && flag.value())
                                    .orElse(false),
                            "The reported module is marked as reported"));
        }

        @Test
        @DisplayName("records why the output did not report a module, and reads the reason back")
        void recordsTheReasonOfAnUnreportedModule() throws Exception {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var reason = "the output states no dependency tree of " + coordinate();
            var unread = DiscoveryJobOutput.builder().outcome(DiscoveryJobOutput.Outcome.RAN).reported(false)
                    .diagnostics(List.of(reason)).build();

            DiscoveryJobFacts.write(store(base), snap, ran(TEMPLATE, Map.of("de.example:app", unread)), NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            var facts = jobValue(value, "app", RECORDING_KEY);
            assertAll("the stored form of an unreported module",
                    () -> assertEquals(List.of(), ModuleDiscoveryFact.kinds()
                                    .validate(DerivedFactKind.MODULE_DISCOVERY, value),
                            "The stored value satisfies the fact schema"),
                    () -> assertEquals(new JsonValue.JsonBoolean(false), facts.get("reported").orElseThrow(),
                            "The module is marked as not reported"),
                    () -> assertEquals(List.of(reason), strings(facts, "diagnostics"), "The reason is read back"),
                    () -> assertFalse(facts.get("module_dependencies").isPresent(),
                            "An unreported module states no dependency"));
        }

        @Test
        @DisplayName("records a timeout with its outcome and no dependency")
        void recordsATimeoutWithoutDependency() throws Exception {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var timedOut = DiscoveryJobFacts.JobOutcome.builder()
                    .buildSystem(MAVEN)
                    .template(TEMPLATE)
                    .jobId(JOB_ID)
                    .key(key())
                    .outcome(DiscoveryJobOutput.Outcome.TIMEOUT)
                    .diagnostic("the job was stopped at its timeout")
                    .build();

            DiscoveryJobFacts.write(store(base), snap, timedOut, NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            var facts = jobValue(value, "app", RECORDING_KEY);
            assertAll(
                    () -> assertEquals("timeout", text(facts, "outcome"), "The outcome is the timeout"),
                    () -> assertFalse(facts.get("module_dependencies").isPresent(),
                            "A timed out job states no module dependency"),
                    () -> assertFalse(facts.get("external_dependencies").isPresent(),
                            "A timed out job states no external dependency"),
                    () -> assertEquals("the job was stopped at its timeout", text(facts, "diagnostic"),
                            "The reason is recorded with the outcome"));
        }

        @Test
        @DisplayName("records a job that never started under the reserved job id")
        void recordsANeverStartedJobUnderTheReservedId() throws Exception {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var neverStarted = DiscoveryJobFacts.JobOutcome.builder()
                    .buildSystem(MAVEN)
                    .template(TEMPLATE)
                    .key(key())
                    .outcome(DiscoveryJobOutput.Outcome.FAILED_TO_START)
                    .diagnostic("the project enrolled no wrapper")
                    .build();

            DiscoveryJobFacts.write(store(base), snap, neverStarted, NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll(
                    () -> assertEquals(DiscoveryJobFacts.RESERVED_JOB_ID,
                            text(jobFact(value, "app", RECORDING_KEY), "job_id"),
                            "A job that never started has no id of its own"),
                    () -> assertEquals("failed_to_start", text(jobValue(value, "app", RECORDING_KEY), "outcome"),
                            "The outcome names the missing wrapper"));
        }

        @Test
        @DisplayName("records a successful attempt after a recorded timeout")
        void recordsASuccessAfterATimeout() {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var jobKey = key();
            var derivedFacts = store(base);
            DiscoveryJobFacts.write(derivedFacts, snap, outcome(DiscoveryJobOutput.Outcome.TIMEOUT, jobKey), NOW);

            DiscoveryJobFacts.write(derivedFacts, snap, outcome(DiscoveryJobOutput.Outcome.RAN, jobKey), NOW);

            assertEquals("ran", text(jobValue(derivedFacts.fact(KEY).orElseThrow().value(), "app", RECORDING_KEY),
                    "outcome"),
                    "A later attempt with the same key replaces the timeout");
        }

        @Test
        @DisplayName("is a no-op for a second write of the same key and outcome")
        void isANoOpForTheSameKey() {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var job = ran(TEMPLATE, Map.of("app", output()));
            var derivedFacts = store(base);
            DiscoveryJobFacts.write(derivedFacts, snap, job, NOW);
            var firstDerivedAt = derivedFacts.fact(KEY).orElseThrow().derivedAt();

            var reading = DiscoveryJobFacts.write(derivedFacts, snap, job, NOW.plusSeconds(60));

            assertAll(
                    () -> assertInstanceOf(DerivedFactReading.Value.class, reading, "The stored entry is returned"),
                    () -> assertEquals(firstDerivedAt, derivedFacts.fact(KEY).orElseThrow().derivedAt(),
                            "The same key does not derive the value again"));
        }
    }

    @Nested
    @DisplayName("the merge across the crawl")
    class Merge {

        @Test
        @DisplayName("keeps the job facts of another template")
        void keepsTheJobFactsOfAnotherTemplate() throws Exception {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var derivedFacts = store(base);
            DiscoveryJobFacts.write(derivedFacts, snap, ran(TEMPLATE, Map.of("app", output())), NOW);

            DiscoveryJobFacts.write(derivedFacts, snap, ran("other", Map.of("app", output())), NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll(
                    () -> assertTrue(jobFacts(value, "app").get(RECORDING_KEY).isPresent(),
                            "The first template's facts stay"),
                    () -> assertTrue(jobFacts(value, "app").get("maven.other").isPresent(),
                            "The second template's facts are added"));
        }

        @Test
        @DisplayName("drops the job facts of a module the crawl no longer finds")
        void dropsTheJobFactsOfAVanishedModule() throws Exception {
            var before = snapshot(digest(), module("app", "de.example:app"), module("gone", "de.example:gone"));
            var derivedFacts = store(base);
            DiscoveryJobFacts.write(derivedFacts, before, ran(TEMPLATE, Map.of()), NOW);

            var after = snapshot(digest(), module("app", "de.example:app"));
            DiscoveryJobFacts.write(derivedFacts, after, ran(TEMPLATE, Map.of()), NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            var modules = ((JsonValue.JsonList) ((JsonObject) value).get("modules").orElseThrow()).elements();
            assertAll(
                    () -> assertEquals(1, modules.size(), "The crawl states one module after the drop"),
                    () -> assertEquals("app", text((JsonObject) modules.getFirst(), "module_id"),
                            "The remaining module is the crawled one"),
                    () -> assertTrue(jobFacts(value, "app").get(RECORDING_KEY).isPresent(),
                            "The remaining module keeps its job facts"));
        }

        @Test
        @DisplayName("keeps the job facts when the crawl writes the fact again")
        void keepsTheJobFactsOnACrawlWrite() throws Exception {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var derivedFacts = store(base);
            DiscoveryJobFacts.write(derivedFacts, snap, ran(TEMPLATE, Map.of("app", output())), NOW);

            ModuleDiscoveryFact.write(derivedFacts, snapshot(digest(), module("app", "de.example:app")), NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll(
                    () -> assertTrue(jobFacts(value, "app").get(RECORDING_KEY).isPresent(),
                            "The crawl's write carries the job's facts"),
                    () -> assertEquals(List.of("main", "test"),
                            strings(jobValue(value, "app", RECORDING_KEY), "source_sets"),
                            "The carried job facts keep their value"));
        }

        @Test
        @DisplayName("derives again when the job's key changes")
        void derivesAgainWhenTheKeyChanges() {
            var snap = snapshot(digest(), module("app", "de.example:app"));
            var derivedFacts = store(base);
            DiscoveryJobFacts.write(derivedFacts, snap, ran(TEMPLATE, Map.of("app", output())), NOW);
            var firstKey = text(jobValue(derivedFacts.fact(KEY).orElseThrow().value(), "app", RECORDING_KEY), "cache_key");

            DiscoveryJobFacts.write(derivedFacts, snap, ran(TEMPLATE, Map.of("app", output())), NOW.plusSeconds(60));

            var secondKey = text(jobValue(derivedFacts.fact(KEY).orElseThrow().value(), "app", RECORDING_KEY), "cache_key");
            assertAll(
                    () -> assertNotEquals(firstKey, secondKey, "A new job key replaces the recorded value"),
                    () -> assertEquals(DiscoveryJobOutput.Outcome.RAN,
                            DiscoveryJobOutput.Outcome.fromWireName(
                                    text(jobValue(derivedFacts.fact(KEY).orElseThrow().value(), "app", RECORDING_KEY),
                                            "outcome")).orElseThrow(),
                            "The value keeps its outcome"));
        }

        @Test
        @DisplayName("marks a module the job's output does not report as unreported")
        void marksAnUnreportedModule() throws Exception {
            var snap = snapshot(digest(), module("app", "de.example:app"));

            DiscoveryJobFacts.write(store(base), snap, ran(TEMPLATE, Map.of()), NOW);

            var facts = jobValue(readBack(file).fact(KEY).orElseThrow().value(), "app", RECORDING_KEY);
            assertAll(
                    () -> assertEquals("ran", text(facts, "outcome"), "The module carries the job's outcome"),
                    () -> assertFalse(facts.get("reported")
                                    .map(value -> value instanceof JsonValue.JsonBoolean flag && flag.value())
                                    .orElse(true),
                            "A module the output does not name is unreported"),
                    () -> assertFalse(facts.get("module_dependencies").isPresent(),
                            "An unreported module states no edge at all"),
                    () -> assertTrue(facts.get("cache_key").isPresent(), "The module carries the cache key"));
        }

        @Test
        @DisplayName("resolves a Gradle project path and records under the Gradle key")
        void resolvesAGradleProjectPath() throws Exception {
            var gradle = DiscoveredModuleFacts.builder()
                    .moduleId("app")
                    .path("app")
                    .buildSystems(Set.of("gradle"))
                    .declaredDependencies(List.of())
                    .testDirectoryPresent(false)
                    .files(Set.of())
                    .coordinates(Map.of("gradle", "app"))
                    .componentRefs(List.of())
                    .descriptorHash(digest())
                    .build();
            var snap = snapshot(digest(), gradle);
            var job = DiscoveryJobFacts.JobOutcome.builder()
                    .buildSystem(ProjectEnrolment.BuildSystem.GRADLE)
                    .template(TEMPLATE)
                    .jobId(JOB_ID)
                    .key(key())
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .modules(Map.of(":app", output(":lib")))
                    .build();

            DiscoveryJobFacts.write(store(base), snap, job, NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll(
                    () -> assertEquals(List.of(":lib"),
                            strings(jobValue(value, "app", "gradle.modules"), "module_dependencies"),
                            "The Gradle project path keys the module output"),
                    () -> assertFalse(jobFacts(value, "app").get(RECORDING_KEY).isPresent(),
                            "A Gradle job writes no Maven entry"));
        }

        @Test
        @DisplayName("matches the Maven parser's output by groupId:artifactId, never by the artifact id alone")
        void matchesMavenOutputByItsCoordinate() throws Exception {
            // the coordinates are those of the recorded reactor output, which is the parser's contract
            var matched = moduleId();
            var snap = snapshot(digest(), module(matched, "de.planmarshall:pm-workflow"),
                    module("pm-core", "org.example:pm-core"));
            var outputs = MavenDiscoveryOutputParser.parse(fixture("/discovery-jobs/maven-reactor-output.txt"));

            DiscoveryJobFacts.write(store(base), snap, ran(TEMPLATE, outputs), NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            var weaker = jobValue(value, "pm-core", RECORDING_KEY);
            assertAll("the match of a module to the parser's key",
                    () -> assertTrue(outputs.containsKey("de.planmarshall:pm-core"),
                            "The parser keys by groupId:artifactId"),
                    () -> assertEquals(List.of("de.planmarshall:pm-core"),
                            strings(jobValue(value, matched, RECORDING_KEY), "module_dependencies"),
                            "The coordinate finds the module's output"),
                    () -> assertEquals(new JsonValue.JsonBoolean(false), weaker.get("reported").orElseThrow(),
                            "The same artifact id of another group is unreported"),
                    () -> assertFalse(weaker.get("module_dependencies").isPresent(),
                            "The module of another group states no edge"));
        }

        @Test
        @DisplayName("matches the Gradle parser's output by the project path, never by the last segment alone")
        void matchesGradleOutputByItsProjectPath() throws Exception {
            // the project paths are those of the recorded build output, which is the parser's contract
            var matched = moduleId();
            var snap = snapshot(digest(), gradleModule(matched, "app", "app"),
                    gradleModule("lib", "nested/lib", "nested/lib"));
            var outputs = GradleDiscoveryOutputParser.parse(fixture("/discovery-jobs/gradle-build-output.txt"));
            var job = DiscoveryJobFacts.JobOutcome.builder()
                    .buildSystem(ProjectEnrolment.BuildSystem.GRADLE)
                    .template(TEMPLATE)
                    .jobId(JOB_ID)
                    .key(key())
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .modules(outputs)
                    .build();

            DiscoveryJobFacts.write(store(base), snap, job, NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            var weaker = jobValue(value, "lib", "gradle.modules");
            assertAll("the match of a module to the parser's key",
                    () -> assertTrue(outputs.containsKey(":lib"), "The parser keys by the project path"),
                    () -> assertEquals(List.of(":lib"),
                            strings(jobValue(value, matched, "gradle.modules"), "module_dependencies"),
                            "The project path finds the module's output"),
                    () -> assertEquals(new JsonValue.JsonBoolean(false), weaker.get("reported").orElseThrow(),
                            "The same name below another path is unreported"),
                    () -> assertFalse(weaker.get("module_dependencies").isPresent(),
                            "The module below another path states no edge"));
        }

        @Test
        @DisplayName("carries a stored job entry of the wrong shape as it stands and loses no module's facts")
        void carriesAMalformedStoredEntry() throws Exception {
            // the job id as a number is against the schema's pattern; the member names are the wire format
            var first = moduleId();
            var second = first + moduleId();
            var snap = snapshot(digest(), module(first, coordinate()), module(second, coordinate()));
            DiscoveryJobFacts.write(store(base), snap, ran("other", Map.of(first, output(), second, output())), NOW);
            var stored = Files.readString(file);
            var malformed = stored.replaceFirst("\"job_id\"\\s*:\\s*\"" + JOB_ID + "\"", "\"job_id\": 7");
            Files.writeString(file, malformed);

            DiscoveryJobFacts.write(store(base), snap, ran(TEMPLATE, Map.of(first, output(), second, output())),
                    NOW.plusSeconds(5));

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll("the write over a stored value with a malformed job entry",
                    () -> assertNotEquals(stored, malformed, "The fixture breaks the first module's entry"),
                    () -> assertEquals(Optional.of(new JsonValue.JsonNumber(BigDecimal.valueOf(7), true)),
                            jobFacts(value, first).get("maven.other").map(JsonObject.class::cast)
                                    .flatMap(entry -> entry.get("job_id")),
                            "The malformed entry is carried as it stands"),
                    () -> assertEquals(JOB_ID, text(jobFact(value, first, RECORDING_KEY), "job_id"),
                            "The module of the malformed entry gets the new facts"),
                    () -> assertEquals(JOB_ID, text(jobFact(value, second, "maven.other"), "job_id"),
                            "The other module keeps the other template's facts"),
                    () -> assertEquals(JOB_ID, text(jobFact(value, second, RECORDING_KEY), "job_id"),
                            "The other module gets the new facts"));
        }

        @Test
        @DisplayName("leaves the module of another build system untouched")
        void leavesAnotherBuildSystemUntouched() throws Exception {
            var snap = snapshot(digest(), module("maven-module", "de.example:app"),
                    DiscoveredModuleFacts.builder()
                            .moduleId("node-module")
                            .path("ui")
                            .buildSystems(Set.of("npm"))
                            .declaredDependencies(List.of())
                            .testDirectoryPresent(false)
                            .files(Set.of())
                            .coordinates(Map.of("npm", "app"))
                            .componentRefs(List.of())
                            .descriptorHash(digest())
                            .build());

            DiscoveryJobFacts.write(store(base), snap, ran(TEMPLATE, Map.of("app", output())), NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll(
                    () -> assertTrue(jobFacts(value, "maven-module").get(RECORDING_KEY).isPresent(),
                            "The Maven module carries the job's facts"),
                    () -> assertTrue(module(value, "node-module").get("job_facts").isEmpty(),
                            "The npm module carries no job facts of the Maven job"));
        }
    }

    @Nested
    @DisplayName("the recorded key")
    class RecordedKey {

        @Test
        @DisplayName("records a job under its build system and its template together")
        void recordsUnderTheBuildSystemAndTemplate() throws Exception {
            var recordedModule = moduleId();
            var snap = snapshot(digest(), module(recordedModule, coordinate()));

            DiscoveryJobFacts.write(store(base), snap, ran(TEMPLATE, Map.of(recordedModule, output())), NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll("The recorded key names the build system and the template",
                    () -> assertEquals(Set.of(RECORDING_KEY), jobFacts(value, recordedModule).members().keySet(),
                            "The entry is keyed by maven.modules alone"),
                    () -> assertEquals("maven.modules", ran(TEMPLATE, Map.of()).recordingKey(),
                            "The Maven key is its build system and the template"),
                    () -> assertFalse(jobFacts(value, recordedModule).get(TEMPLATE).isPresent(),
                            "No entry carries the bare template name"));
        }

        @Test
        @DisplayName("names a Gradle job's recorded key by its own build system")
        void namesTheGradleKey() {
            var job = DiscoveryJobFacts.JobOutcome.builder()
                    .buildSystem(ProjectEnrolment.BuildSystem.GRADLE)
                    .template(TEMPLATE)
                    .jobId(JOB_ID)
                    .key(key())
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .modules(Map.of(":", output()))
                    .build();

            assertEquals("gradle.modules", job.recordingKey(),
                    "The Gradle key is its build system and the template");
        }

        @Test
        @DisplayName("the fact schema states the recorded key of a job")
        void theSchemaStatesTheRecordedKey() {
            var schema = SchemaResource.text(FACT_SCHEMA);

            assertAll("The schema description states the key",
                    () -> assertTrue(schema.contains("<build system>.<template>"),
                            "The description names the key's shape"),
                    () -> assertTrue(schema.contains(RECORDING_KEY),
                            "The description names an example of the key"));
        }

        @Test
        @DisplayName("refuses a ran outcome without a job id")
        void refusesARanOutcomeWithoutAJobId() {
            var builder = DiscoveryJobFacts.JobOutcome.builder()
                    .buildSystem(MAVEN)
                    .template(TEMPLATE)
                    .key(key())
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .modules(Map.of(moduleId(), output()));

            var exception = assertThrows(IllegalArgumentException.class, builder::build,
                    "A job that ran carries its allocated job id");

            assertTrue(exception.getMessage().contains("job id"), "The refusal names the missing job id");
        }

        @Test
        @DisplayName("marks a subproject a single-project run does not report as unreported")
        void marksASubprojectOfASingleProjectRunUnreported() throws Exception {
            // One compiled Gradle run from the root: the parser sees the root project alone.
            var singleRun = """
                    > Task :dependencies
                    ------------------------------------------------------------
                    Root project 'demo'
                    ------------------------------------------------------------
                    api - API dependencies for the 'main' feature. (n)
                    +--- project :app (n)
                    BUILD SUCCESSFUL in 1s
                    """;
            var parsed = GradleDiscoveryOutputParser.parse(singleRun);
            var rootModule = moduleId();
            var subproject = moduleId();
            var snap = snapshot(digest(), gradleModule(rootModule, ".", "."),
                    gradleModule(subproject, "app", "app"));
            var job = DiscoveryJobFacts.JobOutcome.builder()
                    .buildSystem(ProjectEnrolment.BuildSystem.GRADLE)
                    .template(TEMPLATE)
                    .jobId(JOB_ID)
                    .key(key())
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .modules(parsed)
                    .build();

            DiscoveryJobFacts.write(store(base), snap, job, NOW);

            var value = readBack(file).fact(KEY).orElseThrow().value();
            assertAll("A single-project run reports its own project alone",
                    () -> assertEquals(Set.of(":"), parsed.keySet(),
                            "The parser of one root run names the root project alone"),
                    () -> assertTrue(reported(jobValue(value, rootModule, "gradle.modules")),
                            "The project the run was invoked on is reported"),
                    () -> assertFalse(reported(jobValue(value, subproject, "gradle.modules")),
                            "The subproject is unreported, never silently empty"));
        }

        private static boolean reported(JsonObject value) {
            return value.get("reported").map(flag -> flag instanceof JsonValue.JsonBoolean bool && bool.value())
                    .orElse(false);
        }
    }
}
