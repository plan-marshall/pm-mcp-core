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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.discovery.DocumentationScan.DocumentedModule;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The live crawl of the modules of a project (Domain Extensions § Live Crawl, Snapshot as Cache).
 * <p>
 * Discovery always crawls the live worktree, including uncommitted descriptors, and reads only what a declaration
 * states literally: the compiled-in parsers of Maven, Gradle, npm and {@code pyproject}, and the file-tree scans of the
 * {@code documentation} and {@code marshall-plugin} modules. The crawl starts no child process of its own; the one git
 * fact it needs, the repository's common directory, is the caller's seam and is not read here. A malformed descriptor
 * is reported for its module with the parse diagnostic and never aborts the remaining modules.
 * <p>
 * The project root is confined through {@link PathConfinement} (R09): a refused path is a
 * {@link ConfinementOutcome} value, never an exception. The descriptor tree hash covers the live descriptor content the
 * crawl read, not {@code HEAD}, and keys the persisted snapshot; the snapshot is a cache, never the gatekeeper, so a
 * module directory on disk is discovered whether or not a snapshot names it.
 *
 * @since 0.1
 */
@UtilityClass
public final class ModuleDiscovery {

    private static final String POM = "pom.xml";
    private static final String SETTINGS_GRADLE = "settings.gradle";
    private static final String SETTINGS_GRADLE_KTS = "settings.gradle.kts";
    private static final String PACKAGE_JSON = "package.json";
    private static final String PYPROJECT = "pyproject.toml";
    private static final String GRADLE_BUILD = "build.gradle";
    private static final String GRADLE_BUILD_KTS = "build.gradle.kts";
    private static final String TSCONFIG = "tsconfig.json";
    private static final String MARKETPLACE_JSON = "marketplace/.claude-plugin/marketplace.json";
    private static final String PLUGIN_JSON = ".claude-plugin/plugin.json";
    private static final String MAIN_JAVA = "src/main/java";
    private static final String TEST_JAVA = "src/test/java";
    private static final String ROOT = ".";

    private static final String MAVEN = "maven";
    private static final String GRADLE = "gradle";
    private static final String NPM = "npm";
    private static final String PYPROJECT_SYSTEM = "pyproject";
    private static final String DOCUMENTATION = "documentation";
    private static final String MARSHALL_PLUGIN = "marshall-plugin";

    private static final Set<String> BUILD_SYSTEMS = Set.of(MAVEN, GRADLE, NPM, PYPROJECT_SYSTEM, DOCUMENTATION,
            MARSHALL_PLUGIN);

