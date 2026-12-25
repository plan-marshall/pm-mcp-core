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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.TechnologyEvidence;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.kit.KitTechnology;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.ModuleKit;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The kit facts of the module record (PM-SKILL-6): the crawl runs the technologies' detection rules, the
 * {@code module_discovery} value carries each module's {@code ecosystems} and {@code technologies} with their evidence,
 * and a stored value reads back typed. The member names and the predicate names are the wire format of
 * {@code fact-module-discovery.schema.json}; the fixture project is the contract.
 */
@EnableGeneratorController
@DisplayName("Kit facts of the module record")
class ModuleKitFactTest {

    private static final String SCHEMA = "de/planmarshall/core/store/fact-module-discovery.schema.json";

    /** The crawl reads the declared dependencies of an npm descriptor; a Maven descriptor's come from a discovery job. */
    private static final String PACKAGE_JSON = """
            {
              "name": "web",
              "version": "1.0.0",
              "devDependencies": { "jest": "^29.0.0" }
            }
            """;

    private static final String POM = """
            <project>
              <groupId>de.planmarshall</groupId>
              <artifactId>service</artifactId>
              <packaging>jar</packaging>
            </project>
            """;

    private static IgnoredPathSource noIgnoredPaths() {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andReturn(List.of());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    private static ModuleDiscoverySnapshot crawl(Path root) throws IOException {
        DiscoveryFixtures.file(root, "package.json", PACKAGE_JSON);
        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, noIgnoredPaths());
        return assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "An enrolled root is discovered")
                .snapshot();
    }

    private static JsonValue stored(JsonValue value) {
        return JsonValue.parse(value.toJson().getBytes(StandardCharsets.UTF_8));
    }

    private static JsonValue withoutKitMembers(JsonValue value) {
        var members = new LinkedHashMap<>(((JsonObject) value).members());
        members.put("modules", new JsonList(((JsonList) members.get("modules")).elements().stream()
                .map(module -> {
                    var moduleMembers = new LinkedHashMap<>(((JsonObject) module).members());
                    moduleMembers.remove("ecosystems");
                    moduleMembers.remove("technologies");
                    return (JsonValue) new JsonObject(moduleMembers);
                })
                .toList()));
        return new JsonObject(members);
    }

    @Test
    @DisplayName("the crawl runs the detection rules: an npm module with a jest dependency is javascript with jest")
    void crawlDetectsTheTechnologies(@TempDir Path root) throws Exception {
        var module = crawl(root).modules().getFirst();
        var coordinate = module.declaredDependencies().stream().filter(entry -> entry.contains("jest")).findFirst()
                .orElseThrow();

        assertAll("the kit facts of the crawled module",
                () -> assertEquals(Set.of("javascript"), module.ecosystems(), "The npm module is of javascript"),
                () -> assertEquals(Map.of("jest",
                                new TechnologyEvidence(TechnologyEvidence.Kind.DEPENDENCY_COORDINATE, coordinate)),
                        module.technologies(), "Jest carries the coordinate that matched"));
    }

    @Test
    @DisplayName("a written snapshot round-trips ecosystems and technologies, and the value fits the schema")
    void writtenSnapshotRoundTrips(@TempDir Path root) throws Exception {
        var snapshot = crawl(root);
        var value = ModuleDiscoveryFact.value(snapshot);

        var read = ModuleDiscoveryFact.moduleKits(stored(value));

        assertAll("the stored kit facts",
                () -> assertEquals(snapshot.modules().stream().map(ModuleKit::of).toList(), read,
                        "The stored record reads back as written"),
                () -> assertFalse(read.getFirst().technologies().isEmpty(),
                        "The round trip carries a detected technology"),
                () -> assertEquals(List.of(),
                        SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)),
                                value.toJson()),
                        "The value with kit members fits the schema"));
    }

    @Test
    @DisplayName("the record writes the wire members: ecosystems, and technology, predicate and matched per technology")
    void recordWritesTheWireMembers(@TempDir Path root) throws Exception {
        var snapshot = crawl(root);
        var moduleRecord = (JsonObject) ((JsonList) ((JsonObject) ModuleDiscoveryFact.value(snapshot)).get("modules")
                .orElseThrow()).elements().getFirst();
        var technology = (JsonObject) ((JsonList) moduleRecord.get("technologies").orElseThrow()).elements().getFirst();

        assertAll("the wire members of the module record",
                () -> assertEquals(new JsonList(List.of(new JsonString("javascript"))),
                        moduleRecord.get("ecosystems").orElseThrow(), "The ecosystems are an array of labels"),
                () -> assertEquals(new JsonString("jest"), technology.get("technology").orElseThrow(),
                        "The technology is named by its label"),
                () -> assertEquals(new JsonString("dependency_coordinate"), technology.get("predicate").orElseThrow(),
                        "The predicate is named by its wire name"),
                () -> assertEquals(
                        new JsonString(snapshot.modules().getFirst().technologies().get("jest").matched()),
                        technology.get("matched").orElseThrow(), "The match is what the predicate matched"));
    }

    @Test
    @DisplayName("an older snapshot without the members reads as none, and still fits the schema")
    void olderSnapshotReadsAsNone(@TempDir Path root) throws Exception {
        var snapshot = crawl(root);
        var older = withoutKitMembers(ModuleDiscoveryFact.value(snapshot));

        var read = ModuleDiscoveryFact.moduleKits(stored(older));

        assertAll("the kit facts of an older record",
                () -> assertEquals(List.of(new ModuleKit(snapshot.modules().getFirst().moduleId(), Set.of(),
                        Map.of())), read, "A record without the members reads as none"),
                () -> assertEquals(List.of(),
                        SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)),
                                older.toJson()),
                        "The older value still fits the schema"),
                () -> assertEquals(List.of(), ModuleDiscoveryFact.moduleKits(new JsonObject(Map.of())),
                        "A value without modules reads as no module"));
    }

    @Test
    @DisplayName("a stored entry that names no ecosystem label or no known predicate is left out, the rest is read")
    void malformedEntriesAreLeftOut() {
        var moduleId = "mod-" + CoreGenerators.lowerCaseWords(4, 10).next();
        var matched = CoreGenerators.lowerCaseWords(4, 10).next();
        // The member names and the predicate names are the wire format of the schema.
        var value = JsonValue.parse("""
                {"modules": [
                  "no module record",
                  {"path": "a record without a module id"},
                  {"module_id": "%s",
                   "ecosystems": ["docs", 7],
                   "technologies": [
                     "no entry",
                     {"technology": "asciidoc", "predicate": "confidence", "matched": "x"},
                     {"technology": "markdown", "predicate": "build_system"},
                     {"predicate": "build_system", "matched": "documentation"},
                     {"technology": "requirements", "predicate": 3, "matched": "documentation"},
                     {"technology": "plantuml", "predicate": "file_existence", "matched": "%s"}]}]}
                """.formatted(moduleId, matched).getBytes(StandardCharsets.UTF_8));

        var read = ModuleDiscoveryFact.moduleKits(value);

        assertAll("the stored entries that are read",
                () -> assertEquals(List.of(new ModuleKit(moduleId, Set.of("docs"), Map.of("plantuml",
                                new TechnologyEvidence(TechnologyEvidence.Kind.FILE_EXISTENCE, matched)))), read,
                        "Only the well-formed entries are read"),
                () -> assertEquals(List.of(), ModuleDiscoveryFact.moduleKits(new JsonString(matched)),
                        "A value that is no object reads as no module"),
                () -> assertEquals(List.of(),
                        ModuleDiscoveryFact.moduleKits(new JsonObject(Map.of("modules", new JsonString(matched)))),
                        "A modules member that is no array reads as none"));
    }

    @Test
    @DisplayName("the drift report classifies the same against a snapshot with and without the kit members")
    void driftReportIgnoresTheKitMembers(@TempDir Path root) throws Exception {
        var snapshot = crawl(root);
        var value = ModuleDiscoveryFact.value(snapshot);
        var bare = snapshot.modules().stream().map(module -> module.withKit(Set.of(), Map.of())).toList();

        var withMembers = DriftReport.compare(snapshot.modules(), value);

        assertAll("the drift classifications",
                () -> assertEquals(DriftReport.compare(snapshot.modules(), withoutKitMembers(value)), withMembers,
                        "The members change no classification"),
                () -> assertEquals(DriftReport.compare(bare, value), withMembers,
                        "Facts without a kit classify the same"),
                () -> assertTrue(withMembers.changed().isEmpty() && withMembers.indeterminate().isEmpty(),
                        "An unchanged tree stays unchanged"));
    }

    @Test
    @DisplayName("a crawl with the operator's vocabulary detects the operator's technology by its rule")
    void operatorVocabularyIsDetected(@TempDir Path root) throws Exception {
        var name = "op" + CoreGenerators.lowerCaseWords(4, 10).next();
        var rule = ApplicabilityRule.builder().ruleId("kit-" + name)
                .when(WhenPredicate.builder().packagingEquals("jar").build())
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
        var vocabulary = KitVocabulary.seed().withOperatorTechnologies(
                List.of(new KitTechnology(name, "java", "java", Set.of(), rule, List.of())), Map.of());
        DiscoveryFixtures.file(root, "pom.xml", POM);

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, noIgnoredPaths(),
                vocabulary);
        DiscoveredModuleFacts module = assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome,
                "An enrolled root is discovered").snapshot().modules().getFirst();

        assertEquals(new TechnologyEvidence(TechnologyEvidence.Kind.PACKAGING, "jar"), module.technologies().get(name),
                "The operator technology carries its packaging evidence");
    }
}
