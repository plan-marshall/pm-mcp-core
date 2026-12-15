/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import de.cuioss.git.document.core.CapabilityRefusedException;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.errors.RepositoryNotFoundException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.jspecify.annotations.Nullable;

/**
 * The one rule of a path a commit cannot stage, shared by the commit that applies it and the staging set of a scope
 * that partitions its dirty paths by it (PM-WF-16, Stages 3 and 4). It has three parts, applied in this order:
 * <ul>
 * <li>the textual rule of {@link CommitPaths#isRefusedText(String)};</li>
 * <li>the file-system rule: a path that is absolute on the platform, outside the root lexically, a directory, or whose
 * parent directory a symbolic link carries outside the real root, or that is no legal path of the file system;</li>
 * <li>the tracked-tree rule: a path that names a directory of the index or of the head tree although the worktree no
 * longer holds it as one, because a Git pathspec is prefix-based and would stage every path below it.</li>
 * </ul>
 * <p>
 * Neither the file-system rule nor the tracked-tree rule follows a final symbolic link: git records a link as a link, so
 * a link to a directory, a link to a target outside the root and a dangling link are each a legal commit path. The two
 * readers therefore answer the same for a name the commit would refuse: {@link JGitOperations#commit} refuses it with
 * {@code PATH_REFUSED} before anything is staged, and {@code StagingSets} puts it in the {@code outside} set where the
 * footprint check names it.
 *
 * @since 0.1
 */
@UtilityClass
public final class CommitPathRefusals {

    /**
     * The detail of a refused path whose whole text is blank: the path has no nameable text, and naming it would itself
     * be a blank detail, which the library's {@code GitResult.of} refuses.
     */
    static final String EMPTY_PATH = "empty path";

    /**
     * The refusal of one path: {@link GitOutcome#PATH_REFUSED} with a detail that is never blank. A path with text names
     * itself; a path whose whole text is blank answers the fixed {@link #EMPTY_PATH} wording. Every operation of the
     * module that refuses a path answers through this method, so the detail rule has one place.
     *
     * @param path the refused path
     * @param <V>  the value type of the refusing operation
     * @return {@link GitOutcome#PATH_REFUSED} with the naming detail
     */
    public static <V> GitResult<V> refusedPath(String path) {
        return GitResult.of(GitOutcome.PATH_REFUSED, pathDetail(path));
    }

    /**
     * The refusal of a path that is no repository: {@link GitOutcome#NOT_A_REPOSITORY} with a detail that is never
     * blank. The root names itself; a root whose text is blank answers the fixed {@link #EMPTY_PATH} wording. Every
     * operation that reports a root or a cache path as no repository answers through this method, so the detail rule
     * has one place and no caller text reaches {@code GitResult.of} blank.
     *
     * @param root the refused root
     * @param <V>  the value type of the refusing operation
     * @return {@link GitOutcome#NOT_A_REPOSITORY} with the naming detail
     */
    public static <V> GitResult<V> refusedRepository(Path root) {
        return GitResult.of(GitOutcome.NOT_A_REPOSITORY, pathDetail(root.toString()));
    }

    private static String pathDetail(String path) {
        return path.isBlank() ? EMPTY_PATH : path;
    }

    /**
     * The textual rule, the one the commit shares with the staging set.
     * <p>
     * It stays a delegation rather than a second copy: {@link CommitPaths} owns the grammar ({@code CommitPathsTest}
     * pins it), and this class holds the shared implementations. Both readers compose the predicates themselves —
     * {@code JGitOperations.commit} and {@code StagingSets.derive} each test the textual rule and
     * {@link #isRefusedLocation(Path, String)} — so no combined answer is offered, and the two read the same
     * implementations rather than copies of them.
     *
     * @param path a repository-relative path
     * @return whether the path is no literal commit path of one file by its text alone
     */
    public static boolean isRefusedText(String path) {
        return CommitPaths.isRefusedText(path);
    }

    /**
     * The file-system rule: no legal path, absolute on this platform, outside the root lexically, a directory, or a
     * parent directory that a symbolic link carries outside the real root. The final entry is not followed, so a final
     * link, dangling or pointing anywhere, stays a legal commit path, and a real directory is refused because JGit's
     * pathspec would expand it to every path below it.
     *
     * @param root the worktree root
     * @param path a repository-relative path
     * @return whether the path is no legal file location inside the root
     */
    public static boolean isRefusedLocation(Path root, String path) {
        return resolveConfined(root, path)
                .map(resolved -> Files.isDirectory(resolved, LinkOption.NOFOLLOW_LINKS))
                .orElse(true);
    }

