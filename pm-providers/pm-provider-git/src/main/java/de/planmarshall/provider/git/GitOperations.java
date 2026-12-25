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

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RemotePolicy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.SortedSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The git contract: one method per operation, typed inputs, results with the closed
 * {@link GitOutcome}. Both variants (native, CLI) serve the same contract; the project's integration
 * variant selects the implementation.
 *
 * @since 0.1
 */
public interface GitOperations {

    /**
     * The reason of the lock a linked worktree carries while it is being added: git's own word, which the library
     * writes as well.
     */
    String LOCK_INITIALIZING = "initializing";

    /**
     * Opens the repository whose working tree contains {@code root} (main or linked worktree).
     *
     * @param root the worktree root
     * @return {@code OK} with the repository facts, {@code NOT_A_REPOSITORY}, or {@code FAILED}
     */
    GitResult<RepositoryInfo> open(Path root);

    /**
     * {@code git.worktree-sha}: the variant-neutral working-tree digest (job runtime specification,
     * Working-Tree Hash, version {@value WorktreeSha#CURRENT_VERSION}).
     *
     * @param root the worktree root
     * @return {@code OK} with the digest, {@code REFUSED_BY_POLICY} when a capability is refused, or {@code FAILED}
     *         naming the failing step (the digest is fail-closed)
     */
    GitResult<WorktreeSha> worktreeSha(Path root);

    /**
     * {@code git.status}: the flat, sorted path sets of the worktree status.
     * <p>
     * The sets mirror the seven-set union of the status read the working-tree digest uses: {@code changed} is the index
     * and worktree changes, {@code deleted} the paths removed from the index or missing from the worktree,
     * {@code untracked} each untracked file individually, {@code conflicting} the paths of an unresolved merge, and
     * {@code ignored} the ignored paths, reported collapsed as git reports an ignored directory and only when asked.
     *
     * @param input the input
     * @return {@code OK} with the sets, {@code NOT_A_REPOSITORY}, {@code REFUSED_BY_POLICY} or {@code FAILED}
     */
    GitResult<WorktreeStatus> status(StatusInput input);

    /**
     * {@code git.worktree-add}: creates a linked worktree.
     * <p>
     * The start point is checked whatever the branch is: a branch that already exists is checked out at its own commit,
     * and an unknown start point answers {@code NOT_FOUND} before the attempt — the library resolves the start point even
     * when the branch exists (ADR provider-git/022).
     *
     * @param input the input
     * @return {@code OK}, {@code ALREADY_EXISTS}, {@code BRANCH_CHECKED_OUT}, {@code NOT_FOUND},
     *         {@code AMBIGUOUS}, {@code IDENTITY_MISMATCH}, {@code PATH_REFUSED},
     *         {@code REFUSED_BY_POLICY}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<Worktree> worktreeAdd(WorktreeAddInput input);

    /**
     * {@code git.worktree-list}: the main worktree first, then the linked worktrees by name.
     *
     * @param root any worktree root of the repository
     * @return {@code OK}, {@code REFUSED_BY_POLICY}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<List<Worktree>> worktreeList(Path root);

    /**
     * {@code git.worktree-remove}: removes a clean, unlocked linked worktree; never forced.
     *
     * @param root     the main worktree root
     * @param worktree the linked worktree to remove
     * @return {@code OK}, {@code WORKTREE_NOT_FOUND}, {@code WORKTREE_DIRTY}, {@code WORKTREE_LOCKED},
     *         {@code PATH_REFUSED}, {@code REFUSED_BY_POLICY}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<Path> worktreeRemove(Path root, Path worktree);

    /**
     * {@code git.release-branch-reservation}: frees a branch reservation left behind by a process that ended during
     * {@link #worktreeAdd}.
     * <p>
     * The library's reservation is an empty lock file carrying no owner process identifier, so this operation deletes
     * the branch's reservation file unconditionally whoever holds it; invoking it while a {@link #worktreeAdd} of the
     * same branch is running can drop a live lock and allow a concurrent addition past the check. Callers must ensure
     * no {@link #worktreeAdd} for that branch is active before calling this operation.
     *
     * @param root   the main worktree root
     * @param branch the branch name whose reservation to release
     * @return {@code OK} with the released branch reference, {@code NOT_FOUND} when no reservation exists for the
     *         branch, {@code REFUSED_BY_POLICY}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<String> releaseBranchReservation(Path root, String branch);

    /**
     * {@code git.release-initializing-lock}: frees the lock a process that ended during {@link #worktreeAdd} left on
     * the linked worktree it was adding.
     * <p>
     * The lock is git's {@code locked} file of the worktree's administration directory, and only one whose reason reads
     * {@link #LOCK_INITIALIZING} is deleted: a lock with another reason, or with none, is somebody's lock and stays.
     * The lock is read again right before it is deleted, and a lock that names another reason by then stays. The
     * lock carries no owner process identifier, so invoking this while a {@link #worktreeAdd} of the same
     * worktree is running drops a live lock. Callers must ensure no addition of that worktree is active.
     *
     * @param root     the main worktree root
     * @param worktree the linked worktree whose initialising lock to release
     * @return {@code OK} with the worktree's path, {@code WORKTREE_NOT_FOUND} for a path that is no linked worktree,
     *         {@code NOT_FOUND} for a worktree that is not locked, {@code WORKTREE_LOCKED} for a lock with another
     *         reason, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<Path> releaseInitializingLock(Path root, Path worktree);

    /**
     * {@code git.unstage}: puts the index entries at the listed paths back to what {@code HEAD} holds there, so a path
     * {@code HEAD} does not hold leaves the index. No file of the worktree is written.
     * <p>
     * Staged content that the index alone holds is not put back: an entry that is neither what {@code HEAD} holds at
     * its path nor what the file of the worktree holds there, or a staged removal of a file both still hold. The call
     * then changes no entry and answers {@code WORKTREE_DIRTY} with that path, so a caller that discards its own
     * staging calls this while its files are still in the worktree. The content of a file is compared as git would
     * store it, with the line-ending conversion and the filters of its attributes applied.
     * <p>
     * The index is read and written under its lock. A lock somebody holds, or that a stopped process left, is never
     * deleted: the call changes nothing and answers {@code WORKTREE_LOCKED}.
     *
     * @param input the worktree root and the repository-relative paths
     * @return {@code OK} with the paths, {@code PATH_REFUSED} for a path the commit would refuse,
     *         {@code WORKTREE_DIRTY} with the path of staged content the index alone holds, {@code WORKTREE_LOCKED} for
     *         an index whose lock is held, {@code NOT_A_REPOSITORY}, {@code REFUSED_BY_POLICY} or {@code FAILED}
     */
    GitResult<List<String>> unstage(UnstageInput input);

