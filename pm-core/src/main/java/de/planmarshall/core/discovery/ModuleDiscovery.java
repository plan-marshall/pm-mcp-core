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
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.buildsystem.BuildSystemRecord;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.discovery.DocumentationScan.DocumentedModule;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.TechnologyDetector;
import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The live crawl of the modules of a project (Domain Extensions § Live Crawl, Snapshot as Cache).
 * <p>
 * Discovery always crawls the live worktree, including uncommitted descriptors, and reads only what a declaration
 * states literally: the compiled-in parsers of Maven, Gradle, npm and {@code pyproject}, and the file-tree scans of the
 * {@code documentation} and {@code marshall-plugin} modules. The crawl starts no child process of its own; the git
 * facts it needs, the repository's common directory and the git-ignored untracked paths, are the caller's seams and are
 * not read here. A malformed descriptor is reported for its module with the parse diagnostic and never aborts the
 * remaining modules.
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

    static final String POM = "pom.xml";
    static final String SETTINGS_GRADLE = "settings.gradle";
    static final String SETTINGS_GRADLE_KTS = "settings.gradle.kts";
    static final String PACKAGE_JSON = "package.json";
    static final String PYPROJECT = "pyproject.toml";
    static final String GRADLE_BUILD = "build.gradle";
    static final String GRADLE_BUILD_KTS = "build.gradle.kts";
    static final String TSCONFIG = "tsconfig.json";
    static final String MARKETPLACE_JSON = "marketplace/.claude-plugin/marketplace.json";
    private static final String PLUGIN_JSON = ".claude-plugin/plugin.json";
    static final String MAIN_JAVA = "src/main/java";
    static final String TEST_JAVA = "src/test/java";
    private static final String ROOT = ".";

    private static final DiscoveryParsers COMPILED_PARSERS = DiscoveryParsers.compiled();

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
    private static final String PYPROJECT_FAMILY = "pyproject";
    static final String DOCUMENTATION = "documentation";
    static final String MARSHALL_PLUGIN = "marshall-plugin";
    private static final String IGNORED_PATHS = "ignoredPaths";

    /** The build-system records of the shipped catalogue and the descriptor names they attribute. */
    private static final Catalog COMPILED_CATALOG = Catalog.of(BuildSystemRecords.compiled());

    private record Catalog(BuildSystemRecords records, Map<String, String> descriptors) {

        private static Catalog of(BuildSystemRecords records) {
            Objects.requireNonNull(records, "records");
            var descriptors = new LinkedHashMap<String, String>();
            for (var buildSystem : records.records()) {
                for (var classifyGlob : buildSystem.classifyGlobs()) {
                    descriptors.putIfAbsent(classifyGlob.glob(), buildSystem.buildSystemId());
                }
            }
            return new Catalog(records, Map.copyOf(descriptors));
        }

        private boolean isDescriptor(String name) {
            return descriptors.containsKey(name);
        }

        private String buildSystem(String descriptorName) {
            return descriptors.getOrDefault(descriptorName, "none");
        }

        private List<String> descriptorNames(String buildSystem) {
            return descriptors.entrySet().stream()
                    .filter(entry -> entry.getValue().equals(buildSystem))
                    .map(Map.Entry::getKey)
                    .toList();
        }

        private List<String> idsForFamily(String family) {
            return records.records().stream()
                    .filter(buildSystem -> buildSystem.discovery().equals(family))
                    .map(BuildSystemRecord::buildSystemId)
                    .toList();
        }

        private Map<String, String> discoveryFamilies() {
            var families = new LinkedHashMap<String, String>();
            records.records().forEach(
                    buildSystem -> families.put(buildSystem.buildSystemId(), buildSystem.discovery()));
            return families;
        }

        private Optional<DiscoveryParsers.Parser> parserFor(String buildSystemId) {
            return records.find(buildSystemId)
                    .map(buildSystem -> COMPILED_PARSERS.require(buildSystem.discovery()));
        }
    }

    /** The directories a crawl never descends into: version control and plan state. */
    private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", ".gradle", ".idea", ".plan");

    /** The build-output directories whose descriptors are only modules when a reactor names them. */
    private static final Set<String> BUILD_OUTPUT_DIRECTORIES = Set.of("build", "out", "target");

    /** The fixture directories whose descriptors are only modules when a reactor names them. */
    private static final Set<String> FIXTURE_DIRECTORIES = Set.of("fixtures", "testdata");

    /**
     * Discovers the modules of a project. The ignored paths are read once per crawl through the source, in
     * repository-relative coordinates and rebased to the project root when that root is nested; a path git ignores and
     * does not track is not crawled, and where the paths cannot be read — an I/O failure, an unchecked exception or a
     * {@code null} result — the crawl walks every path and records a diagnostic naming the cause.
     *
     * @param roots        the workspace roots the project root must lie in
     * @param projectRoot  the project root as text, absolute or relative to the enrolled root
     * @param ignoredPaths the seam that lists the git-ignored untracked paths
     * @return the discovered snapshot, or the confinement refusal
     */
    public static DiscoveryOutcome discover(WorkspaceRoots roots, Path projectRoot, IgnoredPathSource ignoredPaths) {
        Objects.requireNonNull(ignoredPaths, IGNORED_PATHS);
        return discover(roots, projectRoot, ignoredPaths, COMPILED_CATALOG, KitVocabulary.seed());
    }

    /**
     * Discovers the modules of a project and runs the detection rules of the given vocabulary over each (PM-SKILL-6),
     * so that a technology the operator added is detected like a compiled one. The three-argument form detects with the
     * compiled seed.
     *
     * @param roots        the workspace roots the project root must lie in
     * @param projectRoot  the project root as text, absolute or relative to the enrolled root
     * @param ignoredPaths the seam that lists the git-ignored untracked paths
     * @param vocabulary   the kit vocabulary whose technologies are detected on every module
     * @return the discovered snapshot, or the confinement refusal
     */
    public static DiscoveryOutcome discover(WorkspaceRoots roots, Path projectRoot, IgnoredPathSource ignoredPaths,
            KitVocabulary vocabulary) {
        Objects.requireNonNull(ignoredPaths, IGNORED_PATHS);
        Objects.requireNonNull(vocabulary, "vocabulary");
        return discover(roots, projectRoot, ignoredPaths, COMPILED_CATALOG, vocabulary);
    }

    static DiscoveryOutcome discover(WorkspaceRoots roots, Path projectRoot, IgnoredPathSource ignoredPaths,
            BuildSystemRecords records) {
        Objects.requireNonNull(ignoredPaths, IGNORED_PATHS);
        return discover(roots, projectRoot, ignoredPaths, Catalog.of(records), KitVocabulary.seed());
    }

    private static DiscoveryOutcome discover(WorkspaceRoots roots, Path projectRoot, IgnoredPathSource ignoredPaths,
            Catalog catalog, KitVocabulary vocabulary) {
        var confinement = PathConfinement.confine(roots, projectRoot.toString());
        if (confinement instanceof ConfinementOutcome.Confined(var root)) {
            var detector = new TechnologyDetector(vocabulary, catalog.discoveryFamilies());
            return crawl(root, ignoredPaths, projectRelativePrefix(roots, root), catalog, detector);
        }
        if (confinement instanceof ConfinementOutcome.Rejected rejected) {
            return new DiscoveryOutcome.Refused(projectRoot.toString(), rejected);
        }
        throw new IllegalStateException("The confinement check answered neither outcome");
    }

    private static String projectRelativePrefix(WorkspaceRoots roots, Path root) {
        Path best = null;
        var candidates = new ArrayList<Path>(roots.liveWorktrees());
        candidates.add(roots.enrolledRoot());
        for (var candidate : candidates) {
            Path canonical;
            try {
                canonical = candidate.toRealPath();
            } catch (IOException _) {
                canonical = candidate.toAbsolutePath().normalize();
            }
            if (root.startsWith(canonical) && (best == null || canonical.getNameCount() > best.getNameCount())) {
                best = canonical;
            }
        }
        if (best == null) {
            return "";
        }
        var relative = best.relativize(root).toString().replace('\\', '/');
        return ".".equals(relative) ? "" : relative;
    }

    private static DiscoveryOutcome crawl(Path root, IgnoredPathSource ignoredSource, String projectPrefix,
            Catalog catalog, TechnologyDetector detector) {
        var diagnostics = new ArrayList<DiscoveryDiagnostic>();
        if (ThirdPartyTrees.contains(root, root)) {
            diagnostics.add(new DiscoveryDiagnostic(ROOT, "the project root is a third-party tree"));
            return new DiscoveryOutcome.Discovered(
                    new ModuleDiscoverySnapshot(digest(Map.of(), Set.of()), List.of(), diagnostics), List.of());
        }
        var ignored = ignoredPaths(ignoredSource, projectPrefix, diagnostics);
        var projectFiles = new ProjectFiles(detector.vocabulary());
        var descriptors = descriptors(root, ignored, diagnostics, catalog, projectFiles);
        var readable = readable(root, descriptors, diagnostics);
        var reactor = reactorMembers(root, readable.contents(), descriptors, ignored, diagnostics, catalog);
        var modulePaths = modulePaths(root, descriptors, readable, reactor, diagnostics, catalog);
        var modules = new LinkedHashMap<String, Facts>();
        var treeDescriptors = new TreeMap<String, byte[]>();
        var refusedDescriptors = new TreeSet<String>();
        for (var entry : readable.contents().entrySet()) {
            if (!modulePaths.contains(entry.getKey())) {
                continue;
            }
            var descriptor = descriptors.get(entry.getKey());
            treeDescriptors.put(entry.getKey(), entry.getValue());
            parse(root, descriptor.file(), descriptor.path(), entry.getValue(), ignored, modules, diagnostics,
                    catalog);
        }
        removeExcludedModuleEntries(root, descriptors, modulePaths, reactor, readable, modules, catalog);
        for (var descriptor : descriptors.values()) {
            if (!modulePaths.contains(descriptor.path()) || readable.contents().containsKey(descriptor.path())) {
                continue;
            }
            refusedDescriptors.add(descriptor.path());
            diagnostics.add(new DiscoveryDiagnostic(descriptor.path(),
                    "the descriptor is not a readable regular file inside the project root, or is larger than %d bytes"
                            .formatted(MAX_DESCRIPTOR_BYTES)));
            fallback(root, descriptor.file().getParent(), modules, catalog.buildSystem(descriptor.name()), null, null);
        }
        documentation(root, ignored, modules, diagnostics);
        marshallPlugins(root, ignored, treeDescriptors, refusedDescriptors, modules, diagnostics);
        var detected = values(modules).stream()
                .map(facts -> detector.detect(facts, presentFiles(root, ignored, facts, detector.askedFiles(facts))))
                .toList();
        return new DiscoveryOutcome.Discovered(new ModuleDiscoverySnapshot(
                        digest(treeDescriptors, refusedDescriptors), detected, diagnostics),
                projectFiles.values(reactorOnlyDirectories(root, descriptors, readable, reactor, catalog)));
    }

    /**
     * A build output, a test root and a fixture directory hold a module only where a reactor names it, and no file of
     * the project, also none of such a module. What holds for a directory holds for every one below it, so each is
     * decided once.
     */
    private static Predicate<String> reactorOnlyDirectories(Path root, Map<String, Descriptor> descriptors,
            Readable readable, Reactor reactor, Catalog catalog) {
        var decided = new HashMap<Path, Boolean>();
        decided.put(root, false);
        return path -> {
            var undecided = new ArrayDeque<Path>();
            for (var directory = root.resolve(path); !decided.containsKey(directory); directory = directory
                    .getParent()) {
                undecided.push(directory);
            }
            for (var directory : undecided) {
                decided.put(directory, decided.get(directory.getParent())
                        || reactorOnlyTree(root, directory, descriptors, readable, reactor, catalog).isPresent());
            }
            return decided.get(root.resolve(path));
        };
    }

    @SuppressWarnings("java:S2583") // the external seam may return null; the diagnostic names it
    private static Set<String> ignoredPaths(IgnoredPathSource source, String projectPrefix,
            List<DiscoveryDiagnostic> diagnostics) {
        List<String> paths;
        try {
            paths = source.ignoredPaths();
            // An unchecked source failure becomes the unreadable diagnostic, as the seam documents.
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | RuntimeException e) {
            diagnostics.add(new DiscoveryDiagnostic(ROOT,
                    "the ignored paths cannot be read: " + failureText(e)));
            return Set.of();
        }
        if (paths == null) {
            diagnostics.add(new DiscoveryDiagnostic(ROOT,
                    "the ignored paths cannot be read: the source returned null"));
            return Set.of();
        }
        var ignored = new LinkedHashSet<String>();
        for (var path : paths) {
            normalizeIgnored(path).flatMap(normalized -> rebaseToProjectRoot(projectPrefix, normalized))
                    .ifPresent(ignored::add);
        }
        return ignored;
    }

    private static String failureText(Throwable failure) {
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
    }

    private static Optional<String> rebaseToProjectRoot(String projectPrefix, String path) {
        if (projectPrefix.isEmpty()) {
            return Optional.of(path);
        }
        if (path.equals(projectPrefix)) {
            return Optional.empty();
        }
        var prefixWithSlash = projectPrefix + "/";
        if (!path.startsWith(prefixWithSlash)) {
            return Optional.empty();
        }
        var rebased = path.substring(prefixWithSlash.length());
        return rebased.isEmpty() ? Optional.empty() : Optional.of(rebased);
    }

    private static Optional<String> normalizeIgnored(@Nullable String path) {
        if (path == null || path.isBlank()) {
            return Optional.empty();
        }
        var normalized = path.replace('\\', '/');
        if (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.endsWith("/") && normalized.length() > 1) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.isEmpty() || normalized.startsWith("/") || "..".equals(normalized)
                || normalized.startsWith("../")) {
            return Optional.empty();
        }
        return Optional.of(normalized);
    }

    /**
     * @param root    the project root
     * @param ignored the normalized git-ignored paths
     * @param path    a path under the root
     * @return whether the path or one of its ancestors below the root is git-ignored
     */
    static boolean isIgnored(Path root, Set<String> ignored, Path path) {
        if (ignored.isEmpty() || !path.startsWith(root)) {
            return false;
        }
        for (var current = path; current != null && current.startsWith(root); current = current.getParent()) {
            if (!current.equals(root) && ignored.contains(repositoryPath(root, current))) {
                return true;
            }
        }
        return false;
    }

    /** The asked files that exist in the module's directory: what its detection rules ask for beyond its facts. */
    private static Set<String> presentFiles(Path root, Set<String> ignored, DiscoveredModuleFacts facts,
            Set<String> asked) {
        var directory = root.resolve(facts.path()).normalize();
        return asked.stream().filter(name -> isModuleFile(root, ignored, directory, name))
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * A name of a rule is untrusted text: it names a file when it is relative and in its shortest form, so that the
     * evidence is the file's one path. The file counts when its path stays in the module's directory, and it and the
     * file a link leads to lie in the project and in no tree the crawl leaves out.
     */
    private static boolean isModuleFile(Path root, Set<String> ignored, Path directory, String name) {
        Path relative;
        try {
            relative = Path.of(name);
        } catch (InvalidPathException _) {
            return false;
        }
        if (relative.isAbsolute() || !relative.normalize().toString().equals(name)) {
            return false;
        }
        var file = directory.resolve(relative).normalize();
        return file.startsWith(directory) && !isLeftOut(root, ignored, file)
                && ConfinedFiles.canonicalUnder(root, file).filter(Files::isRegularFile)
                .filter(canonical -> !isLeftOut(root, ignored, canonical)).isPresent();
    }

    private static boolean isLeftOut(Path root, Set<String> ignored, Path file) {
        for (var segment : root.relativize(file)) {
            if (SKIPPED_DIRECTORIES.contains(segment.toString())) {
                return true;
            }
        }
        return isIgnored(root, ignored, file) || ThirdPartyTrees.contains(root, file);
    }

    private static Map<String, Descriptor> descriptors(Path root, Set<String> ignored,
            List<DiscoveryDiagnostic> diagnostics, Catalog catalog, ProjectFiles projectFiles) {
        List<Path> descriptorFiles;
        try {
            descriptorFiles = descriptorFiles(root, ignored, diagnostics, catalog, projectFiles);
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
        return new Readable(contents, thirdParty, new HashMap<>());
    }

    private static Set<String> modulePaths(Path root, Map<String, Descriptor> descriptors, Readable readable,
            Reactor reactor, List<DiscoveryDiagnostic> diagnostics, Catalog catalog) {
        var paths = new TreeSet<String>();
        for (var descriptor : descriptors.values()) {
            if (readable.thirdParty().contains(descriptor.path())) {
                continue;
            }
            var buildSystem = catalog.buildSystem(descriptor.name());
            var exclusion = exclusion(root, descriptor.file(), buildSystem, reactor, descriptors, readable, catalog,
                    new HashSet<>());
            if (exclusion.isEmpty()) {
                paths.add(descriptor.path());
            } else {
                diagnostics.add(DiscoveryDiagnostic.noModule(descriptor.path(), exclusion.get()));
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

    private static void removeExcludedModuleEntries(Path root, Map<String, Descriptor> descriptors,
            Set<String> modulePaths, Reactor reactor, Readable readable, Map<String, Facts> modules, Catalog catalog) {
        var eligibleDirectories = new HashSet<String>();
        for (var path : modulePaths) {
            eligibleDirectories.add(repositoryPath(root, descriptors.get(path).file().getParent()));
        }
        for (var descriptor : descriptors.values()) {
            var directory = descriptor.file().getParent();
            var directoryPath = repositoryPath(root, directory);
            if (!modulePaths.contains(descriptor.path()) && !eligibleDirectories.contains(directoryPath)
                    && !namedByEligibleReactor(root, directory, reactor, descriptors, readable, catalog)) {
                modules.remove(directoryPath);
            }
        }
        for (var modulePath : new ArrayList<>(modules.keySet())) {
            if (eligibleDirectories.contains(modulePath)) {
                continue;
            }
            var directory = ROOT.equals(modulePath) ? root : root.resolve(modulePath).normalize();
            if (!namedByEligibleReactor(root, directory, reactor, descriptors, readable, catalog)) {
                modules.remove(modulePath);
            }
        }
    }

    private static boolean namedByEligibleReactor(Path root, Path directory, Reactor reactor,
            Map<String, Descriptor> descriptors, Readable readable, Catalog catalog) {
        var directoryPath = repositoryPath(root, directory);
        var reactorOnly = reactorOnlyTree(root, directory, descriptors, readable, reactor, catalog);
        for (var entry : reactor.members().entrySet()) {
            var namers = entry.getValue().getOrDefault(directoryPath, Set.of());
            if (namers.isEmpty()) {
                continue;
            }
            if (reactorOnly.isEmpty()) {
                return true;
            }
            for (var reactorPath : namers) {
                var namingReactor = descriptors.get(reactorPath);
                if (namingReactor != null
                        && reactorOnlyTree(root, namingReactor.file().getParent(), descriptors, readable, reactor,
                        catalog).isEmpty()
                        && isModuleDescriptor(root, namingReactor, entry.getKey(), reactor, descriptors, readable,
                        catalog, new HashSet<>())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The module set rule of the specification: a descriptor is a module when a reactor of its own build system names
     * it, or when no ancestor directory up to the project root holds a descriptor of the same build system. A
     * descriptor below a reactor-only tree (build output, a test root, a fixture directory) is a module only when a
     * reactor names it.
     *
     * @return the diagnostic message when the descriptor is excluded, empty when it is a module
     */
    @SuppressWarnings("java:S107") // the exclusion recursion carries the crawl context and the visiting guard
    private static Optional<String> exclusion(Path root, Path descriptor, String buildSystem, Reactor reactor,
            Map<String, Descriptor> descriptors, Readable readable, Catalog catalog, Set<String> visiting) {
        var directory = descriptor.getParent();
        var directoryPath = repositoryPath(root, directory);
        var reactorOnly = reactorOnlyTree(root, directory, descriptors, readable, reactor, catalog);
        var namers = reactor.namers(buildSystem, directoryPath);
        if (!namers.isEmpty() && reactorOnly.isEmpty()) {
            return Optional.empty();
        }
        if (!namers.isEmpty()) {
            for (var reactorPath : namers) {
                var namingReactor = descriptors.get(reactorPath);
                if (namingReactor != null
                        && reactorOnlyTree(root, namingReactor.file().getParent(), descriptors, readable, reactor,
                        catalog).isEmpty()
                        && isModuleDescriptor(root, namingReactor, buildSystem, reactor, descriptors, readable,
                        catalog, visiting)) {
                    return Optional.empty();
                }
            }
            return Optional.of("the descriptor lies below %s and no reactor outside it names it"
                    .formatted(reactorOnly.get()));
        }
        if (reactorOnly.isPresent()) {
            return Optional.of("the descriptor lies below %s and no reactor names it".formatted(reactorOnly.get()));
        }
        for (var ancestor = directory.getParent(); ancestor != null && ancestor.startsWith(root);
             ancestor = ancestor.getParent()) {
            if (holdsDescriptor(root, ancestor, buildSystem, reactor.unusable(), descriptors, catalog)) {
                return Optional.of("the descriptor is not a module: no reactor of its build system names it, and an "
                        + "ancestor directory holds a %s descriptor".formatted(buildSystem));
            }
        }
        return Optional.empty();
    }

    @SuppressWarnings("java:S107") // the descriptor recursion carries the crawl context and the visiting guard
    private static boolean isModuleDescriptor(Path root, Descriptor descriptor, String buildSystem, Reactor reactor,
            Map<String, Descriptor> descriptors, Readable readable, Catalog catalog, Set<String> visiting) {
        if (!visiting.add(descriptor.path())) {
            return false;
        }
        try {
            return exclusion(root, descriptor.file(), buildSystem, reactor, descriptors, readable, catalog,
                    visiting).isEmpty();
        } finally {
            visiting.remove(descriptor.path());
        }
    }

    private static Optional<String> reactorOnlyTree(Path root, Path directory,
            Map<String, Descriptor> descriptors, Readable readable, Reactor reactor, Catalog catalog) {
        for (var segment : root.relativize(directory)) {
            var name = segment.toString();
            if (matchesIgnoreCase(BUILD_OUTPUT_DIRECTORIES, name)) {
                return Optional.of("build output");
            }
            if (matchesIgnoreCase(FIXTURE_DIRECTORIES, name)) {
                return Optional.of("a fixture directory");
            }
        }
        for (var ancestor = directory.getParent(); ancestor != null && ancestor.startsWith(root);
             ancestor = ancestor.getParent()) {
            if (isBelowPyprojectTestRoot(root, ancestor, directory, descriptors, readable, reactor, catalog)) {
                return Optional.of("a test root");
            }
            if (isBelowModuleTestRoot(root, ancestor, directory, reactor, descriptors, catalog)) {
                return Optional.of("a test root");
            }
        }
        return Optional.empty();
    }

    private static boolean matchesIgnoreCase(Set<String> names, String candidate) {
        return names.stream().anyMatch(name -> name.equalsIgnoreCase(candidate));
    }

    private static boolean isBelowPyprojectTestRoot(Path root, Path moduleRoot, Path directory,
            Map<String, Descriptor> descriptors, Readable readable, Reactor reactor, Catalog catalog) {
        if (!isPyprojectModule(root, moduleRoot, descriptors, readable, reactor, catalog)) {
            return false;
        }
        var path = repositoryPath(root, moduleRoot.resolve(PYPROJECT));
        var descriptor = descriptors.get(path);
        if (descriptor == null || !readable.contents().containsKey(path)) {
            return false;
        }
        for (var testRoot : readable.declaredTestRoots(moduleRoot, path)) {
            var candidate = resolveTestRoot(moduleRoot, testRoot);
            if (candidate.isPresent() && candidate.get().startsWith(root)
                    && !candidate.get().equals(moduleRoot) && directory.startsWith(candidate.get())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPyprojectModule(Path root, Path moduleRoot, Map<String, Descriptor> descriptors,
            Readable readable, Reactor reactor, Catalog catalog) {
        var modulePath = repositoryPath(root, moduleRoot);
        if (catalog.idsForFamily(PYPROJECT_FAMILY).stream()
                .anyMatch(buildSystem -> reactor.names(buildSystem, modulePath))) {
            return true;
        }
        var path = repositoryPath(root, moduleRoot.resolve(PYPROJECT));
        if (!descriptors.containsKey(path) || !readable.contents().containsKey(path)) {
            return false;
        }
        for (var ancestor = moduleRoot.getParent(); ancestor != null && ancestor.startsWith(root);
             ancestor = ancestor.getParent()) {
            var ancestorPath = repositoryPath(root, ancestor.resolve(PYPROJECT));
            if (descriptors.containsKey(ancestorPath) && readable.contents().containsKey(ancestorPath)) {
                return false;
            }
        }
        return true;
    }

    private static Optional<Path> resolveTestRoot(Path moduleRoot, String testRoot) {
        try {
            return Optional.of(moduleRoot.resolve(testRoot).normalize());
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    private static boolean isBelowModuleTestRoot(Path root, Path moduleRoot, Path directory, Reactor reactor,
            Map<String, Descriptor> descriptors, Catalog catalog) {
        if (!isModuleRoot(root, moduleRoot, catalog.idsForFamily(MAVEN), reactor, descriptors, catalog)
                && !isModuleRoot(root, moduleRoot, catalog.idsForFamily(GRADLE), reactor, descriptors, catalog)) {
            return false;
        }
        var segments = moduleRoot.relativize(directory);
        return segments.getNameCount() >= 2
                && "src".equalsIgnoreCase(segments.getName(0).toString())
                && segments.getName(1).toString().regionMatches(true, 0, "test", 0, 4);
    }

    private static boolean isModuleRoot(Path root, Path moduleRoot, List<String> buildSystems, Reactor reactor,
            Map<String, Descriptor> descriptors, Catalog catalog) {
        var modulePath = repositoryPath(root, moduleRoot);
        for (var buildSystem : buildSystems) {
            if (reactor.names(buildSystem, modulePath)) {
                return true;
            }
            if (!holdsDescriptor(root, moduleRoot, buildSystem, reactor.unusable(), descriptors, catalog)) {
                continue;
            }
            var ancestorHolds = false;
            for (var ancestor = moduleRoot.getParent(); ancestor != null && ancestor.startsWith(root);
                 ancestor = ancestor.getParent()) {
                if (holdsDescriptor(root, ancestor, buildSystem, reactor.unusable(), descriptors, catalog)) {
                    ancestorHolds = true;
                    break;
                }
            }
            if (!ancestorHolds) {
                return true;
            }
        }
        return false;
    }

    private static boolean holdsDescriptor(Path root, Path directory, String buildSystem, Set<String> unusable,
            Map<String, Descriptor> descriptors, Catalog catalog) {
        for (var name : catalog.descriptorNames(buildSystem)) {
            var relative = repositoryPath(root, directory.resolve(name));
            if (descriptors.containsKey(relative) && !unusable.contains(relative)) {
                return true;
            }
        }
        return false;
    }

    private static Reactor reactorMembers(Path root, Map<String, byte[]> readable, Map<String, Descriptor> descriptors,
            Set<String> ignored, List<DiscoveryDiagnostic> diagnostics, Catalog catalog) {
        var members = new TreeMap<String, Map<String, Set<String>>>();
        var unusable = new TreeSet<String>(descriptors.keySet());
        unusable.removeAll(readable.keySet());
        var failures = new TreeMap<String, String>();
        for (var entry : readable.entrySet()) {
            var descriptor = descriptors.get(entry.getKey());
            var buildSystemId = catalog.buildSystem(descriptor.name());
            try {
                catalog.parserFor(buildSystemId)
                        .ifPresent(parser -> parser.reactorMembers(buildSystemId, root, descriptor, entry.getValue(),
                                members, descriptors.values(), diagnostics, ignored));
            } catch (DescriptorParseException e) {
                // The parse failure is reported at the descriptor's own turn; a malformed reactor names no module,
                // so its subtree is decided by the independent-roots leg and its modules are still discovered.
                unusable.add(descriptor.path());
                failures.put(descriptor.path(), e.getMessage());
            }
        }
        return new Reactor(members, unusable, failures);
    }

    static List<String> admissibleGlobs(List<String> globs, String path, List<DiscoveryDiagnostic> diagnostics) {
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

    static void addMember(Path root, Map<String, Map<String, Set<String>>> members, String buildSystem,
            Path directory, String reactorPath) {
        members.computeIfAbsent(buildSystem, key -> new TreeMap<>())
                .computeIfAbsent(repositoryPath(root, directory), key -> new TreeSet<>()).add(reactorPath);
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

    @SuppressWarnings("java:S107") // the per-descriptor parse carries the crawl's shared read accumulators
    private static void parse(Path root, Path descriptor, String path, byte[] content, Set<String> ignored,
            Map<String, Facts> modules, List<DiscoveryDiagnostic> diagnostics, Catalog catalog) {
        var name = descriptor.getFileName().toString();
        var buildSystemId = catalog.buildSystem(name);
        var parser = catalog.parserFor(buildSystemId);
        if (parser.isEmpty()) {
            fallback(root, descriptor.getParent(), modules, buildSystemId, path, content);
            return;
        }
        try {
            parser.get().parseModule(buildSystemId, root, descriptor, path, content, modules, ignored);
        } catch (DescriptorParseException e) {
            diagnostics.add(new DiscoveryDiagnostic(path, e.getMessage()));
            fallback(root, descriptor.getParent(), modules, buildSystemId, path, content);
        }
    }

    private static void documentation(Path root, Set<String> ignored, Map<String, Facts> modules,
            List<DiscoveryDiagnostic> diagnostics) {
        try {
            var result = DocumentationScan.scan(root, ignored);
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

    private static void marshallPlugins(Path root, Set<String> ignored, Map<String, byte[]> descriptors,
            Set<String> refused, Map<String, Facts> modules, List<DiscoveryDiagnostic> diagnostics) {
        var marketplace = root.resolve(MARKETPLACE_JSON);
        if (isIgnored(root, ignored, marketplace)) {
            return;
        }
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
            if (!isIgnored(root, ignored, root.resolve(bundle.path()))) {
                mergeBundle(root, descriptors, refused, modules, bundle);
            }
        }
    }

    private static void mergeBundle(Path root, Map<String, byte[]> descriptors, Set<String> refused,
            Map<String, Facts> modules, MarshallPluginScan.PluginBundle bundle) {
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

    private static List<Path> descriptorFiles(Path root, Set<String> ignored, List<DiscoveryDiagnostic> diagnostics,
            Catalog catalog, ProjectFiles projectFiles) {
        var files = new ArrayList<Path>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                    return skipDirectory(root, directory, ignored)
                            ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    var path = repositoryPath(root, file);
                    if (ignored.contains(path)) {
                        return FileVisitResult.CONTINUE;
                    }
                    if ((attributes.isRegularFile() || Files.isSymbolicLink(file))
                            && catalog.isDescriptor(file.getFileName().toString())) {
                        files.add(file);
                    }
                    if (attributes.isRegularFile()) {
                        projectFiles.add(path);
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

    private static boolean skipDirectory(Path root, Path directory, Set<String> ignored) {
        if (directory.equals(root)) {
            return false;
        }
        if (ignored.contains(repositoryPath(root, directory))) {
            return true;
        }
        var name = directory.getFileName();
        return name == null || SKIPPED_DIRECTORIES.contains(name.toString())
                || ThirdPartyTrees.contains(root, directory);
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

    static boolean hasTestDirectory(Path directory) {
        for (var name : List.of("test", "tests", "__tests__", TEST_JAVA)) {
            if (Files.isDirectory(directory.resolve(name))) {
                return true;
            }
        }
        return false;
    }

    static List<String> existingDirectories(Path root, Path directory, List<String> names) {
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

    static TreeSet<String> regularFiles(Path directory, List<String> names) {
        var files = new TreeSet<String>();
        for (var name : names) {
            if (Files.isRegularFile(directory.resolve(name))) {
                files.add(name);
            }
        }
        return files;
    }

    static void merge(Map<String, Facts> modules, String path, ModuleInput input) {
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
    static String hash(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(SHA_256).digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(SHA_256 + " is available on every JVM", e);
        }
    }

    static String coordinate(@Nullable String group, String artifactId) {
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

    static String repositoryPath(Path root, Path path) {
        var relative = root.relativize(path).toString().replace(File.separatorChar, '/');
        return relative.isEmpty() ? ROOT : relative;
    }

    static String moduleName(String path) {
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
    record ModuleInput(@Nullable String moduleId, @Nullable String packaging, String buildSystem,
    List<String> declaredDependencies, boolean testDirectoryPresent, Set<String> files,
    Map<String, String> coordinates, @Nullable String mavenCoordinate, @Nullable String parentCoordinate,
    List<String> componentRefs, @Nullable String descriptorPath, @Nullable String descriptorHash) {

        ModuleInput {
            coordinates = coordinates == null ? Map.of() : Map.copyOf(coordinates);
            componentRefs = componentRefs == null ? List.of() : List.copyOf(componentRefs);
        }
    }

    /** One descriptor file the crawl found: its file, its repository-relative path and its name. */
    record Descriptor(Path file, String path, String name) {
    }

    /** The reactor membership of a crawl, the descriptors whose reactor role could not be read, and their messages. */
    private record Reactor(Map<String, Map<String, Set<String>>> members, Set<String> unusable,
    Map<String, String> failures) {

        boolean names(String buildSystem, String memberPath) {
            return members.getOrDefault(buildSystem, Map.of()).containsKey(memberPath);
        }

        Set<String> namers(String buildSystem, String memberPath) {
            return members.getOrDefault(buildSystem, Map.of()).getOrDefault(memberPath, Set.of());
        }
    }

    /**
     * The descriptors a confined read accepted, those refused as third-party content by their target, and the test roots
     * read from them so far, by the path of the pyproject file.
     */
    private record Readable(Map<String, byte[]> contents, Set<String> thirdParty,
    Map<String, List<String>> testRoots) {

        /** The test roots a pyproject file declares; the file is parsed once, because every directory below it asks. */
        private List<String> declaredTestRoots(Path moduleRoot, String path) {
            return testRoots.computeIfAbsent(path, _ -> pyprojectTestRoots(contents.get(path), moduleRoot, path));
        }

        private static List<String> pyprojectTestRoots(byte[] content, Path moduleRoot, String path) {
            try {
                return PyprojectParser.parse(content, moduleRoot, path).testRoots();
            } catch (DescriptorParseException _) {
                // A malformed pyproject declares no test root; its own descriptor diagnostic is reported.
                return List.of();
            }
        }
    }

    /** The accumulating facts of one module path, merged across the build systems that attribute it. */
    static final class Facts {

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

    /**
     * @param fileName the name of a file, without its directory
     * @return whether the shipped catalogue attributes a file of that name to a build system as its descriptor
     */
    static boolean isDescriptorName(String fileName) {
        return COMPILED_CATALOG.isDescriptor(fileName);
    }
}