    /**
     * Resolves a path inside the confined worktree root, without refusing a real directory target: a path that is
     * illegal on the platform, absolute, outside the root lexically, equal to the root, or traverses a parent
     * symbolic link outside the real root answers empty.
     */
    static Optional<Path> resolveConfined(Path root, String path) {
        try {
            var relative = root.getFileSystem().getPath(path);
            if (relative.isAbsolute()) {
                return Optional.empty();
            }
            var normalRoot = root.toAbsolutePath().normalize();
            var resolved = normalRoot.resolve(relative).normalize();
            if (!resolved.startsWith(normalRoot) || resolved.equals(normalRoot)) {
                return Optional.empty();
            }
            return isParentConfined(normalRoot, Objects.requireNonNull(resolved.getParent(), "parent"))
                    ? Optional.of(resolved)
                    : Optional.empty();
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    /**
     * The tracked-tree rule over the checkout's own repository: the names that are a directory of the index or of the
     * head tree although the worktree no longer holds them as one. The worktree root is opened through
     * {@link RefusingFS}, so no operation starts a process. The rule stays silent when it cannot read the repository:
     * a checkout whose repository or index cannot be read yields no name, so the staging set decides by the textual and
     * file-system rules alone and the commit reports the condition — the tracked-tree answer is not invented for a
     * state it cannot read (see {@link de.planmarshall.provider.git.primitive.CommitSite#dirtyPaths}). The
     * {@link JGitInternalException} arm of the catch is the defensive twin of the {@link IOException} one and no test
     * reaches it: the one internal exception this path could raise deliberately is
     * {@link CapabilityRefusedException}, and the path starts no process.
     *
     * @param worktree the worktree root
     * @param names    the repository-relative candidates
     * @return the names the tracked-tree rule refuses, sorted; none when the repository cannot be read
     */
    public static SortedSet<String> refusedTrackedTrees(Path worktree, Collection<String> names) {
        if (names.isEmpty()) {
            return Collections.emptySortedSet();
        }
        try (Repository repository = open(worktree)) {
            return refusedTrackedTrees(repository, names);
        } catch (IOException | JGitInternalException _) {
            return Collections.emptySortedSet();
        }
    }

    /**
     * The tracked-tree rule over an opened repository: a name is refused when the index holds an entry below it or the
     * head tree holds a subtree there. A name that is itself a symbolic link in the worktree is not refused by this
     * rule: it judges a name by the index and the head tree alone, and git commits a link as a link. The index is
     * checked whether or not {@code HEAD} resolves; only the head-tree check needs {@code HEAD}.
     *
     * @param repository the repository
     * @param names      the repository-relative candidates
     * @return the names the tracked-tree rule refuses, sorted
     * @throws IOException when the head tree or the index cannot be read
     */
    static SortedSet<String> refusedTrackedTrees(Repository repository, Collection<String> names) throws IOException {
        var refused = new TreeSet<String>();
        if (names.isEmpty()) {
            return refused;
        }
        var workTree = repository.getWorkTree().toPath();
        var index = repository.readDirCache();
        var headId = repository.resolve(Constants.HEAD + "^{commit}");
        try (RevWalk walk = new RevWalk(repository)) {
            var headTree = headId == null ? null : walk.parseCommit(headId).getTree();
            for (var name : names) {
                if (Files.isSymbolicLink(workTree.resolve(name))) {
                    continue;
                }
                if (index.getEntriesWithin(name + "/").length > 0 || isHeadSubtree(repository, headTree, name)) {
                    refused.add(name);
                }
            }
        }
        return refused;
    }

    /**
     * Opens a git directory as a repository, the directory itself and nothing around it: no walk up to an enclosing
     * working repository. The directory is the bare cache repository or the {@code .git} directory of a working
     * repository; a directory that is absent or holds no {@code HEAD} is no repository, so a read of it answers
     * {@code NOT_A_REPOSITORY} instead of the repository that encloses it.
     *
     * @param gitDir the git directory
     * @return the opened repository
     * @throws IOException when the directory holds no repository
     */
    static Repository openGitDirectory(Path gitDir) throws IOException {
        if (!Files.exists(gitDir.resolve(Constants.HEAD))) {
            throw new RepositoryNotFoundException(gitDir.toFile());
        }
        return new FileRepositoryBuilder().setFS(new RefusingFS()).setGitDir(gitDir.toFile()).setMustExist(true).build();
    }

    /**
     * Opens a worktree root as a repository without ever starting a process. The builder is given the library's
     * {@link RefusingFS} by this method itself, so no caller can hand it another file system.
     *
     * @param worktree the root that holds the checkout
     * @return the opened repository
     * @throws IOException when the root holds no repository
     */
    static Repository open(Path worktree) throws IOException {
        var builder = new FileRepositoryBuilder().setFS(new RefusingFS()).setMustExist(true);
        Path dotGit = worktree.resolve(Constants.DOT_GIT);
        if (Files.exists(dotGit)) {
            builder.setWorkTree(worktree.toFile());
        } else {
            builder.findGitDir(worktree.toFile());
            if (builder.getGitDir() == null) {
                throw new RepositoryNotFoundException(worktree.toFile());
            }
        }
        return builder.build();
    }

    private static boolean isHeadSubtree(Repository repository, @Nullable RevTree headTree, String path)
            throws IOException {
        if (headTree == null) {
            return false;
        }
        try (TreeWalk treeWalk = TreeWalk.forPath(repository, path, headTree)) {
            return treeWalk != null && treeWalk.isSubtree();
        }
    }

    /**
     * Whether the parent directory of a commit path lies inside the real repository root once every symbolic link on the
     * way is followed. A parent that does not exist is judged by its nearest existing ancestor; an ancestor that is a
     * dangling link resolves to nothing and is not confined. A root that cannot be resolved is left to the opening of the
     * repository, which reports it.
     *
     * @param normalRoot the absolute, normalised worktree root
     * @param parent     the lexically confined parent of the path
     * @return {@code true} if the parent stays inside the real root
     */
    private static boolean isParentConfined(Path normalRoot, Path parent) {
        Path realRoot;
        try {
            realRoot = normalRoot.toRealPath();
        } catch (IOException _) {
            return true;
        }
        Path existing = parent;
        while (!existing.equals(normalRoot) && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            existing = Objects.requireNonNull(existing.getParent(), "ancestor");
        }
        try {
            return existing.toRealPath().startsWith(realRoot);
        } catch (IOException _) {
            return false;
        }
    }
}
