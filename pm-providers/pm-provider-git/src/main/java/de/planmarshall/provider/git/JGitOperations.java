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
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
import org.eclipse.jgit.dircache.DirCacheCheckout;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.errors.NoWorkTreeException;
import org.eclipse.jgit.errors.RepositoryNotFoundException;
import org.eclipse.jgit.errors.RevWalkException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate.Result;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.util.FileUtils;
import org.jspecify.annotations.Nullable;

/**
 * The native variant of the git contract on JGit: a facade over the shared foundation {@code git-core} for every
 * operation the library serves, and this module's own code for what the library does not (PLAN-PV-10).
 * <p>
 * {@code open}, {@code log}, {@code fetch}, {@code push}, {@code init}, {@code initCache}, {@code fetchCommit} and
 * {@code readFile} are served by {@link JGitRepositoryOperations}; the working trees, the commit with an explicit path
 * set, the worktree digest, the project reads and the capture operations stay local and obtain their repository
 * through the one opening point of {@link CommitPathRefusals}, which builds it on the library's {@link RefusingFS}, so
 * no operation of this module starts a process.
 * <p>
 * The results speak the library's {@link GitResult} and {@link GitOutcome}. The outcomes this module's local
 * behaviour once named on its own are mapped in {@link GitCoreMapping}, in one place.
 *
 * @since 0.1
 */
@SuppressWarnings("java:S6539") // the variant implements the contract's many operations; the metric is inherent (ADR 011)
public final class JGitOperations implements GitOperations {

    /**
     * The transport timeout of {@code git.fetch-commit} in seconds: connect and every read. The library applies the
     * same bound to the cache transport ({@code JGitRepositoryOperations.TRANSPORT_TIMEOUT_SECONDS}).
     */
    public static final int FETCH_TIMEOUT_SECONDS = 60;

    /** The detail of {@link GitOutcome#NOTHING_TO_COMMIT}. */
    private static final String NO_CHANGES = "no changes";

    private final RefusingFS fs;
    private final RemotePolicy remotePolicy;
    private final RepositoryOperations repositories;

    /**
     * @param remotePolicy the remotes the transport may contact
     */
    public JGitOperations(RemotePolicy remotePolicy) {
        this.fs = new RefusingFS();
        this.remotePolicy = Objects.requireNonNull(remotePolicy, "remotePolicy");
        this.repositories = new JGitRepositoryOperations(remotePolicy);
    }

    /**
     * Initializes an empty repository with the refusing file system (setup and tests).
     *
     * @param root          the worktree root to create
     * @param initialBranch the initial branch name
     * @return {@code OK} with the repository facts, or {@code FAILED}
     */
    public GitResult<RepositoryInfo> init(Path root, String initialBranch) {
        GitResult<de.cuioss.git.document.core.RepositoryOperations.RepositoryInfo> created =
                repositories.init(root, initialBranch);
        return created.isOk() ? GitResult.ok(info(Objects.requireNonNull(created.value())))
                : withoutValue(created);
    }

