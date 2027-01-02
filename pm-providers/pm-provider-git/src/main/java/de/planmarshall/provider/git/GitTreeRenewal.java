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

import de.cuioss.git.document.core.GitResult;
import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import lombok.Builder;
import org.eclipse.jgit.lib.FileMode;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.TreeRenewalPort;
import de.planmarshall.provider.git.GitOperations.StatusInput;
import de.planmarshall.provider.git.GitOperations.Worktree;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * The git adapter of {@link TreeRenewalPort}. {@code git.worktree-remove} is never forced and refuses a tree somebody
 * changed, which a failed setup leaves; so the directory is taken away first, its entry is then cleared as that of a tree
 * that is gone, and the tree is added again. A symbolic link is deleted and never followed.
 * <p>
 * It touches nothing but a worktree of the product, directly below {@code .marshall/local/worktrees/}. The tree is moved
 * to the directory the caller names first and deleted there when it holds nothing but its commit and what the
 * installations and the script left. One that may hold somebody's work stays there until somebody deletes it: a file git
 * does not track or does not look at that none of those jobs wrote, or anything that changed after the last. The change is
 * read from the inode, which no tool can set back; a doubt costs a copy and never a file. When that directory is on another
 * file system, the tree waits in {@code .marshall/local/renewals/} for this look and is copied from there.
 * <p>
 * A renewal that stops at any point is done again by the next call: before the first deletion the branch and the commit
 * are written to {@code .marshall/local/renewals/}; the lock git holds while it adds a tree is released only when
 * nothing is left to be seen in it; and an entry of git that was half written or half deleted is removed. After a
 * failure an empty directory stays at the path. A tree that was being copied to another file system when the stop came
 * is taken over whole by the next call. Where the tree stays at its new place it has no link file: the entry of git goes
 * to the new tree, and a stop that left one is made good by the next call.
 *
 * @since 0.1
 */
public final class GitTreeRenewal implements TreeRenewalPort {

    private static final CuiLogger LOGGER = new CuiLogger(GitTreeRenewal.class);

    private static final String REFS_HEADS = "refs/heads/";
    private static final String LINK = ".git";
    private static final String GITDIR = "gitdir:";

    /** The file of an entry of git that names the link file of its worktree. */
    private static final String POINTER = "gitdir";

    /** Where git keeps the entries of the worktrees of a repository. */
    private static final Path ENTRIES = Path.of(".git", "worktrees");

    /** Where git keeps the repositories of the submodules of a worktree, in its administration directory. */
    private static final String MODULES = "modules";

    /** What git keeps in the administration directory of a worktree while an operation of somebody is under way. */
    private static final List<String> OPERATIONS = List.of("rebase-merge", "rebase-apply", "MERGE_HEAD",
            "CHERRY_PICK_HEAD", "REVERT_HEAD", "BISECT_LOG", "sequencer");

    private final GitOperations git;

    /** @param git the operations the tree is listed, cleared and added with */
    public GitTreeRenewal(GitOperations git) {
        this.git = Objects.requireNonNull(git, "git");
    }

    @Override
    public void renew(Path projectRoot, Path tree, Path asideIn, List<Span> written, Consumer<Path> setAside)
            throws IOException {
        requireOurs(projectRoot, tree);
        var start = start(projectRoot, tree);
        requireNoOperation(tree, start);
        try {
            var aside = new Aside(asideIn, setAside);
            finishMoves(projectRoot, tree, aside);
            clear(projectRoot, tree, start, aside, written);
            add(projectRoot, tree, start);
        } catch (IOException e) {
            // the jobs of the tree are verified in it, and the next one finds the renewal due again
            try {
                Files.createDirectories(tree);
            } catch (IOException missing) {
                e.addSuppressed(missing);
            }
            throw e;
        }
    }

    /** Takes away what is at the path, and then what git knows of it. */
    private void clear(Path projectRoot, Path tree, Start start, Aside aside, List<Span> written) throws IOException {
        var entry = start.entry();
        if (entry != null) {
            write(renewalOf(projectRoot, tree), start);
        }
        if (Files.exists(tree, LinkOption.NOFOLLOW_LINKS)) {
            // what git was still writing when it was stopped is nobody's
            if (start.initializing() || isEmpty(tree)) {
                Files.walkFileTree(tree, new Deletion(tree));
            } else {
                takeAway(projectRoot, tree, aside, written);
            }
        }
        if (entry != null) {
            if (start.initializing()) {
                require(git.releaseInitializingLock(projectRoot, entry), "unlocked", tree);
            }
            require(git.worktreeRemove(projectRoot, entry), "cleared", tree);
        }
        deleteLeftEntries(projectRoot, tree);
    }

