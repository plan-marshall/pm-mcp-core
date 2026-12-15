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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.git.GitOperations.CaptureRefWriteInput;

/**
 * The capture of a worktree the native variant serves: the snapshot commit of its staged, unstaged and untracked (not
 * ignored) state, and the conditional write of its capture ref.
 * <p>
 * They live beside {@link JGitOperations} rather than inside it so the variant stays within its class-dependency budget
 * (ADRs provider-git/010 and 016). The tree is built in an in-core {@link DirCache} from the repository's index as it is
 * read, never locked, so neither the index, nor {@code HEAD}, nor a ref is written; the snapshot's own objects are
 * written, because they are what the capture pins.
 *
 * @since 0.1
 */
@UtilityClass
final class CaptureSnapshots {

    /** The namespace of the capture refs, {@code refs/pm-mcp/captures/<plan_id>}. */
    static final String CAPTURE_REFS = "refs/pm-mcp/captures/";

    /** The message of a snapshot commit: it names the capture, never a plan decision. */
    private static final String SNAPSHOT_MESSAGE = "capture: snapshot of the working tree";

    private static final String NO_IDENTITY = "no commit identity: user.name and user.email are unset";

    /** The configuration section and keys of the identity git reads: git's configuration contract. */
    private static final String USER_SECTION = "user";

    private static final String NAME_KEY = "name";

    private static final String EMAIL_KEY = "email";

    /**
     * A snapshot commit of the worktree: its parent is {@code HEAD}, its tree the staged, unstaged and untracked (not
     * ignored) state.
     *
     * @param repository the opened repository
     * @return {@code OK} with the commit id, or the refusal
     * @throws IOException     if the object store or the worktree cannot be read
     * @throws GitAPIException if the status of the worktree cannot be read
     */
    static GitResult<String> snapshot(Repository repository) throws IOException, GitAPIException {
        ObjectId head = repository.resolve(Constants.HEAD + "^{commit}");
        if (head == null) {
            return GitCoreMapping.unbornHead(Constants.HEAD);
        }
        var identity = identity(repository);
        if (identity.isEmpty()) {
            return GitResult.of(GitOutcome.FAILED, NO_IDENTITY);
        }
        try (var inserter = repository.newObjectInserter()) {
            ObjectId tree = worktreeState(repository, inserter).writeTree(inserter);
            var commit = new CommitBuilder();
            commit.setTreeId(tree);
            commit.setParentId(head);
            commit.setAuthor(identity.get());
            commit.setCommitter(identity.get());
            commit.setMessage(SNAPSHOT_MESSAGE);
            ObjectId snapshot = inserter.insert(commit);
            inserter.flush();
            return GitResult.ok(snapshot.name());
        }
    }

    /**
     * The index the worktree state describes: the repository's stage-0 entries, with every path the status reports read
     * again from the worktree, and every untracked (not ignored) file added.
     */
    private static DirCache worktreeState(Repository repository, ObjectInserter inserter)
            throws IOException, GitAPIException {
        var entries = stageZeroEntries(repository);
        Path workTree = repository.getWorkTree().toPath();
        for (var path : touchedPaths(repository)) {
            readPath(inserter, entries, workTree, path);
        }
        return inCoreIndex(entries.values());
    }

    /** The repository's stage-0 index entries, copied, keyed by path. */
    private static TreeMap<String, DirCacheEntry> stageZeroEntries(Repository repository) throws IOException {
        var entries = new TreeMap<String, DirCacheEntry>();
        var index = repository.readDirCache();
        for (var position = 0; position < index.getEntryCount(); position++) {
            var entry = index.getEntry(position);
            if (entry.getStage() == DirCacheEntry.STAGE_0) {
                entries.put(entry.getPathString(), new DirCacheEntry(entry));
            }
        }
        return entries;
    }

    /**
     * Reads one touched path from the worktree into the entries: the content of a regular file, the target of a link, or
     * the removal of an absent path or of a real directory replacing a tracked non-gitlink entry. A path outside the
     * confined root is left as the entries have it, and a gitlink is never re-read.
     */
    private static void readPath(ObjectInserter inserter, NavigableMap<String, DirCacheEntry> entries, Path workTree,
            String path) throws IOException {
        var tracked = entries.get(path);
        if (tracked != null && tracked.getFileMode() == FileMode.GITLINK) {
            return;
        }
        // a path whose text is illegal or whose parent link leaves the worktree is never read: the read would follow it
        // out of the root. The tracked entry stays as the index has it, and an untracked path stays absent — the commit
        // refuses the same location (CommitPathRefusals), so the snapshot and the commit answer one confinement.
        // Unlike commit, a real directory inside the confined root still drops its replaced stage-0 file entry so
        // descendants under it can enter the in-core index without a name conflict.
        if (CommitPathRefusals.isRefusedText(path)) {
            return;
        }
        Optional<Path> confined = CommitPathRefusals.resolveConfined(workTree, path);
        if (confined.isEmpty()) {
            return;
        }
        Path file = confined.get();
        if (Files.isSymbolicLink(file)) {
            insert(inserter, entries, path, tracked, FileMode.SYMLINK,
                    Files.readSymbolicLink(file).toString().getBytes(StandardCharsets.UTF_8));
        } else if (Files.isRegularFile(file)) {
            insert(inserter, entries, path, tracked,
                    Files.isExecutable(file) ? FileMode.EXECUTABLE_FILE : FileMode.REGULAR_FILE,
                    Files.readAllBytes(file));
        } else {
            entries.remove(path);
        }
    }

