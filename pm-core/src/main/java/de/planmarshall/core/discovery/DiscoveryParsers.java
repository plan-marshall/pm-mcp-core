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

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.DiscoveryJobOutput;

/**
 * The compiled discovery parsers of a runtime, each found by its id (Domain Extensions § Catalogues as Data, Build
 * Systems; § Validation).
 * <p>
 * The registry holds the compiled descriptor parser and discovery-job output parser of each build system under the
 * build system's wire name: {@code maven}, {@code gradle}, {@code npm} and {@code pyproject}. An id that is not
 * registered is answered as empty, and a caller refuses it naming the id; there is no default parser.
 *
 * @since 0.1
 */
public final class DiscoveryParsers {

    private static final String MAVEN = "maven";
    private static final String GRADLE = "gradle";
    private static final String NPM = "npm";
    private static final String PYPROJECT = "pyproject";

    private final Map<String, Parser> parsers;

    /**
     * @param parsers the parsers, at most one per id
     * @throws NullPointerException     if the collection, a parser or its id is {@code null}
     * @throws IllegalArgumentException if two parsers share an id
     */
    public DiscoveryParsers(Collection<? extends Parser> parsers) {
        Objects.requireNonNull(parsers, "parsers");
        var byId = new LinkedHashMap<String, Parser>();
        for (var parser : parsers) {
            Objects.requireNonNull(parser, "parser");
            var id = Objects.requireNonNull(parser.id(), "parser id");
            if (byId.putIfAbsent(id, parser) != null) {
                throw new IllegalArgumentException("a second discovery parser is registered under the id '%s'"
                        .formatted(id));
            }
        }
        this.parsers = Collections.unmodifiableMap(byId);
    }

    /** @return the registry of the four compiled discovery parsers */
    public static DiscoveryParsers compiled() {
        return new DiscoveryParsers(List.of(
                new CompiledParser(MAVEN, MavenDiscoveryOutputParser::parse, DiscoveryParsers::mavenMembers,
                        (root, file, path, content, modules, ignored) -> maven(root, file, path, content, modules)),
                new CompiledParser(GRADLE, GradleDiscoveryOutputParser::parse, DiscoveryParsers::gradleMembers,
                        (root, file, path, content, modules, ignored) -> gradle(root, file.getParent(), path, content,
                                modules, ignored)),
                new CompiledParser(NPM, null, DiscoveryParsers::npmMembers,
                        (root, file, path, content, modules, ignored) -> npm(root, file.getParent(), path, content,
                                modules)),
                new CompiledParser(PYPROJECT, null, DiscoveryParsers::pyprojectMembers,
                        (root, file, path, content, modules, ignored) -> pyproject(root, file.getParent(), path,
                                content, modules))));
    }

    /**
     * @param id the id of a discovery parser
     * @return the parser registered under the id; empty if none is
     */
    public Optional<Parser> find(String id) {
        return Optional.ofNullable(parsers.get(id));
    }

    /**
     * @param id the id of a discovery parser
     * @return the parser registered under the id
     * @throws IllegalArgumentException if no parser is registered under the id, naming the id
     */
    public Parser require(String id) {
        var parser = parsers.get(id);
        if (parser == null) {
            throw new IllegalArgumentException("The discovery parser id '%s' is not registered".formatted(id));
        }
        return parser;
    }

    /**
     * @return the registered ids, in the order the parsers were passed
     */
    public Set<String> ids() {
        return parsers.keySet();
    }

    private static void mavenMembers(Path root, ModuleDiscovery.Descriptor descriptor, byte[] content,
            Map<String, Map<String, Set<String>>> members, Collection<ModuleDiscovery.Descriptor> descriptors,
            List<DiscoveryDiagnostic> diagnostics, Set<String> ignored) {
        var pom = PomDescriptorParser.parse(content, descriptor.path());
        var base = descriptor.file().getParent();
        for (var module : pom.modules()) {
            var declared = base.resolve(module).normalize();
            var fileName = declared.getFileName();
            if (fileName == null) {
                diagnostics.add(new DiscoveryDiagnostic(descriptor.path(),
                        "<modules> names '" + module + "', which resolves to the filesystem root, not a module"));
                continue;
            }
            var pomPath = ModuleDiscovery.POM.equals(fileName.toString()) ? declared
                    : declared.resolve(ModuleDiscovery.POM);
            if (pomPath.startsWith(root) && !ModuleDiscovery.isIgnored(root, ignored, pomPath)
                    && Files.exists(pomPath, LinkOption.NOFOLLOW_LINKS)) {
                ModuleDiscovery.addMember(root, members, MAVEN, pomPath.getParent(), descriptor.path());
            }
        }
    }

