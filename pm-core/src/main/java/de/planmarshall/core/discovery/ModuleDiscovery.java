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

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;
import lombok.experimental.UtilityClass;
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

    /** The prefix of a read-failure diagnostic. */
    private static final String NOT_READABLE = "not readable: ";

    /** The largest descriptor the crawl reads, in bytes. */
    static final long MAX_DESCRIPTOR_BYTES = 1024L * 1024;

    /** The digest algorithm of every hash of the crawl. */
    private static final String SHA_256 = "SHA-256";

    /** The largest number of path segments a workspace glob may declare. */
    private static final int MAX_GLOB_SEGMENTS = 64;

    private static final String MAVEN = "maven";
    private static final String GRADLE = "gradle";
    private static final String NPM = "npm";
    private static final String PYPROJECT_SYSTEM = "pyproject";
    private static final String DOCUMENTATION = "documentation";
    private static final String MARSHALL_PLUGIN = "marshall-plugin";

    /** The descriptor file names the crawl reads, mapped to the build system each attributes. */
    private static final Map<String, String> DESCRIPTORS = Map.of(POM, MAVEN, SETTINGS_GRADLE, GRADLE,
            SETTINGS_GRADLE_KTS, GRADLE, PACKAGE_JSON, NPM, PYPROJECT, PYPROJECT_SYSTEM);

    /** The directories a crawl never descends into: version control and plan state. */
    private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", ".gradle", ".idea", ".plan");

    /** The build-output directories whose descriptors are only modules when a reactor names them. */
    private static final Set<String> BUILD_OUTPUT_DIRECTORIES = Set.of("build", "out", "target");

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
        var diagnostics = new ArrayList<DiscoveryDiagnostic>();
        if (ThirdPartyTrees.contains(root, root)) {
            diagnostics.add(new DiscoveryDiagnostic(ROOT, "the project root is a third-party tree"));
            return new ModuleDiscoverySnapshot(digest(Map.of(), Set.of()), List.of(), diagnostics);
        }
        var descriptors = descriptors(root, diagnostics);
        var readable = readable(root, descriptors, diagnostics);
        var reactor = reactorMembers(root, readable.contents(), descriptors, diagnostics);
        var modulePaths = modulePaths(root, descriptors, readable, reactor, diagnostics);
        var modules = new LinkedHashMap<String, Facts>();
        var treeDescriptors = new TreeMap<String, byte[]>();
        var refusedDescriptors = new TreeSet<String>();
        for (var entry : readable.contents().entrySet()) {
            if (!modulePaths.contains(entry.getKey())) {
                continue;
            }
            var descriptor = descriptors.get(entry.getKey());
            treeDescriptors.put(entry.getKey(), entry.getValue());
            parse(root, descriptor.file(), descriptor.path(), descriptor.name(), entry.getValue(), modules, diagnostics);
        }
        for (var descriptor : descriptors.values()) {
            if (!modulePaths.contains(descriptor.path()) || readable.contents().containsKey(descriptor.path())) {
                continue;
            }
            refusedDescriptors.add(descriptor.path());
            diagnostics.add(new DiscoveryDiagnostic(descriptor.path(),
                    "the descriptor is not a readable regular file inside the project root, or is larger than %d bytes"
                            .formatted(MAX_DESCRIPTOR_BYTES)));
            fallback(root, descriptor.file().getParent(), modules, buildSystem(descriptor.name()), null, null);
        }
        documentation(root, modules, diagnostics);
        marshallPlugins(root, treeDescriptors, refusedDescriptors, modules, diagnostics);
        return new ModuleDiscoverySnapshot(digest(treeDescriptors, refusedDescriptors), values(modules), diagnostics);
    }

    private static Map<String, Descriptor> descriptors(Path root, List<DiscoveryDiagnostic> diagnostics) {
        List<Path> descriptorFiles;
        try {
            descriptorFiles = descriptorFiles(root, diagnostics);
        } catch (DescriptorParseException e) {
            diagnostics.add(new DiscoveryDiagnostic(ROOT, e.getMessage()));
            return Map.of();
        }
        var descriptors = new LinkedHashMap<String, Descriptor>();
        for (var file : descriptorFiles) {
            var path = repositoryPath(root, file);
            if (path.isBlank()) {
                diagnostics.add(new DiscoveryDiagnostic(file.toString(),
                        "the module path is not representable in the snapshot"));
            } else {
                descriptors.put(path, new Descriptor(file, path, file.getFileName().toString()));
            }
        }
        return descriptors;
    }

    private static Readable readable(Path root, Map<String, Descriptor> descriptors,
            List<DiscoveryDiagnostic> diagnostics) {
        var contents = new LinkedHashMap<String, byte[]>();
        var thirdParty = new TreeSet<String>();
        descriptors.forEach((path, descriptor) -> {
            var canonical = ConfinedFiles.canonicalUnder(root, descriptor.file());
            if (canonical.isPresent() && ThirdPartyTrees.contains(root, canonical.get())) {
                thirdParty.add(path);
                diagnostics.add(new DiscoveryDiagnostic(path,
                        "the descriptor resolves into a third-party tree"));
            } else {
                ConfinedFiles.readBounded(root, descriptor.file(), MAX_DESCRIPTOR_BYTES)
                        .ifPresent(content -> contents.put(path, content));
            }
        });
        return new Readable(contents, thirdParty);
    }

    private static Set<String> modulePaths(Path root, Map<String, Descriptor> descriptors, Readable readable,
            Reactor reactor, List<DiscoveryDiagnostic> diagnostics) {
        var paths = new TreeSet<String>();
        for (var descriptor : descriptors.values()) {
            if (readable.thirdParty().contains(descriptor.path())) {
                continue;
            }
            var buildSystem = buildSystem(descriptor.name());
            if (isModule(root, descriptor.file(), buildSystem, reactor)) {
                paths.add(descriptor.path());
            } else {
                diagnostics.add(new DiscoveryDiagnostic(descriptor.path(),
                        exclusionMessage(root, descriptor.file(), buildSystem)));
                var failure = reactor.failures().get(descriptor.path());
                if (failure != null) {
                    diagnostics.add(new DiscoveryDiagnostic(descriptor.path(), failure));
                }
                if (!readable.contents().containsKey(descriptor.path())) {
                    diagnostics.add(new DiscoveryDiagnostic(descriptor.path(),
                            "the descriptor is not a readable regular file inside the project root, or is larger than %d bytes"
                                    .formatted(MAX_DESCRIPTOR_BYTES)));
                }
            }
        }
        return paths;
    }

    /**
     * The module set rule of the specification: a descriptor is a module when a reactor of its own build system names
     * it, or when no ancestor directory up to the project root holds a descriptor of the same build system. A
     * descriptor below build output is a module only when a reactor names it.
     */
    private static boolean isModule(Path root, Path descriptor, String buildSystem, Reactor reactor) {
        var directory = descriptor.getParent();
        if (reactor.members().getOrDefault(buildSystem, Set.of()).contains(repositoryPath(root, directory))) {
            return true;
        }
        if (isBelowBuildOutput(root, directory)) {
            return false;
        }
        for (var ancestor = directory.getParent(); ancestor != null && ancestor.startsWith(root);
             ancestor = ancestor.getParent()) {
            if (holdsDescriptor(root, ancestor, buildSystem, reactor.unusable())) {
                return false;
            }
        }
        return true;
    }

    private static boolean holdsDescriptor(Path root, Path directory, String buildSystem, Set<String> unusable) {
        for (var name : descriptorNames(buildSystem)) {
            var descriptor = directory.resolve(name);
            if (Files.isRegularFile(descriptor) && !unusable.contains(repositoryPath(root, descriptor))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> descriptorNames(String buildSystem) {
        return DESCRIPTORS.entrySet().stream()
                .filter(entry -> entry.getValue().equals(buildSystem))
                .map(Map.Entry::getKey)
                .toList();
    }

    private static boolean isBelowBuildOutput(Path root, Path directory) {
        for (var segment : root.relativize(directory)) {
            if (BUILD_OUTPUT_DIRECTORIES.contains(segment.toString())) {
                return true;
            }
        }
        return false;
    }

    private static String exclusionMessage(Path root, Path descriptor, String buildSystem) {
        if (isBelowBuildOutput(root, descriptor.getParent())) {
            return "the descriptor lies below build output and no reactor names it";
        }
        return "the descriptor is not a module: no reactor of its build system names it, and an ancestor "
                + "directory holds a %s descriptor".formatted(buildSystem);
    }

    private static Reactor reactorMembers(Path root, Map<String, byte[]> readable, Map<String, Descriptor> descriptors,
            List<DiscoveryDiagnostic> diagnostics) {
        var members = new TreeMap<String, Set<String>>();
        var unusable = new TreeSet<String>(descriptors.keySet());
        unusable.removeAll(readable.keySet());
        var failures = new TreeMap<String, String>();
        for (var entry : readable.entrySet()) {
            var descriptor = descriptors.get(entry.getKey());
            try {
                switch (buildSystem(descriptor.name())) {
                    case MAVEN -> mavenMembers(root, descriptor, entry.getValue(), members, diagnostics);
                    case GRADLE -> gradleMembers(root, descriptor, entry.getValue(), members);
                    case NPM -> npmMembers(root, descriptor, entry.getValue(), members, descriptors.values(), diagnostics);
                    case PYPROJECT_SYSTEM -> pyprojectMembers(root, descriptor, entry.getValue(), members,
                            descriptors.values(), diagnostics);
                    default -> {
                        // A descriptor that is no reactor of the crawl.
                    }
                }
            } catch (DescriptorParseException e) {
                // The parse failure is reported at the descriptor's own turn; a malformed reactor names no module,
                // so its subtree is decided by the independent-roots leg and its modules are still discovered.
                unusable.add(descriptor.path());
                failures.put(descriptor.path(), e.getMessage());
            }
        }
        return new Reactor(members, unusable, failures);
    }

    private static void mavenMembers(Path root, Descriptor descriptor, byte[] content, Map<String, Set<String>> members,
            List<DiscoveryDiagnostic> diagnostics) {
        var pom = PomDescriptorParser.parse(content, descriptor.path());
        var base = descriptor.file().getParent();
        for (var module : pom.modules()) {
            var declared = base.resolve(module).normalize();
            var fileName = declared.getFileName();
            if (fileName == null) {
                // A name of '/' or '/..' resolves to the filesystem root, which has no file name and no module below it.
                diagnostics.add(new DiscoveryDiagnostic(descriptor.path(),
                        "<modules> names '" + module + "', which resolves to the filesystem root, not a module"));
                continue;
            }
            var pomPath = POM.equals(fileName.toString()) ? declared : declared.resolve(POM);
            if (pomPath.startsWith(root) && Files.exists(pomPath, LinkOption.NOFOLLOW_LINKS)) {
                addMember(root, members, MAVEN, pomPath.getParent());
            }
        }
    }

    private static void gradleMembers(Path root, Descriptor descriptor, byte[] content,
            Map<String, Set<String>> members) {
        var settings = GradleDescriptorParser.parse(content, descriptor.path());
        for (var included : settings.includedProjects()) {
            ConfinedFiles.canonicalUnder(root, descriptor.file().getParent(), included)
                    .filter(directory -> !ThirdPartyTrees.contains(root, directory))
                    .ifPresent(directory -> addMember(root, members, GRADLE, directory));
        }
    }

    private static void npmMembers(Path root, Descriptor descriptor, byte[] content, Map<String, Set<String>> members,
            Collection<Descriptor> descriptors, List<DiscoveryDiagnostic> diagnostics) {
        var npm = PackageJsonParser.parse(content, descriptor.path());
        var globs = admissibleGlobs(npm.workspaces(), descriptor.path(), diagnostics);
        if (globs.isEmpty()) {
            return;
        }
        var base = descriptor.file().getParent();
        for (var candidate : descriptors) {
            var directory = candidate.file().getParent();
            if (PACKAGE_JSON.equals(candidate.name()) && directory.startsWith(base) && !directory.equals(base)
                    && !ThirdPartyTrees.contains(root, directory)) {
                var relative = base.relativize(directory).toString().replace('\\', '/');
                if (globs.stream().anyMatch(glob -> matchesGlob(glob, relative))) {
                    addMember(root, members, NPM, directory);
                }
            }
        }
    }

    private static void pyprojectMembers(Path root, Descriptor descriptor, byte[] content,
            Map<String, Set<String>> members, Collection<Descriptor> descriptors,
            List<DiscoveryDiagnostic> diagnostics) {
        var pyproject = PyprojectParser.parse(content, descriptor.file().getParent(), descriptor.path());
        var globs = admissibleGlobs(pyproject.members(), descriptor.path(), diagnostics);
        if (globs.isEmpty()) {
            return;
        }
        var base = descriptor.file().getParent();
        for (var candidate : descriptors) {
            var directory = candidate.file().getParent();
            if (PYPROJECT.equals(candidate.name()) && directory.startsWith(base) && !directory.equals(base)
                    && !ThirdPartyTrees.contains(root, directory)) {
                var relative = base.relativize(directory).toString().replace('\\', '/');
                if (globs.stream().anyMatch(glob -> matchesGlob(glob, relative))) {
                    addMember(root, members, PYPROJECT_SYSTEM, directory);
                }
            }
        }
    }

    private static List<String> admissibleGlobs(List<String> globs, String path,
            List<DiscoveryDiagnostic> diagnostics) {
        var admissible = new ArrayList<String>();
        for (var glob : globs) {
            if (glob.split("/").length > MAX_GLOB_SEGMENTS) {
                diagnostics.add(new DiscoveryDiagnostic(path,
                        "the workspace glob exceeds the %d segments of a glob".formatted(MAX_GLOB_SEGMENTS)));
            } else {
                admissible.add(glob);
            }
        }
        return admissible;
    }

    private static void addMember(Path root, Map<String, Set<String>> members, String buildSystem, Path directory) {
        members.computeIfAbsent(buildSystem, key -> new TreeSet<>()).add(repositoryPath(root, directory));
    }

    /**
     * @param glob a workspace member glob, where {@code *} matches one path segment and {@code **} any number of them;
     *             a leading {@code ./} and a trailing {@code /} are the spelling, not part of the pattern
     * @param path a directory path relative to the workspace root, without a leading {@code ./}
     * @return whether the glob matches the whole path
     */
    static boolean matchesGlob(String glob, String path) {
        var normalized = glob.replace('\\', '/');
        if (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        if (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        var pattern = normalized.split("/");
        var segments = path.split("/");
        return matchesSegments(pattern, segments, new byte[pattern.length + 1][segments.length + 1], 0, 0);
    }

    private static boolean matchesSegments(String[] pattern, String[] segments, byte[][] memo, int patternIndex,
            int segmentIndex) {
        if (patternIndex == pattern.length) {
            return segmentIndex == segments.length;
        }
        if (memo[patternIndex][segmentIndex] != 0) {
            return memo[patternIndex][segmentIndex] == 1;
        }
        var result = false;
        if ("**".equals(pattern[patternIndex])) {
            var start = patternIndex == pattern.length - 1 ? segmentIndex + 1 : segmentIndex;
            for (var skip = start; skip <= segments.length && !result; skip++) {
                result = matchesSegments(pattern, segments, memo, patternIndex + 1, skip);
            }
        } else if (segmentIndex < segments.length) {
            result = wildcardSegment(pattern[patternIndex], segments[segmentIndex])
                    && matchesSegments(pattern, segments, memo, patternIndex + 1, segmentIndex + 1);
        }
        memo[patternIndex][segmentIndex] = (byte) (result ? 1 : 2);
        return result;
    }

    /**
     * @param pattern one path segment of a workspace glob, where {@code *} matches any run of characters and {@code ?}
     *                one character
     * @param segment one path segment of the candidate
     * @return whether the pattern matches the whole segment, in bounded time and without a regular expression
     */
    private static boolean wildcardSegment(String pattern, String segment) {
        int patternIndex = 0;
        int segmentIndex = 0;
        int star = -1;
        int mark = 0;
        while (segmentIndex < segment.length()) {
            if (patternIndex < pattern.length() && pattern.charAt(patternIndex) == '*') {
                star = patternIndex++;
                mark = segmentIndex;
            } else if (patternIndex < pattern.length() && (pattern.charAt(patternIndex) == '?'
                    || pattern.charAt(patternIndex) == segment.charAt(segmentIndex))) {
                patternIndex++;
                segmentIndex++;
            } else if (star >= 0) {
                patternIndex = star + 1;
                segmentIndex = ++mark;
            } else {
                return false;
            }
        }
        while (patternIndex < pattern.length() && pattern.charAt(patternIndex) == '*') {
            patternIndex++;
        }
        return patternIndex == pattern.length();
    }

    private static void parse(Path root, Path descriptor, String path, String name, byte[] content,
            Map<String, Facts> modules, List<DiscoveryDiagnostic> diagnostics) {
        try {
            switch (buildSystem(name)) {
                case MAVEN -> maven(root, descriptor, path, content, modules);
                case GRADLE -> gradle(root, descriptor.getParent(), path, content, modules);
                case NPM -> npm(root, descriptor.getParent(), path, content, modules);
                case PYPROJECT_SYSTEM -> pyproject(root, descriptor.getParent(), path, content, modules);
                default -> {
                    // A descriptor the crawl does not read here.
                }
            }
        } catch (DescriptorParseException e) {
            diagnostics.add(new DiscoveryDiagnostic(path, e.getMessage()));
            fallback(root, descriptor.getParent(), modules, buildSystem(name), path, content);
        }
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
        var group = maven.groupId() == null ? maven.parentGroupId() : maven.groupId();
        var coordinate = coordinate(group, maven.artifactId());
        var parentCoordinate = maven.parentArtifactId() == null ? null
                : coordinate(maven.parentGroupId(), maven.parentArtifactId());
        merge(modules, repositoryPath(root, descriptor.getParent()), ModuleInput.builder()
                .moduleId(maven.artifactId())
                .packaging(maven.packaging())
                .buildSystem(MAVEN)
                .declaredDependencies(List.of())
                .testDirectoryPresent(Files.isDirectory(descriptor.getParent().resolve(TEST_JAVA)))
                .files(files)
                .coordinates(Map.of(MAVEN, coordinate))
                .mavenCoordinate(coordinate)
                .parentCoordinate(parentCoordinate)
                .descriptorPath(path)
                .descriptorHash(hash(content))
                .build());
    }

    private static void gradle(Path root, Path settingsDirectory, String path, byte[] content,
            Map<String, Facts> modules) {
        var settings = GradleDescriptorParser.parse(content, path);
        var directory = settingsDirectory;
        var rootPath = repositoryPath(root, directory);
        merge(modules, rootPath, ModuleInput.builder()
                .moduleId(settings.rootProjectName() == null ? moduleName(rootPath) : settings.rootProjectName())
                .buildSystem(GRADLE)
                .declaredDependencies(List.of())
                .testDirectoryPresent(Files.isDirectory(directory.resolve("src/test")))
                .files(regularFiles(directory, List.of(SETTINGS_GRADLE, SETTINGS_GRADLE_KTS, GRADLE_BUILD,
                        GRADLE_BUILD_KTS)))
                .coordinates(Map.of(GRADLE, rootPath))
                .descriptorPath(path)
                .descriptorHash(hash(content))
                .build());
        for (var included : settings.includedProjects()) {
            var projectDirectory = ConfinedFiles.canonicalUnder(root, directory, included)
                    .filter(candidate -> !ThirdPartyTrees.contains(root, candidate));
            if (projectDirectory.isPresent() && Files.isDirectory(projectDirectory.get())) {
                var projectPath = repositoryPath(root, projectDirectory.get());
                merge(modules, projectPath, ModuleInput.builder()
                        .moduleId(moduleName(included))
                        .buildSystem(GRADLE)
                        .declaredDependencies(List.of())
                        .testDirectoryPresent(Files.isDirectory(projectDirectory.get().resolve("src/test")))
                        .files(regularFiles(projectDirectory.get(), List.of(GRADLE_BUILD, GRADLE_BUILD_KTS)))
                        .coordinates(Map.of(GRADLE, projectPath))
                        .build());
            }
        }
    }

    private static void npm(Path root, Path directory, String path, byte[] content, Map<String, Facts> modules) {
        var npm = PackageJsonParser.parse(content, path);
        var files = regularFiles(directory, List.of(PACKAGE_JSON, TSCONFIG));
        var rootPath = repositoryPath(root, directory);
        merge(modules, rootPath, ModuleInput.builder()
                .moduleId(npm.name() == null ? moduleName(rootPath) : npm.name())
                .buildSystem(NPM)
                .declaredDependencies(npm.declaredDependencies())
                .testDirectoryPresent(hasTestDirectory(directory))
                .files(files)
                .coordinates(npm.name() == null ? Map.of() : Map.of(NPM, npm.name()))
                .descriptorPath(path)
                .descriptorHash(hash(content))
                .build());
    }

    private static void pyproject(Path root, Path directory, String path, byte[] content,
            Map<String, Facts> modules) {
        var pyproject = PyprojectParser.parse(content, directory, path);
        var files = regularFiles(directory, List.of(PYPROJECT));
        files.addAll(pyproject.packageDirectories());
        var testRoots = existingDirectories(root, directory, pyproject.testRoots());
        files.addAll(testRoots);
        var rootPath = repositoryPath(root, directory);
        merge(modules, rootPath, ModuleInput.builder()
                .moduleId(pyproject.projectName() == null ? moduleName(rootPath) : pyproject.projectName())
                .buildSystem(PYPROJECT_SYSTEM)
                .declaredDependencies(pyproject.dependencies())
                .testDirectoryPresent(!testRoots.isEmpty())
                .files(files)
                .coordinates(pyproject.projectName() == null ? Map.of()
                        : Map.of(PYPROJECT_SYSTEM, pyproject.projectName()))
                .descriptorPath(path)
                .descriptorHash(hash(content))
                .build());
    }

    private static void documentation(Path root, Map<String, Facts> modules, List<DiscoveryDiagnostic> diagnostics) {
        try {
            var result = DocumentationScan.scan(root);
            diagnostics.addAll(result.diagnostics());
            if (result.module() != null) {
                documentation(result.module(), modules);
            }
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
        merge(modules, module.documentationRoot(), ModuleInput.builder()
                .moduleId(DOCUMENTATION)
                .buildSystem(DOCUMENTATION)
                .declaredDependencies(List.of())
                .testDirectoryPresent(false)
                .files(files)
                .componentRefs(module.componentRefs())
                .coordinates(Map.of())
                .build());
    }

    private static void marshallPlugins(Path root, Map<String, byte[]> descriptors, Set<String> refused,
            Map<String, Facts> modules, List<DiscoveryDiagnostic> diagnostics) {
        var marketplace = root.resolve(MARKETPLACE_JSON);
        var scan = MarshallPluginScan.scan(root);
        diagnostics.addAll(scan.diagnostics());
        if (Files.exists(marketplace, LinkOption.NOFOLLOW_LINKS)) {
            var content = ConfinedFiles.readBounded(root, marketplace, MAX_DESCRIPTOR_BYTES);
            if (content.isPresent()) {
                descriptors.put(MARKETPLACE_JSON, content.get());
            } else {
                refused.add(MARKETPLACE_JSON);
            }
        }
        for (var bundle : scan.bundles()) {
            var manifest = root.resolve(bundle.path()).resolve(PLUGIN_JSON);
            var manifestPath = repositoryPath(root, manifest);
            String manifestHash = null;
            if (Files.exists(manifest, LinkOption.NOFOLLOW_LINKS)) {
                var content = ConfinedFiles.readBounded(root, manifest, MAX_DESCRIPTOR_BYTES);
                if (content.isPresent()) {
                    descriptors.put(manifestPath, content.get());
                    manifestHash = hash(content.get());
                } else {
                    refused.add(manifestPath);
                }
            }
            var files = new TreeSet<String>();
            bundle.skills().forEach(skill -> files.add("skills/" + skill.name()));
            bundle.agents().forEach(agent -> files.add("agents/" + agent.name() + ".md"));
            bundle.commands().forEach(command -> files.add("commands/" + command.name() + ".md"));
            merge(modules, bundle.path(), ModuleInput.builder()
                    .moduleId(bundle.bundleId())
                    .buildSystem(MARSHALL_PLUGIN)
                    .declaredDependencies(List.of())
                    .testDirectoryPresent(false)
                    .files(files)
                    .componentRefs(bundle.componentRefs())
                    .coordinates(Map.of())
                    .descriptorPath(manifestHash == null ? null : manifestPath)
                    .descriptorHash(manifestHash)
                    .build());
        }
    }

    private static List<Path> descriptorFiles(Path root, List<DiscoveryDiagnostic> diagnostics) {
        var files = new ArrayList<Path>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                    if (!directory.equals(root)) {
                        var name = directory.getFileName();
                        if (name == null || SKIPPED_DIRECTORIES.contains(name.toString())
                                || ThirdPartyTrees.contains(root, directory)) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if ((attributes.isRegularFile() || Files.isSymbolicLink(file)) && isDescriptor(file)) {
                        files.add(file);
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                // The JDK calls postVisitDirectory with a null exception on success; the parameter is unannotated.
                @SuppressWarnings("java:S2589")
                public FileVisitResult postVisitDirectory(Path directory, IOException exception) {
                    if (exception != null) {
                        diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, directory),
                                NOT_READABLE + exception.getMessage()));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exception) {
                    diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, file),
                            NOT_READABLE + exception.getMessage()));
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new DescriptorParseException("%s: the project tree is not readable: %s"
                    .formatted(root, e.getMessage()), e);
        }
        files.sort(Comparator.naturalOrder());
        return files;
    }

    private static boolean isDescriptor(Path path) {
        return DESCRIPTORS.containsKey(path.getFileName().toString());
    }

    private static String buildSystem(String descriptorName) {
        return DESCRIPTORS.getOrDefault(descriptorName, "none");
    }

    private static void fallback(Path root, Path directory, Map<String, Facts> modules, String buildSystem,
            @Nullable String descriptorPath, @Nullable byte[] content) {
        var path = repositoryPath(root, directory);
        merge(modules, path, ModuleInput.builder()
                .moduleId(moduleName(path))
                .buildSystem(buildSystem)
                .declaredDependencies(List.of())
                .testDirectoryPresent(false)
                .files(new TreeSet<>())
                .coordinates(Map.of())
                .descriptorPath(descriptorPath)
                .descriptorHash(content == null ? null : hash(content))
                .build());
    }

    private static boolean hasTestDirectory(Path directory) {
        for (var name : List.of("test", "tests", "__tests__", TEST_JAVA)) {
            if (Files.isDirectory(directory.resolve(name))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> existingDirectories(Path root, Path directory, List<String> names) {
        var existing = new ArrayList<String>();
        for (var name : names) {
            var candidate = ConfinedFiles.canonicalUnder(root, directory, name);
            if (candidate.isPresent() && Files.isDirectory(candidate.get()) && candidate.get().startsWith(directory)) {
                var relative = directory.relativize(candidate.get()).toString().replace('\\', '/');
                if (!relative.isEmpty()) {
                    existing.add(relative);
                }
            }
        }
        return existing;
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
        facts.buildSystems.add(input.buildSystem());
        facts.declaredDependencies.addAll(input.declaredDependencies());
        facts.testDirectoryPresent |= input.testDirectoryPresent();
        facts.files.addAll(input.files());
        facts.coordinates.putAll(input.coordinates());
        facts.componentRefs.addAll(input.componentRefs());
        if (facts.mavenCoordinate == null) {
            facts.mavenCoordinate = input.mavenCoordinate();
        }
        if (facts.parentCoordinate == null) {
            facts.parentCoordinate = input.parentCoordinate();
        }
        if (input.descriptorPath() != null && input.descriptorHash() != null) {
            facts.descriptorHashes.put(input.descriptorPath(), input.descriptorHash());
        }
    }

    private static List<DiscoveredModuleFacts> values(Map<String, Facts> modules) {
        var assigned = assignIds(modules);
        var idsByCoordinate = new LinkedHashMap<String, String>();
        for (var facts : assigned) {
            if (facts.mavenCoordinate != null) {
                idsByCoordinate.putIfAbsent(facts.mavenCoordinate, facts.moduleId);
            }
        }
        var result = new ArrayList<DiscoveredModuleFacts>();
        for (var facts : assigned) {
            var parent = facts.parentCoordinate == null ? null : idsByCoordinate.get(facts.parentCoordinate);
            result.add(facts.toFacts(facts.moduleId, parent));
        }
        return List.copyOf(result);
    }

    private static List<Facts> assignIds(Map<String, Facts> modules) {
        var byId = new TreeMap<String, List<Facts>>();
        for (var facts : modules.values()) {
            byId.computeIfAbsent(baseId(facts), key -> new ArrayList<>()).add(facts);
        }
        var used = new LinkedHashSet<String>();
        var assigned = new ArrayList<Facts>();
        for (var entry : byId.entrySet()) {
            var group = new ArrayList<>(entry.getValue());
            group.sort(Comparator.comparing(facts -> facts.path));
            for (var index = 0; index < group.size(); index++) {
                assigned.add(assign(entry.getKey(), group, index, used));
            }
        }
        return assigned;
    }

    private static Facts assign(String base, List<Facts> group, int index, Set<String> used) {
        var facts = group.get(index);
        var candidate = index == 0 ? base : suffixed(base, facts.path, index);
        var counter = index;
        while (!used.add(candidate)) {
            counter++;
            candidate = suffixed(base, facts.path, counter);
        }
        facts.moduleId = candidate;
        return facts;
    }

    private static String baseId(Facts facts) {
        return facts.moduleId == null ? moduleName(facts.path) : facts.moduleId;
    }

    private static String suffixed(String base, String path, int counter) {
        var prefix = base.length() > 48 ? base.substring(0, 48) : base;
        return prefix + "-" + shortHash(path + ":" + counter);
    }

    private static String shortHash(String text) {
        try {
            var digest = MessageDigest.getInstance(SHA_256);
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(SHA_256 + " is available on every JVM", e);
        }
    }

    /** @return the SHA-256 of one descriptor's content, lowercase hexadecimal */
    private static String hash(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(SHA_256).digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(SHA_256 + " is available on every JVM", e);
        }
    }

    private static String coordinate(@Nullable String group, String artifactId) {
        return group == null || group.isBlank() ? artifactId : group + ":" + artifactId;
    }

    private static String digest(Map<String, byte[]> readable, Set<String> refused) {
        try {
            var digest = MessageDigest.getInstance(SHA_256);
            readable.forEach((path, content) -> {
                updatePath(digest, path);
                digest.update((byte) 1);
                digest.update(ByteBuffer.allocate(4).putInt(content.length).array());
                digest.update(content);
            });
            for (var path : refused) {
                updatePath(digest, path);
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(SHA_256 + " is available on every JVM", e);
        }
    }

    private static void updatePath(MessageDigest digest, String path) {
        var pathBytes = path.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(pathBytes.length).array());
        digest.update(pathBytes);
    }

    private static String repositoryPath(Path root, Path path) {
        var relative = root.relativize(path).toString().replace(File.separatorChar, '/');
        return relative.isEmpty() ? ROOT : relative;
    }

    private static String moduleName(String path) {
        var cleaned = ROOT.equals(path) ? "root" : path;
        var slash = cleaned.lastIndexOf('/');
        return slash < 0 ? cleaned : cleaned.substring(slash + 1);
    }

    private static String sanitize(String moduleId) {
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
        if (sanitized.isEmpty() || !isAsciiLetterOrDigit(sanitized.charAt(0))) {
            sanitized = "module-" + sanitized;
        }
        return sanitized.length() > 57 ? sanitized.substring(0, 57) : sanitized;
    }

    private static boolean isIdentifier(char character) {
        return isAsciiLetterOrDigit(character) || character == '_' || character == '.' || character == '-';
    }

    private static boolean isAsciiLetterOrDigit(char character) {
        return character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z'
                || character >= '0' && character <= '9';
    }

    /** The facts one build system contributes to a module path. */
    @Builder
    private record ModuleInput(@Nullable String moduleId, @Nullable String packaging, String buildSystem,
    List<String> declaredDependencies, boolean testDirectoryPresent, Set<String> files,
    Map<String, String> coordinates, @Nullable String mavenCoordinate, @Nullable String parentCoordinate,
    List<String> componentRefs, @Nullable String descriptorPath, @Nullable String descriptorHash) {

        private ModuleInput {
            coordinates = coordinates == null ? Map.of() : Map.copyOf(coordinates);
            componentRefs = componentRefs == null ? List.of() : List.copyOf(componentRefs);
        }
    }

    /** One descriptor file the crawl found: its file, its repository-relative path and its name. */
    private record Descriptor(Path file, String path, String name) {
    }

    /** The reactor membership of a crawl, the descriptors whose reactor role could not be read, and their messages. */
    private record Reactor(Map<String, Set<String>> members, Set<String> unusable, Map<String, String> failures) {
    }

    /** The descriptors a confined read accepted, and those refused as third-party content by their target. */
    private record Readable(Map<String, byte[]> contents, Set<String> thirdParty) {
    }

    /** The accumulating facts of one module path, merged across the build systems that attribute it. */
    private static final class Facts {

        private final String path;
        private @Nullable String moduleId;
        private @Nullable String packaging;
        private final Set<String> buildSystems = new TreeSet<>();
        private final Set<String> declaredDependencies = new LinkedHashSet<>();
        private boolean testDirectoryPresent;
        private final Set<String> files = new TreeSet<>();
        private final Map<String, String> coordinates = new TreeMap<>();
        private final Set<String> componentRefs = new TreeSet<>();
        private final Map<String, String> descriptorHashes = new TreeMap<>();
        private @Nullable String mavenCoordinate;
        private @Nullable String parentCoordinate;

        private Facts(String path, String moduleId) {
            this.path = path;
            this.moduleId = moduleId;
        }

        private DiscoveredModuleFacts toFacts(String id, @Nullable String parent) {
            return DiscoveredModuleFacts.builder()
                    .moduleId(id)
                    .path(path)
                    .packaging(packaging)
                    .declaredDependencies(List.copyOf(declaredDependencies))
                    .buildSystems(Set.copyOf(buildSystems))
                    .testDirectoryPresent(testDirectoryPresent)
                    .files(Set.copyOf(files))
                    .coordinates(Map.copyOf(coordinates))
                    .parent(parent)
                    .componentRefs(List.copyOf(componentRefs))
                    .descriptorHash(descriptorHash())
                    .build();
        }

        /**
         * @return the SHA-256 over the module's descriptor paths and hashes; the hash of no bytes for a module with no
         *         descriptor
         */
        private String descriptorHash() {
            try {
                var digest = MessageDigest.getInstance(SHA_256);
                descriptorHashes.forEach((descriptorPath, descriptorHash) -> {
                    var pathBytes = descriptorPath.getBytes(StandardCharsets.UTF_8);
                    digest.update(ByteBuffer.allocate(4).putInt(pathBytes.length).array());
                    digest.update(pathBytes);
                    var hashBytes = descriptorHash.getBytes(StandardCharsets.UTF_8);
                    digest.update(ByteBuffer.allocate(4).putInt(hashBytes.length).array());
                    digest.update(hashBytes);
                });
                return HexFormat.of().formatHex(digest.digest());
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(SHA_256 + " is available on every JVM", e);
            }
        }
    }
}
