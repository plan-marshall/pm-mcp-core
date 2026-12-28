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
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.PathClaim;
import de.planmarshall.core.domain.TechnologyEvidence;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.kit.DetectedKit;
import de.planmarshall.core.kit.FileAttributor;
import de.planmarshall.core.kit.KitTechnology;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.ModuleKit;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The detection rules and the files on a crawled project (PM-SKILL-6): a {@code file_exists} rule is evaluated against
 * the module's directory, the coordinate rules hold on what a descriptor declares, and the project's files bring the
 * ecosystems its build systems do not. The descriptors, coordinates and file names are the fixture's contract.
 */
@EnableGeneratorController
@DisplayName("Detection rules and files on a crawled project")
class ModuleFileRulesTest {

    private static final String DOCKERFILE = "Dockerfile";
    private static final String FROM = "FROM scratch\n";
    private static final Set<String> MACHINE = Set.of("general", "java", "javascript", "docs");

    private static final String POM = """
            <project>
              <groupId>de.planmarshall</groupId>
              <artifactId>service</artifactId>
              <packaging>jar</packaging>
            </project>
            """;

    private static String packageJson(String... dependencies) {
        return "{\"name\":\"web\",\"version\":\"1.0.0\",\"devDependencies\":{%s}}".formatted(String.join(",",
                Stream.of(dependencies).map(name -> "\"" + name + "\":\"^1.0.0\"").toList()));
    }

    private static IgnoredPathSource ignoring(String... paths) {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andReturn(List.of(paths)).once();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    private static DiscoveryOutcome.Discovered discover(Path root, KitVocabulary vocabulary, String... ignored) {
        return assertInstanceOf(DiscoveryOutcome.Discovered.class,
                ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, ignoring(ignored), vocabulary),
                "An enrolled root is discovered");
    }

    private static DiscoveredModuleFacts module(Path root, String path, KitVocabulary vocabulary, String... ignored) {
        return discover(root, vocabulary, ignored).snapshot().modules().stream()
                .filter(module -> module.path().equals(path)).findFirst().orElseThrow();
    }

    private static Map<String, TechnologyEvidence> technologies(Path root, String path, String... ignored) {
        return module(root, path, KitVocabulary.seed(), ignored).technologies();
    }

    private static TechnologyEvidence file(String path) {
        return new TechnologyEvidence(TechnologyEvidence.Kind.FILE_EXISTENCE, path);
    }

