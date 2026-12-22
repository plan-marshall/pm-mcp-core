/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ConfinementOutcome.Confined;
import de.planmarshall.core.store.ConfinementOutcome.Reason;
import de.planmarshall.core.store.ConfinementOutcome.Rejected;

/**
 * Confines a project path to the workspace (PM-SEC-2): a path is accepted only when its canonical form, with
 * all symbolic links resolved, lies inside the enrolled repository root or inside a live linked git worktree
 * of that root. A linked worktree counts as one of the root only when its git directory is registered directly
 * below the {@code .git/worktrees} directory of the root, names the {@code .git} directory of the root as its
 * common directory and names the worktree back in its {@code gitdir} record. Everything else is refused with
 * the outcome code {@link ConfinementOutcome#PATH_TRAVERSAL_REJECTED}.
 * <p>
 * The record that names the worktree back makes the rule stricter than the common directory alone: a worktree
 * directory moved by hand, with {@code mv} instead of {@code git worktree move}, leaves a stale {@code gitdir}
 * record and is refused until {@code git worktree repair} has rewritten it.
 * <p>
 * The recognition is one operation used in both directions: the confinement asks whether a live worktree belongs to
 * the enrolled root, and the project resolution ({@link ProjectResolver}) asks which main checkout a worktree belongs
 * to ({@link #linkedMainCheckout(Path)}); both read the same pointer files under the same checks.
 * <p>
 * The check takes the path as text, so that a text that is no path is a refusal like any other, and it never
 * throws for a path it refuses: an I/O failure during canonicalization is a refusal too. A denied filesystem probe is
 * refused with {@link Reason#PROBE_DENIED}; any other I/O failure during canonicalization with
 * {@link Reason#CANONICALIZATION_FAILED}.
 * <p>
 * The result holds for the moment of the check. A caller works on the canonical path of the outcome, never
 * on the text it passed in; a link that is replaced between the check and the file operation is not seen
 * here.
 *
 * @since 0.1
 */
@UtilityClass
public final class PathConfinement {

    private static final String GIT = ".git";

    private static final String GITDIR_PREFIX = "gitdir:";

    private static final String COMMONDIR = "commondir";

    private static final String GITDIR = "gitdir";

    private static final String WORKTREES = "worktrees";

    private static final String PARENT = "..";

    private static final String SELF = ".";

    /** A pointer file holds one path; a larger file is none. */
    private static final long POINTER_FILE_LIMIT = 8192;
    /** The longest name of a file on any supported file system: 255 bytes or 255 characters, so never more characters. */
    private static final int MAX_NAME_LENGTH = 255;
    /** The longest path the supported operating systems resolve, in bytes ({@code PATH_MAX} without its end). */
    private static final int MAX_PATH_BYTES = 4095;

    /**
     * How a canonicalization failure is classified for a diagnostic. The classification derived from the JDK or
     * operating-system message is best effort; a message that matches no known class falls back to
     * {@link #OTHER}, whose checker phrase is the neutral "the path cannot be resolved".
     */
    public enum CanonicalizationFailure {

        /** A path component exceeds the platform's name limit. */
        NAME_TOO_LONG,

        /** A symbolic link loop prevents resolution. */
        SYMLINK_LOOP,

        /** Any other I/O failure during canonicalization. */
        OTHER
    }

    /**
     * Where a refused path lies: the canonical path of its deepest resolvable prefix and whether that path lies
     * under the enrolled root or a live linked worktree.
     *
     * @param canonicalAncestor the canonical path of the deepest resolvable ancestor, never {@code null}
     * @param insideRoots       whether that canonical path lies under the workspace roots
     * @since 0.1
     */
    public record Classification(Path canonicalAncestor, boolean insideRoots) {

        /** @param canonicalAncestor the canonical ancestor */
        public Classification {
            Objects.requireNonNull(canonicalAncestor, "canonicalAncestor");
        }
    }