    /**
     * Moves the tree away, and deletes it there when every file in it is certainly the script's. It is looked at once
     * more after the move, because nobody finds it at its path any more: what somebody saves in between stays.
     */
    private void takeAway(Path projectRoot, Path tree, Aside aside, List<Span> written) throws IOException {
        var ended = written.isEmpty() ? Instant.MAX : written.getLast().until();
        // a clock that stands before the end was set back, and the times of the files say nothing
        var known = !Instant.now().isBefore(ended) && holdsOnlyWritten(tree, written) && !isChangedAfter(tree, ended);
        var target = aside.directory().resolve(tree.getFileName() + "-" + System.currentTimeMillis());
        var moved = moveAway(projectRoot, tree, target);
        try {
            if (known && holdsOnly(moved, file -> file.equals(moved) || !isChangedAfter(file, ended))) {
                Files.walkFileTree(moved, new Deletion(moved));
                return;
            }
        } catch (IOException e) {
            LOGGER.debug(e, "What was moved to %s cannot be deleted", moved);
        }
        if (moved.equals(target)) {
            aside.moved().accept(target);
        } else {
            try {
                copyAway(projectRoot, moved, target, aside);
            } catch (IOException e) {
                // with its link file git still names its secret files, and the next attempt finds the tree
                Files.move(moved, tree);
                throw e;
            }
        }
        deleteLink(target);
    }

    /** Takes the link to git from a tree that is not at its path any more: its entry goes to the new tree. */
    private static void deleteLink(Path moved) throws IOException {
        if (!Files.isDirectory(moved.resolve(LINK), LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(moved.resolve(LINK));
        }
    }

    /**
     * Whether every file git does not vouch for was written by one of the jobs. The others are the tracked files: git
     * reported them as unchanged, or the runtime would not have started the script.
     */
    private boolean holdsOnlyWritten(Path tree, List<Span> written) throws IOException {
        var status = git.status(new StatusInput(tree, true));
        if (!status.isOk()) {
            return false;
        }
        try {
            var others = Stream.of(status.value().ignored(), status.value().untracked(), notLookedAt(tree))
                    .flatMap(Collection::stream).map(tree::resolve).toList();
            for (var other : others) {
                // git may name a file by characters no path spells; it is then not found, and counts as somebody's
                if (!holdsOnly(other, file -> Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)
                        || isWrittenIn(file, written))) {
                    return false;
                }
            }
            return true;
        } catch (InvalidPathException e) {
            LOGGER.debug(e, "A file of %s has a name that is no path here", tree);
            return false;
        }
    }

    /**
     * @return what git tracks and reports as unchanged without a look at its content: files so marked, and submodules;
     *         what a sparse checkout leaves out is left out here as well
     */
    private static List<String> notLookedAt(Path tree) throws IOException {
        var paths = new ArrayList<String>();
        try (var repository = CommitPathRefusals.open(tree)) {
            var index = repository.readDirCache();
            for (var position = 0; position < index.getEntryCount(); position++) {
                var entry = index.getEntry(position);
                var mayBeAbsent = entry.isSkipWorkTree() || entry.getFileMode() == FileMode.GITLINK;
                if (entry.isAssumeValid() || mayBeAbsent
                        && Files.exists(tree.resolve(entry.getPathString()), LinkOption.NOFOLLOW_LINKS)) {
                    paths.add(entry.getPathString());
                }
            }
        }
        return paths;
    }

    private static boolean isWrittenIn(Path file, List<Span> written) throws IOException {
        for (var span : written) {
            if (isChangedAfter(file, span.from()) && !isChangedAfter(file, span.until())) {
                return true;
            }
        }
        return false;
    }

    private void add(Path projectRoot, Path tree, Start start) throws IOException {
        var branch = start.branch();
        if (branch != null) {
            // nobody else adds a tree for this branch: it is the branch of the tree that is being renewed; a
            // reservation that stays makes the addition fail with its own reason
            git.releaseBranchReservation(projectRoot, branch);
        }
        require(git.worktreeAdd(WorktreeAddInput.builder().root(projectRoot).path(tree).branch(branch)
                .createBranch(false).startPoint(start.commit()).build()), "added", tree);
        try {
            Files.deleteIfExists(renewalOf(projectRoot, tree));
        } catch (IOException e) {
            // it is read only for a tree git does not list, and the next renewal writes it again
            LOGGER.debug(e, "The note of the renewal of %s stays", tree);
        }
    }

