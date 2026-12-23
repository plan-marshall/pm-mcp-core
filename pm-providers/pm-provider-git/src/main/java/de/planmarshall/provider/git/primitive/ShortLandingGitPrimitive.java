/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import de.cuioss.git.document.core.GitOutcome;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.provider.git.GitOperations;
import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.DiffInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.GitOperations.PushInput;
import de.planmarshall.provider.git.GitOperations.ReadFileInput;
import de.planmarshall.provider.git.GitOperations.RemoteInput;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * The git half of a short landing ({@code git.land-short}, PM-WF-16; State Catalogue § Short Landings): for
 * {@code landing.pull-request} and {@code landing.main} it fetches the base branch, prepares the kind's change set in a
 * short-lived, detached worktree of the fetched base, stages exactly the set's paths, commits with the message the
 * call site resolved, pushes the commit (to the pull request's branch, or onto the base branch) and removes the
 * worktree on every exit. For {@code landing.files} it prepares in the primary checkout and commits nothing. The
 * prepare is the one writer of the change under every landing in force: the caller writes no file itself.
 * <p>
 * The change set is handed in as paths, never read from git status: {@code setup} copies the {@code WORKSPACE} scope
 * paths from the primary checkout, {@code unit} writes the text or removes the file its {@link UnitChange} names at the
 * confined path below {@code .marshall/config/} or {@code .marshall/recipes/}, and {@code removal} deletes the
 * removal request's documents that still hold the stored content and keeps the others, naming them in its result. A
 * path outside the kind's set is refused as {@code path_outside_set} before any git call and before any deletion; an
 * empty set is {@code nothing_to_land}.
 * <p>
 * Nothing is lost, repeated or stranded:
 * <ul>
 * <li>The start point is always the fetched {@code origin/<base>}: a failed fetch is {@code base_unreachable}, and a
 * local base branch, whose unpushed commits a push would publish, is never a start point.</li>
 * <li>The landing creates no local branch. A pull request's branch exists on the remote alone, and the one already
 * there counts as carrying the change only when its content at the set's paths is the requested change and differs
 * from the fetched base there; its head is then reported again instead of a second commit. Any other branch of that
 * name is never built on: the change is committed on the base and its push is the remote's to refuse.</li>
 * <li>The worktree of a landing has one path, derived from the kind, the landing variant, the base branch, the branch,
 * the paths and the change itself, so the next prepare of the same landing finds a worktree a crash left and clears
 * it; a landing that differs in one of them has another path, and its worktree is never touched. Two requests equal
 * in all of them are one landing; running them at the same time is the caller's to prevent.</li>
 * <li>A worktree that cannot be removed never hides the result: a pushed landing stays {@code landed} or
 * {@code branch_pushed} and names the leftover in its detail.</li>
 * </ul>
 *
 * @since 0.1
 */
public final class ShortLandingGitPrimitive
        implements Primitive<ShortLandingGitPrimitive.Params, ShortLandingGitPrimitive.PrimitiveResultOutcome>,
        ShortLandingGitPort {

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "git.land-short";

    /** The fact of a refused result: the refusal cause. */
    public static final String REFUSAL_FACT = "refusal";

    /** The fact of a refused result: the detail. */
    public static final String DETAIL_FACT = "detail";

    /** The fact of {@code landed} or {@code branch_pushed}: the pushed head. */
    public static final String HEAD_FACT = "head";

    /** The fact of {@code branch_pushed}: the pushed branch. */
    public static final String BRANCH_FACT = "branch";

    /** The fact of a removal: the paths kept because their file no longer holds the stored content. */
    public static final String KEPT_FACT = "kept";

    /** The landing variant that opens one pull request. */
    public static final String LANDING_PULL_REQUEST = "landing.pull-request";

    /** The landing variant that pushes onto the base branch. */
    public static final String LANDING_MAIN = "landing.main";

    /** The landing variant that leaves the change uncommitted in the primary checkout. */
    public static final String LANDING_FILES = "landing.files";

    /** The detail prefix of a result whose worktree could not be removed. */
    public static final String WORKTREE_NOT_REMOVED = "worktree_not_removed";

    private static final String REMOTE = "origin";

    private static final String HEADS = "refs/heads/";

    private static final String REMOTES = "refs/remotes/origin/";

    private static final String WORKTREE_PREFIX = "_short-landing-";

    private static final int IDENTITY_LENGTH = 16;

    private final GitOperations git;
    private final Identity author;
    private final Identity committer;

    /**
     * @param git       the git contract
     * @param author    the operator's commit identity
     * @param committer the agent's commit identity
     */
    public ShortLandingGitPrimitive(GitOperations git, Identity author, Identity committer) {
        this.git = Objects.requireNonNull(git, "git");
        this.author = Objects.requireNonNull(author, "author");
        this.committer = Objects.requireNonNull(committer, "committer");
    }

    @Override
    public String id() {
        return PRIMITIVE_ID;
    }

    @Override
    public Class<Params> parameterType() {
        return Params.class;
    }

    @Override
    public Class<PrimitiveResultOutcome> outcomeType() {
        return PrimitiveResultOutcome.class;
    }

    @Override
    public AwaitedEvent awaitedEvent() {
        return AwaitedEvent.NONE;
    }

    @Override
    public PrimitiveResult<PrimitiveResultOutcome> execute(WorkflowExecutionContext context, Params parameters) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(parameters, "parameters");
        var result = prepare(parameters.request());
        var facts = new LinkedHashMap<String, Object>();
        if (result.refusal() != null) {
            facts.put(REFUSAL_FACT, result.refusal());
        }
        if (result.detail() != null) {
            facts.put(DETAIL_FACT, result.detail());
        }
        if (result.head() != null) {
            facts.put(HEAD_FACT, result.head());
        }
        if (result.branch() != null) {
            facts.put(BRANCH_FACT, result.branch());
        }
        if (!result.kept().isEmpty()) {
            facts.put(KEPT_FACT, result.kept());
        }
        return new PrimitiveResult<>(PrimitiveResultOutcome.valueOf(result.outcome().name()), facts, null);
    }

    @Override
    public Result prepare(PrepareRequest request) {
        Objects.requireNonNull(request, "request");
        if (request.paths().isEmpty()) {
            return refused(NOTHING_TO_LAND, null);
        }
        if (request.kind() == ShortLandingKind.UNIT && request.paths().size() != 1) {
            return refused(PATH_OUTSIDE_SET, request.paths().getLast());
        }
        for (var path : request.paths()) {
            if (!admitted(request.kind(), path)) {
                return refused(PATH_OUTSIDE_SET, path);
            }
        }
        var landing = request.landing();
        if (LANDING_FILES.equals(landing)) {
            return prepareFiles(request);
        }
        if (LANDING_MAIN.equals(landing) || LANDING_PULL_REQUEST.equals(landing)) {
            return prepareWorktree(request);
        }
        throw new IllegalArgumentException("Unknown landing variant: " + landing);
    }

    private static Result prepareFiles(PrepareRequest request) {
        var primary = request.primaryCheckout();
        var kept = List.<String>of();
        if (request.kind() == ShortLandingKind.REMOVAL) {
            kept = changedDocuments(request, List.of(primary));
            var removable = without(request.paths(), kept);
            if (removable.isEmpty() && !kept.isEmpty()) {
                return Result.builder().outcome(Outcome.REFUSED).refusal(NOTHING_TO_LAND).kept(kept).build();
            }
            applyRemoval(primary, removable);
        } else if (request.kind() == ShortLandingKind.UNIT) {
            applyUnit(primary, request);
        }
        return Result.builder().outcome(Outcome.LEFT).kept(kept).build();
    }

    private Result prepareWorktree(PrepareRequest request) {
        var primary = request.primaryCheckout();
        var pullRequest = LANDING_PULL_REQUEST.equals(request.landing());
        if (pullRequest && (request.branch() == null || request.branch().isBlank())) {
            throw new IllegalArgumentException("A pull-request short landing names the branch to push");
        }
        var fetched = git.fetch(RemoteInput.builder().root(primary).remote(REMOTE).refSpecs(List.of()).build());
        if (!fetched.isOk()) {
            return refused(BASE_UNREACHABLE, fetched.outcome().name());
        }
        var baseHead = logHead(primary, REMOTES + request.baseBranch());
        if (baseHead.isEmpty()) {
            return refused(BASE_UNREACHABLE, request.baseBranch());
        }
        var worktree = worktreePath(request);
        var leftover = clearLeftover(primary, worktree, request.paths());
        if (leftover.isPresent()) {
            return refused(WORKTREE_FAILED, leftover.get());
        }
        try {
            Files.createDirectories(worktree.getParent());
        } catch (IOException e) {
            return refused(WORKTREE_FAILED, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        var added = git.worktreeAdd(WorktreeAddInput.builder()
                .root(primary)
                .path(worktree)
                .createBranch(false)
                .startPoint(baseHead.get())
                .build());
        if (!added.isOk()) {
            return refused(WORKTREE_FAILED, added.outcome().name());
        }
        Result result;
        Optional<String> stranded;
        try {
            result = land(worktree, request, pullRequest, baseHead.get());
        } finally {
            stranded = discard(primary, worktree, request.paths());
        }
        return stranded.isEmpty() ? result : withLeftover(result, stranded.get());
    }

    /**
     * The one worktree of a landing, below {@code .marshall/local/worktrees/}: its name is derived from the kind, the
     * landing variant, the base branch, the branch of a pull-request landing, the paths and the change (a unit's text or removal, a removal's
     * digests), so a retry of the same landing meets the worktree a crash left, and a landing that differs in one of
     * them, as the removal of a unit differs from its placing, never does.
     *
     * @param request the request
     * @return the absolute path of the landing's short-lived worktree
     * @throws IllegalStateException if a symbolic link stands at {@code .marshall/local} or below
     */
    static Path worktreePath(PrepareRequest request) {
        var identity = String.join("\n", request.landing(), request.baseBranch(),
                LANDING_PULL_REQUEST.equals(request.landing()) && request.branch() != null ? request.branch() : "",
                String.join("\n", request.paths()),
                changeIdentity(request));
        var digest = StoreDigest.of(identity.getBytes(StandardCharsets.UTF_8)).sha256();
        return WorktreeRoots.below(request.primaryCheckout(), WORKTREE_PREFIX
                + request.kind().name().toLowerCase(Locale.ROOT) + "-" + digest.substring(0, IDENTITY_LENGTH));
    }

    /** What the request changes, as far as the paths do not say it: a unit's change and a removal's digests. */
    private static String changeIdentity(PrepareRequest request) {
        return switch (request.kind()) {
            case SETUP -> "";
            case REMOVAL -> request.paths().stream().map(request.removalDigests()::get)
                    .collect(Collectors.joining("\n"));
            case UNIT -> switch (Objects.requireNonNull(request.unitChange(), "unitChange")) {
                case UnitChange.Remove _ -> "remove";
                case UnitChange.Write(var text) -> "write:"
                        + StoreDigest.of(text.getBytes(StandardCharsets.UTF_8)).sha256();
            };
        };
    }

    /**
     * Clears the worktree an earlier prepare of the same landing left behind.
     *
     * @return the reason the leftover could not be cleared, or empty when the path is free
     */
    private Optional<String> clearLeftover(Path primary, Path worktree, List<String> paths) {
        var listed = git.worktreeList(primary);
        if (!listed.isOk()) {
            return Optional.of(listed.outcome().name());
        }
        var registered = listed.value().stream().anyMatch(entry -> WorktreeRoots.samePath(entry.path(), worktree));
        return registered ? discard(primary, worktree, paths) : Optional.empty();
    }

    /**
     * Commits and pushes the change in the prepared worktree.
     */
    private Result land(Path worktree, PrepareRequest request, boolean pullRequest, String baseHead) {
        var primary = request.primaryCheckout();
        var kept = request.kind() == ShortLandingKind.REMOVAL
                ? changedDocuments(request, List.of(primary, worktree))
                : List.<String>of();
        var paths = without(request.paths(), kept);
        if (paths.isEmpty()) {
            return Result.builder().outcome(Outcome.REFUSED).refusal(NOTHING_TO_LAND).kept(kept).build();
        }
        apply(worktree, request, paths);
        if (pullRequest) {
            var carried = carryingBranch(primary, worktree, Objects.requireNonNull(request.branch()), baseHead,
                    paths);
            if (carried.isPresent()) {
                return publish(worktree, request, true, carried.get(), kept);
            }
        }
        var committed = git.commit(CommitInput.builder()
                .root(worktree)
                .message(request.message())
                .author(author)
                .committer(committer)
                .paths(paths)
                .build());
        if (committed.outcome() == GitOutcome.NOTHING_TO_COMMIT) {
            return Result.builder().outcome(Outcome.REFUSED).refusal(NOTHING_TO_LAND).kept(kept).build();
        }
        if (!committed.isOk()) {
            return Result.builder().outcome(Outcome.REFUSED).refusal(COMMIT_FAILED)
                    .detail(committed.outcome().name()).kept(kept).build();
        }
        return publish(worktree, request, pullRequest, committed.value().id(), kept);
    }

    /**
     * The head of the remote branch of the pull request when it already carries the change: its content at every
     * path of the set is the change prepared in the worktree, and it differs from the fetched base there. A branch
     * that only stayed behind, with no change against the base at those paths, carries nothing.
     */
    private Optional<String> carryingBranch(Path primary, Path worktree, String branch, String baseHead,
            List<String> paths) {
        var head = logHead(primary, REMOTES + branch);
        var opened = git.open(primary);
        if (head.isEmpty() || !opened.isOk()) {
            return Optional.empty();
        }
        var gitDirectory = opened.value().commonDir();
        for (var path : paths) {
            var prepared = confined(worktree, path);
            var onBranch = git.readFile(new ReadFileInput(gitDirectory, head.get(), path));
            if (!sameContent(prepared, onBranch.isOk() ? onBranch.value() : null,
                    onBranch.outcome() == GitOutcome.PATH_NOT_FOUND)) {
                return Optional.empty();
            }
        }
        var changed = git.diff(DiffInput.builder().root(primary).oldRevision(baseHead).newRevision(head.get())
                .paths(paths).build());
        return changed.isOk() && !changed.value().isEmpty() ? head : Optional.empty();
    }

    private static boolean sameContent(Path prepared, byte @Nullable [] onBranch,
            boolean absentOnBranch) {
        if (!Files.isRegularFile(prepared, LinkOption.NOFOLLOW_LINKS)) {
            return absentOnBranch;
        }
        try {
            return onBranch != null && Arrays.equals(onBranch, Files.readAllBytes(prepared));
        } catch (IOException e) {
            throw new UncheckedIOException("The prepared change cannot be read: " + prepared, e);
        }
    }

    private Result publish(Path worktree, PrepareRequest request, boolean pullRequest, String head,
            List<String> kept) {
        var target = pullRequest ? Objects.requireNonNull(request.branch()) : request.baseBranch();
        var pushed = git.push(PushInput.builder()
                .root(worktree)
                .remote(REMOTE)
                .localRef(head)
                .remoteRef(HEADS + target)
                .build());
        if (!pushed.isOk()) {
            return Result.builder().outcome(Outcome.REFUSED).refusal(REFUSED_PUSH).detail(pushed.outcome().name())
                    .head(head).kept(kept).build();
        }
        return Result.builder().outcome(pullRequest ? Outcome.BRANCH_PUSHED : Outcome.LANDED).head(head)
                .branch(target).kept(kept).build();
    }

    private Optional<String> logHead(Path root, String revision) {
        var ref = git.log(root, revision, 1);
        return ref.isOk() && ref.value() != null && !ref.value().isEmpty()
                ? Optional.of(ref.value().getFirst().id())
                : Optional.empty();
    }

    /**
     * Removes the landing's worktree. A worktree the change left dirty is never forced away: the set's paths are put
     * back to the content of the worktree's own head first, then the removal is asked again.
     *
     * @return the reason the worktree is still there, or empty when it is gone
     */
    private Optional<String> discard(Path primary, Path worktree, List<String> paths) {
        var removed = git.worktreeRemove(primary, worktree);
        if (removed.isOk() || removed.outcome() == GitOutcome.WORKTREE_NOT_FOUND) {
            return Optional.empty();
        }
        if (!Files.isDirectory(worktree)) {
            return Optional.of(removed.outcome().name());
        }
        var restored = restore(worktree, paths);
        if (restored.isPresent()) {
            return restored;
        }
        var retried = git.worktreeRemove(primary, worktree);
        return retried.isOk() ? Optional.empty() : Optional.of(retried.outcome().name());
    }

    /**
     * Puts the set's paths of a worktree back to the content of its head: a file the head holds is written again, one
     * it does not hold is deleted. Every path is confined inside the worktree before the first is touched, so a
     * symbolic link at a path or above it stops the restore and the worktree stays.
     */
    private Optional<String> restore(Path worktree, List<String> paths) {
        var opened = git.open(worktree);
        if (!opened.isOk() || opened.value().head() == null) {
            return Optional.of(opened.outcome().name());
        }
        var head = Objects.requireNonNull(opened.value().head());
        try {
            var targets = new ArrayList<Path>();
            for (var path : paths) {
                targets.add(confined(worktree, path));
            }
            for (var index = 0; index < paths.size(); index++) {
                var path = paths.get(index);
                var target = targets.get(index);
                var atHead = git.readFile(new ReadFileInput(opened.value().commonDir(), head, path));
                if (atHead.isOk()) {
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    Files.write(target, atHead.value());
                } else if (atHead.outcome() == GitOutcome.PATH_NOT_FOUND) {
                    Files.deleteIfExists(target);
                } else {
                    return Optional.of(atHead.outcome().name());
                }
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            return Optional.of(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return Optional.empty();
    }

    private static Result withLeftover(Result result, String reason) {
        var leftover = WORKTREE_NOT_REMOVED + ": " + reason;
        return Result.builder().outcome(result.outcome()).refusal(result.refusal())
                .detail(result.detail() == null ? leftover : result.detail() + "; " + leftover)
                .head(result.head()).branch(result.branch()).kept(result.kept()).build();
    }

    private static void apply(Path worktree, PrepareRequest request, List<String> paths) {
        switch (request.kind()) {
            case SETUP -> applySetup(worktree, request);
            case UNIT -> applyUnit(worktree, request);
            case REMOVAL -> applyRemoval(worktree, paths);
        }
    }

    /** Copies the set's paths; every path is confined at both ends before the first one is copied. */
    private static void applySetup(Path worktree, PrepareRequest request) {
        var sources = new ArrayList<Path>();
        var targets = new ArrayList<Path>();
        for (var path : request.paths()) {
            sources.add(confined(request.primaryCheckout(), path));
            targets.add(confined(worktree, path));
        }
        for (var index = 0; index < sources.size(); index++) {
            var path = request.paths().get(index);
            var source = sources.get(index);
            var target = targets.get(index);
            try {
                if (Files.exists(source)) {
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.deleteIfExists(target);
                }
            } catch (IOException e) {
                throw new UncheckedIOException("The setup change cannot be copied: " + path, e);
            }
        }
    }

    /** Deletes the paths below a root; every path is confined before the first one is deleted. */
    private static void applyRemoval(Path root, List<String> paths) {
        var targets = new ArrayList<Path>();
        for (var path : paths) {
            targets.add(confined(root, path));
        }
        for (var target : targets) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException e) {
                throw new UncheckedIOException("The tracked document cannot be removed: " + target, e);
            }
        }
    }

    private static void applyUnit(Path root, PrepareRequest request) {
        var path = request.paths().getFirst();
        var target = confined(root, path);
        try {
            switch (Objects.requireNonNull(request.unitChange(), "unitChange")) {
                case UnitChange.Remove _ -> Files.deleteIfExists(target);
                case UnitChange.Write(var text) -> {
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    Files.writeString(target, text, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The unit cannot be written: " + path, e);
        }
    }

    /**
     * The documents of a removal that are kept: a file below one of the roots that no longer holds the content the
     * intake stored. Every path is confined below every root before one is read, so a bad path stops the removal
     * before anything is deleted.
     *
     * @return the kept paths in the order of the request
     */
    private static List<String> changedDocuments(PrepareRequest request, List<Path> roots) {
        for (var root : roots) {
            for (var path : request.paths()) {
                confined(root, path);
            }
        }
        var kept = new ArrayList<String>();
        for (var path : request.paths()) {
            var stored = Objects.requireNonNull(request.removalDigests().get(path), "digest");
            if (roots.stream().anyMatch(root -> differs(confined(root, path), stored))) {
                kept.add(path);
            }
        }
        return List.copyOf(kept);
    }

    private static boolean differs(Path file, String sha256) {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            return !sha256.equals(StoreDigest.of(Files.readAllBytes(file)).sha256());
        } catch (IOException e) {
            throw new UncheckedIOException("The tracked document cannot be read: " + file, e);
        }
    }

    private static List<String> without(List<String> paths, List<String> kept) {
        return paths.stream().filter(path -> !kept.contains(path)).toList();
    }

    /**
     * @param kind the kind
     * @param path a repository-relative path
     * @return whether the path is a normal relative path inside the kind's change set
     */
    public static boolean admitted(ShortLandingKind kind, String path) {
        return kind.admits(path);
    }

    private static Path confined(Path root, String path) {
        var base = root.toAbsolutePath().normalize();
        var resolved = base.resolve(path).normalize();
        if (!resolved.startsWith(base)) {
            throw new IllegalArgumentException("The path leaves the checkout: " + path);
        }
        try {
            var realBase = base.toRealPath();
            var current = base;
            for (var segment : Path.of(path).normalize()) {
                current = current.resolve(segment);
                if (Files.isSymbolicLink(current)) {
                    throw new IllegalArgumentException("A symbolic link is never followed: " + path);
                }
            }
            requireInside(realBase, resolved, path);
        } catch (IOException e) {
            throw new UncheckedIOException("The target cannot be confined inside the checkout: " + path, e);
        }
        return resolved;
    }

    private static void requireInside(Path realBase, Path resolved, String path) throws IOException {
        if (Files.exists(resolved) && !resolved.toRealPath().startsWith(realBase)) {
            throw new IllegalArgumentException("The path resolves outside the checkout: " + path);
        }
        var parent = resolved.getParent();
        if (parent != null && Files.exists(parent) && !parent.toRealPath().startsWith(realBase)) {
            throw new IllegalArgumentException("The path parent resolves outside the checkout: " + path);
        }
    }

    private static Result refused(String refusal, @Nullable String detail) {
        return Result.builder().outcome(Outcome.REFUSED).refusal(refusal).detail(detail).build();
    }

    /** The primitive's parameters. */
    public record Params(PrepareRequest request) {

        /** @throws NullPointerException if the request is {@code null} */
        public Params {
            Objects.requireNonNull(request, "request");
        }
    }

    /** The closed outcomes of {@code git.land-short}. */
    public enum PrimitiveResultOutcome implements PrimitiveOutcome {
        /** Prepared in the primary checkout, left uncommitted there. */
        LEFT("left", OutcomeClass.SUCCESS),
        /** Committed and pushed onto the base branch. */
        LANDED("landed", OutcomeClass.SUCCESS),
        /** Committed and pushed to the pull request's branch. */
        BRANCH_PUSHED("branch_pushed", OutcomeClass.SUCCESS),
        /** Refused with a named cause. */
        REFUSED("refused", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        PrimitiveResultOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }
}