    /** The seed with one operator technology of {@code general} that a file shows. */
    private static KitVocabulary operator(String name, String file) {
        var rule = ApplicabilityRule.builder().ruleId("kit-" + name)
                .when(WhenPredicate.builder().fileExists(file).build())
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION)).promoteOptionalSkillsToDefault(Set.of())
                .build();
        return KitVocabulary.seed().withOperatorTechnologies(
                List.of(new KitTechnology(name, "general", "general", Set.of(), rule, List.of())), Map.of());
    }

    private static String technology() {
        return "op" + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    @Nested
    @DisplayName("A file_exists rule")
    class FileExists {

        @Test
        @DisplayName("a Dockerfile in a maven and in an npm module shows oci with the file; a module without it does not")
        void dockerfileShowsOci(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "service/pom.xml", POM);
            DiscoveryFixtures.file(root, "service/Dockerfile", FROM);
            DiscoveryFixtures.file(root, "web/package.json", packageJson());
            DiscoveryFixtures.file(root, "web/Dockerfile", FROM);
            DiscoveryFixtures.file(root, "plain/pom.xml", POM);

            assertAll("the technology oci",
                    () -> assertEquals(Map.of("oci", file("service/Dockerfile")), technologies(root, "service"),
                            "the maven module shows oci by its file"),
                    () -> assertEquals(Map.of("oci", file("web/Dockerfile")), technologies(root, "web"),
                            "the npm module shows oci by its file"),
                    () -> assertEquals(Map.of(), technologies(root, "plain"),
                            "a module without the file shows none"));
        }

        @Test
        @DisplayName("the root module's file is evidence without a prefix, and a file of a sub directory is not its file")
        void rootModuleFile(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            DiscoveryFixtures.file(root, "docker/Dockerfile", FROM);
            var before = technologies(root, ".");
            DiscoveryFixtures.file(root, DOCKERFILE, FROM);

            assertAll("the root module",
                    () -> assertEquals(Map.of(), before, "a file of a sub directory is not the module's"),
                    () -> assertEquals(Map.of("oci", file(DOCKERFILE)), technologies(root, "."),
                            "the root file is named without a prefix"));
        }

        @Test
        @DisplayName("an operator's technology is detected by its file, a nested path included")
        void operatorTechnologyIsDetected(@TempDir Path root) throws Exception {
            var name = technology();
            var marker = "config/" + CoreGenerators.lowerCaseWords(4, 10).next() + ".toml";
            DiscoveryFixtures.file(root, "service/pom.xml", POM);
            DiscoveryFixtures.file(root, "service/" + marker, "");
            DiscoveryFixtures.file(root, "plain/pom.xml", POM);
            var vocabulary = operator(name, marker);

            assertAll("the operator's technology",
                    () -> assertEquals(Map.of(name, file("service/" + marker)),
                            module(root, "service", vocabulary).technologies(), "the module holds the file"),
                    () -> assertEquals(Map.of(), module(root, "plain", vocabulary).technologies(),
                            "the other module does not hold it"));
        }

        @Test
        @DisplayName("a link that leaves the project shows nothing, a link inside the project shows its technology")
        void linkLeavingTheProjectShowsNothing(@TempDir Path root, @TempDir Path outside) throws Exception {
            DiscoveryFixtures.file(root, "leaving/pom.xml", POM);
            DiscoveryFixtures.symlink(root, "leaving/Dockerfile",
                    DiscoveryFixtures.file(outside, DOCKERFILE, FROM));
            DiscoveryFixtures.file(root, "staying/pom.xml", POM);
            DiscoveryFixtures.symlink(root, "staying/Dockerfile",
                    DiscoveryFixtures.file(root, "shared/Dockerfile", FROM));

            assertAll("the linked files",
                    () -> assertEquals(Map.of(), technologies(root, "leaving"),
                            "a file outside the project is not read"),
                    () -> assertEquals(Map.of("oci", file("staying/Dockerfile")), technologies(root, "staying"),
                            "a file of the project is followed"));
        }

        @Test
        @DisplayName("a rule whose path leaves the module directory shows nothing, though the file is in the project")
        void pathLeavingTheModuleShowsNothing(@TempDir Path root) throws Exception {
            var name = technology();
            DiscoveryFixtures.file(root, "service/pom.xml", POM);
            DiscoveryFixtures.file(root, "shared/marker.cfg", "");

            assertEquals(Map.of(), module(root, "service", operator(name, "../shared/marker.cfg")).technologies(),
                    "a file outside the module is not its file");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"./marker.cfg", "conf/../marker.cfg", "conf//app.cfg", "marker.cfg/"})
        @DisplayName("a rule whose path is not in its shortest form shows nothing, though the file is there")
        void unnormalisedPathShowsNothing(String marker, @TempDir Path root) throws Exception {
            var name = technology();
            DiscoveryFixtures.file(root, "service/pom.xml", POM);
            DiscoveryFixtures.file(root, "service/marker.cfg", "");
            DiscoveryFixtures.file(root, "service/conf/app.cfg", "");

            assertEquals(Map.of(), module(root, "service", operator(name, marker)).technologies(),
                    "the path names no file of the module");
        }

        @Test
        @DisplayName("a rule with an absolute path shows nothing, though the file is the module's")
        void absolutePathShowsNothing(@TempDir Path root) throws Exception {
            var name = technology();
            DiscoveryFixtures.file(root, "service/pom.xml", POM);
            var marker = DiscoveryFixtures.file(root, "service/marker.cfg", "").toRealPath();

            assertEquals(Map.of(), module(root, "service", operator(name, marker.toString())).technologies(),
                    "an absolute path names no file of the module");
        }

        @Test
        @DisplayName("a link into a tree the crawl leaves out shows nothing, as a file and through a directory")
        void linkIntoAnUnreadTreeShowsNothing(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "file/pom.xml", POM);
            DiscoveryFixtures.symlink(root, "file/Dockerfile", DiscoveryFixtures.file(root, "gen/Dockerfile", FROM));
            DiscoveryFixtures.file(root, "directory/pom.xml", POM);
            DiscoveryFixtures.symlink(root, "directory/conf",
                    DiscoveryFixtures.file(root, ".git/marker.cfg", "").getParent());
            var name = technology();

            assertAll("the links into trees that are left out",
                    () -> assertEquals(Map.of(), module(root, "file", KitVocabulary.seed(), "gen/").technologies(),
                            "a file of an ignored tree is not followed"),
                    () -> assertEquals(Map.of(),
                            module(root, "directory", operator(name, "conf/marker.cfg")).technologies(),
                            "a file of the version control is no evidence"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.discovery.ModuleFileRulesTest#pathsTheCrawlDoesNotRead")
        @DisplayName("a file the crawl does not read shows nothing")
        void unreadFileShowsNothing(String label, String marker, List<String> ignored, @TempDir Path root)
                throws Exception {
            var name = technology();
            DiscoveryFixtures.file(root, "service/pom.xml", POM);
            DiscoveryFixtures.file(root, "service/" + marker, "");
            DiscoveryFixtures.file(root, "service/venv/pyvenv.cfg", "");

            assertEquals(Map.of(), module(root, "service", operator(name, marker), ignored.toArray(String[]::new))
                    .technologies(), "the file is not evidence of the module");
        }

        @Test
        @DisplayName("a directory of the asked name is no file and shows nothing")
        void directoryShowsNothing(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            DiscoveryFixtures.directory(root, DOCKERFILE);

            assertEquals(Map.of(), technologies(root, "."), "a directory is not the asked file");
        }

        @Test
        @DisplayName("the file is evidence only: the module's files, the stored files and the drift report do not know it")
        void probedFileStaysOutOfTheRecord(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            var before = discover(root, KitVocabulary.seed()).snapshot();
            DiscoveryFixtures.file(root, DOCKERFILE, FROM);

            var after = discover(root, KitVocabulary.seed()).snapshot();
            var report = DriftReport.compare(after.modules(), ModuleDiscoveryFact.value(before));

            assertAll("the record around the file",
                    () -> assertEquals(Set.of("oci"), after.modules().getFirst().technologies().keySet(),
                            "the crawl detects the added file"),
                    () -> assertEquals(before.modules().getFirst().files(), after.modules().getFirst().files(),
                            "the module's files are unchanged"),
                    () -> assertEquals(before.descriptorTreeHash(), after.descriptorTreeHash(),
                            "the descriptor tree hash is unchanged"),
                    () -> assertTrue(report.changed().isEmpty() && report.indeterminate().isEmpty(),
                            "the drift report certifies no difference"));
        }
    }

    /**
     * The entry point other callers of the lookup use ({@link ModuleFiles}): the queries of this module and the
     * renderer of the assembly. The file names are the contract of the fixture.
     */
    @Nested
    @DisplayName("The lookup's entry point")
    class Lookup {

        private static DiscoveredModuleFacts facts(String path) {
            return DiscoveredModuleFacts.builder().moduleId(CoreGenerators.lowerCaseWords(4, 10).next()).path(path)
                    .declaredDependencies(List.of()).buildSystems(Set.of()).testDirectoryPresent(false)
                    .files(Set.of()).coordinates(Map.of()).componentRefs(List.of()).descriptorHash("a".repeat(64))
                    .build();
        }

        @Test
        @DisplayName("answers the asked names that are files of the module, and nothing for no name")
        void answersTheAskedFiles(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "service/Dockerfile", FROM);
            DiscoveryFixtures.file(root, "service/conf/app.cfg", "");
            var files = ModuleFiles.of(root.toRealPath(), Set.of());

            assertAll("the asked names",
                    () -> assertEquals(Set.of(DOCKERFILE, "conf/app.cfg"), files.present(facts("service"),
                            Set.of(DOCKERFILE, "conf/app.cfg", "absent.cfg")), "the files of the module are found"),
                    () -> assertEquals(Set.of(), files.present(facts("service"), Set.of()),
                            "no name is asked, so none is found"),
                    () -> assertEquals(Set.of(), files.present(facts("other"), Set.of(DOCKERFILE)),
                            "a module without the directory holds no file"));
        }

        @Test
        @DisplayName("a root given through a link is not resolved: no file counts, where the canonical root finds it")
        void rootThroughALink(@TempDir Path root, @TempDir Path elsewhere) throws Exception {
            DiscoveryFixtures.file(root, "service/Dockerfile", FROM);
            DiscoveryFixtures.file(root, "service/node_modules/marker.cfg", "");
            var linked = DiscoveryFixtures.symlink(elsewhere, "project", root);

            var asked = Set.of(DOCKERFILE, "node_modules/marker.cfg");

            assertAll("the root of a listing's lookup",
                    () -> assertEquals(Set.of(), ModuleFiles.of(linked, Set.of()).present(facts("service"), asked),
                            "a root that is a link is not resolved again"),
                    () -> assertEquals(Set.of(DOCKERFILE), ModuleFiles.of(root.toRealPath(), Set.of())
                            .present(facts("service"), asked), "the canonical root finds the module's file alone"));
        }

        @Test
        @DisplayName("the crawl's lookup keeps the root it is handed and does not resolve it a second time")
        void approvedRootIsKept(@TempDir Path root, @TempDir Path elsewhere) throws Exception {
            DiscoveryFixtures.file(root, "service/Dockerfile", FROM);
            var linked = DiscoveryFixtures.symlink(elsewhere, "project", root);

            assertAll("the root of the crawl's lookup",
                    () -> assertEquals(Set.of(DOCKERFILE), ModuleFiles.ofApprovedRoot(root.toRealPath(), Set.of())
                            .present(facts("service"), Set.of(DOCKERFILE)), "the approved root finds the file"),
                    () -> assertEquals(Set.of(), ModuleFiles.ofApprovedRoot(linked, Set.of())
                                    .present(facts("service"), Set.of(DOCKERFILE)),
                            "a root that is a link is not resolved again"));
        }

        @Test
        @DisplayName("the crawl's lookup takes its ignored paths as they stand and normalizes none a second time")
        void crawlIgnoredPathsAreKept(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "service/ /marker.cfg", "");
            DiscoveryFixtures.file(root, "service/gen/marker.cfg", "");
            DiscoveryFixtures.file(root, "service/kept.cfg", "");
            var canonical = root.toRealPath();
            var asked = Set.of(" /marker.cfg", "gen/marker.cfg", "kept.cfg");

            assertAll("the blank directory name and the trailing separator, the contract of this case",
                    () -> assertEquals(Set.of("kept.cfg"), ModuleFiles.ofApprovedRoot(canonical,
                                    Set.of("service/ ", "service/gen")).present(facts("service"), asked),
                            "the crawl's ignored directories stay left out"),
                    () -> assertEquals(Set.of("kept.cfg", "gen/marker.cfg"), ModuleFiles.ofApprovedRoot(canonical,
                                    Set.of("service/ ", "service/gen/")).present(facts("service"), asked),
                            "a spelling the crawl did not normalize matches nothing"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"service/gen/", "./service/gen", "service\\gen", "service/gen"})
        @DisplayName("an ignored path counts in every spelling a listing gives it")
        void ignoredPathSpellings(String ignored, @TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "service/gen/marker.cfg", "");
            DiscoveryFixtures.file(root, "service/kept.cfg", "");

            var files = ModuleFiles.of(root.toRealPath(), List.of(ignored));

            assertEquals(Set.of("kept.cfg"), files.present(facts("service"),
                    Set.of("gen/marker.cfg", "kept.cfg")), "the file of the ignored directory does not count");
        }

        @Test
        @DisplayName("a module path that leaves the project holds no file, though the file exists there")
        void modulePathLeavingTheProject(@TempDir Path parent) throws Exception {
            DiscoveryFixtures.file(parent, "project/pom.xml", POM);
            DiscoveryFixtures.file(parent, "sibling/Dockerfile", FROM);

            assertEquals(Set.of(), ModuleFiles.of(parent.toRealPath().resolve("project"), Set.of())
                    .present(facts("../sibling"), Set.of(DOCKERFILE)), "a directory outside the project is not read");
        }
    }

    static Stream<Arguments> pathsTheCrawlDoesNotRead() {
        return Stream.of(
                Arguments.of("an ignored file", "marker.cfg", List.of("service/marker.cfg")),
                Arguments.of("a name that leaves the module and comes back", "../service/marker.cfg", List.of()),
                Arguments.of("a file of an ignored directory", "gen/marker.cfg", List.of("service/gen/")),
                Arguments.of("a file of an npm tree", "node_modules/marker.cfg", List.of()),
                Arguments.of("a file of a virtual environment", "venv/marker.cfg", List.of()),
                Arguments.of("a file of the version control", ".git/marker.cfg", List.of()));
    }

    @Nested
    @DisplayName("A coordinate rule")
    class Coordinates {

        @ParameterizedTest(name = "{0} shows {1}")
        @MethodSource("de.planmarshall.core.discovery.ModuleFileRulesTest#npmCoordinates")
        @DisplayName("an npm module shows the technologies of the coordinate it declares")
        void npmCoordinateShows(String dependency, Set<String> expected, @TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "package.json", packageJson(dependency));

            assertEquals(expected, technologies(root, ".").keySet(),
                    () -> "the technologies of the coordinate " + dependency);
        }
    }

    static Stream<Arguments> npmCoordinates() {
        return Stream.of(
                Arguments.of("@sveltejs/kit", Set.of("svelte", "sveltekit")),
                Arguments.of("svelte", Set.of("svelte")),
                Arguments.of("@cuioss/cui-web", Set.of("javascript-cui")),
                Arguments.of("circuit-breaker", Set.of()),
                Arguments.of("jest", Set.of("jest")),
                // decided: the matcher package of Jest shows jest (ADR core-kit/014)
                Arguments.of("@testing-library/jest-dom", Set.of("jest")),
                Arguments.of("left-pad", Set.of()));
    }

    @Test
    @DisplayName("requirements holds on a documentation tree with a requirements document alone; the formats hold on both")
    void requirementsNeedsItsDocument(@TempDir Path root, @TempDir Path other) throws Exception {
        DiscoveryFixtures.file(root, "doc/Requirements.adoc", "= Requirements\n");
        DiscoveryFixtures.file(other, "doc/guide.adoc", "= Guide\n");

        var with = technologies(root, "doc");
        var without = technologies(other, "doc");

        assertAll("the technologies of a documentation tree",
                () -> assertEquals(file("doc/Requirements.adoc"), with.get("requirements"),
                        "the requirements document is the evidence"),
                () -> assertFalse(without.containsKey("requirements"), "a guide alone shows no requirements"),
                // decided: the format rules hold on every documentation tree, their globs narrow a task (ADR core-kit/014)
                () -> assertEquals(Set.of("asciidoc", "markdown", "plantuml"), without.keySet(),
                        "the document formats hold on every tree"));
    }

    @Nested
    @DisplayName("The project's files")
    class Files {

        private DetectedKit kit(DiscoveryOutcome.Discovered discovered, Set<String> machine) {
            return DetectedKit.of(discovered.snapshot().modules().stream().map(ModuleKit::of).toList(),
                    discovered.files(), machine, new FileAttributor(KitVocabulary.seed(), List.of()));
        }

        @Test
        @DisplayName("a pom.xml and a README.md give general, java and docs with markdown; the module stays java alone")
        void readmeBringsDocs(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            DiscoveryFixtures.file(root, "README.md", "# Service\n");

            var discovered = discover(root, KitVocabulary.seed());
            var kit = kit(discovered, MACHINE);

            assertAll("the kit of the project",
                    () -> assertEquals(Set.of("general", "java", "docs"), kit.ecosystems(),
                            "the document brings the ecosystem docs"),
                    () -> assertEquals(Set.of("markdown"), kit.technologies(), "the document brings its technology"),
                    () -> assertEquals(Map.of("markdown", "README.md"), kit.fileEvidence(),
                            "the document is the evidence"),
                    () -> assertEquals(Set.of("java"), discovered.snapshot().modules().getFirst().ecosystems(),
                            "the module keeps its build system's"),
                    () -> assertEquals(Map.of(), discovered.snapshot().modules().getFirst().technologies(),
                            "the module shows no technology of a file"));
        }

        @Test
        @DisplayName("a project without a document has no docs")
        void noDocumentNoDocs(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);

            var kit = kit(discover(root, KitVocabulary.seed()), MACHINE);

            assertAll("the kit of a project without documents",
                    () -> assertEquals(Set.of("general", "java"), kit.ecosystems(), "no file shows the ecosystem docs"),
                    () -> assertEquals(Map.of(), kit.fileEvidence(), "no file is evidence of anything"));
        }

        @Test
        @DisplayName("docs switched off on the machine stays off and names no module, also with a documentation module")
        void switchedOffDocsStaysOff(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            DiscoveryFixtures.file(root, "README.md", "# Service\n");
            DiscoveryFixtures.file(root, "doc/guide.adoc", "= Guide\n");

            var kit = kit(discover(root, KitVocabulary.seed()), Set.of("general", "java"));

            assertAll("the kit on a machine without docs",
                    () -> assertEquals(Set.of("general", "java"), kit.ecosystems(), "the ecosystem docs is not joined"),
                    () -> assertEquals(Set.of(), kit.technologies(), "no technology of docs is detected"),
                    () -> assertEquals(List.of(), kit.unlisted(), "the operator's choice is not offered again"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.discovery.ModuleFileRulesTest#treesTheCrawlLeavesOut")
        @DisplayName("a document in a tree the crawl leaves out does not count")
        void documentOfAnUnreadTree(String label, String document, List<String> ignored, @TempDir Path root)
                throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            DiscoveryFixtures.file(root, "venv/pyvenv.cfg", "");
            DiscoveryFixtures.file(root, document, "# Text\n");

            var discovered = discover(root, KitVocabulary.seed(), ignored.toArray(String[]::new));

            assertAll("the document of a tree that is left out",
                    () -> assertEquals(List.of(), discovered.files(), "the document is not listed"),
                    () -> assertEquals(Set.of("general", "java"), kit(discovered, MACHINE).ecosystems(),
                            "the document does not show docs"));
        }

        @Test
        @DisplayName("a style sheet below a test root shows nothing, the same file below src/main/resources shows css")
        void belowATestRootIsNoFileOfTheProject(@TempDir Path test, @TempDir Path main) throws Exception {
            DiscoveryFixtures.file(test, "pom.xml", POM);
            DiscoveryFixtures.file(test, "src/test/resources/site.css", "a {}\n");
            DiscoveryFixtures.file(main, "pom.xml", POM);
            DiscoveryFixtures.file(main, "src/main/resources/site.css", "a {}\n");

            var ofTest = kit(discover(test, KitVocabulary.seed()), MACHINE);
            var ofMain = kit(discover(main, KitVocabulary.seed()), MACHINE);

            assertAll("a style sheet in a java project",
                    () -> assertEquals(Set.of("general", "java"), ofTest.ecosystems(),
                            "the test's file brings no ecosystem"),
                    () -> assertEquals(Set.of(), ofTest.technologies(), "the test's file shows no technology"),
                    () -> assertEquals(Set.of("general", "java", "javascript"), ofMain.ecosystems(),
                            "the project's file brings javascript"),
                    () -> assertEquals(Set.of("css"), ofMain.technologies(), "the project's file shows css"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.discovery.ModuleFileRulesTest#testRoots")
        @DisplayName("a file below the test root of a module is not listed, one beside it is")
        void filesOfTestRoots(String label, String descriptor, String content, String test, @TempDir Path root)
                throws Exception {
            DiscoveryFixtures.file(root, descriptor, content);
            DiscoveryFixtures.file(root, test, "# Test\n");
            DiscoveryFixtures.file(root, "guide/README.md", "# Guide\n");

            assertEquals(List.of("guide/README.md"), discover(root, KitVocabulary.seed()).files(),
                    "only the file outside the test root is listed");
        }

        @Test
        @DisplayName("a module a reactor names below a test root is a module, and its files stay no files of the project")
        void reactorNamedModuleBelowATestRoot(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", """
                    <project>
                      <groupId>de.planmarshall</groupId>
                      <artifactId>parent</artifactId>
                      <packaging>pom</packaging>
                      <modules><module>src/test/sample</module></modules>
                    </project>
                    """);
            DiscoveryFixtures.file(root, "src/test/sample/pom.xml", POM);
            DiscoveryFixtures.file(root, "src/test/sample/src/main/resources/site.css", "a {}\n");

            var discovered = discover(root, KitVocabulary.seed());

            assertAll("a module below a test root",
                    () -> assertTrue(discovered.snapshot().modules().stream()
                            .anyMatch(it -> "src/test/sample".equals(it.path())), "the reactor makes it a module"),
                    () -> assertEquals(List.of(), discovered.files(), "its style sheet is no file of the project"));
        }

        @Test
        @DisplayName("the files of a test root do not use up the bound of their technology")
        void boundIsNotUsedUpByATestRoot(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            for (var index = 0; index <= ProjectFiles.MAX_PER_TECHNOLOGY; index++) {
                DiscoveryFixtures.file(root, "src/test/n%04d.md".formatted(index), "");
            }
            DiscoveryFixtures.file(root, "src/main/resources/docs/guide.md", "");

            assertEquals(List.of("src/main/resources/docs/guide.md"), discover(root, KitVocabulary.seed()).files(),
                    "the deeper file of the project is kept");
        }

        @Test
        @DisplayName("a nested project spells its files from its own root, and a path claim in that spelling takes one")
        void nestedProjectSpellsFilesFromItsRoot(@TempDir Path repository) throws Exception {
            var project = repository.resolve("apps/service");
            DiscoveryFixtures.file(project, "pom.xml", POM);
            DiscoveryFixtures.file(project, "docs/guide.md", "# Guide\n");
            var seed = KitVocabulary.seed();
            var owner = CoreGenerators.lowerCaseWords(3, 12).next();

            var outcome = ModuleDiscovery.discover(new WorkspaceRoots(repository, Set.of()), project, ignoring(), seed);
            var discovered = assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "a nested root is discovered");
            var claimed = DetectedKit.of(List.of(), discovered.files(), MACHINE,
                    new FileAttributor(seed, List.of(new PathClaim("docs", owner))));
            var otherSpelling = DetectedKit.of(List.of(), discovered.files(), MACHINE,
                    new FileAttributor(seed, List.of(new PathClaim("apps/service/docs", owner))));

            assertAll("the files of a nested project",
                    () -> assertEquals(List.of("docs/guide.md"), discovered.files(),
                            "the path is relative to the project root"),
                    () -> assertTrue(discovered.snapshot().modules().stream().anyMatch(it -> ".".equals(it.path())),
                            "the module paths are relative to it as well"),
                    () -> assertEquals(Map.of(), claimed.fileEvidence(), "the claim takes the file from its glob"),
                    () -> assertEquals(Map.of("markdown", "docs/guide.md"), otherSpelling.fileEvidence(),
                            "a claim from the repository root misses it"));
        }

        @Test
        @DisplayName("a linked document is not followed, inside the project or out of it")
        void linkedDocumentIsNotListed(@TempDir Path root, @TempDir Path outside) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            DiscoveryFixtures.symlink(root, "OUTSIDE.md", DiscoveryFixtures.file(outside, "a.md", "# A\n"));
            DiscoveryFixtures.symlink(root, "linked", DiscoveryFixtures.directory(outside, "tree"));
            DiscoveryFixtures.file(outside, "tree/b.md", "# B\n");
            DiscoveryFixtures.symlink(root, "INSIDE.md", DiscoveryFixtures.file(root, "text/notes.txt", "Notes\n"));

            assertEquals(List.of(), discover(root, KitVocabulary.seed()).files(), "no link is followed to a document");
        }

        @Test
        @DisplayName("the files nearest to the root come first, and each technology keeps a bounded number")
        void filesAreOrderedAndBounded(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", POM);
            for (var index = 0; index <= ProjectFiles.MAX_PER_TECHNOLOGY; index++) {
                DiscoveryFixtures.file(root, "a/n%04d.md".formatted(index), "");
            }
            DiscoveryFixtures.file(root, "z/z/last.adoc", "");
            DiscoveryFixtures.file(root, "README.md", "");

            var files = discover(root, KitVocabulary.seed()).files();

            assertAll("the listed files",
                    () -> assertEquals("README.md", files.getFirst(), "the root document comes first"),
                    () -> assertEquals(ProjectFiles.MAX_PER_TECHNOLOGY,
                            files.stream().filter(path -> path.endsWith(".md")).count(),
                            "the documents of one technology are bounded"),
                    () -> assertEquals("z/z/last.adoc", files.getLast(),
                            "another technology keeps its deeper file"),
                    () -> assertFalse(files.contains("pom.xml"), "a file no technology claims is left out"));
        }
    }

    static Stream<Arguments> testRoots() {
        var gradle = "rootProject.name = 'tool'\n";
        var python = """
                [project]
                name = "tool"
                version = "1.0"
                [tool.pytest.ini_options]
                testpaths = ["checks"]
                """;
        return Stream.of(
                Arguments.of("maven", "pom.xml", POM, "src/test/java/README.md"),
                Arguments.of("a further maven test tree", "pom.xml", POM, "src/testFixtures/README.md"),
                Arguments.of("a nested maven module", "service/pom.xml", POM, "service/src/test/resources/README.md"),
                Arguments.of("gradle", "settings.gradle", gradle, "src/test/README.md"),
                Arguments.of("pyproject", "pyproject.toml", python, "checks/data/README.md"));
    }

    static Stream<Arguments> treesTheCrawlLeavesOut() {
        return Stream.of(
                Arguments.of("an ignored document", "NOTES.md", List.of("NOTES.md")),
                Arguments.of("an ignored directory", "generated/index.md", List.of("generated/")),
                Arguments.of("an npm tree", "node_modules/left-pad/README.md", List.of()),
                Arguments.of("a build output", "target/site/README.md", List.of()),
                Arguments.of("a fixture directory", "src/test/fixtures/README.md", List.of()),
                Arguments.of("a virtual environment", "venv/lib/README.md", List.of()),
                Arguments.of("the version control", ".git/README.md", List.of()));
    }
}