    /**
     * {@code git.commit}: stages the listed paths of {@link CommitInput#paths()}, or every change of the worktree when
     * the list is empty (additions, modifications, deletions), and commits exactly them without signing.
     * <p>
     * A listed path is a literal repository path of one file, never a pathspec: no character of it is read as a glob,
     * so {@code app/[slug]/page.tsx} commits that file, and a symbolic link, also one to a directory or a dangling one,
     * is committed as the link. A path that is empty, begins with {@code :} (git pathspec magic), is absolute, outside
     * the root, not in normal form (an empty, {@code .} or {@code ..} segment), carries a backslash or a control
     * character, names a directory, or is a directory of the index or of the head tree is refused with
     * {@code PATH_REFUSED} before anything is staged ({@link CommitPathRefusals} is the one rule, shared with the
     * staging set of a scope). An index that holds unresolved conflict entries under the listed paths is refused as
     * {@code FAILED} with a detail naming the path: the restore of the case below keeps one entry per path and would
     * write the base entry back at stage 0.
     * <p>
     * Nothing is staged when the listed paths carry no change against {@code HEAD}: the change is read from the
     * worktree and the index first, so a call the status finds unchanged stages nothing and the index keeps the entries
     * it had. A call whose staging yields no change against {@code HEAD} — a staged change the worktree reverted — puts
     * the index back as it was before staging: the listed entries for a listed path list, the whole index for an empty
     * one, so the {@code NOTHING_TO_COMMIT} of that pre-check leaves the index untouched on both routes. The
     * {@code NOTHING_TO_COMMIT} of JGit's own empty-commit refusal after staging is a defensive path behind the same
     * pre-check and restores nothing.
     *
     * @param input the input
     * @return {@code OK} with the commit, {@code NOTHING_TO_COMMIT}, {@code PATH_REFUSED}, {@code REFUSED_BY_POLICY},
     *         {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<CommitInfo> commit(CommitInput input);

    /**
     * {@code git.log}: the history of a revision, newest first.
     *
     * @param root     the worktree root
     * @param revision the start revision, e.g. {@code HEAD}
     * @param maxCount the maximum number of commits, at least 1
     * @return {@code OK}, {@code NOT_FOUND}, {@code AMBIGUOUS}, {@code NOT_A_REPOSITORY} or
     *         {@code FAILED}
     */
    GitResult<List<CommitInfo>> log(Path root, String revision, int maxCount);

