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
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.DerivedFact.DerivationClass;
import de.planmarshall.core.store.DerivedFact.State;
import de.planmarshall.core.store.DerivedFactKey;
import de.planmarshall.core.store.DerivedFactKind;
import de.planmarshall.core.store.DerivedFactKinds;
import de.planmarshall.core.store.DerivedFactReading;
import de.planmarshall.core.store.DerivedFactStore;
import de.planmarshall.core.store.DerivedFacts;
import de.planmarshall.core.store.DerivedFactsCodec;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The {@code module_discovery} derived fact (Store Schemas § Derived Fact Kinds; Domain Extensions § Live Crawl,
 * Snapshot as Cache): the crawl is written through {@code DerivedFactStore.refresh} under the descriptor tree hash,
 * reads back from {@code derived-facts.json} and validates against the schema; the module records carry the Maven
 * parent, the coordinates and the per-module descriptor hash. The fixture project is the contract.
 */
@DisplayName("Module discovery fact")
class ModuleDiscoveryFactTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final DerivedFactKey KEY = new DerivedFactKey(DerivedFactKind.MODULE_DISCOVERY, null);
    private static final String EMPTY_HASH = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    @TempDir
    Path base;

    private Path file;

    private static ModuleDiscoverySnapshot crawl(Path root) {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andReturn(List.of());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, source);
        return assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "An enrolled root is discovered")
                .snapshot();
    }

    private static DerivedFactStore store(Path base, boolean registered) {
        LockTransaction transaction = mock(LockTransaction.class);
        transaction.acquire(anyObject());
        expectLastCall().anyTimes();
        expect(transaction.holds(anyObject())).andReturn(true).anyTimes();
        transaction.close();
        expectLastCall().anyTimes();
        LockManager manager = mock(LockManager.class);
        expect(manager.openTransaction()).andReturn(transaction).anyTimes();
        replay(manager, transaction);
        var kinds = registered ? ModuleDiscoveryFact.kinds() : new DerivedFactKinds();
        return new DerivedFactStore(new AtomicStoreFile(base.resolve("derived-facts.json"),
                LockKey.derivedFacts(base, PROJECT)), manager, kinds);
    }

    private static String reactor() {
        return """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>reactor</artifactId>
                  <packaging>pom</packaging>
                  <modules><module>child</module></modules>
                </project>
                """;
    }

    private static String child() {
        return """
                <project>
                  <parent>
                    <groupId>de.planmarshall</groupId>
                    <artifactId>reactor</artifactId>
                  </parent>
                  <artifactId>child</artifactId>
                  <packaging>jar</packaging>
                </project>
                """;
    }

    private static DerivedFacts readBack(Path file) throws Exception {
        return DerivedFactsCodec.read(file, Files.readAllBytes(file));
    }

    private static JsonObject module(JsonValue value, String moduleId) {
        var modules = ((JsonValue.JsonList) ((JsonObject) value).get("modules").orElseThrow()).elements();
        return modules.stream()
                .map(JsonObject.class::cast)
                .filter(entry -> moduleId.equals(text(entry, "module_id")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("The fact holds no module " + moduleId));
    }

    private static JsonObject facts(JsonValue value, String moduleId) {
        return (JsonObject) module(value, moduleId).get("facts").orElseThrow();
    }

    private static JsonObject coordinates(JsonValue value, String moduleId) {
        return (JsonObject) facts(value, moduleId).get("coordinates").orElseThrow();
    }

    private static String text(JsonObject object, String name) {
        return ((JsonValue.JsonString) object.get(name).orElseThrow()).value();
    }

    @BeforeEach
    void createFile() {
        file = base.resolve("derived-facts.json");
    }

    @Nested
    @DisplayName("the write path")
    class WritePath {

        @Test
        @DisplayName("writes the crawl and reads it back")
        void writesTheCrawlAndReadsItBack(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor());
            DiscoveryFixtures.file(root, "child/pom.xml", child());
            var snapshot = crawl(root);
            var derivedFacts = store(base, true);

            var reading = ModuleDiscoveryFact.write(derivedFacts, snapshot, NOW);

            var stored = readBack(file).fact(KEY).orElseThrow();
            assertAll(
                    () -> assertInstanceOf(DerivedFactReading.Value.class, reading,
                            "The crawl is written as the derived fact"),
                    () -> assertEquals(snapshot.descriptorTreeHash(), stored.inputDigest(),
                            "The input digest is the descriptor tree hash"),
                    () -> assertEquals(State.CURRENT, stored.state(), "The entry is current"));
        }

        @Test
        @DisplayName("validates the stored value against the fact schema")
        void validatesTheStoredValue(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor());
            DiscoveryFixtures.file(root, "child/pom.xml", child());
            var derivedFacts = store(base, true);

            ModuleDiscoveryFact.write(derivedFacts, crawl(root), NOW);

            var stored = readBack(file).fact(KEY).orElseThrow();
            var kinds = ModuleDiscoveryFact.kinds();
            assertEquals(List.of(), kinds.validate(DerivedFactKind.MODULE_DISCOVERY, stored.value()),
                    "The stored value satisfies the fact schema");
        }

        @Test
        @DisplayName("a second write of the unchanged tree is a no-op")
        void secondWriteOfTheSameTreeIsANoOp(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor());
            DiscoveryFixtures.file(root, "child/pom.xml", child());
            var snapshot = crawl(root);
            var derivedFacts = store(base, true);
            ModuleDiscoveryFact.write(derivedFacts, snapshot, NOW);
            var firstDerivedAt = derivedFacts.fact(KEY).orElseThrow().derivedAt();

            var reading = ModuleDiscoveryFact.write(derivedFacts, snapshot, NOW.plusSeconds(60));

            assertAll(
                    () -> assertInstanceOf(DerivedFactReading.Value.class, reading, "The stored entry is returned"),
                    () -> assertEquals(firstDerivedAt, derivedFacts.fact(KEY).orElseThrow().derivedAt(),
                            "The unchanged tree is not derived again"));
        }

        @Test
        @DisplayName("a write without the registered kind is indeterminate")
        void writeWithoutTheRegisteredKindFails(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor());
            DiscoveryFixtures.file(root, "child/pom.xml", child());

            var reading = ModuleDiscoveryFact.write(store(base, false), crawl(root), NOW);

            assertInstanceOf(DerivedFactReading.Indeterminate.class, reading,
                    "A kind with no registered schema is indeterminate");
        }
    }

    @Nested
    @DisplayName("the carried module facts")
    class CarriedFacts {

        @Test
        @DisplayName("carries the parent and the coordinates of a Maven child")
        void carriesParentAndCoordinates(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor());
            DiscoveryFixtures.file(root, "child/pom.xml", child());
            var value = ModuleDiscoveryFact.value(crawl(root));

            assertAll(
                    () -> assertEquals("reactor", text(module(value, "child"), "parent"),
                            "The child names its reactor parent"),
                    () -> assertEquals("de.planmarshall:child", text(coordinates(value, "child"), "maven"),
                            "The child carries its Maven coordinate"),
                    () -> assertEquals("de.planmarshall:reactor", text(coordinates(value, "reactor"), "maven"),
                            "The reactor carries its Maven coordinate"));
        }

        @Test
        @DisplayName("every module carries its descriptor hash")
        void everyModuleCarriesItsDescriptorHash(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor());
            DiscoveryFixtures.file(root, "child/pom.xml", child());
            var value = ModuleDiscoveryFact.value(crawl(root));

            var modules = ((JsonValue.JsonList) ((JsonObject) value).get("modules").orElseThrow()).elements();
            assertAll(
                    () -> assertTrue(modules.stream().allMatch(entry -> text(
                                    (JsonObject) ((JsonObject) entry).get("facts").orElseThrow(), "descriptor_hash")
                                    .matches("^[0-9a-f]{64}$")),
                            "Every module carries a 64-hex descriptor hash"),
                    () -> assertEquals(2, modules.size(), "The reactor and its child are the module set"),
                    () -> assertNotEquals(EMPTY_HASH, text(facts(value, "child"), "descriptor_hash"), "A module with a descriptor does not carry the empty hash"));
        }
    }

    @Test
    @DisplayName("the kind specification admits the local source and no qualifier")
    void kindSpecIsLocalAndUnqualified() {
        var spec = ModuleDiscoveryFact.kindSpec();

        assertAll(
                () -> assertEquals(Set.of(DerivationClass.LOCAL), spec.classes(), "The kind admits local only"),
                () -> assertFalse(spec.qualifierAllowed(), "The kind admits no qualifier"),
                () -> assertInstanceOf(JsonObject.class, spec.schema(), "The value schema is a JSON object"));
    }

    @Test
    @DisplayName("the registry carries the module_discovery kind")
    void kindsCarriesTheKind() {
        assertTrue(ModuleDiscoveryFact.kinds().spec(DerivedFactKind.MODULE_DISCOVERY).isPresent(),
                "The registry holds the module_discovery kind");
    }

    @Test
    @DisplayName("the value carries the three snapshot members")
    void valueCarriesTheSnapshotMembers(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", reactor());
        var value = (JsonObject) ModuleDiscoveryFact.value(crawl(root));

        assertAll(
                () -> assertTrue(value.get("descriptor_tree_hash").isPresent(), "The tree hash is carried"),
                () -> assertTrue(value.get("modules").isPresent(), "The modules are carried"),
                () -> assertTrue(value.get("diagnostics").isPresent(), "The diagnostics are carried"));
    }

    @Test
    @DisplayName("the digest changes when a refused descriptor is removed")
    void digestCoversARefusedDescriptor(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml",
                "<project><artifactId>big</artifactId><!--" + "a".repeat(1024 * 1024) + "--></project>");
        var before = crawl(root);
        Files.delete(root.resolve("pom.xml"));

        var after = crawl(root);

        assertNotEquals(before.descriptorTreeHash(), after.descriptorTreeHash(),
                "The refused descriptor is part of the digest");
    }
}