    @Override
    public GitResult<RepositoryInfo> open(Path root) {
        GitResult<de.cuioss.git.document.core.RepositoryOperations.RepositoryInfo> opened = repositories.open(root);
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
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            return GitCoreMapping.unavailable(step + ": " + e.getClass().getName());
        }
    }

    @Override
    public GitResult<WorktreeStatus> status(StatusInput input) {
        try (Repository repository = openRepository(input.root())) {
            return GitResult.ok(WorktreeStatusReader.read(repository, input.listIgnored()));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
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
        Path target;
        try {
            Path root = input.root().toRealPath();
            target = canonical(input.path());
            if (!target.startsWith(root) || target.equals(root)) {
                return GitResult.of(GitOutcome.PATH_REFUSED, input.path() + " is not inside " + root);
            }
            if (Files.exists(target) && !isEmptyDirectory(target)) {
                return GitResult.of(GitOutcome.ALREADY_EXISTS, target.toString());
            }
        } catch (IOException e) {
            return failure(e);
        }
        try (Repository main = openRepository(input.root())) {
            return addWorktree(main, input, target);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (CapabilityRefusedException e) {
            return GitCoreMapping.capabilityRefused(e.getReason());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    private GitResult<Worktree> addWorktree(Repository main, WorktreeAddInput input, Path target) throws IOException {
        Path commonDir = main.getCommonDirectory().toPath().toRealPath();
        Optional<String> branchRef = Optional.ofNullable(input.branch())
                .map(de.cuioss.git.document.core.GitIdentity::branchRef);
        var resolution = de.cuioss.git.document.core.GitIdentity.resolution(main, input.startPoint());
        if (!resolution.isOk()) {
            return withoutValue(resolution);
        }
        if (de.cuioss.git.document.core.GitIdentity.isAmbiguous(Objects.requireNonNull(resolution.value()))) {
            return GitCoreMapping.ambiguous(input.startPoint());
        }
        if (resolution.value()
                == de.cuioss.git.document.core.GitIdentity.Resolution.ABBREVIATED_COMMIT_ID) {
            return GitCoreMapping.abbreviated(input.startPoint());
        }
        var resolved = branchRef.isPresent() && !input.createBranch()
                ? existingBranchStart(main, commonDir, Objects.requireNonNull(input.branch()), branchRef.get())
                : newStart(main, input, branchRef.orElse(null));
        if (resolved.refusal() != null) {
            return Objects.requireNonNull(resolved.refusal(), "refusal");
        }
        if (branchRef.isPresent() && !input.createBranch()
                && de.cuioss.git.document.core.GitIdentity.isFullCommitId(input.startPoint())
                && !resolved.id().name().equalsIgnoreCase(input.startPoint())) {
            return GitCoreMapping.identityMismatch(Objects.requireNonNull(input.branch()) + " is at "
                    + resolved.id().name() + ", not " + input.startPoint());
        }
        ObjectId start = resolved.id();
        Files.createDirectories(target);
        Path admin = LinkedWorktrees.create(commonDir, target, branchRef.orElse(start.name()));
        try (Repository linked = openRepository(target); RevWalk walk = new RevWalk(linked)) {
            RevCommit commit = walk.parseCommit(start);
            var checkout = new DirCacheCheckout(linked, linked.lockDirCache(), commit.getTree());
            checkout.setFailOnConflict(true);
            checkout.checkout();
            LinkedWorktrees.unlock(admin);
            return GitResult.ok(Worktree.builder()
                    .path(target)
                    .name(admin.getFileName().toString())
                    .branch(input.branch())
                    .head(start.name())
                    .main(false)
                    .locked(false)
                    .prunable(false)
                    .build());
        } catch (IOException | JGitInternalException e) {
            LinkedWorktrees.delete(commonDir, admin.getFileName().toString(), target);
            throw e;
        }
    }

    /** The commit a new worktree starts at, or the refusal that ends the operation. */
    private record StartPoint(@Nullable ObjectId id, @Nullable GitResult<Worktree> refusal) {

        static StartPoint of(ObjectId id) {
            return new StartPoint(id, null);
        }

        static StartPoint refused(GitResult<Worktree> refusal) {
            return new StartPoint(null, refusal);
        }
    }

    private static StartPoint existingBranchStart(Repository main, Path commonDir, String branch, String branchRef)
            throws IOException {
        Ref existing = main.exactRef(branchRef);
        if (existing == null) {
            return StartPoint.refused(GitCoreMapping.unknownRevision(branchRef));
        }
        if (checkedOut(main, commonDir, branch)) {
            return StartPoint.refused(GitResult.of(GitOutcome.BRANCH_CHECKED_OUT, branch));
        }
        return StartPoint.of(existing.getObjectId());
    }

    private static StartPoint newStart(Repository main, WorktreeAddInput input, @Nullable String branchRef)
            throws IOException {
        var resolution = de.cuioss.git.document.core.GitIdentity.resolution(main, input.startPoint());
        if (!resolution.isOk()) {
            return StartPoint.refused(withoutValue(resolution));
        }
        if (de.cuioss.git.document.core.GitIdentity.isAmbiguous(Objects.requireNonNull(resolution.value()))) {
            return StartPoint.refused(GitCoreMapping.ambiguous(input.startPoint()));
        }
        if (resolution.value()
                == de.cuioss.git.document.core.GitIdentity.Resolution.ABBREVIATED_COMMIT_ID) {
            return StartPoint.refused(GitCoreMapping.abbreviated(input.startPoint()));
        }
        ObjectId start = main.resolve(input.startPoint() + "^{commit}");
        if (start == null) {
            return StartPoint.refused(GitCoreMapping.unknownRevision(input.startPoint()));
        }
        if (resolution.value()
                == de.cuioss.git.document.core.GitIdentity.Resolution.FULL_COMMIT_ID
                && !start.name().equalsIgnoreCase(input.startPoint())) {
            return StartPoint.refused(GitCoreMapping.identityMismatch(
                    "the pin " + input.startPoint() + " reached " + start.name()));
        }
        if (branchRef != null) {
            if (main.exactRef(branchRef) != null) {
                return StartPoint.refused(GitResult.of(GitOutcome.ALREADY_EXISTS, branchRef));
            }
            var update = main.updateRef(branchRef);
            update.setNewObjectId(start);
            update.setExpectedOldObjectId(ObjectId.zeroId());
            update.setRefLogMessage("branch: Created from " + input.startPoint(), false);
            Result result = update.update();
            if (result != Result.NEW) {
                return StartPoint.refused(GitResult.of(GitOutcome.FAILED, "branch creation: " + result));
            }
        }
        return StartPoint.of(start);
    }

    private static boolean checkedOut(Repository main, Path commonDir, String branch) throws IOException {
        if (!main.isBare() && branch.equals(main.getBranch())) {
            return true;
        }
        return LinkedWorktrees.list(commonDir).stream().anyMatch(w -> branch.equals(w.branch()));
    }

    @Override
    public GitResult<List<Worktree>> worktreeList(Path root) {
        try (Repository repository = openRepository(root)) {
            Path commonDir = repository.getCommonDirectory().toPath().toRealPath();
            var worktrees = new ArrayList<Worktree>();
            try (Repository main = mainRepository(commonDir)) {
                Optional<ObjectId> head = Optional.ofNullable(main.resolve(Constants.HEAD));
                Ref headRef = main.exactRef(Constants.HEAD);
                Optional<String> branch = headRef != null && headRef.isSymbolic()
                        ? Optional.of(Repository.shortenRefName(headRef.getTarget().getName()))
                        : Optional.empty();
                worktrees.add(Worktree.builder()
                        .path(main.getWorkTree().toPath().toRealPath())
                        .name(null)
                        .branch(branch.orElse(null))
                        .head(head.map(ObjectId::name).orElse(null))
                        .main(true)
                        .locked(false)
                        .prunable(false)
                        .build());
            }
            worktrees.addAll(LinkedWorktrees.list(commonDir));
            return GitResult.ok(List.copyOf(worktrees));
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, root.toString());
        } catch (IOException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<Path> worktreeRemove(Path root, Path worktree) {
        GitResult<List<Worktree>> listed = worktreeList(root);
        if (!listed.isOk()) {
            return withoutValue(listed);
        }
        try {
            Path target = worktree.toAbsolutePath().normalize();
            Path real = Files.exists(target) ? target.toRealPath() : target;
            Optional<Worktree> match = Objects.requireNonNull(listed.value()).stream()
                    .filter(w -> w.path().equals(real) || w.path().equals(target)).findFirst();
            if (match.isEmpty()) {
                return GitResult.of(GitOutcome.WORKTREE_NOT_FOUND, target.toString());
            }
            Worktree found = match.get();
            if (found.main()) {
                return GitResult.of(GitOutcome.PATH_REFUSED, "the main worktree cannot be removed");
            }
            if (found.locked()) {
                return GitResult.of(GitOutcome.WORKTREE_LOCKED, found.path().toString());
            }
            Path commonDir;
            try (Repository repository = openRepository(root)) {
                commonDir = repository.getCommonDirectory().toPath().toRealPath();
            }
            if (!found.prunable()) {
                try (Repository linked = openRepository(found.path())) {
                    if (!Git.wrap(linked).status().call().isClean()) {
                        return GitResult.of(GitOutcome.WORKTREE_DIRTY, found.path().toString());
                    }
                }
            }
            LinkedWorktrees.delete(commonDir, Objects.requireNonNull(found.name()), found.path());
            return GitResult.ok(found.path());
        } catch (CapabilityRefusedException e) {
            return GitCoreMapping.capabilityRefused(e.getReason());
        } catch (GitAPIException | IOException | JGitInternalException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<CommitInfo> commit(CommitInput input) {
        List<String> paths = input.paths();
        var refused = refusedCommitPath(input.root(), paths);
        if (refused.isPresent()) {
            return GitResult.of(GitOutcome.PATH_REFUSED, refused.get());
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
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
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
            return Optional.of(GitResult.of(GitOutcome.PATH_REFUSED, trackedTree.first()));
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
        GitResult<List<de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo>> listed =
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
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (IOException | RevWalkException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<TreeEntry>> readTreeAt(ReadTreeAtInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.readTreeAt(repository, input);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<BlameLine>> blame(BlameInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.blame(repository, input);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<MergePreview> mergePreview(MergePreviewInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.mergePreview(repository, input);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (IOException | RevWalkException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<ChangedFile>> diff(DiffInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.diff(repository, input);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<LoggedCommit>> logRange(LogRangeInput input) {
        try (Repository repository = openRepository(input.root())) {
            return ProjectReads.logRange(repository, input);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (IOException | RevWalkException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<String> captureSnapshot(Path root) {
        try (Repository repository = openRepository(root)) {
            return CaptureSnapshots.snapshot(repository);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, root.toString());
        } catch (GitAPIException | IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<String> captureRefWrite(CaptureRefWriteInput input) {
        try (Repository repository = openRepository(input.root())) {
            return CaptureSnapshots.writeRef(repository, input);
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.root().toString());
        } catch (IOException | JGitInternalException | IllegalArgumentException e) {
            return failure(e);
        }
    }

    @Override
    public GitResult<List<RefUpdate>> fetch(RemoteInput input) {
        GitResult<List<de.cuioss.git.document.core.RepositoryOperations.RefUpdate>> fetched = repositories.fetch(
                de.cuioss.git.document.core.RepositoryOperations.FetchInput.builder()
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
        GitResult<de.cuioss.git.document.core.RepositoryOperations.RefUpdate> pushed = repositories.push(
                de.cuioss.git.document.core.RepositoryOperations.PushInput.builder()
                        .root(input.root())
                        .remote(input.remote())
                        .localRef(input.localRef())
                        .remoteRef(input.remoteRef())
                        .expectedRemoteHead(input.expectedRemoteHead())
                        .credentials(GitCoreMapping.credentials(input.credential()))
                        .build());
        return pushed.isOk() ? GitResult.ok(toUpdate(Objects.requireNonNull(pushed.value()))) : withoutValue(pushed);
    }

    @Override
    public GitResult<Path> initCache(Path cache) {
        return repositories.initCache(cache);
    }

    @Override
    public GitResult<String> fetchCommit(FetchCommitInput input) {
        return repositories.fetchCommit(de.cuioss.git.document.core.RepositoryOperations.GitFetchCommitInput.builder()
                .cache(input.cache())
                .url(input.url())
                .commit(input.commit())
                .policy(input.policy())
                .build());
    }

    @Override
    public GitResult<byte[]> readFile(ReadFileInput input) {
        GitResult<byte[]> read = repositories.readFile(new de.cuioss.git.document.core.RepositoryOperations.ReadFileInput(
                input.cache(), input.commit(), input.path()));
        if (read.outcome() != GitOutcome.NOT_A_REPOSITORY) {
            return read;
        }
        return readFileOfWorkingRepository(input);
    }

    /**
     * Reads the raw blob of a path at a commit of a git directory that belongs to a working repository. The library
     * serves a bare cache only and answers {@link GitOutcome#NOT_A_REPOSITORY} for a working repository's git
     * directory; this module's contract has always served that directory as well, and two tests pin it, so the
     * behaviour stays here. The gap is an upstream request (a cache read of any git directory).
     *
     * @param input the input
     * @return {@code OK} with the bytes, or the refusal
     */
    private GitResult<byte[]> readFileOfWorkingRepository(ReadFileInput input) {
        if (!ObjectId.isId(input.commit())) {
            return GitCoreMapping.unknownRevision("not a full commit id: " + input.commit());
        }
        var commitId = ObjectId.fromString(input.commit());
        try (Repository repository = openRepository(input.cache()); RevWalk walk = new RevWalk(repository)) {
            if (!repository.getObjectDatabase().has(commitId)) {
                return GitCoreMapping.unknownRevision(commitId.name());
            }
            RevCommit commit = walk.parseCommit(commitId);
            try (TreeWalk tree = TreeWalk.forPath(repository, input.path(), commit.getTree())) {
                if (tree == null || (tree.getRawMode(0) & FileMode.TYPE_MASK) != FileMode.TYPE_FILE) {
                    return GitCoreMapping.pathNotFound(input.path() + " at " + commitId.name());
                }
                try (var content = repository.open(tree.getObjectId(0), Constants.OBJ_BLOB).openStream()) {
                    return GitResult.ok(content.readAllBytes());
                }
            }
        } catch (RepositoryNotFoundException _) {
            return GitResult.of(GitOutcome.NOT_A_REPOSITORY, input.cache().toString());
        } catch (IllegalArgumentException e) {
            return GitCoreMapping.pathNotFound(input.path() + ": " + e.getMessage());
        } catch (IOException | JGitInternalException e) {
            return failure(e);
        }
    }

    private Repository openRepository(Path root) throws IOException {
        return CommitPathRefusals.open(root, fs);
    }

    private Repository mainRepository(Path commonDir) throws IOException {
        return new org.eclipse.jgit.storage.file.FileRepositoryBuilder().setFS(fs).setMustExist(true)
                .setGitDir(commonDir.toFile()).build();
    }

    private static RepositoryInfo info(de.cuioss.git.document.core.RepositoryOperations.RepositoryInfo info) {
        return RepositoryInfo.builder()
                .worktreeRoot(info.worktreeRoot())
                .gitDir(info.gitDir())
                .commonDir(info.commonDir())
                .head(info.head())
                .branch(info.branch())
                .linked(info.linked())
                .build();
    }

    private static CommitInfo toInfo(de.cuioss.git.document.core.RepositoryOperations.GitCommitInfo commit) {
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

    private static RefUpdate toUpdate(de.cuioss.git.document.core.RepositoryOperations.RefUpdate update) {
        return RefUpdate.builder()
                .ref(update.ref())
                .oldId(update.oldId())
                .newId(update.newId())
                .status(update.status())
                .build();
    }

    /**
     * Resolves a path that may not exist yet: the nearest existing ancestor is resolved with
     * {@link Path#toRealPath}, the missing segments are appended.
     */
    private static Path canonical(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        Path existing = absolute;
        while (!Files.exists(existing)) {
            existing = existing.getParent();
        }
        return existing.toRealPath().resolve(existing.relativize(absolute));
    }

    private static boolean isEmptyDirectory(Path path) throws IOException {
        if (!Files.isDirectory(path)) {
            return false;
        }
        try (var entries = Files.list(path)) {
            return entries.findAny().isEmpty();
        }
    }

    /**
     * Re-types a failure of the library for a caller whose value type differs, keeping the outcome and the detail.
     *
     * @param failed a non-success of the library
     * @param <V>    the value type of the caller
     * @return the same outcome and detail
     */
    private static <V> GitResult<V> withoutValue(GitResult<?> failed) {
        return GitResult.of(Objects.requireNonNull(failed.outcome()), Objects.requireNonNull(failed.detail()));
    }

    private static <V> GitResult<V> failure(Exception e) {
        return GitResult.of(GitOutcome.FAILED, e.getClass().getSimpleName() + ": " + e.getMessage());
    }
}