    /**
     * {@code git.merge-base}: the full commit id of the merge base of two revisions of one repository.
     * <p>
     * Both revisions follow the identity rules of {@code log} through the shared revision helper
     * ({@link GitIdentity#resolveCommit}). Two histories without a common ancestor are {@code CONFLICT} with the naming
     * detail, never a value. A criss-cross history (several equally good bases) answers the first base of JGit's
     * {@code RevFilter.MERGE_BASE} with the tie-break newest commit time, then lowest commit id, so a repeated call and
     * a swapped argument order answer the same base.
     *
     * @param input the input
     * @return {@code OK} with the merge base's commit id, {@code CONFLICT} (no common ancestor), {@code NOT_FOUND},
     *         {@code AMBIGUOUS}, {@code IDENTITY_MISMATCH}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<String> mergeBase(MergeBaseInput input);

    /**
     * {@code git.read-tree-at}: the entries of the tree at a revision, read from the git objects and never checked out.
     * <p>
     * Each entry carries its repository-relative path, its kind (file, symbolic link, submodule) and its object id. A
     * path prefix narrows the listing to a literal path or a segment-bounded directory prefix by the shared path rule of
     * {@link GitPathRule}; it is never a glob. A symbolic link and a submodule are listed by their kind and never
     * followed. The worktree is not touched.
     *
     * @param input the input
     * @return {@code OK} with the entries, {@code NOT_FOUND}, {@code AMBIGUOUS},
     *         {@code IDENTITY_MISMATCH}, {@code PATH_REFUSED}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<List<TreeEntry>> readTreeAt(ReadTreeAtInput input);

    /**
     * {@code git.blame}: the attribution of every line of one path at one revision, read from the git objects and never
     * checked out.
     * <p>
     * Each line carries the full commit id that last changed it, the author's name and e-mail, the commit time, and the
     * line's number and original path at that commit. Renames are followed; no copy or move detection runs. An optional
     * line range that lies outside the file and a binary file each end {@code FAILED} with a detail that opens with
     * {@code range refused:} or {@code binary file:}. The worktree is not touched.
     *
     * @param input the input
     * @return {@code OK} with the lines, {@code NOT_FOUND}, {@code AMBIGUOUS},
     *         {@code IDENTITY_MISMATCH}, {@code PATH_REFUSED}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<List<BlameLine>> blame(BlameInput input);

    /**
     * {@code git.merge-preview}: the trial merge of two revisions, computed in memory, writing nothing.
     * <p>
     * The merge runs on JGit's recursive merger in core, always, so a criss-cross history is handled; its merge bases are
     * the ones {@code git.merge-base} answers (ADR provider-git/007). An explicit merge-base probe runs first: two
     * unrelated histories are {@code CONFLICT} with a detail that opens {@code no common ancestor:}, never a clean
     * merge. Both revisions follow the identity rules of
     * {@code log} ({@link GitIdentity#resolveCommit}).
     * <p>
     * The answer is whether the merge is clean and the distinct conflicted paths, sorted, each named once whatever the
     * number of conflict messages; the conflict count is the size of that list. A content conflict, a conflicting binary
     * file and a delete against a modify count their path. A delete/modify conflict whose deleting side renamed the file is
     * post-processed: the other side's edit is three-way merged into the rename target, and the path leaves the list only
     * when that merge is clean (JGit's {@code RenameDetector} at git's defaults). Nothing is written to the worktree, the
     * index or the object database: the merger's own inserter keeps every object the merge computes in memory, so the
     * virtual base of a criss-cross history reaches the database no more than the merge result does.
     *
     * @param input the input
     * @return {@code OK} with the preview, {@code CONFLICT} (no common ancestor), {@code NOT_FOUND},
     *         {@code AMBIGUOUS}, {@code IDENTITY_MISMATCH}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<MergePreview> mergePreview(MergePreviewInput input);

    /**
     * {@code git.diff}: the changed files and their hunks between two revisions, read from the git objects.
     * <p>
     * Both trees are read from the objects and nothing is checked out. Rename detection is off, so a rename is a deletion
     * and an addition, and the hunks carry no context line. Each changed file carries its path, its change kind (added,
     * deleted, modified), its entry kind ({@link TreeEntryKind}), whether it is binary, the number of lines added and
     * removed, and its hunks as (old start, old count, new start, new count). A mode-only change is {@code MODIFIED} with
     * no hunk. A binary file has no hunks and counts no lines; a symbolic link or a submodule is listed with its entry kind
     * and no hunks. The listed paths follow the shared path rule of {@link GitPathRule}; an empty list lists the whole
     * tree, and a path absent at both revisions is not listed. Both revisions go through
     * {@link GitIdentity#resolveCommit}.
     *
     * @param input the input
     * @return {@code OK} with the changed files, {@code NOT_FOUND}, {@code AMBIGUOUS},
     *         {@code IDENTITY_MISMATCH}, {@code PATH_REFUSED}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<List<ChangedFile>> diff(DiffInput input);

    /**
     * {@code git.capture-snapshot}: a snapshot commit of the worktree, writing neither the index nor a ref.
     * <p>
     * The commit's parent is {@code HEAD} and its tree is the worktree's staged, unstaged and untracked (not ignored)
     * state, built without the repository's index: the index is read, never locked. The index, {@code HEAD} and every ref
     * are left untouched; the commit and its objects are written, because they are what the capture pins. A clean tree
     * still answers a commit (the caller decides {@code no_local_changes}). An unborn {@code HEAD} ends {@code FAILED}
     * with a detail that opens with {@code unborn head:}, never an exception.
     *
     * @param root the worktree root
     * @return {@code OK} with the commit id, {@code REFUSED_BY_POLICY}, {@code NOT_A_REPOSITORY} or {@code FAILED} (an
     *         unborn head among them)
     */
    GitResult<String> captureSnapshot(Path root);