    /**
     * The detailed outcome of one confinement: the outcome, the path at which a probe was refused when known,
     * the canonicalization failure class when canonicalization failed and the roots classification of a refused
     * path when it could be located.
     *
     * @param outcome        the confinement outcome, never {@code null}
     * @param refusedAt      the path where a denied probe or canonicalization failure occurred, or {@code null}
     * @param failure        the canonicalization failure class, or {@code null}
     * @param classification the canonical ancestor and roots classification, or {@code null} when unlocated
     * @since 0.1
     */
    @Builder
    public record Detailed(ConfinementOutcome outcome, @Nullable Path refusedAt,
    @Nullable CanonicalizationFailure failure, @Nullable Classification classification) {

        /** @param outcome the confinement outcome */
        public Detailed {
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /** The filesystem probe seam of the confinement; the default reads the platform filesystem. */
    interface ProbeAccess {

        /** @return the attributes of {@code path} without following a final symbolic link */
        BasicFileAttributes readAttributes(Path path) throws IOException;

        /** The platform probe used by the public confinement. */
        ProbeAccess SYSTEM = path -> Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Decides whether a path lies inside the workspace.
     * <p>
     * A relative path is resolved against the enrolled root. A target that does not exist yet is judged by
     * its deepest existing ancestor, which is canonicalized; the names below it are appended as they are and
     * must not contain {@code ..}.
     *
     * @param roots   the enrolled root and the live linked worktrees, must not be {@code null}
     * @param rawPath the path as text, absolute or relative to the enrolled root, must not be {@code null}
     * @return {@link Confined} with the canonical path, or {@link Rejected} with the reason
     */
    public static ConfinementOutcome confine(WorkspaceRoots roots, String rawPath) {
        return confineDetailed(roots, rawPath).outcome();
    }

    /**
     * Decides whether a path lies inside the workspace and reports where a denied probe or canonicalization
     * failure occurred.
     *
     * @param roots   the enrolled root and the live linked worktrees, must not be {@code null}
     * @param rawPath the path as text, absolute or relative to the enrolled root, must not be {@code null}
     * @return the detailed outcome
     */
    public static Detailed confineDetailed(WorkspaceRoots roots, String rawPath) {
        return confineDetailed(roots, rawPath, ProbeAccess.SYSTEM);
    }

    static Detailed confineDetailed(WorkspaceRoots roots, String rawPath, ProbeAccess probe) {
        Objects.requireNonNull(roots, "roots");
        Objects.requireNonNull(rawPath, "rawPath");
        Objects.requireNonNull(probe, "probe");
        if (rawPath.indexOf('\0') >= 0) {
            return rejected(Reason.UNPARSEABLE_PATH);
        }
        Path root = null;
        try {
            root = roots.enrolledRoot().toRealPath();
            var canonical = canonicalize(root.resolve(rawPath), probe);
            if (canonical.isEmpty()) {
                return rejected(Reason.PARENT_NAME_AFTER_MISSING_PART);
            }
            if (canonical.get().startsWith(root) || insideLinkedWorktree(canonical.get(), roots, root)) {
                return new Detailed(new Confined(canonical.get()), null, null, null);
            }
            return rejected(Reason.OUTSIDE_WORKSPACE);
        } catch (InvalidPathException _) {
            return rejected(Reason.UNPARSEABLE_PATH);
        } catch (AccessDeniedException denied) {
            var refused = refusedPath(denied, root);
            return new Detailed(new Rejected(Reason.PROBE_DENIED), refused.orElse(null), null,
                    classify(refused.orElse(null), roots, root, probe).orElse(null));
        } catch (IOException failure) {
            var refused = refusedPath(failure, root);
            return new Detailed(new Rejected(Reason.CANONICALIZATION_FAILED), refused.orElse(null),
                    canonicalizationFailure(failure, rawPath), classify(refused.orElse(null), roots, root, probe).orElse(null));
        }
    }

    private static Detailed rejected(Reason reason) {
        return new Detailed(new Rejected(reason), null, null, null);
    }

    /**
     * Locates a refused path with the confinement's own probes: the canonical path of the deepest prefix whose
     * attribute read succeeds through {@code ProbeAccess} and which the platform resolves with
     * {@link Path#toRealPath()}, found by binary search over the path's components, and whether that canonical path
     * lies under the workspace roots. The search assumes prefix resolvability is monotonic (a prefix that cannot be
     * read or canonicalized makes every longer prefix unresolvable), which holds for the platform filesystem and for
     * a seam that refuses a path and everything below it; it makes O(log N) probes rather than one per ancestor.
     *
     * @return the classification, or empty when no location can be established
     */
    private static Optional<Classification> classify(@Nullable Path refused, WorkspaceRoots roots,
            @Nullable Path root, ProbeAccess probe) {
        if (refused == null || root == null) {
            return Optional.empty();
        }
        try {
            var absolute = refused.isAbsolute() ? refused : root.resolve(refused);
            var filesystemRoot = absolute.getRoot();
            if (filesystemRoot == null) {
                return Optional.empty();
            }
            var low = 0;
            var high = absolute.getNameCount();
            Path deepest = null;
            while (low <= high) {
                var middle = (low + high) >>> 1;
                var prefix = middle == 0 ? filesystemRoot : filesystemRoot.resolve(absolute.subpath(0, middle));
                var canonical = resolvePrefix(prefix, probe);
                if (canonical.isPresent()) {
                    deepest = canonical.get();
                    low = middle + 1;
                } else {
                    high = middle - 1;
                }
            }
            if (deepest == null) {
                return Optional.empty();
            }
            return Optional.of(new Classification(deepest,
                    deepest.startsWith(root) || insideLinkedWorktree(deepest, roots, root)));
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    private static Optional<Path> resolvePrefix(Path prefix, ProbeAccess probe) {
        try {
            probe.readAttributes(prefix);
            return Optional.of(prefix.toRealPath());
        } catch (IOException | InvalidPathException _) {
            return Optional.empty();
        }
    }

    private static Optional<Path> refusedPath(IOException exception, @Nullable Path root) {
        if (exception instanceof FileSystemException fileException && fileException.getFile() != null) {
            try {
                var path = Path.of(fileException.getFile());
                return Optional.of(path.isAbsolute() || root == null ? path : root.resolve(path));
            } catch (InvalidPathException _) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Classifies an I/O failure best effort; unknown falls to OTHER. A link loop the JDK or the operating system
     * names comes first. A name too long is read from the path itself, because the operating system words its message
     * in the language of the host, and from the message only where the path does not decide: a name of more characters
     * than any supported file system admits, or a path of more bytes than the operating system resolves.
     */
    private static CanonicalizationFailure canonicalizationFailure(IOException exception, String rawPath) {
        if (exception instanceof FileSystemLoopException) {
            return CanonicalizationFailure.SYMLINK_LOOP;
        }
        var text = exception instanceof FileSystemException fileException && fileException.getReason() != null
                ? fileException.getReason() : exception.getClass().getSimpleName();
        var lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("too many levels") || lower.contains("symbolic link")) {
            return CanonicalizationFailure.SYMLINK_LOOP;
        }
        if (hasOverLongName(rawPath) || lower.contains("too long") || lower.contains("name too long")) {
            return CanonicalizationFailure.NAME_TOO_LONG;
        }
        return CanonicalizationFailure.OTHER;
    }

    /**
     * Whether the path, or one name of it, is longer than every supported file system admits. The path is measured
     * as it is parsed: repeated separators name nothing and are not counted.
     */
    private static boolean hasOverLongName(String rawPath) {
        var pathBytes = 0;
        for (var name : rawPath.split("[/\\\\]")) {
            if (name.isEmpty()) {
                continue;
            }
            if (name.length() > MAX_NAME_LENGTH) {
                return true;
            }
            pathBytes += name.getBytes(StandardCharsets.UTF_8).length + 1;
        }
        return pathBytes > MAX_PATH_BYTES;
    }

    /**
     * Canonicalizes the deepest existing part of the path and appends the names that do not exist yet.
     * The last name of each candidate is not followed when its existence is tested: a symbolic link without
     * a target exists, and its canonicalization fails instead of the link being taken for a new name.
     *
     * @return the canonical path, or empty when a {@code ..} name follows the part that does not exist
     */
    private static Optional<Path> canonicalize(Path path, ProbeAccess probe) throws IOException {
        var missing = new ArrayDeque<String>();
        var existing = path;
        while (!exists(existing, probe)) {
            var parent = existing.getParent();
            if (parent == null) {
                throw new NoSuchFileException(existing.toString());
            }
            missing.push(existing.getFileName().toString());
            existing = parent;
        }
        var canonical = existing.toRealPath();
        for (String name : missing) {
            if (PARENT.equals(name)) {
                return Optional.empty();
            }
            if (!SELF.equals(name)) {
                canonical = canonical.resolve(name);
            }
        }
        return Optional.of(canonical);
    }

    /**
     * @return {@code false} only when nothing has this name; any other failure to look is passed on
     */
    private static boolean exists(Path path, ProbeAccess probe) throws IOException {
        try {
            probe.readAttributes(path);
            return true;
        } catch (NoSuchFileException _) {
            return false;
        }
    }

    private static boolean insideLinkedWorktree(Path canonical, WorkspaceRoots roots, Path root) {
        for (Path worktree : roots.liveWorktrees()) {
            try {
                var worktreeRoot = worktree.toRealPath();
                if (canonical.startsWith(worktreeRoot) && isLinkedTo(worktreeRoot, root)) {
                    return true;
                }
            } catch (IOException | InvalidPathException _) {
                // A worktree that cannot be read or whose pointers name no path is not a worktree of the root.
            }
        }
        return false;
    }

    /**
     * Follows the three pointer files of a linked worktree and accepts it only when all of them agree. Its
     * {@code .git} file names the worktree's git directory, whose {@code commondir} file names the common git
     * directory and whose {@code gitdir} file names the {@code .git} file of the worktree. The worktree
     * belongs to the root when
     * <ul>
     * <li>the common directory is the {@code .git} directory of the root,</li>
     * <li>the git directory is registered with the root, that is, it lies directly below the
     * {@code .git/worktrees} directory of the root, and</li>
     * <li>the {@code gitdir} record of the git directory names this worktree back.</li>
     * </ul>
     * A directory that merely carries a git directory with a fitting {@code commondir} file is therefore no
     * worktree of the root. This is stricter than the common directory alone: a worktree moved by hand, with
     * {@code mv} instead of {@code git worktree move}, keeps a stale {@code gitdir} record and is refused
     * until {@code git worktree repair} has rewritten it.
     *
     * @param worktreeRoot the canonical root of the candidate worktree
     * @param root         the canonical enrolled root
     * @return {@code true} when the candidate is a linked worktree registered with the root
     * @throws IOException when a pointer file or the path it names cannot be read; the caller treats it as
     *                     a refusal
     */
    private static boolean isLinkedTo(Path worktreeRoot, Path root) throws IOException {
        return linkedMainCheckout(worktreeRoot).filter(root::equals).isPresent();
    }

    /**
     * The recognition of a linked worktree read the other way round: from a candidate worktree to the main checkout
     * it belongs to, with the same three pointer files and the same checks as {@link #isLinkedTo(Path, Path)}. The
     * {@code .git} file of the candidate names its git directory, whose {@code commondir} file names the common git
     * directory and whose {@code gitdir} file names the {@code .git} file back. The candidate is a linked worktree of
     * a main checkout when
     * <ul>
     * <li>the common directory is a directory named {@code .git},</li>
     * <li>the git directory is registered with it, that is, it lies directly below its {@code worktrees} directory,
     * and</li>
     * <li>the {@code gitdir} record of the git directory names the candidate back.</li>
     * </ul>
     * The main checkout is then the parent of the common directory. Every pointer file is a regular file, never a
     * symbolic link, not empty and at most {@value #POINTER_FILE_LIMIT} bytes. The project resolution
     * ({@link ProjectResolver}) follows a {@code .git} file with this operation, so a worktree is recognised the same
     * way wherever it is.
     *
     * @param worktreeRoot the canonical root of the candidate worktree, which holds a {@code .git} file
     * @return the canonical main checkout of the candidate; empty when a pointer file fails a check
     * @throws IOException when a pointer file or the path it names cannot be read; a caller treats it as a refusal
     */
    static Optional<Path> linkedMainCheckout(Path worktreeRoot) throws IOException {
        var pointerFile = worktreeRoot.resolve(GIT);
        var gitDirectoryTarget = pointer(pointerFile, GITDIR_PREFIX);
        if (gitDirectoryTarget.isEmpty()) {
            return Optional.empty();
        }
        var gitDirectory = worktreeRoot.resolve(gitDirectoryTarget.get()).toRealPath();
        var commonDirectoryTarget = pointer(gitDirectory.resolve(COMMONDIR), "");
        if (commonDirectoryTarget.isEmpty()) {
            return Optional.empty();
        }
        var commonDirectory = gitDirectory.resolve(commonDirectoryTarget.get()).toRealPath();
        var mainCheckout = commonDirectory.getParent();
        if (mainCheckout == null || !GIT.equals(String.valueOf(commonDirectory.getFileName()))
                || !Files.isDirectory(commonDirectory, LinkOption.NOFOLLOW_LINKS)
                || !isRegistered(gitDirectory, commonDirectory) || !namesBack(gitDirectory, pointerFile)) {
            return Optional.empty();
        }
        return Optional.of(mainCheckout);
    }

    /**
     * The common directory is canonical and a directory that is no link, so the {@code worktrees} directory below it
     * is canonical as soon as it is no link either.
     *
     * @param gitDirectory    the canonical git directory of the candidate worktree
     * @param commonDirectory the canonical common git directory, the {@code .git} directory of a main checkout
     * @return {@code true} when the git directory is a direct child of the {@code worktrees} directory of the common
     *         directory, and that directory is not reached through a symbolic link
     */
    private static boolean isRegistered(Path gitDirectory, Path commonDirectory) {
        var registry = commonDirectory.resolve(WORKTREES);
        return Files.isDirectory(registry, LinkOption.NOFOLLOW_LINKS) && registry.equals(gitDirectory.getParent());
    }

    /**
     * @param gitDirectory the canonical git directory of the candidate worktree
     * @param pointerFile  the {@code .git} file of the candidate worktree
     * @return {@code true} when the {@code gitdir} record of the git directory, resolved against that
     *         directory when it is relative, names the {@code .git} file of the candidate
     * @throws IOException when the record cannot be read or names a path that does not exist
     */
    private static boolean namesBack(Path gitDirectory, Path pointerFile) throws IOException {
        var backPointer = pointer(gitDirectory.resolve(GITDIR), "");
        return backPointer.isPresent()
                && gitDirectory.resolve(backPointer.get()).toRealPath().equals(pointerFile.toRealPath());
    }

    /**
     * @return the path a pointer file names after its prefix, or empty when the file is no regular file, is
     *         too large for a pointer, lacks the prefix or names nothing
     */
    private static Optional<String> pointer(Path file, String prefix) throws IOException {
        var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.size() > POINTER_FILE_LIMIT) {
            return Optional.empty();
        }
        var content = Files.readString(file).strip();
        if (!content.startsWith(prefix)) {
            return Optional.empty();
        }
        var target = content.substring(prefix.length()).strip();
        return target.isEmpty() ? Optional.empty() : Optional.of(target);
    }
}
