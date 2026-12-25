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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The cache key of a discovery job (Domain Extensions § Server-Owned Module Discovery): the four inputs the
 * specification names decide between {@code reuse} and {@code run}. The descriptor file names are the contract of the
 * build system's descriptor set, so the fixture paths are written literally; the digests are generated.
 */
@EnableGeneratorController
@DisplayName("Discovery job key")
class DiscoveryJobKeyTest {

    private static final ProjectEnrolment.BuildSystem MAVEN = ProjectEnrolment.BuildSystem.MAVEN;
    private static final ProjectEnrolment.BuildSystem GRADLE = ProjectEnrolment.BuildSystem.GRADLE;

    /** The one key input a case changes. */
    private enum ChangedInput {
        DESCRIPTOR,
        TEMPLATE,
        ENVIRONMENT,
        SETTINGS
    }

    /** The one Gradle file of the descriptor set a case changes. */
    private enum ChangedGradleFile {
        SETTINGS("settings.gradle"),
        BUILD("app/build.gradle"),
        PROPERTIES("gradle.properties"),
        CATALOG("gradle/libs.versions.toml"),
        NAMED_CATALOG("catalog/deps.toml"),
        BUILD_SRC("buildSrc/build.gradle.kts");

        private final String path;

        ChangedGradleFile(String path) {
            this.path = path;
        }
    }

    private static String digest() {
        var digits = Generators.integers(0, 15);
        var builder = new StringBuilder(64);
        for (var index = 0; index < 64; index++) {
            builder.append(Character.forDigit(digits.next(), 16));
        }
        return builder.toString();
    }

    private static byte[] bytes(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private static ProjectEnrolment.Argv mavenTemplate() {
        return DiscoveryTemplates.compiledDefault(MAVEN).orElseThrow();
    }

    private static Map<String, byte[]> mavenFiles() {
        var files = new LinkedHashMap<String, byte[]>();
        files.put("pom.xml", bytes("<project><artifactId>reactor</artifactId></project>"));
        files.put("child/pom.xml", bytes("<project><artifactId>child</artifactId></project>"));
        files.put(".mvn/maven.config", bytes("-Dstyle.color=never"));
        files.put(".mvn/jvm.config", bytes("-Xmx1g"));
        files.put("README.md", bytes("# reactor"));
        files.put("package.json", bytes("{}"));
        return files;
    }

    private static Map<String, byte[]> gradleFiles() {
        var files = new LinkedHashMap<String, byte[]>();
        files.put("settings.gradle", bytes("""
                rootProject.name = 'demo'
                versionCatalogs { from(files("catalog/deps.toml")) }
                include 'app'
                """));
        files.put("app/build.gradle", bytes("plugins { id 'java' }\n"));
        files.put("gradle.properties", bytes("org.gradle.parallel=true\n"));
        files.put("gradle/libs.versions.toml", bytes("[versions]\n"));
        files.put("catalog/deps.toml", bytes("[libraries]\n"));
        files.put("buildSrc/build.gradle.kts", bytes("plugins { `kotlin-dsl` }\n"));
        files.put("README.md", bytes("# demo\n"));
        return files;
    }

    private static Map<String, byte[]> with(Map<String, byte[]> files, String path, String content) {
        var changed = new LinkedHashMap<>(files);
        changed.put(path, bytes(content));
        return changed;
    }

    @Nested
    @DisplayName("the decision")
    class Decision {

        @Test
        @DisplayName("licenses reuse for the recorded key of the same inputs")
        void licensesReuseForTheRecordedKey() {
            var key = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), digest(), digest());

            assertEquals(DiscoveryJobKey.Decision.REUSE, key.decision(key.key()),
                    "An unchanged key reuses the recorded output");
        }