    /**
     * {@code git.capture-ref-write}: sets {@code refs/pm-mcp/captures/<plan_id>} to a commit, conditionally.
     * <p>
     * The ref is created only while absent, and a call with the id it already carries changes nothing, so the recovery
     * re-creates a missing ref from the snapshot's commit id and a repeated call is idempotent. A ref that holds another
     * commit is {@code ALREADY_EXISTS}, never overwritten.
     *
     * @param input the input
     * @return {@code OK} with the ref name, {@code ALREADY_EXISTS} when the ref holds another commit,
     *         {@code NOT_FOUND} when the commit is not a full id of the repository, {@code PATH_REFUSED} when the
     *         plan id derives no capture ref name, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<String> captureRefWrite(CaptureRefWriteInput input);

    /**
     * {@code git.log-range}: the commits reachable from a head and not from a base that change a path under one of the
     * prefixes, newest first.
     * <p>
     * The operation sits beside {@code git.log}, whose signature it leaves for its callers. The base is a full ref name
     * such as {@code refs/remotes/origin/main} or a full commit id, both through {@link GitIdentity#resolveCommit}; a base
     * that does not exist is {@code NOT_FOUND}, never an empty list, because the caller decides what an absent
     * upstream means. The prefixes follow the shared path rule of {@link GitPathRule}: a literal path or a
     * segment-bounded directory prefix, never a glob; the directory spelling with a trailing separator names the same
     * prefix. Each commit carries its {@link CommitInfo} and the changed paths under the prefixes. History walking
     * starts from {@code git log &lt;head&gt; ^&lt;base&gt; -- &lt;prefixes&gt;} simplification (a merge {@code TREESAME}
     * to any parent under the prefixes is pruned), and each remaining commit keeps only the intersection of its
     * per-parent changed paths under the prefixes — the paths in which it differs from each of its parents (or from the
     * empty tree for a root commit) — and is listed only when that intersection is non-empty (so {@code changedPaths}
     * is never empty). One exception to the command line follows from that rule: any merge that is {@code TREESAME}
     * to no parent under the prefixes while the intersection of its per-parent diffs under the prefixes is empty —
     * whether a clean merge of disjoint prefix changes (e.g. local parent changes {@code Y}, base parent changes
     * {@code X}, clean merge holds both) or a merge that picks one parent's version of one path and another parent's
     * version of another — is listed by {@code git log}, whereas {@code logRange} omits it (the merge introduced no
     * path differing from every parent, and the ahead authoring commits are listed on their own). A merge that
     * resolves a conflict differs from every parent in the resolved path, so its intersection is not empty and both
     * list it.
     *
     * @param input the input
     * @return {@code OK} with the commits, {@code NOT_FOUND}, {@code AMBIGUOUS},
     *         {@code IDENTITY_MISMATCH}, {@code PATH_REFUSED}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<List<LoggedCommit>> logRange(LogRangeInput input);

    /**
     * {@code git.fetch} from a configured remote.
     *
     * @param input the input
     * @return {@code OK} with the updated tracking refs, {@code REFUSED_BY_POLICY} (a remote the policy does not
     *         admit, or a transport that would start a process; nothing was sent), {@code NOT_FOUND} (unknown remote),
     *         {@code REJECTED}, {@code UNREACHABLE}, {@code CREDENTIALS_INVALID}, {@code NOT_A_REPOSITORY} or
     *         {@code FAILED}
     */
    GitResult<List<RefUpdate>> fetch(RemoteInput input);

    /**
     * {@code git.push} of one ref to a configured remote, optionally bound to the expected remote head.
     *
     * @param input the input
     * @return {@code OK}, {@code REJECTED} (a permanent refusal of the remote), {@code LEASE_REFUSED} (a leased push
     *         that lost a race), {@code REFUSED_BY_POLICY}, {@code NOT_FOUND}, {@code AMBIGUOUS},
     *         {@code UNREACHABLE}, {@code CREDENTIALS_INVALID}, {@code NOT_A_REPOSITORY} or {@code FAILED}
     */
    GitResult<RefUpdate> push(PushInput input);

