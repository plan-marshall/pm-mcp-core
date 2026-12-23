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
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The module crawl of the change map over two trees (PM-WF-30, PM-EXT-3): the tree at the base revision, read from
 * the git objects and never checked out, and the worktree at {@code HEAD}.
 * <p>
 * Both sides run the one in-process crawl of {@link ModuleDiscovery}, so a module, a descriptor diagnostic and a
 * descriptor hash mean the same on either side. The base side is read through
 * {@link WorktreeGitRead#treeAt(String)}: the crawl writes the files of that tree into the scratch directory the
 * caller hands it, which lies outside the worktree, and crawls them there. The worktree and its index are never
 * written, so its git status is the same before and after. The content of a blob is read only where the crawl reads
 * it ({@link #readsContent(String)}); every other file is written empty, because the crawl asks only whether it
 * exists.
 * <p>
 * Enrolled discovery jobs are not run. A Maven or a Gradle module, whose edges only such a job provides, is drawn
 * without edges and named in {@link CrawledTree#edgesPartial()}; the edges of the npm and the {@code pyproject}
 * modules come through the {@link ModuleEdgeSource}. A descriptor that fails to parse is named with its diagnostic in
 * {@link CrawledTree#failedDescriptors()} and never drops its module from the tree.
 *
 * @since 0.1
 */
@UtilityClass
public final class ModuleCrawl {

    /** The side of the tree at the base revision. */
    public static final String BASE_SIDE = "base_ref";

    /** The side of the worktree at {@code HEAD}. */
    public static final String HEAD_SIDE = "head";

    /**
     * The build systems whose module edges only an enrolled discovery job provides: those of the shipped catalogue
     * that carry a template of the discovery job.
     */
    private static final Set<String> JOB_ONLY_BUILD_SYSTEMS = Arrays.stream(ProjectEnrolment.BuildSystem.values())
            .filter(buildSystem -> DiscoveryTemplates.compiledDefault(buildSystem).isPresent())
            .map(ProjectEnrolment.BuildSystem::wireName)
            .collect(Collectors.toUnmodifiableSet());

    /**
     * The most bytes of a blob the crawl takes: one more than the size above which the live crawl refuses a
     * descriptor or a document, so an oversized file is refused by the base crawl with the same diagnostic.
     */
    static final int CONTENT_LIMIT = (int) ModuleDiscovery.MAX_DESCRIPTOR_BYTES + 1;

    /** The directory whose manifests the plugin scan reads. */
    private static final String PLUGIN_DIRECTORY = "/.claude-plugin/";
    private static final String PROJECT_PATH_REFUSED = "the project path is refused: ";

    /** The path of the crawl root in a diagnostic and of a root module. */
    private static final String ROOT = ".";

    /**
     * What one crawl of two trees reads.
     *
     * @param roots            the workspace roots the project root of the worktree must lie in
     * @param projectRoot      the project root in the worktree
     * @param ignoredPaths     the seam that lists the git-ignored untracked paths of the worktree
     * @param git              the worktree-read port; only its tree read is called
     * @param baseRef          the base revision, usually the merge base
     * @param scratchDirectory an empty directory outside the worktree that the caller creates and removes; the base
     *                         tree is written into it
     * @param edgeSource       the source of the npm and {@code pyproject} edges
     * @param projectPath      the repository-relative path of the project root, for a project nested below the
     *                         repository root; {@code null} or empty for the repository root
     * @since 0.1
     */
    @Builder
    public record Request(WorkspaceRoots roots, Path projectRoot, IgnoredPathSource ignoredPaths, WorktreeGitRead git,
    String baseRef, Path scratchDirectory, ModuleEdgeSource edgeSource, @Nullable String projectPath) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Request {
            Objects.requireNonNull(roots, "roots");
            Objects.requireNonNull(projectRoot, "projectRoot");
            Objects.requireNonNull(ignoredPaths, "ignoredPaths");
            Objects.requireNonNull(git, "git");
            Objects.requireNonNull(baseRef, "baseRef");
            Objects.requireNonNull(scratchDirectory, "scratchDirectory");
            Objects.requireNonNull(edgeSource, "edgeSource");
            projectPath = projectPath == null ? "" : projectPath;
        }
    }

    /**
     * The modules and edges of one tree.
     *
     * @param snapshot          the snapshot of the crawl
     * @param edges             the edges between the modules of the snapshot, ordered by {@code (from, to)}
     * @param edgesPartial      the ids of the modules whose edges are not all known: every Maven and Gradle module,
     *                          and every module when the edge source failed
     * @param failedDescriptors the diagnostics of the module descriptors and of the crawl root that could not be read
     *                          or parsed
     * @param edgeFailure       why the edge source could not derive its edges; {@code null} when it did
     * @since 0.1
     */
    @Builder
    public record CrawledTree(ModuleDiscoverySnapshot snapshot, List<ModuleEdge> edges, Set<String> edgesPartial,
    List<DiscoveryDiagnostic> failedDescriptors, @Nullable String edgeFailure) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public CrawledTree {
            Objects.requireNonNull(snapshot, "snapshot");
            edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
            edgesPartial = Set.copyOf(Objects.requireNonNull(edgesPartial, "edgesPartial"));
            failedDescriptors = List.copyOf(Objects.requireNonNull(failedDescriptors, "failedDescriptors"));
        }
    }

    /**
     * The outcome of one crawl of two trees.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits TwoTrees, Unreadable {
    }

    /**
     * Both trees were crawled.
     *
     * @param base the tree at the base revision
     * @param head the worktree at {@code HEAD}
     * @since 0.1
     */
    public record TwoTrees(CrawledTree base, CrawledTree head) implements Outcome {

        /**
         * @throws NullPointerException if a tree is {@code null}
         */
        public TwoTrees {
            Objects.requireNonNull(base, "base");
            Objects.requireNonNull(head, "head");
        }
    }

    /**
     * One side could not be read at all, so no tree is answered for either: a missing side is never an empty tree,
     * which a delta would show as every module removed or added.
     *
     * @param side   {@link #BASE_SIDE} or {@link #HEAD_SIDE}
     * @param reason why the side could not be read
     * @since 0.1
     */
    public record Unreadable(String side, String reason) implements Outcome {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Unreadable {
            Objects.requireNonNull(side, "side");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Crawls the tree at the base revision and the worktree at {@code HEAD}.
     *
     * @param request what the crawl reads
     * @return both trees, or the side that could not be read
     * @throws NullPointerException     if the request is {@code null}
     * @throws IllegalArgumentException if the scratch directory is no empty directory or is not disjoint from the
     *                                  worktree and the project root
     */
    public static Outcome crawl(Request request) {
        Objects.requireNonNull(request, "request");
        var scratch = request.scratchDirectory();
        scratchRefusal(scratch, request.roots(), request.projectRoot()).ifPresent(refusal -> {
            throw new IllegalArgumentException(refusal);
        });
        var projectPath = request.projectPath() == null ? "" : request.projectPath();
        if (!projectPath.isEmpty() && !isPlainRelative(projectPath)) {
            return new Unreadable(BASE_SIDE, PROJECT_PATH_REFUSED + projectPath);
        }
        var treeRead = request.git().treeAt(request.baseRef());
        if (treeRead.failed()) {
            return new Unreadable(BASE_SIDE, treeRead.failure());
        }
        Path baseRoot;
        try {
            var failure = materialise(treeRead.value(), scratch);
            if (failure.isPresent()) {
                return new Unreadable(BASE_SIDE, failure.get());
            }
            baseRoot = projectPath.isEmpty() ? scratch : scratch.resolve(projectPath);
            Files.createDirectories(baseRoot);
        } catch (IOException | InvalidPathException e) {
            return new Unreadable(BASE_SIDE, "the base tree cannot be written to the scratch directory: " + e);
        }
        var base = ModuleDiscovery.discover(new WorkspaceRoots(scratch, Set.of()), baseRoot, List::of);
        if (!(base instanceof DiscoveryOutcome.Discovered(var baseSnapshot))) {
            return new Unreadable(BASE_SIDE, PROJECT_PATH_REFUSED + projectPath);
        }
        var head = ModuleDiscovery.discover(request.roots(), request.projectRoot(), request.ignoredPaths());
        if (!(head instanceof DiscoveryOutcome.Discovered(var headSnapshot))) {
            return new Unreadable(HEAD_SIDE, "the project root is refused: " + request.projectRoot());
        }
        return new TwoTrees(tree(baseSnapshot, request.edgeSource()), tree(headSnapshot, request.edgeSource()));
    }

    /**
     * @param path a repository-relative path of the tree
     * @return whether the crawl reads the content of the file at that path: a descriptor of the shipped catalogue,
     *         {@code tsconfig.json}, a manifest below {@code .claude-plugin}, an AsciiDoc or a Markdown file
     */
    static boolean readsContent(String path) {
        Objects.requireNonNull(path, "path");
        var name = path.substring(path.lastIndexOf('/') + 1);
        return ModuleDiscovery.isDescriptorName(name) || ModuleDiscovery.TSCONFIG.equals(name)
                || name.endsWith(".adoc") || name.endsWith(".md")
                || (name.endsWith(".json") && ("/" + path).contains(PLUGIN_DIRECTORY));
    }

    /**
     * Why the scratch directory is refused; empty when it is an empty directory disjoint from the enrolled root,
     * from every live worktree and from the project root, which is resolved against the enrolled root as the crawl
     * resolves it.
     */
    private static Optional<String> scratchRefusal(Path scratch, WorkspaceRoots roots, Path projectRoot) {
        if (!Files.isDirectory(scratch)) {
            return Optional.of("The scratch directory is no directory: " + scratch);
        }
        try (Stream<Path> children = Files.list(scratch)) {
            if (children.findAny().isPresent()) {
                return Optional.of("The scratch directory is not empty: " + scratch);
            }
        } catch (IOException e) {
            return Optional.of("The scratch directory cannot be read: " + e);
        }
        var canonicalScratch = ConfinedFiles.canonicalRoot(scratch);
        var trees = new ArrayList<Path>(roots.liveWorktrees());
        trees.add(roots.enrolledRoot());
        trees.add(roots.enrolledRoot().resolve(projectRoot));
        for (var root : trees) {
            var canonicalRoot = ConfinedFiles.canonicalRoot(root);
            if (canonicalScratch.startsWith(canonicalRoot) || canonicalRoot.startsWith(canonicalScratch)) {
                return Optional.of("The scratch directory and the worktree must be disjoint: " + scratch);
            }
        }
        return Optional.empty();
    }

    /**
     * Writes the files of the tree into the scratch directory: the content of the files the crawl reads, every other
     * file empty.
     *
     * @return why the tree cannot be written; empty when it was
     */
    private static Optional<String> materialise(WorktreeGitRead.RevisionTree tree, Path scratch) throws IOException {
        var paths = tree.paths();
        for (var path : paths) {
            if (!isPlainRelative(path)) {
                return Optional.of("the tree names a path that is no plain repository-relative path: " + path);
            }
        }
        for (var path : paths) {
            var target = scratch.resolve(path);
            Files.createDirectories(target.getParent());
            if (readsContent(path)) {
                var content = tree.content(path, CONTENT_LIMIT);
                if (content.failed()) {
                    return Optional.of(path + ": " + content.failure());
                }
                var bytes = content.value();
                Files.write(target, bytes.length > CONTENT_LIMIT ? Arrays.copyOf(bytes, CONTENT_LIMIT) : bytes);
            } else {
                Files.write(target, new byte[0]);
            }
        }
        return Optional.empty();
    }

    /** Whether every segment of the path is a plain name: none empty, none a dot name, none {@code .git}. */
    private static boolean isPlainRelative(String path) {
        if (path.isEmpty() || path.indexOf('\\') >= 0) {
            return false;
        }
        for (var segment : path.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment) || ".git".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    private static CrawledTree tree(ModuleDiscoverySnapshot snapshot, ModuleEdgeSource source) {
        var ids = new TreeSet<String>();
        var partial = new TreeSet<String>();
        for (var module : snapshot.modules()) {
            ids.add(module.moduleId());
            if (JOB_ONLY_BUILD_SYSTEMS.stream().anyMatch(module::hasBuildSystem)) {
                partial.add(module.moduleId());
            }
        }
        var read = source.edges(snapshot);
        if (!read.readable()) {
            partial.addAll(ids);
        }
        var edges = new TreeSet<ModuleEdge>();
        for (var edge : read.edges()) {
            if (ids.contains(edge.from()) && ids.contains(edge.to()) && !edge.from().equals(edge.to())) {
                edges.add(edge);
            }
        }
        return new CrawledTree(snapshot, List.copyOf(edges), partial, failedDescriptors(snapshot), read.failure());
    }

    /**
     * The diagnostics that name a module descriptor, a manifest below {@code .claude-plugin} or the crawl root: a
     * note about a descriptor the crawl excludes as no module (one in a build-output or a fixture directory) is
     * none.
     */
    private static List<DiscoveryDiagnostic> failedDescriptors(ModuleDiscoverySnapshot snapshot) {
        var modulePaths = new TreeSet<String>();
        snapshot.modules().forEach(module -> modulePaths.add(module.path()));
        var failed = new ArrayList<DiscoveryDiagnostic>();
        for (var diagnostic : snapshot.diagnostics()) {
            var path = diagnostic.path();
            var slash = path.lastIndexOf('/');
            var directory = slash < 0 ? ROOT : path.substring(0, slash);
            var manifest = path.endsWith(".json") && ("/" + path).contains(PLUGIN_DIRECTORY);
            if (ROOT.equals(path) || manifest || (ModuleDiscovery.isDescriptorName(path.substring(slash + 1))
                    && modulePaths.contains(directory))) {
                failed.add(diagnostic);
            }
        }
        return failed;
    }
}