    private static void gradleMembers(Path root, ModuleDiscovery.Descriptor descriptor, byte[] content,
            Map<String, Map<String, Set<String>>> members, Collection<ModuleDiscovery.Descriptor> descriptors,
            List<DiscoveryDiagnostic> diagnostics, Set<String> ignored) {
        var settings = GradleDescriptorParser.parse(content, descriptor.path());
        for (var included : settings.includedProjects()) {
            if (ignoredInclude(root, descriptor.file().getParent(), included, ignored)) {
                continue;
            }
            ConfinedFiles.canonicalUnder(root, descriptor.file().getParent(), included)
                    .filter(directory -> !ThirdPartyTrees.contains(root, directory))
                    .filter(directory -> !ModuleDiscovery.isIgnored(root, ignored, directory))
                    .ifPresent(directory -> ModuleDiscovery.addMember(root, members, GRADLE, directory,
                            descriptor.path()));
        }
    }

    private static boolean ignoredInclude(Path root, Path settingsDirectory, String included, Set<String> ignored) {
        try {
            return ModuleDiscovery.isIgnored(root, ignored, settingsDirectory.resolve(included).normalize());
        } catch (InvalidPathException _) {
            return true;
        }
    }

    private static void npmMembers(Path root, ModuleDiscovery.Descriptor descriptor, byte[] content,
            Map<String, Map<String, Set<String>>> members, Collection<ModuleDiscovery.Descriptor> descriptors,
            List<DiscoveryDiagnostic> diagnostics, Set<String> ignored) {
        var npm = PackageJsonParser.parse(content, descriptor.path());
        var globs = ModuleDiscovery.admissibleGlobs(npm.workspaces(), descriptor.path(), diagnostics);
        if (globs.isEmpty()) {
            return;
        }
        var base = descriptor.file().getParent();
        for (var candidate : descriptors) {
            var directory = candidate.file().getParent();
            if (ModuleDiscovery.PACKAGE_JSON.equals(candidate.name()) && directory.startsWith(base)
                    && !directory.equals(base) && !ThirdPartyTrees.contains(root, directory)) {
                var relative = base.relativize(directory).toString().replace('\\', '/');
                if (globs.stream().anyMatch(glob -> ModuleDiscovery.matchesGlob(glob, relative))) {
                    ModuleDiscovery.addMember(root, members, NPM, directory, descriptor.path());
                }
            }
        }
    }

    private static void pyprojectMembers(Path root, ModuleDiscovery.Descriptor descriptor, byte[] content,
            Map<String, Map<String, Set<String>>> members, Collection<ModuleDiscovery.Descriptor> descriptors,
            List<DiscoveryDiagnostic> diagnostics, Set<String> ignored) {
        var pyproject = PyprojectParser.parse(content, descriptor.file().getParent(), descriptor.path());
        var globs = ModuleDiscovery.admissibleGlobs(pyproject.members(), descriptor.path(), diagnostics);
        if (globs.isEmpty()) {
            return;
        }
        var base = descriptor.file().getParent();
        for (var candidate : descriptors) {
            var directory = candidate.file().getParent();
            if (ModuleDiscovery.PYPROJECT.equals(candidate.name()) && directory.startsWith(base)
                    && !directory.equals(base) && !ThirdPartyTrees.contains(root, directory)) {
                var relative = base.relativize(directory).toString().replace('\\', '/');
                if (globs.stream().anyMatch(glob -> ModuleDiscovery.matchesGlob(glob, relative))) {
                    ModuleDiscovery.addMember(root, members, PYPROJECT, directory, descriptor.path());
                }
            }
        }
    }

