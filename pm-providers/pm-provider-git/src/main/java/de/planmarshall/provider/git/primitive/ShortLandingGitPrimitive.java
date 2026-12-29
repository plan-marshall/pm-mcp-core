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
import de.cuioss.git.document.core.GitResult;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import de.planmarshall.provider.git.GitOperations.ChangedFile;
import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.DiffInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.GitOperations.MergeBaseInput;
import de.planmarshall.provider.git.GitOperations.PushInput;
import de.planmarshall.provider.git.GitOperations.ReadFileInput;
import de.planmarshall.provider.git.GitOperations.RemoteInput;
import de.planmarshall.provider.git.GitOperations.StatusInput;
import de.planmarshall.provider.git.GitOperations.UnstageInput;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;
import de.planmarshall.provider.git.GitOperations.WorktreeStatus;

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
 * document the base branch does not have is left out of the commit, and named as kept while the primary checkout
 * still holds it. A path outside the kind's set is refused as {@code path_outside_set} before any git call and before
 * any deletion; an empty set is {@code nothing_to_land}, and so is a unit that already is what the request wants on
 * the base branch, the repeat of a landing that took effect, which under {@code landing.files} answers {@code left}.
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
 * it, in its files and in its index; a landing that differs in one of them has another path, and its worktree is
 * never touched. Two requests equal in all of them are one landing; running them at the same time is the caller's to
 * prevent.</li>
 * <li>A worktree that the addition of a worktree left locked is never forced away and stops no landing: the prepare
 * works in the landing's next directory and its result names the one left behind
 * ({@link #LEFTOVER_INITIALIZING}). One whose index is locked, as a stop while git wrote it leaves it, is walked
 * around and named the same way ({@link #LEFTOVER_INDEX_LOCKED}) until the lock is gone, and the lock file is never
 * deleted. A worktree lock with another reason is somebody's lock and refuses the prepare.</li>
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

    /** The detail of a leftover worktree that holds content this landing did not write: it is never reset. */
    public static final String LEFTOVER_FOREIGN = "leftover_holds_foreign_content";

    /**
     * The detail prefix of a result that names a directory an addition of the landing's worktree left behind and
     * that this prepare walked around.
     */
    public static final String LEFTOVER_INITIALIZING = "leftover_initializing";

    /**
     * The detail prefix of a result that names a leftover whose index is locked and that this prepare walked around:
     * git's lock file of an index says neither who holds it nor whether anybody still does.
     */
    public static final String LEFTOVER_INDEX_LOCKED = "leftover_index_locked";

    /** The reasons a leftover is walked around for, in the order a result names them. */
    private static final List<String> WALKED_AROUND = List.of(LEFTOVER_INITIALIZING, LEFTOVER_INDEX_LOCKED);

    private static final String REMOTE = "origin";

    private static final String HEADS = "refs/heads/";

    private static final String REMOTES = "refs/remotes/origin/";

    private static final String WORKTREE_PREFIX = "_short-landing-";

    /** The name prefix of the file a unit's text is written to before it is moved over the unit. */
    static final String STAGED_PREFIX = ".unit-";

    private static final String STAGED_SUFFIX = ".tmp";

    private static final String LINK_NEVER_FOLLOWED = "A symbolic link is never followed: ";

    private static final int IDENTITY_LENGTH = 16;

    /** How many directories a landing has: the first, and those it moves on to past an addition that stopped. */
    private static final int DIRECTORIES = 4;

    /** The name of the request's unit change in the message of a missing one. */
    private static final String ARG_UNIT_CHANGE = "unitChange";

    /** Git's file of a linked worktree, which an addition writes first into the directory it claims. */
    private static final String GIT_FILE = ".git";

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
        } else if (request.kind() == ShortLandingKind.UNIT && !unitInPlace(primary, request)) {
            if (unitChanged(primary, request)) {
                return refused(UNIT_CHANGED, request.paths().getFirst());
            }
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
        var fetched = fetchBranch(primary, request.baseBranch());
        if (fetched.isOk() && pullRequest) {
            // The pull request's branch may not exist yet: its fetch may fail, and then no branch carries the change.
            fetchBranch(primary, Objects.requireNonNull(request.branch()));
        }
        if (!fetched.isOk()) {
            return refused(BASE_UNREACHABLE, request.baseBranch() + ": " + fetched.outcome().name());
        }
        var baseHead = logHead(primary, REMOTES + request.baseBranch());
        if (baseHead.isEmpty()) {
            return refused(BASE_UNREACHABLE, request.baseBranch());
        }
        var leftBehind = new LinkedHashMap<Path, String>();
        for (var attempt = 0; attempt < DIRECTORIES; attempt++) {
            var worktree = worktreePath(request, attempt);
            var result = prepareIn(worktree, request, pullRequest, baseHead.get(), leftBehind);
            if (result.isPresent()) {
                return naming(result.get(), leftBehind);
            }
        }
        return naming(refused(WORKTREE_FAILED, null), leftBehind);
    }

    /**
     * Prepares the landing in one of its directories.
     *
     * @param leftBehind the directories walked around so far with the reason of each; one more is added when this one
     *                   has to be walked around as well
     * @return the result of the prepare, or empty when an addition that stopped or a locked index holds the directory
     */
    private Optional<Result> prepareIn(Path worktree, PrepareRequest request, boolean pullRequest, String baseHead,
            Map<Path, String> leftBehind) {
        var primary = request.primaryCheckout();
        var leftover = clearLeftover(primary, worktree, request);
        if (leftover.filter(WALKED_AROUND::contains).isPresent()) {
            leftBehind.put(worktree, leftover.get());
            return Optional.empty();
        }
        if (leftover.isPresent()) {
            return Optional.of(refused(WORKTREE_FAILED, leftover.get()));
        }
        try {
            Files.createDirectories(worktree.getParent());
            removeEmptyClaim(worktree);
        } catch (IOException e) {
            return Optional.of(refused(WORKTREE_FAILED, e.getClass().getSimpleName() + ": " + e.getMessage()));
        }
        var added = git.worktreeAdd(WorktreeAddInput.builder()
                .root(primary)
                .path(worktree)
                .createBranch(false)
                .startPoint(baseHead)
                .build());
        if (added.outcome() == GitOutcome.ALREADY_EXISTS) {
            // a directory no worktree is registered at and that holds something: it is not this prepare's to judge
            leftBehind.put(worktree, LEFTOVER_INITIALIZING);
            return Optional.empty();
        }
        if (!added.isOk()) {
            return Optional.of(refused(WORKTREE_FAILED, added.outcome().name()));
        }
        return Optional.of(landAndDiscard(worktree, request, pullRequest, baseHead));
    }

    /**
     * Removes the directory an addition claimed and never registered: a directory no worktree is registered at
     * whose only entry is git's file of a linked worktree, still empty. Nothing is in it, so it is this prepare's to
     * remove. A directory that holds anything else stays, and the addition answers that it exists.
     */
    private static void removeEmptyClaim(Path worktree) throws IOException {
        if (!Files.isDirectory(worktree, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var claim = worktree.resolve(GIT_FILE);
        List<Path> entries;
        try (var listed = Files.list(worktree)) {
            entries = listed.toList();
        }
        if (entries.equals(List.of(claim)) && Files.isRegularFile(claim, LinkOption.NOFOLLOW_LINKS)
                && Files.size(claim) == 0) {
            Files.delete(claim);
            Files.delete(worktree);
        }
    }

    /** Lands in the added worktree and removes it on every exit; a worktree that stays is named in the result. */
    private Result landAndDiscard(Path worktree, PrepareRequest request, boolean pullRequest, String baseHead) {
        Result result;
        Optional<String> stranded;
        try {
            result = land(worktree, request, pullRequest, baseHead);
        } finally {
            stranded = discard(request.primaryCheckout(), worktree, request.paths());
        }
        return stranded.isEmpty() ? result : withLeftover(result, stranded.get());
    }

    /** Names the directories this prepare walked around in the result's detail; a result with none is unchanged. */
    private static Result naming(Result result, Map<Path, String> leftBehind) {
        var named = result;
        for (var reason : WALKED_AROUND) {
            var directories = leftBehind.entrySet().stream().filter(entry -> reason.equals(entry.getValue()))
                    .map(entry -> entry.getKey().toString()).collect(Collectors.joining(", "));
            if (!directories.isEmpty()) {
                named = withDetail(named, reason + ": " + directories);
            }
        }
        return named;
    }

    /**
     * The first directory of a landing: {@link #worktreePath(PrepareRequest, int)} of attempt {@code 0}.
     *
     * @param request the request
     * @return the absolute path of the landing's short-lived worktree
     * @throws IllegalStateException if a symbolic link stands at {@code .marshall/local} or below
     */
    static Path worktreePath(PrepareRequest request) {
        return worktreePath(request, 0);
    }

    /**
     * A worktree directory of a landing, below {@code .marshall/local/worktrees/}: its name is derived from the kind,
     * the landing variant, the base branch, the branch of a pull-request landing, the paths and the change (a unit's
     * text or removal, a removal's digests), so a retry of the same landing meets the worktree a crash left, and a
     * landing that differs in one of them, as the removal of a unit differs from its placing, never does. A landing
     * works in its first directory; a later one, the same name with the attempt's number behind it, is its own as
     * well and is used only while an addition that stopped holds the ones before it.
     *
     * @param request the request
     * @param attempt the directory's position, from {@code 0}
     * @return the absolute path of the landing's short-lived worktree
     * @throws IllegalStateException if a symbolic link stands at {@code .marshall/local} or below
     */
    static Path worktreePath(PrepareRequest request, int attempt) {
        var identity = String.join("\n", request.landing(), request.baseBranch(),
                LANDING_PULL_REQUEST.equals(request.landing()) && request.branch() != null ? request.branch() : "",
                String.join("\n", request.paths()),
                changeIdentity(request));
        var digest = StoreDigest.of(identity.getBytes(StandardCharsets.UTF_8)).sha256();
        return WorktreeRoots.below(request.primaryCheckout(), WORKTREE_PREFIX
                + request.kind().name().toLowerCase(Locale.ROOT) + "-" + digest.substring(0, IDENTITY_LENGTH)
                + (attempt == 0 ? "" : "-" + (attempt + 1)));
    }

    /** What the request changes, as far as the paths do not say it: a unit's change and a removal's digests. */
    private static String changeIdentity(PrepareRequest request) {
        return switch (request.kind()) {
            case SETUP -> request.paths().stream().map(path -> setupIdentity(request.primaryCheckout(), path))
                    .collect(Collectors.joining("\n"));
            case REMOVAL -> request.paths().stream().map(request.removalDigests()::get)
                    .collect(Collectors.joining("\n"));
            case UNIT -> switch (Objects.requireNonNull(request.unitChange(), ARG_UNIT_CHANGE)) {
                case UnitChange.Remove _ -> "remove";
                case UnitChange.Write(var text) -> "write:"
                        + StoreDigest.of(text.getBytes(StandardCharsets.UTF_8)).sha256();
            };
        };
    }

    /** What a setup landing carries at one path: the digest of the primary checkout's file, or its absence. */
    private static String setupIdentity(Path primary, String path) {
        var source = confined(primary, path);
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            return "absent";
        }
        try {
            return StoreDigest.of(Files.readAllBytes(source)).sha256();
        } catch (IOException e) {
            throw new UncheckedIOException("The setup change cannot be read: " + path, e);
        }
    }

    /**
     * Clears the worktree an earlier prepare of the same landing left behind. A leftover the addition of a worktree
     * still holds locked is not this prepare's to force away: it answers {@link #LEFTOVER_INITIALIZING}, and the
     * prepare works in the landing's next directory. A leftover whose index is locked is walked around the same way
     * ({@link #LEFTOVER_INDEX_LOCKED}): the lock file does not say who holds it, so neither it nor the worktree is
     * removed while it is there. A lock of the worktree with another reason is somebody's lock and is a refusal like
     * any other, also when the index of that worktree is locked: it is answered before the index is looked at and
     * before anything of the worktree is changed.
     *
     * @return the reason the leftover could not be cleared, one of {@link #WALKED_AROUND} alone for a directory to
     *         walk around, or empty when the path is free
     */
    private Optional<String> clearLeftover(Path primary, Path worktree, PrepareRequest request) {
        var listed = git.worktreeList(primary);
        if (!listed.isOk()) {
            return Optional.of(listed.outcome().name());
        }
        var registered = listed.value().stream()
                .filter(entry -> WorktreeRoots.samePath(entry.path(), worktree)).findFirst();
        if (registered.isEmpty()) {
            return Optional.empty();
        }
        if (registered.get().initializing()) {
            return registered.get().indexLocked()
                    ? Optional.of(LEFTOVER_INITIALIZING)
                    : clearInitializing(primary, worktree);
        }
        if (registered.get().locked()) {
            // somebody's lock: refused before anything of the worktree is touched, whatever its index
            return Optional.of(GitOutcome.WORKTREE_LOCKED.name());
        }
        if (registered.get().indexLocked()) {
            return Optional.of(LEFTOVER_INDEX_LOCKED);
        }
        // before the removal: git removes a worktree whose one edit lies behind an entry marked assume-unchanged
        var foreign = Files.isDirectory(worktree) ? foreignContent(worktree, request) : Optional.<String>empty();
        if (foreign.isPresent()) {
            return foreign;
        }
        var removed = git.worktreeRemove(primary, worktree);
        if (removed.isOk() || removed.outcome() == GitOutcome.WORKTREE_NOT_FOUND) {
            return Optional.empty();
        }
        if (!Files.isDirectory(worktree) || removed.outcome() == GitOutcome.WORKTREE_LOCKED) {
            // a lock somebody placed since the listing: nothing of the worktree is discarded
            return Optional.of(removed.outcome().name());
        }
        var staged = removeStaged(worktree, request);
        return staged.isPresent() ? staged : discard(primary, worktree, request.paths());
    }

    /**
     * Clears a leftover that the addition of a worktree left locked. Only one that holds nothing but the base, a
     * worktree whose status is clean, is this prepare's to remove: the lock of the addition is released and the
     * worktree removed as any clean one is. Every other one, a checkout that stopped half way among them, stays
     * locked and untouched. A clean one whose removal fails after its lock was released stays unlocked, for the
     * next prepare to clear as any leftover.
     *
     * @return empty when the worktree is gone, {@link #LEFTOVER_INITIALIZING} when it stays to be walked around, or
     *         the reason a released worktree could not be removed
     */
    private Optional<String> clearInitializing(Path primary, Path worktree) {
        var status = git.status(new StatusInput(worktree, false));
        if (!status.isOk() || !clean(status.value())
                || !git.releaseInitializingLock(primary, worktree).isOk()) {
            return Optional.of(LEFTOVER_INITIALIZING);
        }
        var removed = git.worktreeRemove(primary, worktree);
        return removed.isOk() || removed.outcome() == GitOutcome.WORKTREE_NOT_FOUND
                ? Optional.empty()
                : Optional.of(removed.outcome().name());
    }

    private static boolean clean(WorktreeStatus status) {
        return status.changed().isEmpty() && status.deleted().isEmpty() && status.untracked().isEmpty()
                && status.conflicting().isEmpty();
    }

    /**
     * Deletes the file a unit write staged beside the unit in a leftover worktree and never moved, which a process
     * that stopped between the two leaves; it is the landing's own, by its name and place.
     */
    private static Optional<String> removeStaged(Path worktree, PrepareRequest request) {
        if (request.kind() != ShortLandingKind.UNIT) {
            return Optional.empty();
        }
        try {
            Files.deleteIfExists(staged(confined(worktree, request.paths().getFirst())));
            return Optional.empty();
        } catch (IOException | IllegalArgumentException e) {
            return Optional.of(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** The file a unit's text is written to before it is moved over the unit: one name per unit, beside it. */
    private static Path staged(Path target) {
        return target.resolveSibling(STAGED_PREFIX + target.getFileName() + STAGED_SUFFIX);
    }

    /**
     * What a leftover worktree holds at the set's paths that this landing did not write: content that is neither the
     * worktree's head nor the change this request prepares. Such content is somebody's edit and is never reset.
     *
     * @return the first such path with its reason, or empty when every path is the head's or the landing's own
     */
    private Optional<String> foreignContent(Path worktree, PrepareRequest request) {
        var opened = git.open(worktree);
        if (!opened.isOk() || opened.value().head() == null) {
            return Optional.of(opened.outcome().name());
        }
        var head = Objects.requireNonNull(opened.value().head());
        var status = git.status(new StatusInput(worktree, false));
        if (!status.isOk()) {
            return Optional.of(status.outcome().name());
        }
        try {
            for (var path : request.paths()) {
                var foreign = foreignAt(worktree, new HeadTree(opened.value().commonDir(), head), request, path,
                        untouched(status.value(), path));
                if (foreign.isPresent()) {
                    return foreign;
                }
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            return Optional.of(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return Optional.empty();
    }

    private static boolean untouched(WorktreeStatus status, String path) {
        return !status.changed().contains(path) && !status.deleted().contains(path)
                && !status.untracked().contains(path) && !status.conflicting().contains(path);
    }

    /** The commit a worktree stands on, in the repository that holds it. */
    private record HeadTree(Path gitDirectory, String commit) {
    }

    /**
     * Why the content at one path of a leftover is not the landing's own, or empty when it is. A checkout may differ
     * from the stored bytes in its line ends, so a file git reports as untouched is the head's when it differs in
     * nothing else. The report alone does not decide: git leaves out an edit behind an index entry that is marked
     * assume-unchanged.
     */
    private Optional<String> foreignAt(Path worktree, HeadTree head, PrepareRequest request, String path,
            boolean untouched) throws IOException {
        var target = confinedEntry(worktree, path);
        if (Files.isSymbolicLink(target)) {
            return Optional.empty();
        }
        var present = Files.exists(target, LinkOption.NOFOLLOW_LINKS);
        if (present && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of(LEFTOVER_FOREIGN + ": " + path);
        }
        var atHead = git.readFile(new ReadFileInput(head.gitDirectory(), head.commit(), path));
        if (!atHead.isOk() && !absentAt(worktree, head.commit(), atHead)) {
            return Optional.of(atHead.outcome().name());
        }
        var current = present ? Files.readAllBytes(target) : null;
        var ownHead = atHead.isOk() ? atHead.value() : null;
        return sameBytes(current, ownHead) || sameBytes(current, prepared(request, path).orElse(null))
                || untouched && sameButForLineEnds(current, ownHead)
                ? Optional.empty()
                : Optional.of(LEFTOVER_FOREIGN + ": " + path);
    }

    /**
     * Whether a read answered that the commit holds no file at the path. The git contract names that
     * {@code NOT_FOUND}, as it names a commit the repository does not hold, and the library also answers
     * {@code PATH_NOT_FOUND}; so a {@code NOT_FOUND} counts as an absent path only for a commit the repository
     * resolves, and nothing is deleted or adopted on the word of a missing commit.
     */
    private boolean absentAt(Path root, String commit, GitResult<byte[]> read) {
        if (read.outcome() == GitOutcome.PATH_NOT_FOUND) {
            return true;
        }
        return read.outcome() == GitOutcome.NOT_FOUND && logHead(root, commit).isPresent();
    }

    /** The bytes this request writes at a path; empty where it leaves no file. */
    private static Optional<byte[]> prepared(PrepareRequest request, String path) throws IOException {
        return switch (request.kind()) {
            case REMOVAL -> Optional.empty();
            case UNIT -> request.unitChange() instanceof UnitChange.Write(var text)
                    ? Optional.of(text.getBytes(StandardCharsets.UTF_8))
                    : Optional.empty();
            case SETUP -> {
                var source = confined(request.primaryCheckout(), path);
                yield Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)
                        ? Optional.of(Files.readAllBytes(source))
                        : Optional.empty();
            }
        };
    }

    private static boolean sameButForLineEnds(byte @Nullable [] left, byte @Nullable [] right) {
        return left != null && right != null && withLineFeeds(left).equals(withLineFeeds(right));
    }

    /** The bytes as text of one character per byte, each CRLF as LF. */
    private static String withLineFeeds(byte[] content) {
        return new String(content, StandardCharsets.ISO_8859_1).replace("\r\n", "\n");
    }

    private static boolean sameBytes(byte @Nullable [] left, byte @Nullable [] right) {
        return left == null ? right == null : right != null && Arrays.equals(left, right);
    }

    /** Fetches one branch of the remote by name, whatever fetch specification the remote is configured with. */
    private GitResult<?> fetchBranch(Path primary, String branch) {
        return git.fetch(RemoteInput.builder().root(primary).remote(REMOTE)
                .refSpecs(List.of("+" + HEADS + branch + ":" + REMOTES + branch)).build());
    }

    /**
     * Commits and pushes the change in the prepared worktree.
     */
    private Result land(Path worktree, PrepareRequest request, boolean pullRequest, String baseHead) {
        var primary = request.primaryCheckout();
        var set = request.kind() == ShortLandingKind.REMOVAL
                ? removalPaths(request, worktree)
                : new LandingPaths(List.of(), request.paths());
        var kept = set.kept();
        var paths = set.paths();
        if (paths.isEmpty()) {
            return Result.builder().outcome(Outcome.REFUSED).refusal(NOTHING_TO_LAND).kept(kept).build();
        }
        if (request.kind() == ShortLandingKind.UNIT) {
            if (unitInPlace(worktree, request)) {
                return refused(NOTHING_TO_LAND, null);
            }
            if (unitChanged(worktree, request)) {
                return refused(UNIT_CHANGED, request.paths().getFirst());
            }
        }
        apply(worktree, request, paths);
        if (pullRequest) {
            var carried = carryingBranch(primary, worktree, Objects.requireNonNull(request.branch()), baseHead,
                    paths, kept);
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
     * that only stayed behind, with no change against the base at those paths, carries nothing, and neither does one
     * that changes a document this prepare keeps: its head would remove what the result reports as kept.
     */
    private Optional<String> carryingBranch(Path primary, Path worktree, String branch, String baseHead,
            List<String> paths, List<String> kept) {
        var head = logHead(primary, REMOTES + branch);
        var opened = git.open(primary);
        if (head.isEmpty() || !opened.isOk()) {
            return Optional.empty();
        }
        var onBranch = head.get();
        var carries = holdsThePreparedChange(primary, worktree, opened.value().commonDir(), onBranch, paths)
                && changedBetween(primary, baseHead, onBranch, paths)
                && (kept.isEmpty() || sameBetween(primary, baseHead, onBranch, kept))
                && changesOnlyThePaths(primary, baseHead, onBranch, paths);
        return carries ? head : Optional.empty();
    }

    /** Whether a commit's content at every path is the change prepared in the worktree. */
    private boolean holdsThePreparedChange(Path primary, Path worktree, Path gitDirectory, String commit,
            List<String> paths) {
        for (var path : paths) {
            var read = git.readFile(new ReadFileInput(gitDirectory, commit, path));
            if (!read.isOk() && !absentAt(primary, commit, read)) {
                return false;
            }
            if (!sameContent(confined(worktree, path), read.isOk() ? read.value() : null, !read.isOk())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a branch changes nothing but the set's paths since it left the base: every file that differs between
     * its merge base with the fetched base and its head is one of the paths. A branch that carries anything else is
     * somebody's branch and is never presented as this landing's change.
     */
    private boolean changesOnlyThePaths(Path primary, String baseHead, String branchHead, List<String> paths) {
        var forked = git.mergeBase(new MergeBaseInput(primary, baseHead, branchHead));
        if (!forked.isOk()) {
            return false;
        }
        var changed = git.diff(DiffInput.builder().root(primary).oldRevision(forked.value())
                .newRevision(branchHead).build());
        return changed.isOk() && changed.value().stream().map(ChangedFile::path).allMatch(paths::contains);
    }

    /** Whether two commits differ at the paths; a diff that cannot be made is no difference. */
    private boolean changedBetween(Path primary, String older, String newer, List<String> paths) {
        var changed = git.diff(DiffInput.builder().root(primary).oldRevision(older).newRevision(newer)
                .paths(paths).build());
        return changed.isOk() && !changed.value().isEmpty();
    }

    /** Whether two commits are the same at the paths; a diff that cannot be made is not the same. */
    private boolean sameBetween(Path primary, String older, String newer, List<String> paths) {
        var changed = git.diff(DiffInput.builder().root(primary).oldRevision(older).newRevision(newer)
                .paths(paths).build());
        return changed.isOk() && changed.value().isEmpty();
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
     * back to the content of the worktree's own head first, in the index, where a commit that stopped or failed
     * behind its staging leaves them, and then in the files, and the removal is asked again. The index comes first,
     * while the files still hold what the landing wrote: the unstage refuses staged content that is neither the
     * head's nor the file's, which is somebody's and stays. A worktree somebody locked meanwhile is theirs: the first
     * removal meets that lock, and nothing of the worktree is put back.
     *
     * @return the reason the worktree is still there, or empty when it is gone
     */
    private Optional<String> discard(Path primary, Path worktree, List<String> paths) {
        var removed = git.worktreeRemove(primary, worktree);
        if (removed.isOk() || removed.outcome() == GitOutcome.WORKTREE_NOT_FOUND) {
            return Optional.empty();
        }
        if (!Files.isDirectory(worktree) || removed.outcome() == GitOutcome.WORKTREE_LOCKED) {
            return Optional.of(removed.outcome().name());
        }
        var unstaged = git.unstage(new UnstageInput(worktree, paths));
        if (unstaged.outcome() == GitOutcome.WORKTREE_LOCKED) {
            return Optional.of(LEFTOVER_INDEX_LOCKED);
        }
        if (!unstaged.isOk()) {
            return Optional.of(unstaged.outcome().name());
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
     * symbolic link above a path stops the restore and the worktree stays. A link at a path itself is left as it is:
     * no landing writes one, so a tracked link a removal kept is unchanged, and any other one keeps the worktree from
     * its non-forced removal. A file git's status calls unchanged is left as it is too: git checked it out with the
     * line ends of its attributes, which the stored bytes would undo.
     */
    private Optional<String> restore(Path worktree, List<String> paths) {
        var opened = git.open(worktree);
        if (!opened.isOk() || opened.value().head() == null) {
            return Optional.of(opened.outcome().name());
        }
        var head = Objects.requireNonNull(opened.value().head());
        var status = git.status(new StatusInput(worktree, false));
        if (!status.isOk()) {
            return Optional.of(status.outcome().name());
        }
        try {
            var targets = new ArrayList<Path>();
            for (var path : paths) {
                targets.add(confinedEntry(worktree, path));
            }
            for (var index = 0; index < paths.size(); index++) {
                var target = targets.get(index);
                if (Files.isSymbolicLink(target)) {
                    continue;
                }
                var path = paths.get(index);
                var atHead = git.readFile(new ReadFileInput(opened.value().commonDir(), head, path));
                if (!atHead.isOk() && !absentAt(worktree, head, atHead)) {
                    return Optional.of(atHead.outcome().name());
                }
                putBack(target, atHead, untouched(status.value(), path));
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException e) {
            return Optional.of(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return Optional.empty();
    }

    /** Writes the content of the head, deletes a file the head does not hold, and leaves an untouched file alone. */
    private static void putBack(Path target, GitResult<byte[]> atHead, boolean untouched) throws IOException {
        if (!atHead.isOk()) {
            Files.deleteIfExists(target);
        } else if (!untouched) {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.write(target, atHead.value());
        }
    }

    private static Result withLeftover(Result result, String reason) {
        return withDetail(result, WORKTREE_NOT_REMOVED + ": " + reason);
    }

    /** The result with one more statement in its detail, behind the ones it carries. */
    private static Result withDetail(Result result, String statement) {
        return Result.builder().outcome(result.outcome()).refusal(result.refusal())
                .detail(result.detail() == null ? statement : result.detail() + "; " + statement)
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
            switch (Objects.requireNonNull(request.unitChange(), ARG_UNIT_CHANGE)) {
                case UnitChange.Remove _ -> Files.deleteIfExists(target);
                case UnitChange.Write(var text) -> replace(target, text);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The unit cannot be written: " + path, e);
        }
    }

    /**
     * Puts the text at the target in one step: it is written to a file beside the target and moved over it, so an
     * interrupted write leaves the earlier version or the new one and never a part of either.
     */
    private static void replace(Path target, String text) throws IOException {
        Files.createDirectories(Objects.requireNonNull(target.getParent(), "parent"));
        var staged = staged(target);
        Files.deleteIfExists(staged);
        try {
            Files.writeString(staged, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
            keepPermissions(target, staged);
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    /** Gives the staged file the permissions of the unit it replaces; a new unit keeps those of its creation. */
    private static void keepPermissions(Path target, Path staged) throws IOException {
        var permissions = Files.getFileAttributeView(target, PosixFileAttributeView.class,
                LinkOption.NOFOLLOW_LINKS);
        if (permissions != null && Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            Files.setPosixFilePermissions(staged, permissions.readAttributes().permissions());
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
                confinedEntry(root, path);
            }
        }
        var kept = new ArrayList<String>();
        for (var path : request.paths()) {
            var stored = Objects.requireNonNull(request.removalDigests().get(path), "digest");
            if (roots.stream().anyMatch(root -> differs(confinedEntry(root, path), stored))) {
                kept.add(path);
            }
        }
        return List.copyOf(kept);
    }

    /**
     * What a removal in a worktree of the base commits and what it keeps. A document whose file no longer holds the
     * stored content is kept, as {@link #changedDocuments} says. A document the base does not have is left out of
     * the commit, which could not name it: it is kept as well while the primary checkout still holds the original,
     * so that the caller sees it is still there, and it is done and not named where it is in neither place.
     */
    private static LandingPaths removalPaths(PrepareRequest request, Path worktree) {
        var primary = request.primaryCheckout();
        var changed = changedDocuments(request, List.of(primary, worktree));
        var kept = new ArrayList<String>();
        var paths = new ArrayList<String>();
        for (var path : request.paths()) {
            if (changed.contains(path)) {
                kept.add(path);
            } else if (Files.exists(confinedEntry(worktree, path), LinkOption.NOFOLLOW_LINKS)) {
                paths.add(path);
            } else if (Files.exists(confinedEntry(primary, path), LinkOption.NOFOLLOW_LINKS)) {
                kept.add(path);
            }
        }
        return new LandingPaths(kept, paths);
    }

    /**
     * The split of a change set's paths.
     *
     * @param kept  the paths the result names as kept, in the request's order
     * @param paths the paths the change is applied to and committed at
     */
    private record LandingPaths(List<String> kept, List<String> paths) {

        LandingPaths {
            kept = List.copyOf(kept);
            paths = List.copyOf(paths);
        }
    }

    /**
     * Whether the unit's file below the root already is what the request wants: the text in place, or no file for a
     * removal. Such a request repeats a landing that took effect and is no conflict, whatever version it expects.
     */
    private static boolean unitInPlace(Path root, PrepareRequest request) {
        var target = confined(root, request.paths().getFirst());
        return switch (Objects.requireNonNull(request.unitChange(), ARG_UNIT_CHANGE)) {
            case UnitChange.Remove _ -> !Files.exists(target, LinkOption.NOFOLLOW_LINKS);
            case UnitChange.Write(var text) -> Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
                    && !differs(target, StoreDigest.of(text.getBytes(StandardCharsets.UTF_8)).sha256());
        };
    }

    /** Whether the path holds anything but the stored document: other bytes, or no regular file where one is. */
    private static boolean differs(Path file, String sha256) {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        try {
            return !sha256.equals(StoreDigest.of(Files.readAllBytes(file)).sha256());
        } catch (IOException e) {
            throw new UncheckedIOException("The tracked document cannot be read: " + file, e);
        }
    }

    /**
     * Whether the unit's file below the root is another version than the request expects: other bytes, a file where
     * none is expected, or none where one is. A request without an expectation checks nothing.
     */
    private static boolean unitChanged(Path root, PrepareRequest request) {
        var expectation = request.unitExpectation();
        if (expectation == null) {
            return false;
        }
        var target = confined(root, request.paths().getFirst());
        var expected = expectation.sha256();
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return expected != null;
        }
        return expected == null || differs(target, expected);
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
        var resolved = confinedEntry(root, path);
        if (Files.isSymbolicLink(resolved)) {
            throw new IllegalArgumentException(LINK_NEVER_FOLLOWED + path);
        }
        return resolved;
    }

    /**
     * The path below the root as an entry to look at and never through: a symbolic link above it is refused, one
     * that stands at the path itself is returned as the entry it is, for the caller to classify without following.
     */
    private static Path confinedEntry(Path root, String path) {
        var base = root.toAbsolutePath().normalize();
        var resolved = base.resolve(path).normalize();
        if (!resolved.startsWith(base)) {
            throw new IllegalArgumentException("The path leaves the checkout: " + path);
        }
        try {
            var realBase = base.toRealPath();
            for (var above = resolved.getParent(); above != null && !above.equals(base); above = above.getParent()) {
                if (Files.isSymbolicLink(above)) {
                    throw new IllegalArgumentException(LINK_NEVER_FOLLOWED + path);
                }
            }
            requireInside(realBase, resolved, path);
        } catch (IOException e) {
            throw new UncheckedIOException("The target cannot be confined inside the checkout: " + path, e);
        }
        return resolved;
    }

    private static void requireInside(Path realBase, Path resolved, String path) throws IOException {
        if (!Files.isSymbolicLink(resolved) && Files.exists(resolved)
                && !resolved.toRealPath().startsWith(realBase)) {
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
