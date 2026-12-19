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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.architecture.DerivationMerge;
import de.planmarshall.core.architecture.EnrichmentFile;
import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.DomainCatalog;
import de.planmarshall.core.domain.DomainDescriptor;
import de.planmarshall.core.domain.NonRunReason;
import de.planmarshall.core.domain.ProfileSkills;
import de.planmarshall.core.domain.ResolverExecutionResult;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.role.corpus.JsonValue;

/**
 * The overview, module, files and which-module queries (Domain Extensions § Architecture Query Resources): every query
 * answers a fixture project and names the provenance of its facts, a zero category count is honest only when
 * {@code files_scanned > 0} and {@code complete: true}, a path under no module root and no claim answers the closed
 * unattributed outcome, the language-server resolver's {@code NOT_RUN} reason appears in the overview and a read of
 * an unenrolled project is refused.
 */
@EnableGeneratorController
@DisplayName("Architecture queries: overview, module, files and which-module")
class ArchitectureQueriesOverviewTest {

    private static final String LSP_REASON = "the language-server milestone has not shipped";

    private static String moduleId() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    private static DiscoveredModuleFacts module(String id, String path, Set<String> buildSystems,
            Set<String> files) {
        return DiscoveredModuleFacts.builder()
                .moduleId(id)
                .path(path)
                .packaging("jar")
                .declaredDependencies(List.of())
                .buildSystems(buildSystems)
                .testDirectoryPresent(true)
                .files(files)
                .coordinates(Map.of())
                .parent(null)
                .componentRefs(List.of())
                .descriptorHash("a".repeat(64))
                .build();
    }

    private static DomainCatalog catalog() {
        var descriptor = DomainDescriptor.builder()
                .formatVersion(1)
                .domainId("java")
                .displayName("Java")
                .additiveTo(null)
                .alwaysOn(true)
                .providesFileGlobs(List.of())
                .skillsByProfile(Map.of(
                        "core", new ProfileSkills(List.of("skill://pm/domain/java/core"), List.of()),
                        "implementation", new ProfileSkills(List.of("skill://pm/domain/java/impl"),
                                List.of("skill://pm/domain/java/optional"))))
                .minimalProfiles(Set.of())
                .triageSkill(null)
                .archGate(null)
                .applicabilityRules(List.of(ApplicabilityRule.builder()
                        .ruleId("all")
                        .when(WhenPredicate.builder().build())
                        .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                        .promoteOptionalSkillsToDefault(Set.of())
                        .build()))
                .techniquePreconditions(List.of())
                .edgeResolvers(Set.of())
                .claimPaths(List.of())
                .domainVerbs(Set.of())
                .build();
        return DomainCatalog.of(List.of(descriptor));
    }

    @SuppressWarnings("unchecked") // JUnit keeps the payload generic after the runtime sealed-class check
    private static <T> QueryResult.Answered<T> answered(QueryResult<T> result) {
        return (QueryResult.Answered<T>) assertInstanceOf(QueryResult.Answered.class, result,
                "The query answers a value");
    }

    @SuppressWarnings("unchecked") // JUnit keeps the payload generic after the runtime sealed-class check
    private static <T> QueryResult.Refused<T> refused(QueryResult<T> result) {
        return (QueryResult.Refused<T>) assertInstanceOf(QueryResult.Refused.class, result,
                "The query is refused");
    }

    @SuppressWarnings("unchecked") // JUnit keeps the payload generic after the runtime sealed-class check
    private static <T> QueryResult.NotFound<T> notFound(QueryResult<T> result) {
        return (QueryResult.NotFound<T>) assertInstanceOf(QueryResult.NotFound.class, result,
                "The query answers not found");
    }

    @SuppressWarnings("unchecked") // JUnit keeps the payload generic after the runtime sealed-class check
    private static <T> QueryResult.Unattributed<T> unattributed(QueryResult<T> result) {
        return (QueryResult.Unattributed<T>) assertInstanceOf(QueryResult.Unattributed.class, result,
                "The query answers unattributed");
    }

    private static DerivationMerge.DerivationMergeResult derivation(Set<String> moduleIds) {
        var merge = new DerivationMerge();
        return merge.merge(moduleIds, List.of(
                ResolverExecutionResult.ran("maven", List.of()),
                ResolverExecutionResult.notRun("lsp", NonRunReason.ABSENT, LSP_REASON)));
    }