    /**
     * {@code git.cache-init}: creates the bare cache repository at the path, or opens the one there. A cache
     * repository holds the pinned commits of a source outside every working tree.
     *
     * @param cache the git directory of the cache repository
     * @return {@code OK} with the canonical git directory, {@code NOT_A_REPOSITORY} if the path holds anything but a
     *         bare repository, or {@code FAILED}
     */
    GitResult<Path> initCache(Path cache);

    /**
     * {@code git.fetch-commit}: fetches exactly one pinned commit, by its id, from a URL into a cache repository,
     * without credential and within a transport timeout. A commit already in the cache is not fetched again.
     *
     * @param input the input
     * @return {@code OK} with the commit id, {@code REFUSED_BY_POLICY} if the policy does not admit the URL
     *         (nothing was sent) or the transport would start a process, {@code NOT_FOUND} if the commit is no full id,
     *         {@code UNSERVED} if the remote does not serve it, {@code NOT_A_REPOSITORY} if the cache is no repository,
     *         or {@code UNREACHABLE}, {@code CREDENTIALS_INVALID} and {@code FAILED} when the remote did not answer
     */
    GitResult<String> fetchCommit(FetchCommitInput input);

    /**
     * {@code git.read-file}: the raw blob of a path at a commit of a cache repository, as it is stored: no filter
     * runs, so a file kept in Git LFS is read as its pointer.
     *
     * @param input the input
     * @return {@code OK} with the bytes, {@code NOT_FOUND} if the commit is not in the cache or the path is no file at
     *         the commit, {@code REFUSED_BY_POLICY} if the blob is larger than the library's read limit,
     *         {@code NOT_A_REPOSITORY} if the cache is no repository, or {@code FAILED}
     */
    GitResult<byte[]> readFile(ReadFileInput input);

    /**
     * Input of {@code git.fetch-commit}.
     *
     * @param cache  the git directory of the cache repository
     * @param url    the URL of the repository the commit is fetched from
     * @param commit the full id of the commit
     * @param policy the remotes the fetch may contact
     */
    @Builder
    record FetchCommitInput(Path cache, String url, String commit, RemotePolicy policy) {

        /**
         * Requires every value.
         */
        public FetchCommitInput {
            Objects.requireNonNull(cache, "cache");
            Objects.requireNonNull(url, "url");
            Objects.requireNonNull(commit, "commit");
            Objects.requireNonNull(policy, "policy");
        }
    }

    /**
     * Input of {@code git.read-file}.
     *
     * @param cache  the git directory of the cache repository
     * @param commit the full id of the commit
     * @param path   the repository-relative path of the file
     */
    record ReadFileInput(Path cache, String commit, String path) {

