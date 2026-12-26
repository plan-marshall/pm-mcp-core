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
 * without edges and named in {@link CrawledTree#edgesPartial()}, and so is every module with a build system the
 * answer of the {@link ModuleEdgeSource} does not name: the documentation module and the plugin bundles of a
 * marketplace, unless the source derives their cross references. A descriptor that could not be read or parsed is
 * named with its diagnostic in {@link CrawledTree#failedDescriptors()} and never drops its module from the tree; the
 * note that a descriptor is no module ({@link DiscoveryDiagnostic.Kind#NO_MODULE}) is none, also where its directory
 * holds a module of another build system. The submodules and symbolic links the base tree names and does not read
 * are carried in {@link CrawledTree#entriesNotRead()}, with the directory of each that is a descriptor, because the
 * crawl of the worktree reads the checkout of a submodule and a descriptor through a link and so sees a module there.
 * <p>
 * The documentation folder ({@code doc}, {@code docs}) and a bundle folder of a marketplace that is a link is followed
 * by the scans of the worktree to its target, which the base tree does not name. A module that either side reaches
 * only through such a link is named in {@link TwoTrees#linked()}, so a reader does not compare it; the discovery
 * itself is the same as for every other caller.
 * <p>
 * Two known limits follow from the port, whose {@code entriesNotRead()} names a path without its kind and without the
 * target of a link. A submodule mounted under the name of a descriptor is taken for a linked descriptor, so the
 * modules only one side holds in its directory are reported as not comparable although they are. And a whole
 * marketplace behind a link of the base that the worktree no longer holds leaves no bundle to name.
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
     * @param entriesNotRead    the paths, relative to the project root, of the submodules and symbolic links the
     *                          side names and does not read, and the directory of each that is a descriptor; a
     *                          module at or below one is not in the snapshot although the other side may hold it.
     *                          Empty for the worktree: its crawl reads the content of a submodule and a descriptor
     *                          through a link from the disk. Its descriptor walk follows no link to a
     *                          directory; the documentation scan and the bundle scan do follow one inside the
     *                          project, and such a module is in {@link TwoTrees#linked()}
     * @since 0.1
     */
    @Builder
    public record CrawledTree(ModuleDiscoverySnapshot snapshot, List<ModuleEdge> edges, Set<String> edgesPartial,
    List<DiscoveryDiagnostic> failedDescriptors, @Nullable String edgeFailure, List<String> entriesNotRead) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public CrawledTree {
            Objects.requireNonNull(snapshot, "snapshot");
            edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
            edgesPartial = Set.copyOf(Objects.requireNonNull(edgesPartial, "edgesPartial"));
            failedDescriptors = List.copyOf(Objects.requireNonNull(failedDescriptors, "failedDescriptors"));
            entriesNotRead = List.copyOf(Objects.requireNonNull(entriesNotRead, "entriesNotRead"));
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
     * A documentation module or a plugin bundle that one of the two trees reaches only through a linked directory.
     *
     * @param name  the name it is shown with: its id at the head, else the id it has without a link
     * @param paths the paths of the modules that stand for it in either tree; the path of the link when neither tree
     *              shows one, as for a link the head no longer holds
     * @since 0.1
     */
    public record LinkedModule(String name, Set<String> paths) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public LinkedModule {
            Objects.requireNonNull(name, "name");
            paths = Set.copyOf(Objects.requireNonNull(paths, "paths"));
        }
    }

    /**
     * Both trees were crawled.
     *
     * @param base   the tree at the base revision
     * @param head   the worktree at {@code HEAD}
     * @param linked the modules a side reaches only through a linked directory: the trees do not say whether the plan
     *               changed them
     * @since 0.1
     */
    public record TwoTrees(CrawledTree base, CrawledTree head, List<LinkedModule> linked) implements Outcome {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public TwoTrees {
            Objects.requireNonNull(base, "base");
            Objects.requireNonNull(head, "head");
            linked = List.copyOf(Objects.requireNonNull(linked, "linked"));
        }

        /**
         * Two trees without a module behind a linked directory.
         *
         * @param base the tree at the base revision
         * @param head the worktree at {@code HEAD}
         * @throws NullPointerException if a tree is {@code null}
         */
        public TwoTrees(CrawledTree base, CrawledTree head) {
            this(base, head, List.of());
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
        var notRead = entriesNotRead(treeRead.value(), projectPath);
        Path baseRoot;
        try {
            var failure = materialise(treeRead.value(), scratch);
            if (failure.isPresent()) {
                return new Unreadable(BASE_SIDE, failure.get());
            }
            baseRoot = projectPath.isEmpty() ? scratch : scratch.resolve(projectPath);
            Files.createDirectories(baseRoot);
            LinkedFolders.createUnreadBundles(baseRoot, notRead);
        } catch (IOException | InvalidPathException e) {
            return new Unreadable(BASE_SIDE, "the base tree cannot be written to the scratch directory: " + e);
        }
        var base = ModuleDiscovery.discover(new WorkspaceRoots(scratch, Set.of()), baseRoot, List::of);
        if (!(base instanceof DiscoveryOutcome.Discovered(var baseSnapshot, _))) {
            return new Unreadable(BASE_SIDE, PROJECT_PATH_REFUSED + projectPath);
        }
        var head = ModuleDiscovery.discover(request.roots(), request.projectRoot(), request.ignoredPaths());
        if (!(head instanceof DiscoveryOutcome.Discovered(var headSnapshot, _))) {
            return new Unreadable(HEAD_SIDE, "the project root is refused: " + request.projectRoot());
        }
        var headRoot = request.roots().enrolledRoot().resolve(request.projectRoot());
        var linked = LinkedFolders.of(
                LinkedFolders.Side.builder().root(baseRoot).snapshot(baseSnapshot)
                        .bundles(MarshallPluginScan.sources(baseRoot)).notRead(notRead).build(),
                LinkedFolders.Side.builder().root(headRoot).snapshot(headSnapshot)
                        .bundles(MarshallPluginScan.sources(headRoot)).notRead(List.of()).build());
        return new TwoTrees(tree(baseSnapshot, request.edgeSource(), notRead),
                tree(headSnapshot, request.edgeSource(), List.of()), linked);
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

    /**
     * The entries the tree names and does not read, relative to the project root and ordered: an entry below the
     * project path loses that prefix, an entry at or above the project path is the project root, and an entry beside
     * it is left out.
     */
    private static List<String> entriesNotRead(WorktreeGitRead.RevisionTree tree, String projectPath) {
        var entries = new TreeSet<String>();
        for (var entry : tree.entriesNotRead()) {
            if (projectPath.isEmpty()) {
                addNotRead(entries, entry);
            } else if (entry.startsWith(projectPath + "/")) {
                addNotRead(entries, entry.substring(projectPath.length() + 1));
            } else if (entry.equals(projectPath) || projectPath.startsWith(entry + "/")) {
                entries.add(ROOT);
            }
        }
        return List.copyOf(entries);
    }

    /**
     * Adds an entry below the project root and, for a descriptor, its directory: the crawl of the worktree reads a
     * descriptor through a symbolic link, so the module of that directory is one the base tree cannot show.
     */
    private static void addNotRead(Set<String> entries, String entry) {
        entries.add(entry);
        var slash = entry.lastIndexOf('/');
        if (ModuleDiscovery.isDescriptorName(entry.substring(slash + 1))) {
            entries.add(slash < 0 ? ROOT : entry.substring(0, slash));
        }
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

    private static CrawledTree tree(ModuleDiscoverySnapshot snapshot, ModuleEdgeSource source,
            List<String> entriesNotRead) {
        var ids = new TreeSet<String>();
        var partial = new TreeSet<String>();
        for (var module : snapshot.modules()) {
            ids.add(module.moduleId());
        }
        var read = source.edges(snapshot);
        if (!read.readable()) {
            partial.addAll(ids);
        }
        for (var module : snapshot.modules()) {
            if (JOB_ONLY_BUILD_SYSTEMS.stream().anyMatch(module::hasBuildSystem)
                    || !read.buildSystems().containsAll(module.buildSystems())) {
                partial.add(module.moduleId());
            }
        }
        var edges = new TreeSet<ModuleEdge>();
        for (var edge : read.edges()) {
            if (ids.contains(edge.from()) && ids.contains(edge.to()) && !edge.from().equals(edge.to())) {
                edges.add(edge);
            }
        }
        return new CrawledTree(snapshot, List.copyOf(edges), partial, failedDescriptors(snapshot), read.failure(),
                entriesNotRead);
    }

    /**
     * The diagnostics of a module descriptor, a manifest below {@code .claude-plugin} or the crawl root that could
     * not be read or parsed. The note that the module-set rule excludes a descriptor as no module is none, whatever
     * its directory holds: the kind of the diagnostic decides, never the text of its message.
     */
    private static List<DiscoveryDiagnostic> failedDescriptors(ModuleDiscoverySnapshot snapshot) {
        var modulePaths = new TreeSet<String>();
        snapshot.modules().forEach(module -> modulePaths.add(module.path()));
        var failed = new ArrayList<DiscoveryDiagnostic>();
        for (var diagnostic : snapshot.diagnostics()) {
            if (diagnostic.kind() == DiscoveryDiagnostic.Kind.NO_MODULE) {
                continue;
            }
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
