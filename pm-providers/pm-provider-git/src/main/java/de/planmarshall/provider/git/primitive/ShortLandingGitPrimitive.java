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
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.provider.git.GitOperations;
import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.GitOperations.PushInput;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * The git half of a short landing ({@code git.land-short}, State Catalogue § Short Landings): prepares the kind's
 * change set in a short-lived worktree of the base branch for {@code landing.pull-request} and {@code landing.main},
 * stages exactly the set's paths, commits with the message the call site resolved, pushes (a branch for
 * {@code landing.pull-request}, onto the base branch for {@code landing.main}) and removes the worktree on every exit.
 * For {@code landing.files} it prepares in the primary checkout and commits nothing; only the removal kind deletes
 * the moved tracked documents there.
 * <p>
 * The change set is handed in as paths, never read from git status: {@code setup} copies the {@code WORKSPACE} scope
 * paths from the primary checkout, {@code unit} writes or deletes the unit at its confined path below
 * {@code .marshall/config/} or {@code .marshall/recipes/}, and {@code removal} deletes the removal request's paths.
 * A path outside the kind's set is refused as {@code path_outside_set} before any git call; an empty set is
 * {@code nothing_to_land}.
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

    /** The landing variant that opens one pull request. */
    public static final String LANDING_PULL_REQUEST = "landing.pull-request";

    /** The landing variant that pushes onto the base branch. */
    public static final String LANDING_MAIN = "landing.main";

    /** The landing variant that leaves the change uncommitted in the primary checkout. */
    public static final String LANDING_FILES = "landing.files";

    /** The base branch push was refused after the commit. */
    public static final String PUSH_REFUSED = "push_refused";

    private static final String REMOTE = "origin";

    private static final String HEADS = "refs/heads/";

    private static final String WORKTREES = ".marshall/local/worktrees";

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

    private Result prepareFiles(PrepareRequest request) {
        if (request.kind() == ShortLandingKind.REMOVAL) {
            for (var path : request.paths()) {
                var file = confined(request.primaryCheckout(), path);
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    throw new UncheckedIOException("The tracked document cannot be deleted: " + path, e);
                }
            }
        } else if (request.kind() == ShortLandingKind.UNIT) {
            applyPrimary(request.primaryCheckout(), request);
        }
        return new Result(Outcome.LEFT, null, null, null, null);
    }

    private Result prepareWorktree(PrepareRequest request) {
        var primary = request.primaryCheckout();
        var pullRequest = LANDING_PULL_REQUEST.equals(request.landing());
        if (pullRequest && (request.branch() == null || request.branch().isBlank())) {
            throw new IllegalArgumentException("A pull-request short landing names the branch to push");
        }
        var existingBranchHead = pullRequest ? branchHead(primary, request.branch()) : Optional.<String>empty();
        var startPoint = baseStartPoint(primary, request.baseBranch());
        if (startPoint.isEmpty() && existingBranchHead.isEmpty()) {
            return refused(BASE_UNREACHABLE, request.baseBranch());
        }
        var baseHead = startPoint.flatMap(start -> logHead(primary, start));
        var worktree = createWorktreePath(primary, request.kind());
        var added = addWorktree(primary, worktree, request, pullRequest, existingBranchHead, startPoint);
        if (!added.isOk()) {
            return refused(BASE_UNREACHABLE, added.outcome().name());
        }
        var originals = new LinkedHashMap<String, Optional<byte[]>>();
        try {
            var positioned = position(worktree, request, existingBranchHead, baseHead, originals);
            if (positioned instanceof Positioned.Refused(var refusal, var detail)) {
                return refused(refusal, detail);
            }
            return publish(worktree, request, pullRequest, ((Positioned.Committed) positioned).head());
        } finally {
            removeWorktree(primary, worktree, originals);
        }
    }

    private static Path createWorktreePath(Path primary, ShortLandingKind kind) {
        var worktree = primary.resolve(WORKTREES)
                .resolve("_short-landing-" + kind.name().toLowerCase(Locale.ROOT) + "-" + System.nanoTime())
                .normalize();
        if (!worktree.startsWith(primary)) {
            throw new IllegalArgumentException("The worktree path leaves the primary checkout: " + worktree);
        }
        try {
            Files.createDirectories(worktree.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The worktree root cannot be prepared under " + WORKTREES, e);
        }
        return worktree;
    }

    private GitResult<GitOperations.Worktree> addWorktree(Path primary, Path worktree,
            PrepareRequest request, boolean pullRequest, Optional<String> existingBranchHead,
            Optional<String> startPoint) {
        return git.worktreeAdd(WorktreeAddInput.builder()
                .root(primary)
                .path(worktree)
                .branch(pullRequest ? request.branch() : null)
                .createBranch(pullRequest && existingBranchHead.isEmpty())
                .startPoint(existingBranchHead.orElseGet(startPoint::orElseThrow))
                .build());
    }

    private Result publish(Path worktree, PrepareRequest request, boolean pullRequest, String head) {
        var remoteRef = HEADS + (pullRequest ? request.branch() : request.baseBranch());
        var localRef = pullRequest ? HEADS + request.branch() : head;
        var pushed = git.push(PushInput.builder()
                .root(worktree)
                .remote(REMOTE)
                .localRef(localRef)
                .remoteRef(remoteRef)
                .build());
        if (!pushed.isOk()) {
            return refused(PUSH_REFUSED, pushed.outcome().name());
        }
        return pullRequest
                ? new Result(Outcome.BRANCH_PUSHED, null, null, head, request.branch())
                : new Result(Outcome.LANDED, null, null, head, request.baseBranch());
    }

    private sealed interface Positioned permits Positioned.Committed, Positioned.Refused {
        record Committed(String head) implements Positioned {
        }

        record Refused(String refusal, String detail) implements Positioned {
        }
    }

    private Positioned position(Path worktree, PrepareRequest request, Optional<String> existingBranchHead,
            Optional<String> baseHead, Map<String, Optional<byte[]>> originals) {
        apply(worktree, request, originals);
        var committed = git.commit(CommitInput.builder()
                .root(worktree)
                .message(request.message())
                .author(author)
                .committer(committer)
                .paths(request.paths())
                .build());
        if (committed.outcome() == GitOutcome.NOTHING_TO_COMMIT) {
            if (existingBranchHead.isPresent() && baseHead.isPresent()
                    && !existingBranchHead.equals(baseHead)) {
                return new Positioned.Committed(existingBranchHead.get());
            }
            return new Positioned.Refused(NOTHING_TO_LAND, null);
        }
        if (!committed.isOk()) {
            return new Positioned.Refused(PUSH_REFUSED, committed.outcome().name());
        }
        originals.clear();
        return new Positioned.Committed(committed.value().id());
    }

    private Optional<String> branchHead(Path primary, String branch) {
        return logHead(primary, HEADS + branch);
    }

    private Optional<String> logHead(Path root, String revision) {
        var ref = git.log(root, revision, 1);
        return ref.isOk() && ref.value() != null && !ref.value().isEmpty()
                ? Optional.of(ref.value().getFirst().id())
                : Optional.empty();
    }

    private void removeWorktree(Path primary, Path worktree, Map<String, Optional<byte[]>> originals) {
        if (!Files.exists(worktree)) {
            return;
        }
        var removed = git.worktreeRemove(primary, worktree);
        if (removed.isOk()) {
            return;
        }
        for (var entry : originals.entrySet()) {
            var target = worktree.resolve(entry.getKey());
            try {
                if (entry.getValue().isPresent()) {
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    Files.write(target, entry.getValue().get());
                } else {
                    Files.deleteIfExists(target);
                }
            } catch (IOException e) {
                throw new UncheckedIOException("The preparation could not be cleaned before removing the worktree: "
                        + entry.getKey(), e);
            }
        }
        var retried = git.worktreeRemove(primary, worktree);
        if (!retried.isOk()) {
            throw new IllegalStateException(
                    "The short-lived worktree could not be removed after restoring its owned paths ("
                            + retried.outcome() + "): " + worktree);
        }
    }

    private Optional<String> baseStartPoint(Path primary, String baseBranch) {
        var remote = "origin/" + baseBranch;
        if (git.log(primary, remote, 1).isOk()) {
            return Optional.of(remote);
        }
        if (git.log(primary, baseBranch, 1).isOk()) {
            return Optional.of(baseBranch);
        }
        return Optional.empty();
    }

    private static void applyPrimary(Path primary, PrepareRequest request) {
        applyUnit(primary, request, new LinkedHashMap<>());
    }

    private static void apply(Path worktree, PrepareRequest request, Map<String, Optional<byte[]>> originals) {
        switch (request.kind()) {
            case SETUP -> applySetup(worktree, request, originals);
            case UNIT -> applyUnit(worktree, request, originals);
            case REMOVAL -> applyRemoval(worktree, request, originals);
        }
    }

    private static void applySetup(Path worktree, PrepareRequest request, Map<String, Optional<byte[]>> originals) {
        for (var path : request.paths()) {
            var source = confined(request.primaryCheckout(), path);
            var target = confined(worktree, path);
            remember(worktree, path, originals);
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

    private static void applyRemoval(Path worktree, PrepareRequest request, Map<String, Optional<byte[]>> originals) {
        for (var path : request.paths()) {
            var target = confined(worktree, path);
            remember(worktree, path, originals);
            try {
                Files.deleteIfExists(target);
            } catch (IOException e) {
                throw new UncheckedIOException("The tracked document cannot be removed: " + path, e);
            }
        }
    }

    private static void applyUnit(Path root, PrepareRequest request, Map<String, Optional<byte[]>> originals) {
        var path = request.paths().getFirst();
        var target = confined(root, path);
        remember(root, path, originals);
        try {
            if (request.unitContent() == null) {
                Files.deleteIfExists(target);
            } else {
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                Files.writeString(target, request.unitContent(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The unit cannot be written: " + path, e);
        }
    }

    private static void remember(Path root, String path, Map<String, Optional<byte[]>> originals) {
        if (originals.containsKey(path)) {
            return;
        }
        var target = confined(root, path);
        try {
            originals.put(path, Files.isRegularFile(target) ? Optional.of(Files.readAllBytes(target))
                    : Optional.empty());
        } catch (IOException e) {
            throw new UncheckedIOException("The target of the change cannot be read: " + path, e);
        }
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

    private static Result refused(String refusal, String detail) {
        return new Result(Outcome.REFUSED, refusal, detail, null, null);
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