        /**
         * Requires every value.
         */
        public ReadFileInput {
            Objects.requireNonNull(cache, "cache");
            Objects.requireNonNull(commit, "commit");
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * Facts of an opened repository.
     *
     * @param worktreeRoot the canonical worktree root
     * @param gitDir       the canonical git directory of this worktree
     * @param commonDir    the canonical common git directory
     * @param head         the {@code HEAD} commit id, {@code null} for an unborn branch
     * @param branch       the checked-out branch, {@code null} when detached
     * @param linked       whether this is a linked worktree
     */
    @Builder
    record RepositoryInfo(Path worktreeRoot, Path gitDir, Path commonDir, @Nullable String head, @Nullable String branch,
    boolean linked) {
    }

    /**
     * The working-tree digest.
     *
     * @param digest  lower-case hex SHA-256
     * @param version the hash version
     */
    record WorktreeSha(String digest, int version) {

        /** The current hash version: inputs of rule 1 with the framing of rule 2. */
        public static final int CURRENT_VERSION = 1;
    }

    /**
     * Input of {@code git.status}.
     *
     * @param root        the worktree root
     * @param listIgnored whether the ignored paths are listed
     */
    record StatusInput(Path root, boolean listIgnored) {

        /**
         * Requires the root.
         */
        public StatusInput {
            Objects.requireNonNull(root, "StatusInput.root");
        }
    }

    /**
     * The flat, sorted path sets of a worktree status.
     *
     * @param changed     the paths changed in the index or the worktree
     * @param deleted     the paths removed from the index or missing from the worktree
     * @param untracked   the untracked files, each listed individually
     * @param conflicting the paths of an unresolved merge
     * @param ignored     the ignored paths, a directory collapsed, empty unless asked
     */
    @Builder
    record WorktreeStatus(SortedSet<String> changed, SortedSet<String> deleted, SortedSet<String> untracked,
    SortedSet<String> conflicting, SortedSet<String> ignored) {
    }

    /**
     * A worktree of the repository.
     *
     * @param path     the worktree root
     * @param name     the administrative name, {@code null} for the main worktree
     * @param branch   the checked-out branch, {@code null} when detached
     * @param head     the {@code HEAD} commit id, {@code null} when unborn
     * @param main     whether this is the main worktree
     * @param locked     whether the linked worktree is locked
     * @param prunable   whether the linked worktree's directory is gone
     * @param lockReason the reason git's {@code locked} file of the worktree names, trimmed and empty where it names
     *                   none or cannot be read; {@code null} for a worktree that is not locked or has no name
     * @param indexLocked whether git's lock file of the worktree's index is there: somebody writes the index, or a
     *                    process stopped while it did; the file does not say which
     */
    @Builder
    record Worktree(Path path, @Nullable String name, @Nullable String branch, @Nullable String head, boolean main,
    boolean locked, boolean prunable, @Nullable String lockReason, boolean indexLocked) {

        /** @return whether the lock is the one an addition of the worktree holds while it writes it */
        public boolean initializing() {
            return locked && LOCK_INITIALIZING.equals(lockReason);
        }
    }

    /**
     * Input of {@code git.unstage}.
     *
     * @param root  the worktree root
     * @param paths the repository-relative paths whose index entries are put back to {@code HEAD}
     */
    record UnstageInput(Path root, List<String> paths) {

        /**
         * Requires the root and copies the paths into an immutable list.
         */
        public UnstageInput {
            Objects.requireNonNull(root, "UnstageInput.root");
            paths = List.copyOf(Objects.requireNonNull(paths, "UnstageInput.paths"));
        }
    }

    /**
     * Input of {@code git.worktree-add}.
     *
     * @param root         the main worktree root (the enrolled project root)
     * @param path         the new worktree root; must lie inside {@code root} and not exist or be empty
     * @param branch       the branch to check out; {@code null} for a detached worktree
     * @param createBranch whether to create {@code branch} at {@code startPoint}
     * @param startPoint   the commit-ish to start from; it is resolved even when {@code branch} already exists, so an
     *                     unknown start point answers {@code NOT_FOUND} for an existing branch too
     */
    @Builder
    record WorktreeAddInput(Path root, Path path, @Nullable String branch, boolean createBranch, String startPoint) {

        /**
         * @param root         the root
         * @param path         the path
         * @param branch       the branch
         * @param createBranch whether to create the branch
         * @param startPoint   the start point
         */
        public WorktreeAddInput {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(startPoint, "startPoint");
        }
    }

    /**
     * A person of a commit.
     *
     * @param name  the name
     * @param email the email
     */
    record Identity(String name, String email) {
    }

    /**
     * Input of {@code git.commit}.
     *
     * @param root      the worktree root
     * @param message   the full commit message (in memory, never a file)
     * @param author    the author (the operator's commit identity)
     * @param committer the committer (the agent identity)
     * @param paths     the repository-relative paths to stage and commit; empty means every change
     */
    @Builder
    record CommitInput(Path root, String message, Identity author, Identity committer, List<String> paths) {

        /**
         * Copies the paths into an immutable list; a builder without paths commits every change of the worktree, the
         * empty list the provider has always meant.
         */
        public CommitInput {
            paths = paths == null ? List.of() : List.copyOf(paths);
        }
    }

    /**
     * A commit.
     *
     * @param id            the commit id
     * @param parents       the parent ids
     * @param author        the author
     * @param authoredAt    the author time
     * @param committer     the committer
     * @param committedAt   the commit time
     * @param message       the full message
     */
    @Builder
    record CommitInfo(String id, List<String> parents, Identity author, Instant authoredAt, Identity committer,
    Instant committedAt, String message) {
    }

    /**
     * Input of {@code git.merge-base}.
     *
     * @param root     the worktree root
     * @param revision the first revision
     * @param other    the second revision
     */
    record MergeBaseInput(Path root, String revision, String other) {

        /**
         * Requires every value.
         */
        public MergeBaseInput {
            Objects.requireNonNull(root, "MergeBaseInput.root");
            Objects.requireNonNull(revision, "MergeBaseInput.revision");
            Objects.requireNonNull(other, "MergeBaseInput.other");
        }
    }

    /**
     * Input of {@code git.read-tree-at}.
     *
     * @param root     the worktree root
     * @param revision the revision whose tree is listed
     * @param path     the literal path or segment-bounded directory prefix to narrow the listing to; {@code null} for
     *                 the whole tree
     */
    record ReadTreeAtInput(Path root, String revision, @Nullable String path) {

        /**
         * Requires the root and the revision.
         */
        public ReadTreeAtInput {
            Objects.requireNonNull(root, "ReadTreeAtInput.root");
            Objects.requireNonNull(revision, "ReadTreeAtInput.revision");
        }
    }

    /**
     * One entry of a tree listing: its repository-relative path, its kind and its object id.
     *
     * @param path     the repository-relative path
     * @param kind     the kind of the entry
     * @param objectId the object id of the entry
     */
    record TreeEntry(String path, TreeEntryKind kind, String objectId) {
    }

    /**
     * The kind of a tree entry.
     *
     * @since 0.1
     */
    enum TreeEntryKind {
        /** A regular file. */
        FILE,
        /** A symbolic link, listed as the link and never followed. */
        SYMLINK,
        /** A submodule (gitlink), listed by its commit and never followed. */
        SUBMODULE
    }

    /**
     * Input of {@code git.blame}.
     *
     * @param root     the worktree root
     * @param revision the revision the file is blamed at
     * @param path     the literal repository-relative path of the file
     * @param range    the line range to blame; {@code null} for every line
     */
    @Builder
    record BlameInput(Path root, String revision, String path, @Nullable LineRange range) {

        /**
         * Requires the root, the revision and the path.
         */
        public BlameInput {
            Objects.requireNonNull(root, "BlameInput.root");
            Objects.requireNonNull(revision, "BlameInput.revision");
            Objects.requireNonNull(path, "BlameInput.path");
        }
    }

    /**
     * A line range of a blame, counted from line {@code start}.
     *
     * @param start the first line, counted from 1
     * @param count the number of lines
     */
    record LineRange(int start, int count) {
    }

    /**
     * The attribution of one line: the commit that last changed it, its author and commit time, and the line's number
     * and original path at that commit.
     *
     * @param number       the line's number at the blamed revision, counted from 1
     * @param originalPath the line's path at the commit that last changed it
     * @param commit       the full commit id that last changed the line
     * @param author       the author of that commit
     * @param committedAt  the commit time of that commit
     */
    @Builder
    record BlameLine(int number, String originalPath, String commit, Identity author, Instant committedAt) {
    }

    /**
     * Input of {@code git.merge-preview}.
     *
     * @param root     the worktree root
     * @param revision the revision of our side, the plan's {@code HEAD}
     * @param other    the revision of the other side, the base commit
     */
    record MergePreviewInput(Path root, String revision, String other) {

        /**
         * Requires every value.
         */
        public MergePreviewInput {
            Objects.requireNonNull(root, "MergePreviewInput.root");
            Objects.requireNonNull(revision, "MergePreviewInput.revision");
            Objects.requireNonNull(other, "MergePreviewInput.other");
        }
    }

    /**
     * The preview of a trial merge: whether it is clean and the distinct conflicted paths, sorted, each named once.
     *
     * @param clean           whether the merge is clean, that is whether the list is empty
     * @param conflictedPaths the sorted distinct conflicted paths; the conflict count is the size of the list
     */
    record MergePreview(boolean clean, List<String> conflictedPaths) {

        /**
         * Copies the paths into an immutable list and refuses a preview whose flag contradicts its list, because the
         * flag is the list's emptiness and nothing else.
         *
         * @throws IllegalArgumentException when {@code clean} is not whether the list is empty
         */
        public MergePreview {
            conflictedPaths = List.copyOf(conflictedPaths);
            if (clean != conflictedPaths.isEmpty()) {
                throw new IllegalArgumentException("MergePreview.clean must be whether conflictedPaths is empty");
            }
        }
    }

    /**
     * Input of {@code git.diff}.
     *
     * @param root        the worktree root
     * @param oldRevision the revision on the old side
     * @param newRevision the revision on the new side
     * @param paths       the repository-relative paths or segment-bounded prefixes to narrow the diff to; empty for the
     *                    whole tree
     */
    @Builder
    record DiffInput(Path root, String oldRevision, String newRevision, @Nullable List<String> paths) {

        /**
         * Requires the root and both revisions, and copies the paths into an immutable list; a builder without paths
         * reads the whole tree.
         */
        public DiffInput {
            Objects.requireNonNull(root, "DiffInput.root");
            Objects.requireNonNull(oldRevision, "DiffInput.oldRevision");
            Objects.requireNonNull(newRevision, "DiffInput.newRevision");
            paths = paths == null ? List.of() : List.copyOf(paths);
        }
    }

    /**
     * One changed file of {@code git.diff}.
     *
     * @param path         the repository-relative path
     * @param changeKind   whether the file was added, deleted or modified
     * @param entryKind    the kind of the entry; a binary file, a symbolic link and a submodule carry no hunk
     * @param binary       whether the file is binary
     * @param linesAdded   the number of lines added
     * @param linesRemoved the number of lines removed
     * @param hunks        the hunks without context lines, empty for a binary file, a link and a submodule
     */
    @Builder
    record ChangedFile(String path, ChangeKind changeKind, TreeEntryKind entryKind, boolean binary, int linesAdded,
    int linesRemoved, @Nullable List<DiffHunk> hunks) {

        /**
         * Copies the hunks into an immutable list; a builder without hunks reads none.
         */
        public ChangedFile {
            hunks = hunks == null ? List.of() : List.copyOf(hunks);
        }
    }

    /**
     * One hunk of {@code git.diff}, in the coordinates of a unified diff header without context lines.
     *
     * @param oldStart the first line of the hunk on the old side, counted from 1, and 0 for an empty range
     * @param oldCount the number of lines of the hunk on the old side
     * @param newStart the first line of the hunk on the new side, counted from 1, and 0 for an empty range
     * @param newCount the number of lines of the hunk on the new side
     */
    @Builder
    record DiffHunk(int oldStart, int oldCount, int newStart, int newCount) {
    }

    /**
     * The kind of change of one file of {@code git.diff}.
     *
     * @since 0.1
     */
    enum ChangeKind {
        /** The file is only on the new side. */
        ADDED,
        /** The file is only on the old side. */
        DELETED,
        /** The file exists on both sides and changed. */
        MODIFIED
    }

    /**
     * Input of {@code git.log-range}.
     *
     * @param root     the worktree root
     * @param head     the revision the walk starts at
     * @param base     the revision the walk stops at: a full ref name or a full commit id
     * @param prefixes the repository-relative path prefixes; one or more, each by the shared path rule
     * @param maxCount the maximum number of commits, at least 1
     */
    @Builder
    record LogRangeInput(Path root, String head, String base, @Nullable List<String> prefixes, int maxCount) {

        /**
         * Requires the root, the head and the base, and copies the prefixes into an immutable list; a builder without
         * prefixes carries none.
         */
        public LogRangeInput {
            Objects.requireNonNull(root, "LogRangeInput.root");
            Objects.requireNonNull(head, "LogRangeInput.head");
            Objects.requireNonNull(base, "LogRangeInput.base");
            prefixes = prefixes == null ? List.of() : List.copyOf(prefixes);
        }
    }

    /**
     * One commit of {@code git.log-range}: its facts and the changed paths under the prefixes.
     *
     * @param commit       the commit
     * @param changedPaths the changed paths under the prefixes — the intersection of the per-parent diffs in which the
     *                     commit differs from each of its parents (or against the empty tree for a root commit) — sorted
     */
    record LoggedCommit(CommitInfo commit, List<String> changedPaths) {

        /**
         * Copies the paths into an immutable list.
         */
        public LoggedCommit {
            changedPaths = List.copyOf(changedPaths);
        }
    }

    /**
     * Input of {@code git.capture-ref-write}.
     *
     * @param root   the worktree root
     * @param planId the plan id the capture ref is named for, {@code refs/pm-mcp/captures/<plan_id>}
     * @param commit the full commit id the ref is set to
     */
    record CaptureRefWriteInput(Path root, String planId, String commit) {

        /**
         * Requires every value.
         */
        public CaptureRefWriteInput {
            Objects.requireNonNull(root, "CaptureRefWriteInput.root");
            Objects.requireNonNull(planId, "CaptureRefWriteInput.planId");
            Objects.requireNonNull(commit, "CaptureRefWriteInput.commit");
        }
    }

    /**
     * Credential for the HTTPS transport, e.g. {@code x-access-token} and an installation token.
     *
     * @param username the user name
     * @param secret   the secret
     */
    record GitCredential(String username, char[] secret) {

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            return other instanceof GitCredential(String otherUsername, char[] otherSecret)
                    && Objects.equals(username, otherUsername) && Arrays.equals(secret, otherSecret);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hashCode(username) + Arrays.hashCode(secret);
        }

        @Override
        public String toString() {
            return "GitCredential[" + username + ", ***]";
        }
    }