    private static BuildMapReader.Reading reading() {
        var routes = new LinkedHashMap<String, List<BuildMapEntry>>();
        routes.put("java", List.of(new BuildMapEntry(
                new BuildMapRoute("services/*/src/main/*", BuildMapRole.PRODUCTION), BuildClass.COMPILE)));
        return new BuildMapReader.Reading.Read(new BuildMap(routes));
    }

    private static ArchitectureQueries queries(Path root, List<DiscoveredModuleFacts> modules,
            FileInventorySource source, ArchitectureQueries.EnrolmentCheck enrolment) {
        return queries(root, modules, source, enrolment, reading());
    }

    private static ArchitectureQueries queries(Path root, List<DiscoveredModuleFacts> modules,
            FileInventorySource source, ArchitectureQueries.EnrolmentCheck enrolment,
            BuildMapReader.Reading buildMapReading) {
        var ids = modules.stream().map(DiscoveredModuleFacts::moduleId).collect(Collectors.toSet());
        var roots = new LinkedHashMap<String, String>();
        for (var module : modules) {
            roots.put(module.path(), module.moduleId());
        }
        var owning = OwningModule.of(roots,
                new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of()));
        return new ArchitectureQueries(ArchitectureQueries.Inputs.builder()
                .projectRoot(root)
                .modules(modules)
                .derivation(derivation(ids))
                .owningModule(owning)
                .buildMapReading(buildMapReading)
                .fileInventorySource(source)
                .domainCatalog(catalog())
                .snapshotValue(new JsonValue.JsonObject(Map.of()))
                .enrolment(enrolment)
                .build());
    }

    private static QueryResult<?> query(ArchitectureQueries queries, String name, String moduleId) {
        return switch (name) {
            case "overview" -> queries.overview();
            case "module" -> queries.module(moduleId);
            case "files" -> queries.files();
            case "whichModule" -> queries.whichModule("services/" + moduleId + "/src/main/java/X.java");
            case "neighbours" -> queries.neighbours(moduleId);
            case "graph" -> queries.graph();
            case "fileNeighbours" -> queries.fileNeighbours("services/" + moduleId + "/src/main/java/X.java");
            case "impact" -> queries.impact(List.of(moduleId));
            case "impactFootprint" -> queries.impactFootprint(List.of("services/" + moduleId
                    + "/src/main/java/X.java"));
            case "drift" -> queries.drift();
            default -> throw new IllegalArgumentException("unknown query " + name);
        };
    }

    static Stream<String> publicQueryNames() {
        return Arrays.stream(ArchitectureQueries.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> !Modifier.isStatic(method.getModifiers()))
                .filter(method -> QueryResult.class.isAssignableFrom(method.getReturnType()))
                .map(Method::getName)
                .sorted();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("publicQueryNames")
    @DisplayName("every query refuses a project that is not enrolled with the closed code")
    void everyQueryRefusesAnUnenrolledProject(String name, @TempDir Path root) {
        var id = moduleId();
        var queries = queries(root, List.of(module(id, id, Set.of("maven"), Set.of("pom.xml"))),
                FileInventorySource.of(Set.of(), Set.of()), () -> false);

        var refused = assertInstanceOf(QueryResult.Refused.class, query(queries, name, id),
                "The query is refused");

        assertEquals(QueryResult.Refused.PROJECT_NOT_ENROLLED, refused.code(),
                "The query carries the project-not-enrolled code");
    }

    @Test
    @DisplayName("refuses an arbitrary outcome code in NotFound and Unattributed")
    void refusesAnArbitraryOutcomeCode() {
        var fact = Generators.letterStrings(4, 8).next();
        var source = Generators.letterStrings(4, 8).next();
        var subject = Generators.letterStrings(4, 8).next();
        var path = Generators.letterStrings(4, 8).next();
        var provenance = List.of(new QueryResult.Provenance(fact, source));

        assertAll("The closed outcome codes are enforced",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new QueryResult.NotFound<>(subject, provenance, "arbitrary"),
                        "NotFound refuses an arbitrary code"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new QueryResult.Unattributed<>(path, provenance, "arbitrary"),
                        "Unattributed refuses an arbitrary code"),
                () -> assertEquals("module_not_found",
                        new QueryResult.NotFound<>(subject, provenance).code(),
                        "NotFound answers its closed code"),
                () -> assertEquals("path_unattributed",
                        new QueryResult.Unattributed<>(path, provenance).code(),
                        "Unattributed answers its closed code"));
    }

    @Nested
    @DisplayName("of the overview")
    class OverviewQuery {

        @Test
        @DisplayName("answers the inventory, active domains, resolver reports and enrichment status with provenance")
        void answersTheOverview(@TempDir Path root) {
            var id = moduleId();
            var missing = moduleId();
            var modules = List.of(module(id, id, Set.of("maven"), Set.of("src/main/java/X.java")),
                    module(missing, missing, Set.of("maven"), Set.of()));
            var source = FileInventorySource.of(Set.of(id + "/src/main/java/X.java"), Set.of());

            var result = queries(root, modules, source, () -> true).overview();

            var answered = answered(result);
            var overview = assertInstanceOf(ArchitectureQueries.Overview.class, answered.value(),
                    "The answer carries the overview payload");
            assertAll("The overview states its facts",
                    () -> assertEquals(2, overview.modules().size(), "Both modules are in the inventory"),
                    () -> assertEquals(List.of("java"), overview.activeDomains(),
                            "The active domain is reported"),
                    () -> assertTrue(overview.resolverStatusReports().stream()
                                    .anyMatch(report -> "lsp".equals(report.resolverId())
                                            && LSP_REASON.equals(report.diagnosticMessage())),
                            "The language-server NOT_RUN reason appears"),
                    () -> assertEquals(2, overview.enrichment().unenriched(),
                            "The unenriched module count is reported"),
                    () -> assertTrue(answered.provenance().stream()
                                    .anyMatch(entry -> "resolver_status".equals(entry.fact())),
                            "The answer names the resolver status provenance"));
        }

        @Test
        @DisplayName("answers none for a pair that exists only in the module's discovered files")
        void answersNoneForAPairOnlyInDiscoveredFiles(@TempDir Path root) {
            var id = moduleId();
            var path = "services/" + id;
            var modules = List.of(module(id, path, Set.of("maven"),
                    Set.of("pom.xml", "src/main/java/X.java", "src/test/java/XTest.java")));
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/X.java"), Set.of());

            var neighbours = answered(queries(root, modules, source, () -> true)
                    .fileNeighbours(path + "/src/main/java/X.java")).value();

            assertEquals("none", neighbours.pairedFileAnswer(),
                    "The paired file reads the tracked listing only");
        }

        @Test
        @DisplayName("refuses a read of a project that is not enrolled")
        void refusesAnUnenrolledProject(@TempDir Path root) {
            var id = moduleId();
            var result = queries(root, List.of(module(id, id, Set.of("maven"), Set.of())),
                    FileInventorySource.of(Set.of(), Set.of()), () -> false).overview();

            var refused = refused(result);
            assertAll("The unenrolled refusal",
                    () -> assertEquals(QueryResult.Refused.PROJECT_NOT_ENROLLED, refused.code(),
                            "The refusal carries the closed code"),
                    () -> assertTrue(refused.reason().contains("not enrolled"),
                            "The refusal states the project is not enrolled"));
        }

        @Test
        @DisplayName("serialises the overview of two differently ordered inputs to equal bytes")
        void serialisesTheOverviewByteIdentically(@TempDir Path root) throws Exception {
            var firstId = moduleId();
            var secondId = moduleId();
            var responsibility = Generators.letterStrings(4, 10).next();
            for (var id : List.of(firstId, secondId)) {
                var file = root.resolve(".marshall/project-architecture").resolve(id).resolve("enriched.json");
                Files.createDirectories(file.getParent());
                Files.writeString(file, "{\"format_version\": 1, \"module_path\": \"" + id
                        + "\", \"responsibility\": \"" + responsibility + "\", \"unexpected\": true}");
            }
            var firstSystems = new LinkedHashSet<String>();
            firstSystems.add("npm");
            firstSystems.add("maven");
            firstSystems.add("gradle");
            var secondSystems = new LinkedHashSet<String>();
            secondSystems.add("gradle");
            secondSystems.add("npm");
            secondSystems.add("maven");
            var first = module(firstId, firstId, firstSystems, Set.of());
            var second = module(secondId, secondId, secondSystems, Set.of());
            var firstQueries = queries(root, List.of(first, second), FileInventorySource.of(Set.of(), Set.of()),
                    () -> true);
            var secondQueries = queries(root, List.of(second, first), FileInventorySource.of(Set.of(), Set.of()),
                    () -> true);

            var firstOverview = answered(firstQueries.overview()).value();
            var secondOverview = answered(secondQueries.overview()).value();

            var expectedRefused = Stream.of(EnrichmentFile.relativePath(firstId),
                    EnrichmentFile.relativePath(secondId)).sorted().collect(Collectors.joining(","));

            assertAll("The overview is byte-stable over input order",
                    () -> assertEquals(render(firstOverview), render(secondOverview),
                            "Both input orders serialise to equal bytes"),
                    () -> assertTrue(render(firstOverview).contains("gradle,maven,npm"),
                            "The build systems are rendered in sorted order"),
                    () -> assertTrue(render(firstOverview).contains(expectedRefused),
                            "The refused files are rendered in sorted order"));
        }

        private static String render(ArchitectureQueries.Overview overview) {
            var modules = new ArrayList<String>();
            for (var module : overview.modules()) {
                modules.add(module.moduleId() + "|" + module.path() + "|"
                        + String.join(",", module.buildSystems()));
            }
            return String.join(";", modules) + "||" + String.join(",", overview.enrichment().refusedFiles());
        }
    }

    @Nested
    @DisplayName("of one module")
    class ModuleQuery {

        @Test
        @DisplayName("answers the facts, profiles, resolved skill URIs and the opaque enrichment input")
        void answersTheModule(@TempDir Path root) throws Exception {
            var id = moduleId();
            var module = module(id, id, Set.of("maven"), Set.of("src/main/java/X.java"));
            var enrichment = root.resolve(".marshall/project-architecture").resolve(id).resolve("enriched.json");
            Files.createDirectories(enrichment.getParent());
            Files.writeString(enrichment, "{\"format_version\": 1, \"module_path\": \"" + id
                    + "\", \"responsibility\": \"does things\"}");

            var result = queries(root, List.of(module), FileInventorySource.of(Set.of(), Set.of()), () -> true)
                    .module(id);

            var answered = answered(result);
            var answer = assertInstanceOf(ArchitectureQueries.ModuleAnswer.class, answered.value(),
                    "The answer carries the module facts");
            assertAll("The module answer states its facts",
                    () -> assertEquals(module, answer.facts(), "The discovered facts are returned"),
                    () -> assertEquals(List.of("implementation"), answer.profiles().get("java"),
                            "The activated profile is listed per domain"),
                    () -> assertEquals(List.of("skill://pm/domain/java/core", "skill://pm/domain/java/impl",
                                    "skill://pm/domain/java/optional"), answer.skillUris(),
                            "The resolved skill URIs are listed"),
                    () -> assertNotNull(answer.enrichment(), "The persisted enrichment is read as input"),
                    () -> assertNull(answer.enrichmentRefusal(), "A valid file carries no refusal"),
                    () -> assertTrue(answered.provenance().stream()
                                    .anyMatch(entry -> "skill_uris".equals(entry.fact())),
                            "The answer names the skill provenance"));
        }

        @Test
        @DisplayName("answers the module without a refused enrichment and names the file and the rule")
        void answersTheModuleWithARefusedEnrichment(@TempDir Path root) throws Exception {
            var refusedId = moduleId();
            var validId = moduleId();
            var absentId = moduleId();
            var refusedFile = root.resolve(EnrichmentFile.relativePath(refusedId));
            Files.createDirectories(refusedFile.getParent());
            Files.writeString(refusedFile, "{\"format_version\": 1, \"module_path\": \"" + refusedId
                    + "\", \"responsibility\": \"x\", \"unexpected\": true}");
            var validFile = root.resolve(EnrichmentFile.relativePath(validId));
            Files.createDirectories(validFile.getParent());
            Files.writeString(validFile, "{\"format_version\": 1, \"module_path\": \"" + validId
                    + "\", \"responsibility\": \"does things\"}");
            var modules = List.of(
                    module(refusedId, refusedId, Set.of("maven"), Set.of()),
                    module(validId, validId, Set.of("maven"), Set.of()),
                    module(absentId, absentId, Set.of("maven"), Set.of()));
            var queries = queries(root, modules, FileInventorySource.of(Set.of(), Set.of()), () -> true);

            var refused = assertInstanceOf(ArchitectureQueries.ModuleAnswer.class,
                    answered(queries.module(refusedId)).value(), "The module is still answered");
            var valid = assertInstanceOf(ArchitectureQueries.ModuleAnswer.class,
                    answered(queries.module(validId)).value(), "The valid module is answered");
            var absent = assertInstanceOf(ArchitectureQueries.ModuleAnswer.class,
                    answered(queries.module(absentId)).value(), "The absent module is answered");

            assertAll("The refusal is a typed member of the module answer",
                    () -> assertNull(refused.enrichment(), "The refused module carries no enrichment"),
                    () -> assertNotNull(refused.enrichmentRefusal(), "The refusal member is present"),
                    () -> assertEquals(EnrichmentFile.relativePath(refusedId),
                            refused.enrichmentRefusal().file(), "The refusal names the refused file"),
                    () -> assertEquals(EnrichmentFile.Refusal.UNDECLARED_MEMBER,
                            refused.enrichmentRefusal().rule(), "The refusal names the rule"),
                    () -> assertNull(valid.enrichmentRefusal(), "A valid file carries no refusal member"),
                    () -> assertNotNull(valid.enrichment(), "A valid file carries its enrichment"),
                    () -> assertNull(absent.enrichmentRefusal(), "An absent file carries no refusal member"),
                    () -> assertNull(absent.enrichment(), "An absent file carries no enrichment"));
        }

        @Test
        @DisplayName("refuses an enrichment whose stable module path names another module")
        void refusesEnrichmentForAReassignedModuleId(@TempDir Path root) throws Exception {
            var id = moduleId();
            var module = module(id, "services/" + id, Set.of("maven"), Set.of());
            var enrichment = root.resolve(".marshall/project-architecture").resolve(id).resolve("enriched.json");
            Files.createDirectories(enrichment.getParent());
            Files.writeString(enrichment, "{\"format_version\": 1, \"module_path\": \"services/previous\", "
                    + "\"responsibility\": \"belongs to another path\"}");

            var answer = assertInstanceOf(ArchitectureQueries.ModuleAnswer.class,
                    answered(queries(root, List.of(module), FileInventorySource.of(Set.of(), Set.of()), () -> true)
                            .module(id)).value(), "The module is still answered");
            var overview = assertInstanceOf(ArchitectureQueries.Overview.class,
                    answered(queries(root, List.of(module), FileInventorySource.of(Set.of(), Set.of()), () -> true)
                            .overview()).value(), "The overview is still answered");

            assertAll("A reassigned module id does not inherit an old enrichment",
                    () -> assertNull(answer.enrichment(), "The mismatched enrichment is not returned"),
                    () -> assertNotNull(answer.enrichmentRefusal(),
                            "The mismatch is a typed refusal of the module answer"),
                    () -> assertEquals(EnrichmentFile.Refusal.SUBJECT_MISMATCH,
                            answer.enrichmentRefusal().rule(), "The refusal names the subject mismatch rule"),
                    () -> assertEquals(1, overview.enrichment().refused(),
                            "The overview counts the mismatched file as refused"));
        }

        @Test
        @DisplayName("answers the closed not-found outcome for an unknown module id")
        void answersNotFound(@TempDir Path root) {
            var id = moduleId();
            var unknown = moduleId();

            var result = queries(root, List.of(module(id, id, Set.of("maven"), Set.of())),
                    FileInventorySource.of(Set.of(), Set.of()), () -> true).module(unknown);

            var notFound = notFound(result);
            assertAll("The not-found outcome",
                    () -> assertEquals(unknown, notFound.subject(), "The unknown id is named"),
                    () -> assertFalse(notFound.provenance().isEmpty(), "The outcome names its provenance"));
        }
    }

    @Nested
    @DisplayName("of the tier-0 file inventory")
    class FilesQuery {

        @Test
        @DisplayName("reports an honest measured zero only when files were scanned and the listing is complete")
        void reportsAnHonestZero(@TempDir Path root) {
            var id = moduleId();
            var source = FileInventorySource.of(Set.of(id + "/src/main/java/X.java"), Set.of(id + "/.env"));

            var filesAnswer = answered(queries(root,
                    List.of(module(id, id, Set.of("maven"), Set.of())), source, () -> true).files());
            var inventory = filesAnswer.value();

            assertAll("The honest zero of a complete non-empty listing",
                    () -> assertEquals(1, inventory.coverage().filesScanned(), "The scanned count is reported"),
                    () -> assertFalse(filesAnswer.provenance().isEmpty(),
                            "The files answer names its provenance"),
                    () -> assertEquals(1, inventory.coverage().excluded().get("git-ignored"),
                            "The ignored files are counted per reason"),
                    () -> assertTrue(inventory.coverage().complete(), "The listing is complete"),
                    () -> assertEquals("0", inventory.contentClasses().get("documentation").render(),
                            "A zero category is a measured zero"),
                    () -> assertEquals("1", inventory.fileTypes().get("java").render(),
                            "The observed file type is counted"));
        }

        @Test
        @DisplayName("carries measured exclusions and omits the reasons the producer did not measure")
        void carriesMeasuredExclusionsAndOmitsUnmeasuredOnes(@TempDir Path root) {
            var id = moduleId();
            var measured = FileInventorySource.builder()
                    .tracked(Set.of(id + "/src/main/java/X.java"))
                    .ignored(Set.of(id + "/.env"))
                    .complete(true)
                    .binaryExcluded(2)
                    .sizeCappedExcluded(3)
                    .unreadableExcluded(4)
                    .build();
            var unmeasured = FileInventorySource.of(Set.of(id + "/src/main/java/X.java"), Set.of());

            var measuredInventory = answered(queries(root,
                    List.of(module(id, id, Set.of("maven"), Set.of())), measured, () -> true).files()).value();
            var unmeasuredInventory = answered(queries(root,
                    List.of(module(id, id, Set.of("maven"), Set.of())), unmeasured, () -> true).files()).value();

            assertAll("Measured exclusions are carried and unmeasured ones omitted",
                    () -> assertEquals(1, measuredInventory.coverage().excluded().get("git-ignored"),
                            "The ignored count is reported"),
                    () -> assertEquals(2, measuredInventory.coverage().excluded().get("binary"),
                            "The measured binary count is carried"),
                    () -> assertEquals(3, measuredInventory.coverage().excluded().get("size-capped"),
                            "The measured size-capped count is carried"),
                    () -> assertEquals(4, measuredInventory.coverage().excluded().get("unreadable"),
                            "The measured unreadable count is carried"),
                    () -> assertFalse(unmeasuredInventory.coverage().excluded().containsKey("binary"),
                            "An unmeasured binary count is omitted, not zero"),
                    () -> assertFalse(unmeasuredInventory.coverage().excluded().containsKey("size-capped"),
                            "An unmeasured size-capped count is omitted"),
                    () -> assertFalse(unmeasuredInventory.coverage().excluded().containsKey("unreadable"),
                            "An unmeasured unreadable count is omitted"));
        }

        @Test
        @DisplayName("counts non-module document trees under the documentation content class")
        void countsNonModuleDocumentTrees(@TempDir Path root) {
            var id = moduleId();
            var source = FileInventorySource.of(Set.of(
                    "docs/overview.md",
                    "workflow/step.md",
                    "workflow/nested/rule.md",
                    id + "/src/main/java/X.java"), Set.of());

            var inventory = answered(queries(root, List.of(module(id, id, Set.of("maven"), Set.of())),
                    source, () -> true).files()).value();

            assertAll("Non-module markdown trees are inventoried",
                    () -> assertEquals("3", inventory.contentClasses().get("documentation").render(),
                            "Three markdown documents sit outside every module"),
                    () -> assertEquals("3", inventory.fileTypes().get("md").render(),
                            "The markdown file type counts the documents"));
        }

        @Test
        @DisplayName("renders a zero category indeterminate on an empty or incomplete listing")
        void rendersIndeterminate(@TempDir Path root) {
            var id = moduleId();
            var empty = FileInventorySource.of(Set.of(), Set.of());
            var incomplete = new FileInventorySource(Set.of(id + "/src/main/java/X.java"), Set.of(), false);

            var emptyInventory = answered(queries(root,
                    List.of(module(id, id, Set.of("maven"), Set.of())), empty, () -> true).files()).value();
            var incompleteInventory = answered(queries(root,
                    List.of(module(id, id, Set.of("maven"), Set.of())), incomplete, () -> true).files()).value();

            assertAll("Indeterminate zeros on incomplete populations",
                    () -> assertInstanceOf(FileInventory.Count.Indeterminate.class,
                            emptyInventory.contentClasses().get("documentation"),
                            "An empty listing answers indeterminate"),
                    () -> assertInstanceOf(FileInventory.Count.Indeterminate.class,
                            incompleteInventory.contentClasses().get("documentation"),
                            "An incomplete listing answers indeterminate"),
                    () -> assertEquals("indeterminate", emptyInventory.contentClasses().get("code").render(),
                            "The rendered value is indeterminate"));
        }
    }

    @Nested
    @DisplayName("of which-module")
    class WhichModuleQuery {

        @Test
        @DisplayName("answers the owning module and the matching build-map route with provenance")
        void answersOwnerAndRoute(@TempDir Path root) {
            var id = moduleId();
            var module = module(id, "services/" + id, Set.of("maven"), Set.of());
            var path = "services/" + id + "/src/main/java/X.java";

            var result = queries(root, List.of(module), FileInventorySource.of(Set.of(), Set.of()), () -> true)
                    .whichModule(path);

            var answered = answered(result);
            var which = assertInstanceOf(ArchitectureQueries.WhichModule.class, answered.value(),
                    "The answer carries owner and route");
            assertAll("Which-module answers owner and route",
                    () -> assertEquals(id, which.moduleId(), "The owning module is named"),
                    () -> assertFalse(answered.provenance().isEmpty(),
                            "The which-module answer names its provenance"),
                    () -> assertNotNull(which.buildMapClaim(), "The matching build-map route is named"),
                    () -> assertEquals("java", which.buildMapClaim().domain(),
                            "The claim names its build-map domain"));
        }

        @Test
        @DisplayName("answers the closed unattributed outcome for a path no source owns")
        void answersUnattributed(@TempDir Path root) {
            var id = moduleId();
            var path = "outside/" + moduleId() + "/X.java";

            var result = queries(root, List.of(module(id, id, Set.of("maven"), Set.of())),
                    FileInventorySource.of(Set.of(), Set.of()), () -> true).whichModule(path);

            var unattributed = unattributed(result);
            assertAll("The unattributed outcome",
                    () -> assertEquals(path, unattributed.path(), "The unattributed path is echoed"),
                    () -> assertEquals("path_unattributed", unattributed.code(),
                            "The closed outcome code is path_unattributed"),
                    () -> assertFalse(unattributed.provenance().isEmpty(), "The answer names its provenance"));
        }

        @Test
        @DisplayName("answers no claim and unavailable provenance under a refused build map")
        void answersNoClaimUnderARefusedBuildMap(@TempDir Path root) {
            var id = moduleId();
            var path = "services/" + id + "/src/main/java/X.java";
            var refusal = new BuildMapRefusal(BuildMapRefusal.Code.UNSEEDED, BuildMapReader.RELATIVE_PATH,
                    "the build map is absent");
            var queries = queries(root, List.of(module(id, "services/" + id, Set.of("maven"), Set.of())),
                    FileInventorySource.of(Set.of(), Set.of()), () -> true,
                    new BuildMapReader.Reading.Refused(refusal));

            var answered = answered(queries.whichModule(path));
            var which = assertInstanceOf(ArchitectureQueries.WhichModule.class, answered.value(),
                    "The answer carries owner and claim");

            assertAll("A refused build map supplies no claim and names its refusal",
                    () -> assertNull(which.buildMapClaim(), "A refused build map claims no route"),
                    () -> assertEquals(refusal, which.buildMapRefusal(),
                            "The answer carries the build map refusal"),
                    () -> assertTrue(answered.provenance().contains(
                                    new QueryResult.Provenance("build_map_route", "build_map_unavailable")),
                            "The provenance names the unavailable build map"),
                    () -> assertTrue(answered.provenance().stream()
                                    .anyMatch(entry -> "build_map_refusal".equals(entry.fact())
                                            && entry.source().contains("the build map is absent")),
                            "The provenance carries the refusal reason"));
        }

        @Test
        @DisplayName("refuses null inputs")
        void refusesNullInputs() {
            assertThrows(NullPointerException.class, () -> new ArchitectureQueries(null),
                    "Null inputs are refused");
        }
    }
}