    private static void maven(Path root, Path descriptor, String path, byte[] content,
            Map<String, ModuleDiscovery.Facts> modules) {
        var maven = PomDescriptorParser.parse(content, path);
        var parent = descriptor.getParent();
        var files = ModuleDiscovery.regularFiles(parent, List.of(ModuleDiscovery.POM));
        if (Files.isDirectory(parent.resolve(ModuleDiscovery.MAIN_JAVA))) {
            files.add(ModuleDiscovery.MAIN_JAVA);
        }
        if (Files.isDirectory(parent.resolve(ModuleDiscovery.TEST_JAVA))) {
            files.add(ModuleDiscovery.TEST_JAVA);
        }
        var group = maven.groupId() == null ? maven.parentGroupId() : maven.groupId();
        var coordinate = ModuleDiscovery.coordinate(group, maven.artifactId());
        var parentCoordinate = maven.parentArtifactId() == null ? null
                : ModuleDiscovery.coordinate(maven.parentGroupId(), maven.parentArtifactId());
        ModuleDiscovery.merge(modules, ModuleDiscovery.repositoryPath(root, parent),
                ModuleDiscovery.ModuleInput.builder()
                        .moduleId(maven.artifactId())
                        .packaging(maven.packaging())
                        .buildSystem(MAVEN)
                        .declaredDependencies(List.of())
                        .testDirectoryPresent(Files.isDirectory(parent.resolve(ModuleDiscovery.TEST_JAVA)))
                        .files(files)
                        .coordinates(Map.of(MAVEN, coordinate))
                        .mavenCoordinate(coordinate)
                        .parentCoordinate(parentCoordinate)
                        .descriptorPath(path)
                        .descriptorHash(ModuleDiscovery.hash(content))
                        .build());
    }

    private static void gradle(Path root, Path settingsDirectory, String path, byte[] content,
            Map<String, ModuleDiscovery.Facts> modules, Set<String> ignored) {
        var settings = GradleDescriptorParser.parse(content, path);
        var directory = settingsDirectory;
        var rootPath = ModuleDiscovery.repositoryPath(root, directory);
        ModuleDiscovery.merge(modules, rootPath, ModuleDiscovery.ModuleInput.builder()
                .moduleId(settings.rootProjectName() == null ? ModuleDiscovery.moduleName(rootPath)
                        : settings.rootProjectName())
                .buildSystem(GRADLE)
                .declaredDependencies(List.of())
                .testDirectoryPresent(Files.isDirectory(directory.resolve("src/test")))
                .files(ModuleDiscovery.regularFiles(directory, List.of(ModuleDiscovery.SETTINGS_GRADLE,
                        ModuleDiscovery.SETTINGS_GRADLE_KTS, ModuleDiscovery.GRADLE_BUILD,
                        ModuleDiscovery.GRADLE_BUILD_KTS)))
                .coordinates(Map.of(GRADLE, rootPath))
                .descriptorPath(path)
                .descriptorHash(ModuleDiscovery.hash(content))
                .build());
        for (var included : settings.includedProjects()) {
            if (ignoredInclude(root, directory, included, ignored)) {
                continue;
            }
            var projectDirectory = ConfinedFiles.canonicalUnder(root, directory, included)
                    .filter(candidate -> !ThirdPartyTrees.contains(root, candidate))
                    .filter(candidate -> !ModuleDiscovery.isIgnored(root, ignored, candidate));
            if (projectDirectory.isPresent() && Files.isDirectory(projectDirectory.get())) {
                var projectPath = ModuleDiscovery.repositoryPath(root, projectDirectory.get());
                ModuleDiscovery.merge(modules, projectPath, ModuleDiscovery.ModuleInput.builder()
                        .moduleId(ModuleDiscovery.moduleName(included))
                        .buildSystem(GRADLE)
                        .declaredDependencies(List.of())
                        .testDirectoryPresent(Files.isDirectory(projectDirectory.get().resolve("src/test")))
                        .files(ModuleDiscovery.regularFiles(projectDirectory.get(),
                                List.of(ModuleDiscovery.GRADLE_BUILD, ModuleDiscovery.GRADLE_BUILD_KTS)))
                        .coordinates(Map.of(GRADLE, projectPath))
                        .build());
            }
        }
    }

    private static void npm(Path root, Path directory, String path, byte[] content,
            Map<String, ModuleDiscovery.Facts> modules) {
        var npm = PackageJsonParser.parse(content, path);
        var files = ModuleDiscovery.regularFiles(directory,
                List.of(ModuleDiscovery.PACKAGE_JSON, ModuleDiscovery.TSCONFIG));
        var rootPath = ModuleDiscovery.repositoryPath(root, directory);
        ModuleDiscovery.merge(modules, rootPath, ModuleDiscovery.ModuleInput.builder()
                .moduleId(npm.name() == null ? ModuleDiscovery.moduleName(rootPath) : npm.name())
                .buildSystem(NPM)
                .declaredDependencies(npm.declaredDependencies())
                .testDirectoryPresent(ModuleDiscovery.hasTestDirectory(directory))
                .files(files)
                .coordinates(npm.name() == null ? Map.of() : Map.of(NPM, npm.name()))
                .descriptorPath(path)
                .descriptorHash(ModuleDiscovery.hash(content))
                .build());
    }

