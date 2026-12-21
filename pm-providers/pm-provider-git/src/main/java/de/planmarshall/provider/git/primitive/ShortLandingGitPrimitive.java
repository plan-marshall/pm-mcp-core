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
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Objects;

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
        }
        return new Result(Outcome.LEFT, null, null, null, null);
    }

    private Result prepareWorktree(PrepareRequest request) {
        var primary = request.primaryCheckout();
        var startPoint = baseStartPoint(primary, request.baseBranch());
        if (startPoint == null) {
            return refused(BASE_UNREACHABLE, request.baseBranch());
        }
        var worktree = primary.resolve(WORKTREES)
                .resolve("_short-landing-" + request.kind().name().toLowerCase(Locale.ROOT) + "-"
                        + System.nanoTime())
                .normalize();
        if (!worktree.startsWith(primary)) {
            return refused(PATH_OUTSIDE_SET, worktree.toString());
        }
        try {
            Files.createDirectories(worktree.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The worktree root cannot be prepared under " + WORKTREES, e);
        }
        var pullRequest = LANDING_PULL_REQUEST.equals(request.landing());
        if (pullRequest && (request.branch() == null || request.branch().isBlank())) {
            throw new IllegalArgumentException("A pull-request short landing names the branch to push");
        }
        var added = git.worktreeAdd(WorktreeAddInput.builder()
                .root(primary)
                .path(worktree)
                .branch(pullRequest ? request.branch() : null)
                .createBranch(pullRequest)
                .startPoint(startPoint)
                .build());
        if (!added.isOk()) {
            return refused(BASE_UNREACHABLE, added.outcome().name());
        }
        try {
            apply(worktree, request);
            var committed = git.commit(CommitInput.builder()
                    .root(worktree)
                    .message(request.message())
                    .author(author)
                    .committer(committer)
                    .paths(request.paths())
                    .build());
            if (committed.outcome() == GitOutcome.NOTHING_TO_COMMIT) {
                return refused(NOTHING_TO_LAND, null);
            }
            if (!committed.isOk()) {
                return refused(PUSH_REFUSED, committed.outcome().name());
            }
            var head = committed.value().id();
            var remoteRef = pullRequest ? "refs/heads/" + request.branch()
                    : "refs/heads/" + request.baseBranch();
            var localRef = pullRequest ? "refs/heads/" + request.branch() : head;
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
        } finally {
            removeWorktree(primary, worktree);
        }
    }

    private void removeWorktree(Path primary, Path worktree) {
        if (Files.exists(worktree)) {
            git.worktreeRemove(primary, worktree);
        }
    }

    private String baseStartPoint(Path primary, String baseBranch) {
        var remote = "origin/" + baseBranch;
        if (git.log(primary, remote, 1).isOk()) {
            return remote;
        }
        if (git.log(primary, baseBranch, 1).isOk()) {
            return baseBranch;
        }
        return null;
    }

    private static void apply(Path worktree, PrepareRequest request) {
        switch (request.kind()) {
            case SETUP -> {
                for (var path : request.paths()) {
                    var source = confined(request.primaryCheckout(), path);
                    var target = confined(worktree, path);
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
            case UNIT -> {
                var path = request.paths().getFirst();
                var target = confined(worktree, path);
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
            case REMOVAL -> {
                for (var path : request.paths()) {
                    var target = confined(worktree, path);
                    try {
                        Files.deleteIfExists(target);
                    } catch (IOException e) {
                        throw new UncheckedIOException("The tracked document cannot be removed: " + path, e);
                    }
                }
            }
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
        return resolved;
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