    /** The directories a crawl does not descend into: build output, version-control and plan state. */
    private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", ".gradle", ".idea", ".plan", "build",
            "node_modules", "out", "target");

    /**
     * Discovers the modules of a project.
     *
     * @param roots       the workspace roots the project root must lie in
     * @param projectRoot the project root as text, absolute or relative to the enrolled root
     * @return the discovered snapshot, or the confinement refusal
     */
    public static DiscoveryOutcome discover(WorkspaceRoots roots, Path projectRoot) {
        var confinement = PathConfinement.confine(roots, projectRoot.toString());
        if (confinement instanceof ConfinementOutcome.Confined(var root)) {
            return new DiscoveryOutcome.Discovered(crawl(root));
        }
        if (confinement instanceof ConfinementOutcome.Rejected rejected) {
            return new DiscoveryOutcome.Refused(projectRoot.toString(), rejected);
        }
        throw new IllegalStateException("The confinement check answered neither outcome");
    }

    private static ModuleDiscoverySnapshot crawl(Path root) {
        var descriptors = new TreeMap<String, byte[]>();
        var modules = new LinkedHashMap<String, Facts>();
        var diagnostics = new ArrayList<DiscoveryDiagnostic>();
        List<Path> descriptorFiles;
        try {
            descriptorFiles = descriptorFiles(root);
        } catch (DescriptorParseException e) {
            diagnostics.add(new DiscoveryDiagnostic(ROOT, e.getMessage()));
            descriptorFiles = List.of();
        }
        for (var descriptor : descriptorFiles) {
            var path = repositoryPath(root, descriptor);
            var name = descriptor.getFileName().toString();
            try {
                var content = read(descriptor);
                descriptors.put(path, content);
                switch (name) {
                    case POM -> maven(root, descriptor, path, content, modules);
                    case SETTINGS_GRADLE, SETTINGS_GRADLE_KTS ->
                        gradle(root, descriptor.getParent(), path, content, modules);
                    case PACKAGE_JSON -> npm(root, descriptor.getParent(), path, content, modules);
                    case PYPROJECT -> pyproject(root, descriptor.getParent(), path, content, modules);
                    default -> {
                        // A descriptor the crawl does not read here.
                    }
                }
            } catch (DescriptorParseException e) {
                diagnostics.add(new DiscoveryDiagnostic(path, e.getMessage()));
                fallback(root, descriptor.getParent(), modules, buildSystem(name));
            }
        }
        documentation(root, modules, diagnostics);
        marshallPlugins(root, descriptors, modules, diagnostics);
        return new ModuleDiscoverySnapshot(digest(descriptors), values(modules), diagnostics);
    }

    private static void maven(Path root, Path descriptor, String path, byte[] content, Map<String, Facts> modules) {
        var maven = PomDescriptorParser.parse(content, path);
        var files = regularFiles(descriptor.getParent(), List.of(POM));
        if (Files.isDirectory(descriptor.getParent().resolve(MAIN_JAVA))) {
            files.add(MAIN_JAVA);
        }
        if (Files.isDirectory(descriptor.getParent().resolve(TEST_JAVA))) {
            files.add(TEST_JAVA);
        }
        merge(modules, repositoryPath(root, descriptor.getParent()), new ModuleInput(maven.artifactId(),
                maven.packaging(), MAVEN, List.of(), Files.isDirectory(descriptor.getParent().resolve(TEST_JAVA)),
                files));
    }

    private static void gradle(Path root, Path settingsDirectory, String path, byte[] content,
            Map<String, Facts> modules) {
        var settings = GradleDescriptorParser.parse(content, path);
        var directory = settingsDirectory;
        var rootPath = repositoryPath(root, directory);
        merge(modules, rootPath, new ModuleInput(settings.rootProjectName() == null
                        ? moduleName(rootPath) : settings.rootProjectName(), null, GRADLE, List.of(),
                Files.isDirectory(directory.resolve("src/test")), regularFiles(directory,
                List.of(SETTINGS_GRADLE, SETTINGS_GRADLE_KTS, GRADLE_BUILD, GRADLE_BUILD_KTS))));
        for (var included : settings.includedProjects()) {
            var projectDirectory = directory.resolve(included);
            if (Files.isDirectory(projectDirectory)) {
                merge(modules, repositoryPath(root, projectDirectory), new ModuleInput(moduleName(included), null,
                        GRADLE, List.of(), Files.isDirectory(projectDirectory.resolve("src/test")),
                        regularFiles(projectDirectory, List.of(GRADLE_BUILD, GRADLE_BUILD_KTS))));
            }
        }
    }

    private static void npm(Path root, Path directory, String path, byte[] content, Map<String, Facts> modules) {
        var npm = PackageJsonParser.parse(content, path);
        var files = regularFiles(directory, List.of(PACKAGE_JSON, TSCONFIG));
        var rootPath = repositoryPath(root, directory);
        merge(modules, rootPath, new ModuleInput(npm.name() == null ? moduleName(rootPath) : npm.name(), null, NPM,
                npm.declaredDependencies(), hasTestDirectory(directory), files));
    }

    private static void pyproject(Path root, Path directory, String path, byte[] content,
            Map<String, Facts> modules) {
        var pyproject = PyprojectParser.parse(content, directory, path);
        var files = regularFiles(directory, List.of(PYPROJECT));
        files.addAll(pyproject.packageDirectories());
        files.addAll(pyproject.testRoots());
        var rootPath = repositoryPath(root, directory);
        merge(modules, rootPath, new ModuleInput(pyproject.projectName() == null
                        ? moduleName(rootPath) : pyproject.projectName(), null, PYPROJECT_SYSTEM, pyproject.dependencies(),
                !pyproject.testRoots().isEmpty(), files));
    }

    private static void documentation(Path root, Map<String, Facts> modules, List<DiscoveryDiagnostic> diagnostics) {
        try {
            DocumentationScan.scan(root).ifPresent(module -> documentation(module, modules));
        } catch (DescriptorParseException e) {
            diagnostics.add(new DiscoveryDiagnostic("doc", e.getMessage()));
        }
    }

    private static void documentation(DocumentedModule module, Map<String, Facts> modules) {
        var prefix = ROOT.equals(module.documentationRoot()) ? "" : module.documentationRoot() + "/";
        var files = new TreeSet<String>();
        for (var reference : module.componentRefs()) {
            if (prefix.isEmpty()) {
                files.add(reference);
            } else if (reference.startsWith(prefix)) {
                files.add(reference.substring(prefix.length()));
            }
        }
        merge(modules, module.documentationRoot(),
                new ModuleInput(DOCUMENTATION, null, DOCUMENTATION, List.of(), false, files));
    }

    private static void marshallPlugins(Path root, Map<String, byte[]> descriptors, Map<String, Facts> modules,
            List<DiscoveryDiagnostic> diagnostics) {
        var marketplace = root.resolve(MARKETPLACE_JSON);
        var scan = MarshallPluginScan.scan(root);
        diagnostics.addAll(scan.diagnostics());
        if (Files.isRegularFile(marketplace)) {
            try {
                descriptors.put(MARKETPLACE_JSON, read(marketplace));
            } catch (DescriptorParseException e) {
                diagnostics.add(new DiscoveryDiagnostic(MARKETPLACE_JSON, e.getMessage()));
            }
        }
        for (var bundle : scan.bundles()) {
            var manifest = root.resolve(bundle.path()).resolve(PLUGIN_JSON);
            var manifestPath = repositoryPath(root, manifest);
            if (Files.isRegularFile(manifest)) {
                try {
                    descriptors.put(manifestPath, read(manifest));
                } catch (DescriptorParseException e) {
                    diagnostics.add(new DiscoveryDiagnostic(manifestPath, e.getMessage()));
                }
            }
            var files = new TreeSet<String>();
            bundle.skills().forEach(skill -> files.add("skills/" + skill.name()));
            bundle.agents().forEach(agent -> files.add("agents/" + agent.name()));
            bundle.commands().forEach(command -> files.add("commands/" + command.name()));
            merge(modules, bundle.path(), new ModuleInput(bundle.bundleId(), null, MARSHALL_PLUGIN, List.of(), false,
                    files));
        }
    }

    private static List<Path> descriptorFiles(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .filter(path -> !skipped(root, path))
                    .filter(ModuleDiscovery::isDescriptor)
                    .sorted()
                    .toList();
        } catch (IOException | UncheckedIOException e) {
            throw new DescriptorParseException("%s: the project tree is not readable: %s"
                    .formatted(root, e.getMessage()), e);
        }
    }

    private static boolean skipped(Path root, Path path) {
        for (var part : root.relativize(path)) {
            if (SKIPPED_DIRECTORIES.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDescriptor(Path path) {
        var name = path.getFileName().toString();
        return POM.equals(name) || SETTINGS_GRADLE.equals(name) || SETTINGS_GRADLE_KTS.equals(name)
                || PACKAGE_JSON.equals(name) || PYPROJECT.equals(name);
    }

    private static String buildSystem(String descriptorName) {
        return switch (descriptorName) {
            case POM -> MAVEN;
            case SETTINGS_GRADLE, SETTINGS_GRADLE_KTS -> GRADLE;
            case PACKAGE_JSON -> NPM;
            case PYPROJECT -> PYPROJECT_SYSTEM;
            default -> "none";
        };
    }

    private static void fallback(Path root, Path directory, Map<String, Facts> modules, String buildSystem) {
        var path = repositoryPath(root, directory);
        merge(modules, path, new ModuleInput(moduleName(path), null, buildSystem, List.of(), false, new TreeSet<>()));
    }

    private static boolean hasTestDirectory(Path directory) {
        for (var name : List.of("test", "tests", "__tests__", TEST_JAVA)) {
            if (Files.isDirectory(directory.resolve(name))) {
                return true;
            }
        }
        return false;
    }

    private static TreeSet<String> regularFiles(Path directory, List<String> names) {
        var files = new TreeSet<String>();
        for (var name : names) {
            if (Files.isRegularFile(directory.resolve(name))) {
                files.add(name);
            }
        }
        return files;
    }

    private static void merge(Map<String, Facts> modules, String path, ModuleInput input) {
        var moduleId = sanitize(input.moduleId() == null ? moduleName(path) : input.moduleId());
        var facts = modules.computeIfAbsent(path, key -> new Facts(key, moduleId));
        if (facts.packaging == null) {
            facts.packaging = input.packaging();
        }
        if (BUILD_SYSTEMS.contains(input.buildSystem())) {
            facts.buildSystems.add(input.buildSystem());
        }
        facts.declaredDependencies.addAll(input.declaredDependencies());
        facts.testDirectoryPresent |= input.testDirectoryPresent();
        facts.files.addAll(input.files());
    }

    private static List<DiscoveredModuleFacts> values(Map<String, Facts> modules) {
        return modules.values().stream().map(Facts::toFacts).toList();
    }

    private static String digest(Map<String, byte[]> descriptors) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            descriptors.forEach((path, content) -> {
                digest.update(path.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(content);
                digest.update((byte) 0);
            });
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is available on every JVM", e);
        }
    }

    private static String repositoryPath(Path root, Path path) {
        var relative = root.relativize(path).toString().replace('\\', '/');
        return relative.isEmpty() ? ROOT : relative;
    }

    private static String moduleName(String path) {
        var cleaned = ROOT.equals(path) ? "root" : path;
        var slash = cleaned.lastIndexOf('/');
        return slash < 0 ? cleaned : cleaned.substring(slash + 1);
    }

    private static @NonNull String sanitize(String moduleId) {
        var builder = new StringBuilder();
        for (var index = 0; index < moduleId.length(); index++) {
            var character = moduleId.charAt(index);
            builder.append(isIdentifier(character) ? character : '-');
        }
        var start = 0;
        while (start < builder.length() && builder.charAt(start) == '-') {
            start++;
        }
        var sanitized = builder.substring(start);
        if (sanitized.isEmpty() || !Character.isLetterOrDigit(sanitized.charAt(0))) {
            sanitized = "module-" + sanitized;
        }
        return sanitized.length() > 57 ? sanitized.substring(0, 57) : sanitized;
    }

    private static boolean isIdentifier(char character) {
        return Character.isLetterOrDigit(character) || character == '_' || character == '.' || character == '-';
    }

    private static byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new DescriptorParseException("%s: not readable: %s".formatted(file, e.getMessage()), e);
        }
    }

    /** The facts one build system contributes to a module path. */
    @Builder
    private record ModuleInput(@Nullable String moduleId, @Nullable String packaging, String buildSystem,
    List<String> declaredDependencies, boolean testDirectoryPresent, Set<String> files) {
    }

    /** The accumulating facts of one module path, merged across the build systems that attribute it. */
    private static final class Facts {

        private final String path;
        private final @NonNull String moduleId;
        private String packaging;
        private final Set<String> buildSystems = new TreeSet<>();
        private final Set<String> declaredDependencies = new LinkedHashSet<>();
        private boolean testDirectoryPresent;
        private final Set<String> files = new TreeSet<>();

        private Facts(String path, @NonNull String moduleId) {
            this.path = path;
            this.moduleId = moduleId;
        }

        private DiscoveredModuleFacts toFacts() {
            return DiscoveredModuleFacts.builder()
                    .moduleId(moduleId)
                    .path(path)
                    .packaging(packaging)
                    .declaredDependencies(List.copyOf(declaredDependencies))
                    .buildSystems(Set.copyOf(buildSystems))
                    .testDirectoryPresent(testDirectoryPresent)
                    .files(Set.copyOf(files))
                    .build();
        }
    }
}