    /**
     * Input of {@code git.fetch}.
     *
     * @param root       the worktree root
     * @param remote     the configured remote name
     * @param refSpecs   the ref specs; empty for the remote's configured specs
     * @param credential the transport credential; {@code null} when none
     */
    @Builder
    record RemoteInput(Path root, String remote, List<String> refSpecs, @Nullable GitCredential credential) {
    }

    /**
     * Input of {@code git.push}.
     *
     * @param root               the worktree root
     * @param remote             the configured remote name
     * @param localRef           the local ref or commit-ish to push
     * @param remoteRef          the full remote ref, e.g. {@code refs/heads/feature}
     * @param expectedRemoteHead the expected current remote head (lease); {@code null} for a plain push
     * @param credential         the transport credential; {@code null} when none
     */
    @Builder
    record PushInput(Path root, String remote, String localRef, String remoteRef, @Nullable String expectedRemoteHead,
    @Nullable GitCredential credential) {
    }

    /**
     * A ref changed by a transport operation.
     *
     * @param ref    the (local tracking or remote) ref name
     * @param oldId  the previous id, {@code null} when created
     * @param newId  the new id, {@code null} when deleted
     * @param status the provider-neutral status, e.g. {@code updated}, {@code up_to_date}
     */
    @Builder
    record RefUpdate(String ref, @Nullable String oldId, @Nullable String newId, String status) {
    }
}
