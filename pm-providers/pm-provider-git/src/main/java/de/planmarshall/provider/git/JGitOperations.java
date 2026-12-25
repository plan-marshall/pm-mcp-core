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
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.worktrees.JGitWorktreeOperations;
import de.cuioss.git.document.core.worktrees.WorktreeOperations;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import org.eclipse.jgit.api.CommitCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.EmptyCommitException;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.dircache.DirCacheIterator;
import org.eclipse.jgit.errors.LockFailedException;
import org.eclipse.jgit.errors.NoWorkTreeException;
import org.eclipse.jgit.errors.RepositoryNotFoundException;
import org.eclipse.jgit.errors.RevWalkException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.FileTreeIterator;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.WorkingTreeIterator;
import org.eclipse.jgit.treewalk.filter.PathFilter;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.eclipse.jgit.util.FileUtils;
import org.jspecify.annotations.Nullable;

/**
 * The native variant of the git contract on JGit: a facade over the shared foundation {@code git-core} for every
 * operation the library serves, and this module's own code for what the library does not (PLAN-PV-10).
 * <p>
 * {@code open}, {@code log}, {@code fetch}, {@code push}, {@code init}, {@code initCache}, {@code fetchCommit} and
 * {@code readFile} are served by {@link JGitRepositoryOperations}; the working trees, the commit with an explicit path
 * set, the worktree digest, the project reads and the capture operations stay local and obtain their repository
 * through the one opening point of {@link CommitPathRefusals}, which builds it on the library's
 * {@link de.cuioss.git.document.core.RefusingFS}, so no operation of this module starts a process.
 * <p>
 * The results speak the library's {@link GitResult} and {@link GitOutcome}. The outcomes this module's local
 * behaviour once named on its own are mapped in {@link GitCoreMapping}, in one place: the local operations that can
 * reach {@link de.cuioss.git.document.core.RefusingFS} ({@code worktreeSha}, {@code status}, {@code commit},
 * {@code captureSnapshot}) and the
 * delegated library operations ({@code init}, {@code open}, {@code log}, {@code worktreeAdd}, {@code worktreeList},
 * {@code worktreeRemove}, {@code releaseBranchReservation}, {@code fetch}, {@code push}, {@code initCache},
 * {@code fetchCommit}, {@code readFile}) prefix a capability refusal with {@code capability refused:} (whether caught
 * locally as {@link CapabilityRefusedException} or returned by the library under the reason tokens {@code RefusingFS}
 * emits at the resolved library version); no real stimulus reaches {@code worktreeList},
 * {@code releaseBranchReservation} and {@code fetchCommit}, so the prefix of those three is proved only by a
 * delegation test with an injected collaborator, whereas pure object- and ref-store reads ({@code mergeBase}, {@code readTreeAt}, {@code blame},
 * {@code mergePreview}, {@code diff}, {@code logRange}, {@code captureRefWrite}) start no process and cannot raise a
 * capability refusal; a {@code REFUSED_BY_POLICY} of {@code fetch}, {@code push} and {@code fetchCommit} names no
 * remote-refused class, so read the detail.
 *
 * @since 0.1
 */
@SuppressWarnings("java:S6539") // the contract's records, git-core's types and the helpers it calls; inherent (ADR 011)
public final class JGitOperations implements GitOperations {

    /**
     * The transport timeout of {@code git.fetch-commit} in seconds: connect and every read. The library applies the
     * same bound to the cache transport ({@code JGitRepositoryOperations.TRANSPORT_TIMEOUT_SECONDS}).
     */
    public static final int FETCH_TIMEOUT_SECONDS = 60;

    /** The detail of {@link GitOutcome#NOTHING_TO_COMMIT}. */
    private static final String NO_CHANGES = "no changes";

    /** The directory of the linked worktrees' administration below the common directory: git's own layout. */
    private static final String WORKTREES_DIRECTORY = "worktrees";

    /** The file of a linked worktree's administration directory that locks it: git's own layout. */
    private static final String LOCK_FILE = "locked";

    /** Git's lock file of an index, beside the index in the git directory of its worktree. */
    private static final String INDEX_LOCK_FILE = "index.lock";

    private final RepositoryOperations repositories;
    private final WorktreeOperations worktrees;

    /**
     * @param remotePolicy the remotes the transport may contact
     */
    public JGitOperations(RemotePolicy remotePolicy) {
        this(new JGitRepositoryOperations(remotePolicy), new JGitWorktreeOperations());
    }

    JGitOperations(RepositoryOperations repositories, WorktreeOperations worktrees) {
        this.repositories = Objects.requireNonNull(repositories, "repositories");
        this.worktrees = Objects.requireNonNull(worktrees, "worktreeOperations");
    }

    /**
     * Initializes an empty repository with the refusing file system (setup and tests).
     *
     * @param root          the worktree root to create
     * @param initialBranch the initial branch name
     * @return {@code OK} with the repository facts, or {@code FAILED}
     */
    public GitResult<RepositoryInfo> init(Path root, String initialBranch) {
        GitResult<RepositoryOperations.RepositoryInfo> created =
                repositories.init(root, initialBranch);
        return created.isOk() ? GitResult.ok(info(Objects.requireNonNull(created.value())))
                : withoutValue(created);
    }

    @Override
    public GitResult<RepositoryInfo> open(Path root) {
        GitResult<RepositoryOperations.RepositoryInfo> opened = repositories.open(root);
        return opened.isOk() ? GitResult.ok(info(Objects.requireNonNull(opened.value())))
                : withoutValue(opened);
    }