    /**
     * Where a tree is created again.
     *
     * @param branch       its branch; {@code null} for a detached one
     * @param commit       the branch as a full reference, or the commit
     * @param entry        the path of the tree as git lists it; {@code null} when git has no entry of it any more
     * @param initializing whether git has not finished adding it, so that every file in it is git's
     */
    @Builder
    private record Start(@Nullable String branch, String commit, @Nullable Path entry, boolean initializing) {
    }

    private Start start(Path projectRoot, Path tree) throws IOException {
        var listed = require(git.worktreeList(projectRoot), "listed", tree).stream()
                .filter(candidate -> !candidate.main() && samePath(candidate.path(), tree)).findFirst();
        var start = listed.isEmpty() ? read(renewalOf(projectRoot, tree), tree) : listed(listed.get());
        if (!git.log(projectRoot, start.commit(), 1).isOk()) {
            throw new IOException("The working tree %s has no commit to be created at".formatted(tree));
        }
        return start;
    }

    private static Start listed(Worktree worktree) throws IOException {
        if (worktree.locked() && !worktree.initializing()) {
            throw new IOException("The working tree %s is locked".formatted(worktree.path()));
        }
        if (worktree.indexLocked() && !worktree.initializing()) {
            throw new IOException(("git works in %s, or was stopped there and left its index.lock; when no git runs there, "
                    + "remove that file").formatted(worktree.path()));
        }
        // git lists the commit of a detached tree only; that of the others is their branch's
        var branch = worktree.branch();
        var commit = branch == null ? worktree.head() : REFS_HEADS + branch;
        if (commit == null) {
            throw new IOException("The working tree %s has no commit".formatted(worktree.path()));
        }
        return new Start(branch, commit, worktree.path(), worktree.initializing());
    }

    /** @return the file that says where a tree was that git may not know any more */
    private static Path renewalOf(Path projectRoot, Path tree) {
        return localOf(projectRoot).resolve("renewals").resolve(tree.getFileName());
    }

    private static Path localOf(Path projectRoot) {
        return projectRoot.resolve(".marshall").resolve("local");
    }