    /** The paths the status reports as changed, added, removed, missing, untracked or conflicting. */
    private static TreeSet<String> touchedPaths(Repository repository) throws GitAPIException {
        var status = Git.wrap(repository).status().call();
        var touched = new TreeSet<String>();
        touched.addAll(status.getAdded());
        touched.addAll(status.getChanged());
        touched.addAll(status.getModified());
        touched.addAll(status.getRemoved());
        touched.addAll(status.getMissing());
        touched.addAll(status.getUntracked());
        touched.addAll(status.getConflicting());
        return touched;
    }

    /** Writes the worktree content as a blob, records the entry, and drops any replaced directory descendants. */
    private static void insert(ObjectInserter inserter, NavigableMap<String, DirCacheEntry> entries, String path,
            @Nullable DirCacheEntry tracked, FileMode mode, byte[] content) throws IOException {
        var entry = tracked != null ? tracked : new DirCacheEntry(path);
        entry.setObjectId(inserter.insert(Constants.OBJ_BLOB, content));
        entry.setFileMode(mode);
        entries.put(path, entry);
        // a file or link where a directory used to be replaces its descendants in the worktree, and the index cannot
        // hold an entry beside the entry of its own prefix; '/' (47) and '0' (48) bound that exact prefix range
        entries.subMap(path + "/", true, path + "0", false).clear();
    }

    /** The in-core index of the entries, in the index order. */
    private static DirCache inCoreIndex(Iterable<DirCacheEntry> entries) {
        var dirCache = DirCache.newInCore();
        var builder = dirCache.builder();
        var ordered = new ArrayList<DirCacheEntry>();
        entries.forEach(ordered::add);
        ordered.sort((first, second) -> Arrays.compareUnsigned(first.getRawPath(), second.getRawPath()));
        for (var entry : ordered) {
            builder.add(entry);
        }
        builder.finish();
        return dirCache;
    }

    /**
     * The identity a snapshot commit carries: the repository's configured {@code user.name} and {@code user.email}, the
     * same effective configuration git reads, empty when none is set. The section and keys are git's configuration
     * contract.
     */
    private static Optional<PersonIdent> identity(Repository repository) {
        var config = repository.getConfig();
        String name = config.getString(USER_SECTION, null, NAME_KEY);
        String email = config.getString(USER_SECTION, null, EMAIL_KEY);
        return name == null || email == null ? Optional.empty() : Optional.of(new PersonIdent(name, email));
    }

    /**
     * Whether the repository holds the object, and holds it as a commit: a capture ref names a commit, so a blob or a
     * tree id is no pin.
     */
    private static boolean isCommit(Repository repository, ObjectId id) throws IOException {
        return repository.getObjectDatabase().has(id) && repository.open(id).getType() == Constants.OBJ_COMMIT;
    }

    /**
     * Sets {@code refs/pm-mcp/captures/<plan_id>} to a commit: created only while absent, idempotent for the id it
     * already carries, refused when it holds another.
     *
     * @param repository the opened repository
     * @param input      the input
     * @return {@code OK} with the ref name, or the refusal
     * @throws IOException if the ref database cannot be written
     */
    static GitResult<String> writeRef(Repository repository, CaptureRefWriteInput input) throws IOException {
        String ref = CAPTURE_REFS + input.planId();
        if (!Repository.isValidRefName(ref)) {
            return CommitPathRefusals.refusedPath(input.planId());
        }
        if (!ObjectId.isId(input.commit())) {
            return GitCoreMapping.unknownRevision("not a full commit id: " + input.commit());
        }
        var commit = ObjectId.fromString(input.commit());
        if (!isCommit(repository, commit)) {
            return GitCoreMapping.unknownRevision(input.commit());
        }
        Ref existing = repository.exactRef(ref);
        if (existing != null) {
            String current = existing.getObjectId() == null ? "" : existing.getObjectId().name();
            if (current.equalsIgnoreCase(commit.name())) {
                return GitResult.ok(ref);
            }
            return GitResult.of(GitOutcome.ALREADY_EXISTS, ref + " is at " + current + ", not " + commit.name());
        }
        var update = repository.updateRef(ref);
        update.setNewObjectId(commit);
        update.setExpectedOldObjectId(ObjectId.zeroId());
        update.setRefLogMessage("capture: " + input.planId(), false);
        RefUpdate.Result result = update.update();
        if (result == RefUpdate.Result.NEW) {
            return GitResult.ok(ref);
        }
        // a writer that created the ref between the read above and this update wins: the re-read tells which commit the
        // ref now carries, so a recovered creation is OK and a competing one is the promised ALREADY_EXISTS
        Ref created = repository.exactRef(ref);
        if (created != null && created.getObjectId() != null) {
            if (created.getObjectId().equals(commit)) {
                return GitResult.ok(ref);
            }
            return GitResult.of(GitOutcome.ALREADY_EXISTS,
                    ref + " is at " + created.getObjectId().name() + ", not " + commit.name());
        }
        return GitResult.of(GitOutcome.FAILED, "ref creation: " + result);
    }
}
