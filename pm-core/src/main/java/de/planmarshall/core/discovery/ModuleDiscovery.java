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
import lombok.experimental.UtilityClass;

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

    private static final Set<String> BUILD_SYSTEMS = Set.of("maven", "gradle", "npm", "pyproject", "documentation",
            "marshall-plugin");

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
        if (confinement instanceof ConfinementOutcome.Rejected rejected) {
            return new DiscoveryOutcome.Refused(projectRoot.toString(), rejected);
        }
        var root = ((ConfinementOutcome.Confined) confinement).path();
        return new DiscoveryOutcome.Discovered(crawl(root));
    }

    private static ModuleDiscoverySnapshot crawl(Path root) {
        var descriptors = new TreeMap<String, byte[]>();
        var modules = new LinkedHashMap<String, Facts>();
        var diagnostics = new ArrayList<DiscoveryDiagnostic>();
        for (var descriptor : descriptorFiles(root)) {
            var path = repositoryPath(root, descriptor);
            var content = read(descriptor);
            descriptors.put(path, content);
            var name = descriptor.getFileName().toString();
            try {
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
        marshallPlugins(root, descriptors, modules);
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
        merge(modules, repositoryPath(root, descriptor.getParent()), maven.artifactId(), maven.packaging(), "maven",
                List.of(), Files.isDirectory(descriptor.getParent().resolve(TEST_JAVA)), files);
    }

    private static void gradle(Path root, Path settingsDirectory, String path, byte[] content,
            Map<String, Facts> modules) {
        var settings = GradleDescriptorParser.parse(content, path);
        var directory = settingsDirectory;
        merge(modules, repositoryPath(root, directory), settings.rootProjectName() == null
                        ? moduleName(repositoryPath(root, directory)) : settings.rootProjectName(), null, "gradle", List.of(),
                Files.isDirectory(directory.resolve("src/test")), regularFiles(directory,
                List.of(SETTINGS_GRADLE, SETTINGS_GRADLE_KTS, GRADLE_BUILD, GRADLE_BUILD_KTS)));
        for (var included : settings.includedProjects()) {
            var projectDirectory = directory.resolve(included);
            merge(modules, repositoryPath(root, projectDirectory), moduleName(included), null, "gradle", List.of(),
                    Files.isDirectory(projectDirectory.resolve("src/test")), regularFiles(projectDirectory,
                    List.of(GRADLE_BUILD, GRADLE_BUILD_KTS)));
        }
    }

    private static void npm(Path root, Path directory, String path, byte[] content, Map<String, Facts> modules) {
        var npm = PackageJsonParser.parse(content, path);
        var files = regularFiles(directory, List.of(PACKAGE_JSON, TSCONFIG));
        merge(modules, repositoryPath(root, directory), npm.name() == null
                        ? moduleName(repositoryPath(root, directory)) : npm.name(), null, "npm",
                npm.declaredDependencies(), files.contains(TSCONFIG), files);
        for (var member : workspaceMembers(directory, npm.workspaces())) {
            if (Files.isRegularFile(member.resolve(PACKAGE_JSON))) {
                var memberPath = repositoryPath(root, member.resolve(PACKAGE_JSON));
                var memberDescriptor = PackageJsonParser.parse(read(member.resolve(PACKAGE_JSON)), memberPath);
                merge(modules, repositoryPath(root, member), memberDescriptor.name() == null
                                ? moduleName(repositoryPath(root, member)) : memberDescriptor.name(), null, "npm",
                        memberDescriptor.declaredDependencies(), Files.isRegularFile(member.resolve(TSCONFIG)),
                        regularFiles(member, List.of(PACKAGE_JSON, TSCONFIG)));
            }
        }
    }

    private static void pyproject(Path root, Path directory, String path, byte[] content,
            Map<String, Facts> modules) {
        var pyproject = PyprojectParser.parse(content, directory, path);
        var files = regularFiles(directory, List.of(PYPROJECT));
        files.addAll(pyproject.packageDirectories());
        files.addAll(pyproject.testRoots());
        merge(modules, repositoryPath(root, directory), pyproject.projectName() == null
                        ? moduleName(repositoryPath(root, directory)) : pyproject.projectName(), null, "pyproject",
                pyproject.dependencies(), !pyproject.testRoots().isEmpty(), files);
    }

    private static void documentation(Path root, Map<String, Facts> modules, List<DiscoveryDiagnostic> diagnostics) {
        try {
            DocumentationScan.scan(root).ifPresent(module -> documentation(module, modules));
        } catch (DescriptorParseException e) {
            diagnostics.add(new DiscoveryDiagnostic("doc", e.getMessage()));
        }
    }

    private static void documentation(DocumentedModule module, Map<String, Facts> modules) {
        var files = new TreeSet<>(module.componentRefs());
        merge(modules, module.documentationRoot(), "documentation", null, "documentation", List.of(), false, files);
    }

    private static void marshallPlugins(Path root, Map<String, byte[]> descriptors, Map<String, Facts> modules) {
        var marketplace = root.resolve(MARKETPLACE_JSON);
        if (Files.isRegularFile(marketplace)) {
            descriptors.put(MARKETPLACE_JSON, read(marketplace));
        }
        for (var bundle : MarshallPluginScan.scan(root)) {
            var manifest = root.resolve(bundle.path()).resolve(PLUGIN_JSON);
            if (Files.isRegularFile(manifest)) {
                descriptors.put(repositoryPath(root, manifest), read(manifest));
            }
            var files = new TreeSet<String>();
            bundle.skills().forEach(skill -> files.add("skills/" + skill.name()));
            bundle.agents().forEach(agent -> files.add("agents/" + agent.name()));
            bundle.commands().forEach(command -> files.add("commands/" + command.name()));
            merge(modules, bundle.path(), bundle.bundleId(), null, "marshall-plugin", bundle.componentRefs(), false,
                    files);
        }
    }

    private static List<Path> descriptorFiles(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .filter(path -> !skipped(root, path))
                    .filter(ModuleDiscovery::isDescriptor)
                    .sorted()
                    .toList();
        } catch (IOException e) {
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
            case POM -> "maven";
            case SETTINGS_GRADLE, SETTINGS_GRADLE_KTS -> "gradle";
            case PACKAGE_JSON -> "npm";
            case PYPROJECT -> "pyproject";
            default -> "none";
        };
    }

    private static void fallback(Path root, Path directory, Map<String, Facts> modules, String buildSystem) {
        var path = repositoryPath(root, directory);
        merge(modules, path, moduleName(path), null, buildSystem, List.of(), false, new TreeSet<>());
    }

    private static List<Path> workspaceMembers(Path directory, List<String> workspaces) {
        var members = new ArrayList<Path>();
        for (var workspace : workspaces) {
            var cleaned = workspace.endsWith("/") ? workspace.substring(0, workspace.length() - 1) : workspace;
            if (cleaned.endsWith("/*")) {
                members.addAll(children(directory.resolve(cleaned.substring(0, cleaned.length() - 2))));
            } else if (!cleaned.isBlank()) {
                members.add(directory.resolve(cleaned).normalize());
            }
        }
        return members;
    }

    private static List<Path> children(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> children = Files.list(directory)) {
            return children.filter(Files::isDirectory).sorted().toList();
        } catch (IOException _) {
            return List.of();
        }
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

    private static void merge(Map<String, Facts> modules, String path, String moduleId, String packaging,
            String buildSystem, List<String> declaredDependencies, boolean testDirectoryPresent,
            Set<String> files) {
        var facts = modules.computeIfAbsent(path, key -> new Facts(key));
        if (facts.moduleId == null) {
            facts.moduleId = sanitize(moduleId == null ? moduleName(path) : moduleId);
        }
        if (facts.packaging == null) {
            facts.packaging = packaging;
        }
        if (BUILD_SYSTEMS.contains(buildSystem)) {
            facts.buildSystems.add(buildSystem);
        }
        facts.declaredDependencies.addAll(declaredDependencies);
        facts.testDirectoryPresent |= testDirectoryPresent;
        facts.files.addAll(files);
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

    private static String sanitize(String moduleId) {
        var sanitized = moduleId.replaceAll("[^A-Za-z0-9_.-]", "-").replaceAll("^[-]+", "");
        if (sanitized.isEmpty() || !Character.isLetterOrDigit(sanitized.charAt(0))) {
            sanitized = "module-" + sanitized;
        }
        return sanitized.length() > 57 ? sanitized.substring(0, 57) : sanitized;
    }

    private static byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new DescriptorParseException("%s: not readable: %s".formatted(file, e.getMessage()), e);
        }
    }

    /** The accumulating facts of one module path, merged across the build systems that attribute it. */
    private static final class Facts {

        private final String path;
        private String moduleId;
        private String packaging;
        private final Set<String> buildSystems = new TreeSet<>();
        private final Set<String> declaredDependencies = new LinkedHashSet<>();
        private boolean testDirectoryPresent;
        private final Set<String> files = new TreeSet<>();

        private Facts(String path) {
            this.path = path;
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