    private static void write(Path file, Start start) throws IOException {
        Files.createDirectories(file.getParent());
        var staged = file.resolveSibling(file.getFileName() + ".new");
        Files.write(staged, List.of(start.commit(), Objects.requireNonNullElse(start.branch(), "")));
        Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static Start read(Path file, Path tree) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("%s is no linked working tree".formatted(tree));
        }
        var lines = Files.readAllLines(file);
        if (lines.size() != 2) {
            throw new IOException("%s does not say where the working tree was".formatted(file));
        }
        return new Start(lines.getLast().isEmpty() ? null : lines.getLast(), lines.getFirst(), null, false);
    }

    /**
     * Refuses a tree in which somebody has begun an operation of git that is not over, and one whose entry holds the
     * repository of a submodule: git does not give up such an entry, because its commits may be nowhere else.
     */
    private static void requireNoOperation(Path tree, Start start) throws IOException {
        var administration = administrationOf(tree);
        if (start.initializing() || administration.isEmpty()) {
            return;
        }
        if (Files.exists(administration.get().resolve(MODULES), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("%s holds the repository of a submodule; save it and remove the tree with git"
                    .formatted(tree));
        }
        for (var operation : OPERATIONS) {
            if (Files.exists(administration.get().resolve(operation), LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("git is in the middle of an operation in %s (%s)".formatted(tree, operation));
            }
        }
    }

    /** @return whether there is nothing at the path, or nothing but the link file git writes first */
    private static boolean isEmpty(Path tree) throws IOException {
        if (!Files.isDirectory(tree, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try (var files = Files.list(tree)) {
            return files.allMatch(file -> file.equals(tree.resolve(LINK))
                    && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS));
        }
    }

    /** @return whether everything below a path meets the condition; what cannot be read does not */
    private static boolean holdsOnly(Path start, Condition condition) throws IOException {
        var search = new Search(condition);
        Files.walkFileTree(start, search);
        return !search.found;
    }

    /**
     * The time of the inode counts, for a directory too: it shows also what was copied or moved there with its old times.
     */
    private static boolean isChangedAfter(Path path, Instant instant) throws IOException {
        var changed = (FileTime) Files.getAttribute(path, "unix:ctime", LinkOption.NOFOLLOW_LINKS);
        return changed.toInstant().truncatedTo(ChronoUnit.MILLIS).isAfter(instant.truncatedTo(ChronoUnit.MILLIS));
    }

    /**
     * Moves a tree away from its path in one step, so that nobody finds it there any more. A tree that lies on another
     * file system than the place for it cannot go there in one step and gets a name of its own in the checkout first.
     *
     * @return where it is now: the target, or the place in the checkout
     */
    private static Path moveAway(Path projectRoot, Path tree, Path target) throws IOException {
        createPrivate(target.getParent());
        try {
            return Files.move(tree, target);
        } catch (DirectoryNotEmptyException e) {
            LOGGER.debug(e, "%s lies on another file system than %s", tree, target);
        }
        var staged = localOf(projectRoot).resolve("renewals").resolve(target.getFileName());
        Files.createDirectories(staged.getParent());
        return Files.move(tree, staged);
    }

    /**
     * Copies a tree that was moved away within the checkout to its place on another file system, and deletes it in the
     * checkout. The copy has its name only when it is whole, so after a stop it is known what is still to be done. Its
     * place is told before the deletion. A deletion that fails harms nothing, since the copy is whole: the next renewal
     * of the tree does it again. Somebody may still have saved a file in the checkout during the copy, or have worked
     * there before the next renewal, so only what the copy holds too is ever deleted.
     */
    private static void copyAway(Path projectRoot, Path staged, Path target, Aside aside) throws IOException {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            var partial = target.resolveSibling(target.getFileName() + ".new");
            deleteAll(partial);
            try {
                Files.walkFileTree(staged, new Copy(staged, partial));
                deleteLink(partial);
            } catch (IOException e) {
                deleteAll(partial);
                throw e;
            }
            Files.move(partial, target);
        }
        aside.moved().accept(target);
        if (!isDeleted(projectRoot, staged, target)) {
            // no later renewal is certain, so somebody has to know of the rest
            aside.moved().accept(staged);
        }
    }

    /** @return whether nothing of a tree that was copied is left in the checkout */
    private static boolean isDeleted(Path projectRoot, Path staged, Path target) {
        deleteLeftLink(projectRoot, staged);
        if (Files.exists(staged.resolve(LINK), LinkOption.NOFOLLOW_LINKS)) {
            // somebody made it a worktree or a repository of its own
            return false;
        }
        try {
            Files.walkFileTree(staged, new CopiedDeletion(staged, target));
            return !Files.exists(staged, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException e) {
            LOGGER.debug(e, "What was copied to %s cannot be deleted in %s", target, staged);
            return false;
        }
    }

    /**
     * Brings to its place what a stop left of this tree in the checkout on its way to another file system, and takes the
     * link from a tree that had arrived.
     */
    private static void finishMoves(Path projectRoot, Path tree, Aside aside) throws IOException {
        for (var staged : copiesOf(tree, renewalOf(projectRoot, tree).getParent())) {
            createPrivate(aside.directory());
            copyAway(projectRoot, staged, aside.directory().resolve(staged.getFileName()), aside);
        }
        for (var arrived : copiesOf(tree, aside.directory())) {
            deleteLeftLink(projectRoot, arrived);
        }
    }

    private static void deleteLeftLink(Path projectRoot, Path moved) {
        try {
            if (isLeftLink(projectRoot, moved)) {
                deleteLink(moved);
            }
        } catch (IOException | InvalidPathException e) {
            LOGGER.debug(e, "The link to git of %s is left as it is", moved);
        }
    }

    /**
     * @return whether the link of a moved tree is the one it had at its path: it names an entry of this repository that
     *         does not lead back to it. Every other link is of somebody who made the tree a worktree or a repository of
     *         its own
     * @throws IOException if the entry cannot be looked at, so that a doubt costs nobody their link
     */
    private static boolean isLeftLink(Path projectRoot, Path moved) throws IOException {
        var entry = administrationOf(moved).map(Path::normalize)
                .filter(named -> named.getParent() != null && samePath(named.getParent(), projectRoot.resolve(ENTRIES)));
        if (entry.isEmpty()) {
            return false;
        }
        var pointer = entry.get().resolve(POINTER);
        try {
            return Files.readAttributes(pointer, BasicFileAttributes.class).isRegularFile()
                    && !samePath(entry.get().resolve(Files.readString(pointer).strip()), moved.resolve(LINK));
        } catch (NoSuchFileException _) {
            return true;
        }
    }

    /** @return the trees in a directory that were moved there from the path of this one */
    private static List<Path> copiesOf(Path tree, Path directory) throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try (var found = Files.list(directory)) {
            return found.filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)
                    && isCopyOf(entry.getFileName().toString(), tree.getFileName().toString())).toList();
        }
    }

    /** @return whether a name is that of a tree with a time behind it */
    private static boolean isCopyOf(String name, String tree) {
        return name.startsWith(tree + "-") && name.length() > tree.length() + 1
                && name.substring(tree.length() + 1).chars().allMatch(Character::isDigit);
    }

    private static void deleteAll(Path directory) throws IOException {
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            Files.walkFileTree(directory, new Deletion(directory));
        }
    }

    /** The files of somebody are for nobody else, whatever rights they had in the checkout. */
    private static void createPrivate(Path directory) throws IOException {
        Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(Deletion.OWNER));
    }

    /**
     * Deletes the entry of the tree that a stopped addition or removal left and that git does not list: the one of its
     * name when it is not complete, and every one that names the tree. Git would otherwise take a numbered name.
     */
    private static void deleteLeftEntries(Path projectRoot, Path tree) throws IOException {
        var entries = projectRoot.resolve(ENTRIES);
        if (!Files.isDirectory(entries, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        List<Path> left;
        try (var found = Files.list(entries)) {
            left = found.filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)).toList();
        }
        for (var entry : left) {
            var names = Files.exists(entry.resolve(POINTER))
                    ? Optional.of(entry.resolve(Files.readString(entry.resolve(POINTER)).strip())) : Optional.<Path>empty();
            if (names.isPresent() ? samePath(names.get().getParent(), tree)
                    : entry.getFileName().equals(tree.getFileName())) {
                Files.walkFileTree(entry, new Deletion(entry));
            }
        }
    }

    /** @return the directory the link file of the tree names; empty when there is no complete link file */
    private static Optional<Path> administrationOf(Path tree) throws IOException {
        var link = tree.resolve(LINK);
        if (!Files.isRegularFile(link, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        var content = Files.readString(link).strip();
        return content.startsWith(GITDIR) ? Optional.of(tree.resolve(content.substring(GITDIR.length()).strip()))
                : Optional.empty();
    }

    private static void requireOurs(Path projectRoot, Path tree) throws IOException {
        var home = localOf(projectRoot).resolve("worktrees");
        if (!samePath(home.resolve(tree.getFileName()), tree) || tree.getFileName().toString().startsWith("_")
                || Files.isSymbolicLink(tree)) {
            throw new IOException("%s is no working tree the product created in %s".formatted(tree, projectRoot));
        }
    }

    private static boolean samePath(Path left, Path right) {
        return resolved(left).equals(resolved(right));
    }

    /** @return the path with the links of its parent resolved: the tree itself may be gone */
    private static Path resolved(Path path) {
        var normalized = path.toAbsolutePath().normalize();
        var parent = normalized.getParent();
        try {
            return parent == null ? normalized : parent.toRealPath().resolve(normalized.getFileName());
        } catch (IOException _) {
            return normalized;
        }
    }

    private static <T> T require(GitResult<T> result, String step, Path tree) throws IOException {
        if (!result.isOk()) {
            throw new IOException("The working tree %s cannot be %s: %s (%s)".formatted(tree, step, result.outcome(),
                    result.detail()));
        }
        return Objects.requireNonNull(result.value());
    }

    /**
     * Where a tree goes that may hold somebody's files.
     *
     * @param directory the directory it is moved into
     * @param moved     learns its place
     */
    private record Aside(Path directory, Consumer<Path> moved) {
    }

    /** What is asked of a file or a directory. */
    @FunctionalInterface
    private interface Condition {

        boolean isMetBy(Path path) throws IOException;
    }

    /** Looks for anything that does not meet a condition, or that cannot be read. */
    private static final class Search extends SimpleFileVisitor<Path> {

        private final Condition condition;
        private boolean found;

        private Search(Condition condition) {
            this.condition = condition;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
            return look(directory);
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            return look(file);
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException failure) {
            found = true;
            return FileVisitResult.TERMINATE;
        }

        private FileVisitResult look(Path path) throws IOException {
            found = !condition.isMetBy(path);
            return found ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
        }
    }

    /**
     * Copies a directory with everything in it, a link as a link, with the rights and the times of each file. A pipe, a
     * socket or a device holds no data and is left out: opening a pipe would wait for somebody who writes into it.
     */
    private static final class Copy extends SimpleFileVisitor<Path> {

        private final Path source;
        private final Path target;

        private Copy(Path source, Path target) {
            this.source = source;
            this.target = target;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
            Files.createDirectory(copyOf(directory), PosixFilePermissions.asFileAttribute(Deletion.OWNER));
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            if (!attributes.isOther()) {
                Files.copy(file, copyOf(file), StandardCopyOption.COPY_ATTRIBUTES, LinkOption.NOFOLLOW_LINKS);
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException failure) throws IOException {
            if (failure != null) {
                throw failure;
            }
            // only now: what is write-protected takes no more files
            Files.setPosixFilePermissions(copyOf(directory), Files.getPosixFilePermissions(directory));
            Files.setLastModifiedTime(copyOf(directory), Files.getLastModifiedTime(directory));
            return FileVisitResult.CONTINUE;
        }

        private Path copyOf(Path path) {
            return target.resolve(source.relativize(path));
        }
    }

    /** Deletes of a directory what its copy holds as well. What somebody changed or added there since stays. */
    private static final class CopiedDeletion extends SimpleFileVisitor<Path> {

        private final Path source;
        private final Path copy;
        /** The rights of the directories that were opened for the deletion. */
        private final Map<Path, Set<PosixFilePermission>> opened = new HashMap<>();

        private CopiedDeletion(Path source, Path copy) {
            this.source = source;
            this.copy = copy;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
            if (!Files.isDirectory(copyOf(directory), LinkOption.NOFOLLOW_LINKS)) {
                return FileVisitResult.SKIP_SUBTREE;
            }
            if (!Files.isWritable(directory)) {
                opened.put(directory, Files.getPosixFilePermissions(directory));
                Files.setPosixFilePermissions(directory, Deletion.OWNER);
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            if (attributes.isOther() || isCopied(file, attributes)) {
                Files.delete(file);
            }
            return FileVisitResult.CONTINUE;
        }

        private boolean isCopied(Path file, BasicFileAttributes attributes) throws IOException {
            var copied = copyOf(file);
            if (attributes.isSymbolicLink()) {
                return Files.isSymbolicLink(copied)
                        && Files.readSymbolicLink(copied).equals(Files.readSymbolicLink(file));
            }
            return Files.isRegularFile(copied, LinkOption.NOFOLLOW_LINKS) && Files.mismatch(file, copied) == -1;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException failure) throws IOException {
            if (failure != null) {
                throw failure;
            }
            if (isVoid(directory)) {
                Files.delete(directory);
            } else if (opened.containsKey(directory)) {
                Files.setPosixFilePermissions(directory, opened.get(directory));
            }
            return FileVisitResult.CONTINUE;
        }

        private static boolean isVoid(Path directory) throws IOException {
            try (var files = Files.list(directory)) {
                return files.findAny().isEmpty();
            }
        }

        private Path copyOf(Path path) {
            return copy.resolve(source.relativize(path));
        }
    }

    /** Deletes a directory with everything in it, the link file of a working tree last. */
    private static final class Deletion extends SimpleFileVisitor<Path> {

        private static final Set<PosixFilePermission> OWNER = PosixFilePermissions.fromString("rwx------");

        private final Path tree;

        private Deletion(Path tree) {
            this.tree = tree;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
            // a tool may write-protect what it downloads; an entry of such a directory cannot be deleted
            if (!Files.isWritable(directory)) {
                Files.setPosixFilePermissions(directory, OWNER);
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            if (!file.equals(tree.resolve(LINK))) {
                Files.delete(file);
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException failure) throws IOException {
            if (failure != null) {
                throw failure;
            }
            if (directory.equals(tree)) {
                Files.deleteIfExists(tree.resolve(LINK));
            }
            Files.delete(directory);
            return FileVisitResult.CONTINUE;
        }
    }
}