        @Test
        @DisplayName("runs the job when the store holds no entry")
        void runsTheJobWithoutARecordedEntry() {
            var key = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), digest(), digest());

            assertEquals(DiscoveryJobKey.Decision.RUN, key.decision(null), "A first job stores its output");
        }

        @ParameterizedTest
        @EnumSource(ChangedInput.class)
        @DisplayName("runs the job when one of the four inputs changes")
        void runsTheJobWhenOneInputChanges(ChangedInput input) {
            var files = mavenFiles();
            var template = mavenTemplate();
            var environment = digest();
            var settings = digest();
            var recorded = DiscoveryJobKey.of(MAVEN, files, template, environment, settings).key();
            var changed = switch (input) {
                case DESCRIPTOR -> DiscoveryJobKey.of(MAVEN,
                        with(files, "pom.xml", "<project><artifactId>renamed</artifactId></project>"), template,
                        environment, settings);
                case TEMPLATE -> DiscoveryJobKey.of(MAVEN, files,
                        ProjectEnrolment.Argv.of("dependency:tree", "-DoutputType=text"), environment, settings);
                case ENVIRONMENT -> DiscoveryJobKey.of(MAVEN, files, template, digest(), settings);
                case SETTINGS -> DiscoveryJobKey.of(MAVEN, files, template, environment, digest());
            };

            assertEquals(DiscoveryJobKey.Decision.RUN, changed.decision(recorded),
                    "A changed input runs the job again");
        }

        @Test
        @DisplayName("answers a 64 digit lower-case hexadecimal key")
        void answersAHexadecimalKey() {
            var key = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), digest(), digest()).key();

            assertTrue(key.matches("[0-9a-f]{64}"), "The cache key is a SHA-256 in lower case");
        }
    }

    @Nested
    @DisplayName("the Maven descriptor set")
    class MavenDescriptorSet {

        @Test
        @DisplayName("changes the key for a root or module pom")
        void changesTheKeyForAPom() {
            var key = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), digest(), digest());

            assertAll(
                    () -> assertNotEquals(key.descriptorDigest(), DiscoveryJobKey.of(MAVEN,
                                    with(mavenFiles(), "pom.xml", "<project><artifactId>other</artifactId></project>"),
                                    mavenTemplate(), key.environmentDigest(), key.settingsDigest()).descriptorDigest(),
                            "A changed root pom changes the descriptor hash"),
                    () -> assertNotEquals(key.descriptorDigest(), DiscoveryJobKey.of(MAVEN,
                                    with(mavenFiles(), "child/pom.xml", "<project><artifactId>other</artifactId></project>"),
                                    mavenTemplate(), key.environmentDigest(), key.settingsDigest()).descriptorDigest(),
                            "A changed module pom changes the descriptor hash"));
        }

        @Test
        @DisplayName("changes the key for a Maven configuration file")
        void changesTheKeyForAMavenConfiguration() {
            var key = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), digest(), digest());

            assertAll(
                    () -> assertNotEquals(key.descriptorDigest(), DiscoveryJobKey.of(MAVEN,
                                    with(mavenFiles(), ".mvn/maven.config", "-Dstyle.color=always"), mavenTemplate(),
                                    key.environmentDigest(), key.settingsDigest()).descriptorDigest(),
                            "A changed maven.config changes the descriptor hash"),
                    () -> assertNotEquals(key.descriptorDigest(), DiscoveryJobKey.of(MAVEN,
                                    with(mavenFiles(), ".mvn/jvm.config", "-Xmx2g"), mavenTemplate(), key.environmentDigest(),
                                    key.settingsDigest()).descriptorDigest(),
                            "A changed jvm.config changes the descriptor hash"));
        }

        @Test
        @DisplayName("leaves the key unchanged for a file outside the descriptor set")
        void leavesTheKeyUnchangedOutsideTheDescriptorSet() {
            var key = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), digest(), digest());

            var outside = DiscoveryJobKey.of(MAVEN,
                    with(with(mavenFiles(), "README.md", "# changed"), "package.json", "{\"name\":\"x\"}"),
                    mavenTemplate(), key.environmentDigest(), key.settingsDigest());

            assertEquals(key.descriptorDigest(), outside.descriptorDigest(),
                    "A README and a package.json are no Maven input");
        }
    }

    @Nested
    @DisplayName("the Gradle descriptor set")
    class GradleDescriptorSet {

        @Test
        @DisplayName("treats every catalog as an input when one import is unresolvable")
        void treatsEveryCatalogAsAnInputWhenOneImportIsUnresolvable() {
            var files = new LinkedHashMap<String, byte[]>();
            files.put("settings.gradle", bytes("""
                    rootProject.name = 'demo'
                    versionCatalogs {
                        from(files("catalog/a.toml"))
                        from (files("catalog/" + "b.toml"))
                    }
                    """));
            files.put("catalog/a.toml", bytes("[versions]\n"));
            files.put("catalog/b.toml", bytes("[versions]\n"));
            var key = DiscoveryJobKey.of(GRADLE, files,
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), digest(), digest());

            var changed = DiscoveryJobKey.of(GRADLE, with(files, "catalog/b.toml", "# changed\n"),
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), key.environmentDigest(),
                    key.settingsDigest());

            assertNotEquals(key.descriptorDigest(), changed.descriptorDigest(),
                    "A catalog beside an unresolvable import changes the hash");
        }

        @Test
        @DisplayName("changes the key for a catalog the settings build from an expression")
        void changesTheKeyForAnExpressionCatalog() {
            var files = new LinkedHashMap<>(gradleFiles());
            files.put("settings.gradle", bytes("""
                    rootProject.name = 'demo'
                    versionCatalogs { from(files("catalog/" + "deps.toml")) }
                    """));
            var key = DiscoveryJobKey.of(GRADLE, files,
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), digest(), digest());

            var changed = DiscoveryJobKey.of(GRADLE, with(files, "catalog/deps.toml", "# changed\n"),
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), key.environmentDigest(),
                    key.settingsDigest());

            assertNotEquals(key.descriptorDigest(), changed.descriptorDigest(),
                    "A catalog the settings cannot name still changes the hash");
        }

        @ParameterizedTest
        @EnumSource(ChangedGradleFile.class)
        @DisplayName("changes the key for a file of the Gradle descriptor set")
        void changesTheKeyForAGradleDescriptor(ChangedGradleFile file) {
            var key = DiscoveryJobKey.of(GRADLE, gradleFiles(),
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), digest(), digest());

            var changed = DiscoveryJobKey.of(GRADLE, with(gradleFiles(), file.path, "# changed\n"),
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), key.environmentDigest(),
                    key.settingsDigest());

            assertNotEquals(key.descriptorDigest(), changed.descriptorDigest(),
                    "A Gradle descriptor of the set changes the hash");
        }

        @Test
        @DisplayName("leaves the key unchanged for a file outside the descriptor set")
        void leavesTheKeyUnchangedOutsideTheDescriptorSet() {
            var key = DiscoveryJobKey.of(GRADLE, gradleFiles(),
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), digest(), digest());

            var outside = DiscoveryJobKey.of(GRADLE, with(gradleFiles(), "README.md", "# changed"),
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), key.environmentDigest(),
                    key.settingsDigest());

            assertEquals(key.descriptorDigest(), outside.descriptorDigest(),
                    "A README is no Gradle input");
        }
    }

    @Nested
    @DisplayName("the build logic a job reads")
    class BuildLogic {

        /** Contract: the path of a convention plugin of the included build the settings below name. */
        private static final String INCLUDED_PLUGIN = "build-logic/src/main/kotlin/conventions.gradle.kts";

        private static DiscoveryJobKey.Decision decision(ProjectEnrolment.BuildSystem buildSystem,
                Map<String, byte[]> files, String changedPath) {
            var template = DiscoveryTemplates.compiledDefault(buildSystem).orElseThrow();
            var recorded = DiscoveryJobKey.of(buildSystem, files, template, digest(), digest());
            return DiscoveryJobKey.of(buildSystem, with(files, changedPath, "// changed\n"), template,
                    recorded.environmentDigest(), recorded.settingsDigest()).decision(recorded.key());
        }

        private static Map<String, byte[]> gradleFilesWith(String settings, String... paths) {
            var files = new LinkedHashMap<>(gradleFiles());
            files.put("settings.gradle", bytes(settings));
            for (var path : paths) {
                files.put(path, bytes("// as recorded\n"));
            }
            return files;
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"gradle/publishing.gradle", "app/checks.gradle.kts",
                "buildSrc/src/main/kotlin/Conventions.kt", "buildSrc/src/main/resources/rules.xml",
                "app/buildSrc/src/main/java/Conventions.java"})
        @DisplayName("runs the Gradle job for a changed script plugin and a changed file below buildSrc")
        void runsForScriptPluginsAndBuildSrc(String path) {
            var files = gradleFilesWith("include 'app'\n", path);

            assertEquals(DiscoveryJobKey.Decision.RUN, decision(GRADLE, files, path),
                    "changed build logic runs the job again");
        }

        // Contract: the forms in which a settings file names an included build literally.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "includeBuild 'build-logic'\n",
                "includeBuild(\"build-logic\")\n",
                "pluginManagement { includeBuild(\"./build-logic\") }\n",
                "includeBuild('build-logic') { name = 'logic' }\n"})
        @DisplayName("runs the Gradle job for a changed file of an included build a settings file names")
        void runsForANamedIncludedBuild(String settings) {
            var files = gradleFilesWith(settings, INCLUDED_PLUGIN, "build-logic/rules.xml", "other/rules.xml",
                    "other/Tool.java");

            assertAll("the files of the included build",
                    () -> assertEquals(DiscoveryJobKey.Decision.RUN, decision(GRADLE, files, INCLUDED_PLUGIN),
                            "a changed convention plugin runs the job"),
                    () -> assertEquals(DiscoveryJobKey.Decision.RUN, decision(GRADLE, files, "build-logic/rules.xml"),
                            "every file of the build is selected"),
                    () -> assertEquals(DiscoveryJobKey.Decision.REUSE, decision(GRADLE, files, "other/rules.xml"),
                            "a file outside the build is not selected"),
                    () -> assertEquals(DiscoveryJobKey.Decision.REUSE, decision(GRADLE, files, "other/Tool.java"),
                            "a source outside the build is not selected"));
        }

        // Contract: arguments of includeBuild that no reader of the text can resolve.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "includeBuild(logicDirectory)\n",
                "includeBuild(\"build-\" + \"logic\")\n",
                "includeBuild(\"$logic\")\n",
                "includeBuild 'build-logic'\nincludeBuild file('more')\n"})
        @DisplayName("runs the Gradle job for every changed build source where includeBuild has an expression")
        void runsForEveryBuildSourceOfAnExpression(String settings) {
            var sources = List.of("logic/a.gradle", "logic/b.gradle.kts", "logic/C.kt", "logic/D.java",
                    "logic/E.groovy", "logic/f.kts");
            var files = gradleFilesWith(settings, sources.toArray(String[]::new));

            assertAll("the sources an expression can name", sources.stream()
                    .map(source -> () -> assertEquals(DiscoveryJobKey.Decision.RUN, decision(GRADLE, files, source),
                            "a changed build source runs the job")));
        }

        @Test
        @DisplayName("leaves the Gradle job alone for a README.md outside the build logic")
        void readmeOutsideTheBuildLogicIsNoInput() {
            var files = gradleFilesWith("includeBuild(logicDirectory)\nincludeBuild 'build-logic'\n", INCLUDED_PLUGIN);

            assertEquals(DiscoveryJobKey.Decision.REUSE, decision(GRADLE, files, "README.md"),
                    "a README.md outside these trees is no input");
        }

        // Contract: the Groovy command form of a catalog import, with a literal and with expressions.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "versionCatalogs { libs { from files(\"catalog/deps.toml\") } }\n",
                "versionCatalogs { libs { from files('catalog/' + name) } }\n",
                "versionCatalogs { libs { from files(\"$catalogs/deps.toml\") } }\n",
                "versionCatalogs { libs { from layout.rootDirectory.files('catalog/deps.toml') } }\n"})
        @DisplayName("runs the Gradle job for a changed catalog the Groovy form without parentheses imports")
        void runsForACatalogOfTheCommandForm(String settings) {
            var files = gradleFilesWith(settings);

            assertEquals(DiscoveryJobKey.Decision.RUN, decision(GRADLE, files, "catalog/deps.toml"),
                    "a changed catalog runs the job again");
        }

        @Test
        @DisplayName("selects the named catalog alone where the command form names it literally")
        void commandFormWithALiteralSelectsNoOtherCatalog() {
            var files = gradleFilesWith("versionCatalogs { libs { from files('catalog/deps.toml') } }\n", "other.toml");

            assertEquals(DiscoveryJobKey.Decision.REUSE, decision(GRADLE, files, "other.toml"),
                    "a catalog no settings file names is no input");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".mvn/extensions.xml", ".mvn/settings.xml", "child/.mvn/develocity.xml"})
        @DisplayName("runs the Maven job for every changed file directly in a .mvn directory")
        void runsForEveryFileOfTheMavenDirectory(String path) {
            var files = with(mavenFiles(), path, "as recorded");

            assertEquals(DiscoveryJobKey.Decision.RUN, decision(MAVEN, files, path),
                    "a changed Maven configuration runs the job");
        }

        @Test
        @DisplayName("leaves the Maven job alone for a file further below a .mvn directory")
        void fileBelowASubdirectoryOfTheMavenDirectoryIsNoInput() {
            var path = ".mvn/wrapper/maven-wrapper.properties";

            assertEquals(DiscoveryJobKey.Decision.REUSE, decision(MAVEN, with(mavenFiles(), path, "as recorded"), path),
                    "a file of the wrapper is no descriptor");
        }
    }

    @Nested
    @DisplayName("the descriptor set of a build system without a compiled template")
    class EnrolledTemplateDescriptorSet {

        @Test
        @DisplayName("changes the key of an npm job for its own descriptors")
        void changesTheKeyOfAnNpmJob() {
            var npm = ProjectEnrolment.BuildSystem.NPM;
            var template = ProjectEnrolment.Argv.of("run", "discover");
            var files = new LinkedHashMap<String, byte[]>();
            files.put("package.json", bytes("{\"name\":\"app\"}"));
            files.put("README.md", bytes("# app"));
            var key = DiscoveryJobKey.of(npm, files, template, digest(), digest());

            var changed = DiscoveryJobKey.of(npm, with(files, "package.json", "{\"name\":\"other\"}"), template,
                    key.environmentDigest(), key.settingsDigest());

            assertNotEquals(key.descriptorDigest(), changed.descriptorDigest(),
                    "A changed package.json changes an npm job's key");
        }

        @Test
        @DisplayName("ignores a listed path that escapes the listing")
        void ignoresAnEscapingPath() {
            var files = new LinkedHashMap<>(mavenFiles());
            files.put("../outside/pom.xml", bytes("<project><artifactId>outside</artifactId></project>"));
            files.put("/etc/pom.xml", bytes("<project><artifactId>absolute</artifactId></project>"));
            files.put("..", bytes("no directory"));
            var key = DiscoveryJobKey.of(MAVEN, files, mavenTemplate(), digest(), digest());
            var without = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), key.environmentDigest(),
                    key.settingsDigest());

            assertEquals(without.descriptorDigest(), key.descriptorDigest(),
                    "A path outside the listing is no descriptor");
        }
    }

    @Nested
    @DisplayName("the files the set leaves out")
    class FilesOutsideTheSet {

        @Test
        @DisplayName("leaves a catalog no settings file names out of the Gradle set")
        void leavesAnUnnamedCatalogOut() {
            var files = new LinkedHashMap<>(gradleFiles());
            files.put("other.toml", bytes("# a catalog no settings file names\n"));
            var key = DiscoveryJobKey.of(GRADLE, files,
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), digest(), digest());
            var without = DiscoveryJobKey.of(GRADLE, gradleFiles(),
                    DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow(), key.environmentDigest(),
                    key.settingsDigest());

            assertEquals(without.descriptorDigest(), key.descriptorDigest(),
                    "A .toml no settings file names is no Gradle input");
        }

        @Test
        @DisplayName("leaves an XML file that is no pom out of the Maven set")
        void leavesAnOrdinaryXmlOut() {
            var files = new LinkedHashMap<>(mavenFiles());
            files.put("config.xml", bytes("<config/>"));
            var key = DiscoveryJobKey.of(MAVEN, files, mavenTemplate(), digest(), digest());
            var without = DiscoveryJobKey.of(MAVEN, mavenFiles(), mavenTemplate(), key.environmentDigest(),
                    key.settingsDigest());

            assertEquals(without.descriptorDigest(), key.descriptorDigest(),
                    "An .xml that is no pom.xml is no Maven input");
        }
    }

    @Test
    @DisplayName("tells two templates apart that differ only in the module group's boundary")
    void tellsTwoTemplatesApartByTheGroupBoundary() {
        var inside = new ProjectEnrolment.Argv(List.of(
                new ProjectEnrolment.Argv.Literal("dependencies"),
                new ProjectEnrolment.Argv.ModuleGroup(List.of("-p", "{module}", "literal", "tasks"))));
        var outside = new ProjectEnrolment.Argv(List.of(
                new ProjectEnrolment.Argv.Literal("dependencies"),
                new ProjectEnrolment.Argv.ModuleGroup(List.of("-p", "{module}")),
                new ProjectEnrolment.Argv.Literal("literal"),
                new ProjectEnrolment.Argv.Literal("tasks")));

        var insideKey = DiscoveryJobKey.of(MAVEN, mavenFiles(), inside, digest(), digest());
        var outsideKey = DiscoveryJobKey.of(MAVEN, mavenFiles(), outside, insideKey.environmentDigest(),
                insideKey.settingsDigest());

        assertNotEquals(insideKey.templateDigest(), outsideKey.templateDigest(),
                "The module group's boundary is part of the template digest");
    }

    @Test
    @DisplayName("refuses a digest that is not 64 lower-case hexadecimal digits")
    void refusesAMalformedDigest() {
        var valid = digest();
        var exception = assertThrows(IllegalArgumentException.class,
                () -> new DiscoveryJobKey("not-a-digest", valid, valid, valid),
                "A malformed digest is refused");

        assertTrue(exception.getMessage().contains("descriptorDigest"), "The refusal names the digest");
    }
}