    @Override
    public GitResult<WorktreeSha> worktreeSha(Path root) {
        String step = "open";
        try (Repository repository = openRepository(root)) {
            step = "head";
            ObjectId head = repository.resolve(Constants.HEAD);
            if (head == null) {
                return GitCoreMapping.unavailable("head: unresolvable HEAD");
            }
            step = "status";
            WorktreeStatus status = WorktreeStatusReader.read(repository, false);
            step = "read";
            String digest = WorktreeShaDigest.digest(head.name(), repository.getWorkTree().toPath(),
                    WorktreeStatusReader.digestPaths(status));
            return GitResult.ok(new WorktreeSha(digest, WorktreeSha.CURRENT_VERSION));
        } catch (NoWorkTreeException _) {
            return GitCoreMapping.unavailable(step + ": no worktree");
        } catch (CapabilityRefusedException e) {
            return GitCoreMapping.capabilityRefused(e.getReason());
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            return GitCoreMapping.unavailable(step + ": " + e.getClass().getName());
        }
    }

    @Override
    public GitResult<WorktreeStatus> status(StatusInput input) {
        try (Repository repository = openRepository(input.root())) {
            return GitResult.ok(WorktreeStatusReader.read(repository, input.listIgnored()));
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (NoWorkTreeException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root() + " is no worktree");
        } catch (CapabilityRefusedException e) {
            return GitCoreMapping.capabilityRefused(e.getReason());
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<Worktree> worktreeAdd(WorktreeAddInput input) {
        GitResult<WorktreeOperations.Worktree> added =
                worktrees.worktreeAdd(
                        WorktreeOperations.WorktreeAddInput.builder()
                                .root(input.root())
                                .path(input.path())
                                .branch(input.branch())
                                .createBranch(input.createBranch())
                                .startPoint(input.startPoint())
                                .build());
        return added.isOk() ? GitResult.ok(toWorktree(Objects.requireNonNull(added.value()), null, false))
                : withoutValue(added);
    }

    @Override
    public GitResult<List<Worktree>> worktreeList(Path root) {
        GitResult<List<WorktreeOperations.Worktree>> listed =
                worktrees.worktreeList(root);
        if (!listed.isOk()) {
            return withoutValue(listed);
        }
        var worktreesOfRoot = Objects.requireNonNull(listed.value());
        var opened = repositories.open(root);
        if (!opened.isOk()) {
            return withoutValue(opened);
        }
        var commonDir = Objects.requireNonNull(opened.value()).commonDir();
        return GitResult.ok(worktreesOfRoot.stream()
                .map(worktree -> toWorktree(worktree, lockReason(commonDir, worktree).orElse(null),
                        indexLocked(commonDir, worktree))).toList());
    }

    /** Whether the lock file of a worktree's index stands in its git directory; false for one the library names not. */
    private static boolean indexLocked(Path commonDir, WorktreeOperations.Worktree worktree) {
        var name = worktree.name();
        if (name == null && !worktree.main()) {
            return false;
        }
        var gitDirectory = name == null ? commonDir : commonDir.resolve(WORKTREES_DIRECTORY).resolve(name);
        return Files.exists(gitDirectory.resolve(INDEX_LOCK_FILE), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * The reason of a locked worktree: the text of git's {@code locked} file in its administration directory, trimmed.
     * A lock file that cannot be read, that is gone by the time it is read, or that is no regular file names no
     * reason, and bytes that are no UTF-8 are decoded leniently: an unreadable reason is somebody's lock, never the
     * lock of an addition, and it never fails the listing.
     *
     * @return the reason, empty text included; empty for a worktree that is not locked or that the library names not
     */
    private static Optional<String> lockReason(Path commonDir, WorktreeOperations.Worktree worktree) {
        var name = worktree.name();
        if (!worktree.locked() || name == null) {
            return Optional.empty();
        }
        var lock = lockFile(commonDir, name);
        if (!Files.isRegularFile(lock, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of("");
        }
        try {
            return Optional.of(new String(Files.readAllBytes(lock), StandardCharsets.UTF_8).strip());
        } catch (IOException _) {
            return Optional.of("");
        }
    }

    /** Git's lock file of a linked worktree: {@code worktrees/<name>/locked} below the common directory. */
    private static Path lockFile(Path commonDir, String name) {
        return commonDir.resolve(WORKTREES_DIRECTORY).resolve(name).resolve(LOCK_FILE);
    }

    @Override
    public GitResult<Path> worktreeRemove(Path root, Path worktree) {
        var removed = worktrees.worktreeRemove(root, worktree);
        return removed.isOk() ? removed : withoutValue(removed);
    }

    @Override
    public GitResult<String> releaseBranchReservation(Path root, String branch) {
        var released = worktrees.releaseBranchReservation(root, branch);
        return released.isOk() ? released : withoutValue(released);
    }

    @Override
    public GitResult<Path> releaseInitializingLock(Path root, Path worktree) {
        Objects.requireNonNull(worktree, "worktree");
        var listed = worktreeList(root);
        if (!listed.isOk()) {
            return withoutValue(listed);
        }
        var target = worktree.toAbsolutePath().normalize();
        var found = Objects.requireNonNull(listed.value()).stream()
                .filter(candidate -> !candidate.main() && samePath(candidate.path(), target))
                .findFirst();
        if (found.isEmpty()) {
            return GitResult.of(GitOutcome.WORKTREE_NOT_FOUND, target.toString());
        }
        var entry = found.get();
        if (!entry.locked()) {
            return GitResult.of(GitOutcome.NOT_FOUND, target + " is not locked");
        }
        if (!entry.initializing()) {
            return GitResult.of(GitOutcome.WORKTREE_LOCKED, target.toString());
        }
        var opened = repositories.open(root);
        if (!opened.isOk()) {
            return withoutValue(opened);
        }
        var lock = lockFile(Objects.requireNonNull(opened.value()).commonDir(),
                Objects.requireNonNull(entry.name(), "name"));
        try {
            if (!stillInitializing(lock)) {
                return GitResult.of(GitOutcome.WORKTREE_LOCKED, target.toString());
            }
            Files.deleteIfExists(lock);
            return GitResult.ok(entry.path());
        } catch (IOException e) {
            return failure(e);
        }
    }

    /**
     * Reads the lock again right before it is deleted, so a lock somebody wrote since the listing is not released.
     * Git's lock file names no owner, so the read and the deletion are still two steps.
     *
     * @return whether the lock file is gone or still names the reason of an addition
     * @throws IOException when the lock file cannot be read
     */
    private static boolean stillInitializing(Path lock) throws IOException {
        return !Files.isRegularFile(lock, LinkOption.NOFOLLOW_LINKS) || GitOperations.LOCK_INITIALIZING
                .equals(new String(Files.readAllBytes(lock), StandardCharsets.UTF_8).strip());
    }

    /** Whether a listed worktree root, which the library reports as a real path, is the asked path. */
    private static boolean samePath(Path listed, Path asked) {
        if (listed.equals(asked)) {
            return true;
        }
        try {
            return Files.exists(asked, LinkOption.NOFOLLOW_LINKS) && listed.equals(asked.toRealPath());
        } catch (IOException _) {
            return false;
        }
    }

    @Override
    public GitResult<List<String>> unstage(UnstageInput input) {
        List<String> paths = input.paths();
        var refused = refusedCommitPath(input.root(), paths);
        if (refused.isPresent()) {
            return CommitPathRefusals.refusedPath(refused.get());
        }
        if (paths.isEmpty()) {
            return GitResult.ok(paths);
        }
        try (Repository repository = openRepository(input.root())) {
            // JGit's reset asks for the lock itself and wraps a refused one in a plain RuntimeException
            return unstage(repository, repository.lockDirCache(), paths);
        } catch (LockFailedException _) {
            return GitResult.of(GitOutcome.WORKTREE_LOCKED, "the index of " + input.root() + " is locked");
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (CapabilityRefusedException e) {
            return GitCoreMapping.capabilityRefused(e.getReason());
        } catch (IOException e) {
            return failure(e);
        }
    }

    /**
     * Puts the listed paths of a locked index back to {@code HEAD}, and releases the lock on every exit.
     *
     * @param repository the repository
     * @param index      its index, whose lock this call holds
     * @param paths      the listed paths
     * @return {@code OK} with the paths, or {@code WORKTREE_DIRTY} with the path the index alone holds
     * @throws IOException when the index, the head tree or a file cannot be read, or the index cannot be written
     */
    private static GitResult<List<String>> unstage(Repository repository, DirCache index, List<String> paths)
            throws IOException {
        try {
            var onlyStaged = stagedOnly(repository, index, paths);
            if (onlyStaged.isPresent()) {
                return GitResult.of(GitOutcome.WORKTREE_DIRTY, onlyStaged.get());
            }
            var atHead = headEntries(repository, paths);
            var entries = new ArrayList<DirCacheEntry>();
            for (var position = 0; position < index.getEntryCount(); position++) {
                var entry = index.getEntry(position);
                if (!listedOrBelow(entry.getPathString(), paths)) {
                    entries.add(entry);
                }
            }
            entries.addAll(atHead);
            rebuildIndex(index, entries);
            return GitResult.ok(paths);
        } finally {
            index.unlock();
        }
    }

    /** The index entries {@code HEAD} gives at and below the listed paths; none for an unborn head. */
    private static List<DirCacheEntry> headEntries(Repository repository, List<String> paths) throws IOException {
        var entries = new ArrayList<DirCacheEntry>();
        var tree = repository.resolve(Constants.HEAD + "^{tree}");
        if (tree == null) {
            return entries;
        }
        try (var walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            walk.setRecursive(true);
            walk.setFilter(PathFilterGroup.createFromStrings(paths));
            while (walk.next()) {
                var entry = new DirCacheEntry(walk.getRawPath());
                entry.setFileMode(walk.getFileMode(0));
                entry.setObjectId(walk.getObjectId(0));
                entries.add(entry);
            }
        }
        return entries;
    }

    /**
     * The first path at or below the listed ones whose staged content is held by the index alone: an entry that is
     * neither what {@code HEAD} holds there nor what the file of the worktree holds, or a file {@code HEAD} and the
     * worktree hold that the index has no entry for. Putting such an entry back would lose the staged content, or the
     * staged removal, for good.
     *
     * @param repository the repository
     * @param index      its index
     * @param paths      the listed paths
     * @return the path, empty when every staged entry is also the head's or the file's
     * @throws IOException when the index, the head tree or a file cannot be read
     */
    private static Optional<String> stagedOnly(Repository repository, DirCache index, List<String> paths)
            throws IOException {
        var tree = repository.resolve(Constants.HEAD + "^{tree}");
        for (var path : paths) {
            var entries = entriesAt(index, path);
            for (var entry : entries) {
                var staged = entry.getObjectId();
                var entryPath = entry.getPathString();
                if (!staged.equals(headBlob(repository, tree, entryPath).orElse(null))
                        && !staged.equals(fileBlob(repository, index, entryPath).orElse(null))) {
                    return Optional.of(entryPath);
                }
            }
            if (entries.isEmpty() && headBlob(repository, tree, path).isPresent()
                    && fileBlob(repository, index, path).isPresent()) {
                return Optional.of(path);
            }
        }
        return Optional.empty();
    }

    /** The index entries of a path: its own, or those below it where it names a directory. */
    private static List<DirCacheEntry> entriesAt(DirCache index, String path) {
        var own = index.getEntry(path);
        return own != null ? List.of(own) : List.of(index.getEntriesWithin(path));
    }

    /** The blob {@code HEAD} holds at a path; empty for an unborn head, an absent path and a directory. */
    private static Optional<ObjectId> headBlob(Repository repository, @Nullable ObjectId tree, String path)
            throws IOException {
        if (tree == null) {
            return Optional.empty();
        }
        try (var walk = TreeWalk.forPath(repository, path, tree)) {
            return walk == null || walk.isSubtree() ? Optional.empty() : Optional.of(walk.getObjectId(0));
        }
    }

    /**
     * The id of the blob git would store for the regular file the worktree holds at a path: the line-ending conversion
     * and the filters of its attributes are applied, as the staging applies them. The file itself is always read: an
     * index entry that is marked assume-unchanged, or whose recorded state matches the file, does not answer for it.
     *
     * @return the id, empty where the worktree holds no regular file at the path
     */
    private static Optional<ObjectId> fileBlob(Repository repository, DirCache index, String path)
            throws IOException {
        try (var walk = new TreeWalk(repository)) {
            walk.setOperationType(TreeWalk.OperationType.CHECKIN_OP);
            walk.setRecursive(true);
            walk.setFilter(PathFilter.create(path));
            var staged = walk.addTree(new DirCacheIterator(contentOnly(index, path)));
            var files = new FileTreeIterator(repository);
            files.setDirCacheIterator(walk, staged);
            var worktree = walk.addTree(files);
            while (walk.next()) {
                var file = walk.getTree(worktree, WorkingTreeIterator.class);
                if (file != null && path.equals(walk.getPathString())
                        && file.getEntryFileMode().getObjectType() == Constants.OBJ_BLOB
                        && !FileMode.SYMLINK.equals(file.getEntryFileMode())) {
                    return Optional.of(file.getEntryObjectId());
                }
            }
        }
        return Optional.empty();
    }

    /** The staged content of one path, which the conversion of line ends asks for, without its recorded file state. */
    private static DirCache contentOnly(DirCache index, String path) {
        var content = DirCache.newInCore();
        var staged = index.getEntry(path);
        if (staged != null) {
            var entry = new DirCacheEntry(path, staged.getStage());
            entry.setFileMode(staged.getFileMode());
            entry.setObjectId(staged.getObjectId());
            entry.setUpdateNeeded(true);
            var builder = content.builder();
            builder.add(entry);
            builder.finish();
        }
        return content;
    }

    @Override
    public GitResult<CommitInfo> commit(CommitInput input) {
        List<String> paths = input.paths();
        var refused = refusedCommitPath(input.root(), paths);
        if (refused.isPresent()) {
            return CommitPathRefusals.refusedPath(refused.get());
        }
        try (Repository repository = openRepository(input.root()); Git git = Git.wrap(repository)) {
            var held = refusedState(repository, paths);
            if (held.isPresent()) {
                return held.get();
            }
            var command = commitCommand(git, input);
            if (!hasWorktreeChanges(git, paths)) {
                return GitResult.of(GitOutcome.NOTHING_TO_COMMIT, NO_CHANGES);
            }
            var staged = paths.isEmpty() ? wholeIndex(repository) : indexEntries(repository, paths);
            stage(repository, git, command, paths);
            if (isEmptyAfterStaging(repository, paths)) {
                // the status saw a staged change the worktree reverted: staging would overwrite the index and the
                // commit would be empty, so the index is restored and the call commits nothing
                restore(repository, paths, staged);
                return GitResult.of(GitOutcome.NOTHING_TO_COMMIT, NO_CHANGES);
            }
            return GitResult.ok(ProjectReads.commitInfo(command.call()));
        } catch (EmptyCommitException _) {
            return GitResult.of(GitOutcome.NOTHING_TO_COMMIT, NO_CHANGES);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (CapabilityRefusedException e) {
            return GitCoreMapping.capabilityRefused(e.getReason());
        } catch (JGitInternalException e) {
            return failure(e);
        } catch (GitAPIException | IOException e) {
            return failure(e);
        }
    }

    /**
     * The conditions the commit refuses before it stages anything and that only an opened repository can answer: a name
     * of the tracked-tree rule and an index that holds unresolved conflict entries under the listed paths.
     *
     * @param repository the repository
     * @param paths      the listed paths; empty means the whole index
     * @return the refusal, empty when neither condition holds
     * @throws IOException when the index or the head tree cannot be read
     */
    private static Optional<GitResult<CommitInfo>> refusedState(Repository repository, List<String> paths)
            throws IOException {
        var trackedTree = CommitPathRefusals.refusedTrackedTrees(repository, paths);
        if (!trackedTree.isEmpty()) {
            return Optional.of(CommitPathRefusals.refusedPath(trackedTree.first()));
        }
        return refusedConflict(repository, paths)
                .map(path -> GitResult.<CommitInfo>of(GitOutcome.FAILED,
                        "the index of " + path + " holds unresolved conflict entries"));
    }

    private static CommitCommand commitCommand(Git git, CommitInput input) {
        return git.commit()
                .setMessage(input.message())
                .setAuthor(new PersonIdent(input.author().name(), input.author().email()))
                .setCommitter(new PersonIdent(input.committer().name(), input.committer().email()))
                .setSign(Boolean.FALSE)
                .setAllowEmpty(false);
    }

    /**
     * Stages the listed paths — every change of the worktree for an empty list — and narrows the command to them, so an
     * entry some other process staged earlier is not carried into the commit.
     * <p>
     * A listed path that is a symbolic link in the worktree while the index still holds a directory tree at it is staged
     * through the index, not through JGit's {@code add}: the command's working-tree walk descends into such a link as if
     * it were the directory the index names, and its content filter fails on a working-tree entry that has no index
     * entry. The link is recorded as the link it is, and the directory's entries are dropped from the index.
     */
    private static void stage(Repository repository, Git git, CommitCommand command, List<String> paths)
            throws GitAPIException, IOException {
        if (paths.isEmpty()) {
            git.add().addFilepattern(".").call();
            git.add().addFilepattern(".").setUpdate(true).call();
            return;
        }
        for (var path : paths) {
            if (replacingLink(repository, path)) {
                stageReplacingLink(repository, path);
            } else {
                git.add().addFilepattern(path).call();
                git.add().addFilepattern(path).setUpdate(true).call();
            }
            command.setOnly(path);
        }
    }

    /**
     * Whether the listed path is a symbolic link in the worktree while the index holds entries below it, so the link
     * replaces a tracked directory.
     *
     * @param repository the repository
     * @param path       the listed repository-relative path
     * @return whether the path is a replacing link
     * @throws IOException when the index cannot be read
     */
    private static boolean replacingLink(Repository repository, String path) throws IOException {
        if (!Files.isSymbolicLink(repository.getWorkTree().toPath().resolve(path))) {
            return false;
        }
        var index = repository.readDirCache();
        for (var position = 0; position < index.getEntryCount(); position++) {
            if (index.getEntry(position).getPathString().startsWith(path + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Records a symbolic link that replaces a tracked directory as the link it is: its target is the blob of the entry,
     * and the directory's entries leave the index. JGit's {@code add} cannot stage this shape (see {@link #stage}).
     *
     * @param repository the repository
     * @param path       the listed repository-relative path of the link
     * @throws IOException when the link cannot be read or the index cannot be written
     */
    private static void stageReplacingLink(Repository repository, String path) throws IOException {
        var target = FileUtils.readSymLink(repository.getWorkTree().toPath().resolve(path).toFile());
        try (var inserter = repository.newObjectInserter()) {
            var blob = inserter.insert(Constants.OBJ_BLOB, target.getBytes(StandardCharsets.UTF_8));
            inserter.flush();
            var index = repository.lockDirCache();
            var kept = new ArrayList<DirCacheEntry>();
            for (var position = 0; position < index.getEntryCount(); position++) {
                var entry = index.getEntry(position);
                if (!listedOrBelow(entry.getPathString(), List.of(path))) {
                    kept.add(new DirCacheEntry(entry));
                }
            }
            var link = new DirCacheEntry(path);
            link.setFileMode(FileMode.SYMLINK);
            link.setObjectId(blob);
            kept.add(link);
            rebuildIndex(index, kept);
        }
    }

    /**
     * Whether the staged state carries no change against {@code HEAD}, read after staging: for a listed path list the
     * listed entries only, for an empty list the whole index — never the worktree, whose dirt (a submodule's own
     * checkout among it) says nothing about what the commit would carry.
     */
    private static boolean isEmptyAfterStaging(Repository repository, List<String> paths) throws IOException {
        return paths.isEmpty() ? indexMatchesHead(repository) : !hasChanges(repository, paths);
    }

    /**
     * Whether the whole index equals the head tree: the same path set, and the same object id and file mode for every
     * path. A repository without {@code HEAD} carries nothing, so its index is empty as well.
     */
    private static boolean indexMatchesHead(Repository repository) throws IOException {
        var headId = repository.resolve(Constants.HEAD + "^{commit}");
        var index = repository.readDirCache();
        if (headId == null) {
            return index.getEntryCount() == 0;
        }
        try (RevWalk walk = new RevWalk(repository)) {
            var headTree = walk.parseCommit(headId).getTree();
            var headPaths = new TreeSet<String>();
            try (var treeWalk = new TreeWalk(repository)) {
                treeWalk.addTree(headTree);
                treeWalk.setRecursive(true);
                while (treeWalk.next()) {
                    headPaths.add(treeWalk.getPathString());
                }
            }
            var indexPaths = new TreeSet<String>();
            for (var position = 0; position < index.getEntryCount(); position++) {
                indexPaths.add(index.getEntry(position).getPathString());
            }
            if (!headPaths.equals(indexPaths)) {
                return false;
            }
            for (var path : indexPaths) {
                try (var treeWalk = TreeWalk.forPath(repository, path, headTree)) {
                    if (!sameEntry(index.getEntry(path), treeWalk)) {
                        return false;
                    }
                }
            }
            return true;
        }
    }

    /**
     * Puts the index back as the snapshot took it: the entries at and below the listed paths, or the whole index for an
     * empty path list. Every entry the staging step added, changed or removed is covered, so a call that commits nothing
     * neither overwrites a staged entry the worktree reverted nor drops one below a replaced directory.
     */
    private static void restore(Repository repository, List<String> paths, List<DirCacheEntry> staged)
            throws IOException {
        var index = repository.lockDirCache();
        if (paths.isEmpty()) {
            rebuildIndex(index, staged);
            return;
        }
        var restored = new ArrayList<DirCacheEntry>();
        for (var position = 0; position < index.getEntryCount(); position++) {
            var entry = index.getEntry(position);
            if (!listedOrBelow(entry.getPathString(), paths)) {
                restored.add(new DirCacheEntry(entry));
            }
        }
        restored.addAll(staged);
        rebuildIndex(index, restored);
    }

    /**
     * Whether staging the listed paths would make a change against {@code HEAD}, read from the worktree and the index
     * before anything is staged, so a call the status finds unchanged stages nothing. A change that exists only in the
     * index is caught after staging and undone there ({@link #hasChanges(Repository, List)}).
     *
     * @param git   the repository's git
     * @param paths the listed paths; empty means the whole worktree
     * @return whether a commit of the listed paths would carry a change
     * @throws GitAPIException when the status cannot be read
     */
    private static boolean hasWorktreeChanges(Git git, List<String> paths) throws GitAPIException {
        var status = git.status();
        for (var path : paths) {
            status.addPath(path);
        }
        return !status.call().isClean();
    }

    /**
     * The index entries at and below the listed paths before staging, copied, every stage kept; a path without an entry
     * is absent from the snapshot.
     *
     * @param repository the repository
     * @param paths      the listed paths
     * @return the snapshot of their index entries
     * @throws IOException when the index cannot be read
     */
    private static List<DirCacheEntry> indexEntries(Repository repository, List<String> paths) throws IOException {
        var index = repository.readDirCache();
        var entries = new ArrayList<DirCacheEntry>();
        for (var position = 0; position < index.getEntryCount(); position++) {
            var entry = index.getEntry(position);
            if (listedOrBelow(entry.getPathString(), paths)) {
                entries.add(new DirCacheEntry(entry));
            }
        }
        return entries;
    }

    /**
     * @param name  an index path
     * @param paths the listed paths
     * @return whether the path is one of them or lies below one
     */
    private static boolean listedOrBelow(String name, List<String> paths) {
        for (var path : paths) {
            if (name.equals(path) || name.startsWith(path + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Writes the given entries as the index, in the order the index requires, so a restore keeps every stage of every
     * entry it carries.
     *
     * @param repository the repository
     * @param entries    the entries the index holds afterwards
     * @throws IOException when the index cannot be written
     */
    private static void rebuildIndex(DirCache index, List<DirCacheEntry> entries) throws IOException {
        var sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing(DirCacheEntry::getPathString).thenComparingInt(DirCacheEntry::getStage));
        var builder = index.builder();
        sorted.forEach(builder::add);
        if (!builder.commit()) {
            throw new IOException("the index of " + sorted.size() + " entries could not be written");
        }
    }

    /**
     * Whether the index differs from {@code HEAD} for the listed paths, so the commit would not be empty. JGit reports
     * an empty commit with a translated message on a generic exception, so the condition is read here, from the typed
     * index and tree instead of from that text.
     *
     * @param repository the repository
     * @param paths      the listed paths
     * @return whether the staged state of the paths differs from the head tree
     * @throws IOException when the index or the head tree cannot be read
     */
    private static boolean hasChanges(Repository repository, List<String> paths) throws IOException {
        var headId = repository.resolve(Constants.HEAD + "^{commit}");
        if (headId == null) {
            return true;
        }
        try (RevWalk walk = new RevWalk(repository)) {
            var headTree = walk.parseCommit(headId).getTree();
            var index = repository.readDirCache();
            for (var path : paths) {
                var entry = index.getEntry(path);
                try (TreeWalk treeWalk = TreeWalk.forPath(repository, path, headTree)) {
                    if (!sameEntry(entry, treeWalk)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /**
     * Compares a staged entry with the entry of the head tree: the object id and the file mode, so a change of the
     * executable bit alone is a change.
     */
    private static boolean sameEntry(@Nullable DirCacheEntry entry, @Nullable TreeWalk head) {
        if (entry == null || head == null || head.getObjectId(0) == null) {
            return entry == null && head == null;
        }
        return entry.getObjectId().equals(head.getObjectId(0))
                && entry.getFileMode() == head.getFileMode(0);
    }

    /**
     * Refuses, before anything is staged, a path that is no literal repository path of one file: the textual rule and
     * the file-system rule of {@link CommitPathRefusals}, shared with the staging set of a scope. The glob characters
     * {@code *}, {@code ?} and {@code [} are admitted: JGit's {@code addFilepattern} and {@code setOnly} stage a path
     * literally, so a file named {@code app/[slug]/page.tsx} is committed under that name (link:../../../pm-workflow/doc/adr/workflow-input/006-path-and-commit-body-rules-stated.adoc[ADR
     * workflow-input/006]); the bind admits the same characters.
     *
     * @param root  the worktree root
     * @param paths the repository-relative paths to stage and commit
     * @return the first refused path, empty when every path is a literal file path
     */
    private static Optional<String> refusedCommitPath(Path root, List<String> paths) {
        for (var path : paths) {
            if (CommitPathRefusals.isRefusedText(path) || CommitPathRefusals.isRefusedLocation(root, path)) {
                return Optional.of(path);
            }
        }
        return Optional.empty();
    }

    /**
     * The first path of the index that holds an unresolved merge stage, empty when the index is merged. The restore
     * copies one entry per path, so a conflicted path would be written back as its base entry at stage 0 and the
     * conflict would disappear; the call is refused instead, before anything is staged. A listed name is matched
     * exactly and as the directory prefix of a descendant, because JGit's add filter is prefix-based: a listed symlink
     * that replaced a tracked directory must not let a conflict below it through. An empty list means the whole index.
     *
     * @param repository the repository
     * @param paths      the listed paths; empty means the whole index
     * @return the first conflicted path, empty when the index holds no conflict under the listed paths
     * @throws IOException when the index cannot be read
     */
    private static Optional<String> refusedConflict(Repository repository, List<String> paths) throws IOException {
        var index = repository.readDirCache();
        for (var position = 0; position < index.getEntryCount(); position++) {
            var entry = index.getEntry(position);
            var path = entry.getPathString();
            if (entry.getStage() != DirCacheEntry.STAGE_0 && (paths.isEmpty() || isListedOrBelow(paths, path))) {
                return Optional.of(path);
            }
        }
        return Optional.empty();
    }

    /** Whether a path is a listed name or lies below one, the way JGit's prefix-based add filter reaches it. */
    private static boolean isListedOrBelow(List<String> paths, String path) {
        for (var listed : paths) {
            if (listed.equals(path) || path.startsWith(listed + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * The whole index before staging, copied, every stage kept.
     *
     * @param repository the repository
     * @return the snapshot of every index entry
     * @throws IOException when the index cannot be read
     */
    private static List<DirCacheEntry> wholeIndex(Repository repository) throws IOException {
        var index = repository.readDirCache();
        var entries = new ArrayList<DirCacheEntry>();
        for (var position = 0; position < index.getEntryCount(); position++) {
            entries.add(new DirCacheEntry(index.getEntry(position)));
        }
        return entries;
    }

    @Override
    public GitResult<List<CommitInfo>> log(Path root, String revision, int maxCount) {
        GitResult<List<RepositoryOperations.GitCommitInfo>> listed =
                repositories.log(root, revision, maxCount);
        if (!listed.isOk()) {
            return withoutValue(listed);
        }
        return GitResult.ok(Objects.requireNonNull(listed.value()).stream().map(JGitOperations::toInfo).toList());
    }

    @Override
    public GitResult<String> mergeBase(MergeBaseInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.mergeBase(repository, input);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (IOException | RevWalkException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<TreeEntry>> readTreeAt(ReadTreeAtInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.readTreeAt(repository, input);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<BlameLine>> blame(BlameInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.blame(repository, input);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<MergePreview> mergePreview(MergePreviewInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.mergePreview(repository, input);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (IOException | RevWalkException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<ChangedFile>> diff(DiffInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.diff(repository, input);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<LoggedCommit>> logRange(LogRangeInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.logRange(repository, input);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (IOException | RevWalkException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<String> captureSnapshot(Path root) {
        try (Repository repository = openRepository(root)) {
            return CaptureSnapshots.snapshot(repository);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(root);
        } catch (NoWorkTreeException _) {
            return GitCoreMapping.unavailable("snapshot: no worktree");
        } catch (CapabilityRefusedException e) {
            return GitCoreMapping.capabilityRefused(e.getReason());
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<String> captureRefWrite(CaptureRefWriteInput input) {
        try (Repository repository = openRepository(input.root())) {
            return CaptureSnapshots.writeRef(repository, input);
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.root());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<RefUpdate>> fetch(RemoteInput input) {
        GitResult<List<RepositoryOperations.RefUpdate>> fetched = repositories.fetch(
                RepositoryOperations.FetchInput.builder()
                        .root(input.root())
                        .remote(input.remote())
                        .refSpecs(input.refSpecs())
                        .credentials(GitCoreMapping.credentials(input.credential()))
                        .build());
        if (!fetched.isOk()) {
            return withoutValue(fetched);
        }
        return GitResult.ok(Objects.requireNonNull(fetched.value()).stream().map(JGitOperations::toUpdate).toList());
    }

    @Override
    public GitResult<RefUpdate> push(PushInput input) {
        GitResult<RepositoryOperations.RefUpdate> pushed = repositories.push(
                RepositoryOperations.PushInput.builder()
                        .root(input.root())
                        .remote(input.remote())
                        .localRef(input.localRef())
                        .remoteRef(input.remoteRef())
                        .expectedRemoteHead(input.expectedRemoteHead())
                        .credentials(GitCoreMapping.credentials(input.credential()))
                        .build());
        return pushed.isOk() ? GitResult.ok(toUpdate(Objects.requireNonNull(pushed.value())))
                : withoutValue(pushed);
    }

    @Override
    public GitResult<Path> initCache(Path cache) {
        var initialized = repositories.initCache(cache);
        return initialized.isOk() ? initialized : withoutValue(initialized);
    }

    @Override
    public GitResult<String> fetchCommit(FetchCommitInput input) {
        var fetched = repositories.fetchCommit(RepositoryOperations.GitFetchCommitInput.builder()
                .cache(input.cache())
                .url(input.url())
                .commit(input.commit())
                .policy(input.policy())
                .build());
        return fetched.isOk() ? fetched : withoutValue(fetched);
    }

    @Override
    public GitResult<byte[]> readFile(ReadFileInput input) {
        GitResult<byte[]> read = repositories.readFile(new RepositoryOperations.ReadFileInput(
                input.cache(), input.commit(), input.path()));
        if (read.outcome() != GitOutcome.NOT_A_REPOSITORY) {
            return read.isOk() ? read : withoutValue(read);
        }
        return readFileOfWorkingRepository(input);
    }

    /**
     * Reads the raw blob of a path at a commit of a git directory that belongs to a working repository, where the
     * library answers {@link GitOutcome#NOT_A_REPOSITORY} for it. The library served a bare cache only when this
     * was written; it now serves a working repository's git directory itself, and its answer, a refusal with its
     * own detail included, passes through {@link #readFile(ReadFileInput)} unchanged. This reading stays for a
     * library that still answers {@code NOT_A_REPOSITORY}; this module's contract serves that directory in both
     * cases, and two tests pin it.
     *
     * @param input the input
     * @return {@code OK} with the bytes, or the refusal
     */
    private GitResult<byte[]> readFileOfWorkingRepository(ReadFileInput input) {
        if (!ObjectId.isId(input.commit())) {
            return GitCoreMapping.unknownRevision("not a full commit id: " + input.commit());
        }
        var commitId = ObjectId.fromString(input.commit());
        try (Repository repository = CommitPathRefusals.openGitDirectory(input.cache());
             RevWalk walk = new RevWalk(repository)) {
            if (!repository.getObjectDatabase().has(commitId)
                    || repository.open(commitId).getType() != Constants.OBJ_COMMIT) {
                return GitCoreMapping.unknownRevision(commitId.name());
            }
            RevCommit commit = walk.parseCommit(commitId);
            try (TreeWalk tree = TreeWalk.forPath(repository, input.path(), commit.getTree())) {
                if (tree == null || (tree.getRawMode(0) & FileMode.TYPE_MASK) != FileMode.TYPE_FILE) {
                    return GitCoreMapping.pathNotFound(input.path() + " at " + commitId.name());
                }
                var blob = tree.getObjectId(0);
                // the library's authoritative limit, checked before the content is read (GDR-CORE-8)
                long size = repository.getObjectDatabase().open(blob).getSize();
                if (size > JGitRepositoryOperations.READ_FILE_LIMIT_BYTES) {
                    return GitResult.of(GitOutcome.REFUSED_BY_POLICY, input.path() + " at " + commitId.name()
                            + " exceeds " + JGitRepositoryOperations.READ_FILE_LIMIT_BYTES + " bytes");
                }
                try (var content = repository.open(blob, Constants.OBJ_BLOB).openStream()) {
                    return GitResult.ok(content.readAllBytes());
                }
            }
        } catch (RepositoryNotFoundException _) {
            return CommitPathRefusals.refusedRepository(input.cache());
        } catch (IllegalArgumentException e) {
            return GitCoreMapping.pathNotFound(input.path() + ": " + e.getMessage());
        } catch (IOException | JGitInternalException e) {
            return failure(e);
        }
    }

    private Repository openRepository(Path root) throws IOException {
        return CommitPathRefusals.open(root);
    }

    private static RepositoryInfo info(RepositoryOperations.RepositoryInfo info) {
        return RepositoryInfo.builder()
                .worktreeRoot(info.worktreeRoot())
                .gitDir(info.gitDir())
                .commonDir(info.commonDir())
                .head(info.head())
                .branch(info.branch())
                .linked(info.linked())
                .build();
    }

    private static CommitInfo toInfo(RepositoryOperations.GitCommitInfo commit) {
        return CommitInfo.builder()
                .id(commit.id())
                .parents(commit.parents())
                .author(new Identity(commit.author().name(), commit.author().email()))
                .authoredAt(commit.authoredAt())
                .committer(new Identity(commit.committer().name(), commit.committer().email()))
                .committedAt(commit.committedAt())
                .message(commit.message())
                .build();
    }

    private static RefUpdate toUpdate(RepositoryOperations.RefUpdate update) {
        return RefUpdate.builder()
                .ref(update.ref())
                .oldId(update.oldId())
                .newId(update.newId())
                .status(update.status())
                .build();
    }

    private static Worktree toWorktree(
            WorktreeOperations.Worktree worktree, @Nullable String lockReason, boolean indexLocked) {
        return Worktree.builder()
                .path(worktree.path())
                .name(worktree.name())
                .branch(worktree.branch())
                .head(worktree.head())
                .main(worktree.main())
                .locked(worktree.locked())
                .prunable(worktree.prunable())
                .lockReason(lockReason)
                .indexLocked(indexLocked)
                .build();
    }

    /**
     * Re-types a failure of the library for a caller whose value type differs, keeping the outcome and the detail
     * while prefixing capability refusals identified by the reason tokens {@code RefusingFS} emits at the resolved
     * library version.
     *
     * @param failed a non-success of the library
     * @param <V>    the value type of the caller
     * @return the same outcome and detail, or {@code capability refused:} when {@code REFUSED_BY_POLICY} names a
     *         capability reason
     */
    private static <V> GitResult<V> withoutValue(GitResult<?> failed) {
        var outcome = Objects.requireNonNull(failed.outcome());
        var detail = detailOf(failed);
        return outcome == GitOutcome.REFUSED_BY_POLICY
                ? GitCoreMapping.refusedByPolicy(detail)
                : GitResult.of(outcome, detail);
    }

    private static String detailOf(GitResult<?> failed) {
        var detail = failed.detail();
        return detail == null || detail.isBlank() ? Objects.requireNonNull(failed.outcome()).name() : detail;
    }

    private static <V> GitResult<V> failure(Exception e) {
        return GitResult.of(GitOutcome.FAILED, e.getClass().getSimpleName() + ": " + e.getMessage());
    }
}