    private static void pyproject(Path root, Path directory, String path, byte[] content,
            Map<String, ModuleDiscovery.Facts> modules) {
        var pyproject = PyprojectParser.parse(content, directory, path);
        var files = ModuleDiscovery.regularFiles(directory, List.of(ModuleDiscovery.PYPROJECT));
        files.addAll(pyproject.packageDirectories());
        var testRoots = ModuleDiscovery.existingDirectories(root, directory, pyproject.testRoots());
        files.addAll(testRoots);
        var rootPath = ModuleDiscovery.repositoryPath(root, directory);
        ModuleDiscovery.merge(modules, rootPath, ModuleDiscovery.ModuleInput.builder()
                .moduleId(pyproject.projectName() == null ? ModuleDiscovery.moduleName(rootPath)
                        : pyproject.projectName())
                .buildSystem(PYPROJECT)
                .declaredDependencies(pyproject.dependencies())
                .testDirectoryPresent(!testRoots.isEmpty())
                .files(files)
                .coordinates(pyproject.projectName() == null ? Map.of()
                        : Map.of(PYPROJECT, pyproject.projectName()))
                .descriptorPath(path)
                .descriptorHash(ModuleDiscovery.hash(content))
                .build());
    }

    /** A compiled discovery parser by its id. */
    public interface Parser {

        /** @return the id of the parser, the build system's wire name */
        String id();

        /**
         * @param output the discovery job's text output
         * @return the parsed output per module; empty for a build system whose discovery is a pure descriptor parse
         */
        Optional<Map<String, DiscoveryJobOutput>> parseOutput(String output);

        /**
         * Reads the reactor members the descriptor declares into {@code members}.
         *
         * @param root        the project root
         * @param descriptor  the descriptor file
         * @param content     the descriptor content
         * @param members     the reactor members accumulated by build system id
         * @param descriptors every descriptor of the crawl
         * @param diagnostics the crawl's diagnostics
         * @param ignored     the git-ignored paths of the project, never module roots
         */
        void reactorMembers(Path root, ModuleDiscovery.Descriptor descriptor, byte[] content,
                Map<String, Map<String, Set<String>>> members, Collection<ModuleDiscovery.Descriptor> descriptors,
                List<DiscoveryDiagnostic> diagnostics, Set<String> ignored);

        /**
         * Reads one descriptor into the module facts it declares.
         *
         * @param root           the project root
         * @param descriptorFile the descriptor file
         * @param path           the descriptor's repository-relative path
         * @param content        the descriptor content
         * @param modules        the module facts accumulated by path
         * @param ignored        the git-ignored paths of the project, never module roots
         */
        void parseModule(Path root, Path descriptorFile, String path, byte[] content,
                Map<String, ModuleDiscovery.Facts> modules, Set<String> ignored);
    }

    @FunctionalInterface
    private interface OutputParse {
        Map<String, DiscoveryJobOutput> parse(String output);
    }

    @FunctionalInterface
    private interface ReactorMembers {
        void read(Path root, ModuleDiscovery.Descriptor descriptor, byte[] content,
                Map<String, Map<String, Set<String>>> members, Collection<ModuleDiscovery.Descriptor> descriptors,
                List<DiscoveryDiagnostic> diagnostics, Set<String> ignored);
    }

    @FunctionalInterface
    private interface ModuleParse {
        void read(Path root, Path descriptorFile, String path, byte[] content,
                Map<String, ModuleDiscovery.Facts> modules, Set<String> ignored);
    }

    @Builder
    private record CompiledParser(String id, @Nullable OutputParse output,
    ReactorMembers members, ModuleParse parse) implements Parser {

        @Override
        public Optional<Map<String, DiscoveryJobOutput>> parseOutput(String output) {
            return this.output == null ? Optional.empty() : Optional.of(this.output.parse(output));
        }

        @Override
        public void reactorMembers(Path root, ModuleDiscovery.Descriptor descriptor, byte[] content,
                Map<String, Map<String, Set<String>>> members, Collection<ModuleDiscovery.Descriptor> descriptors,
                List<DiscoveryDiagnostic> diagnostics, Set<String> ignored) {
            this.members.read(root, descriptor, content, members, descriptors, diagnostics, ignored);
        }

        @Override
        public void parseModule(Path root, Path descriptorFile, String path, byte[] content,
                Map<String, ModuleDiscovery.Facts> modules, Set<String> ignored) {
            this.parse.read(root, descriptorFile, path, content, modules, ignored);
        }
    }
}
