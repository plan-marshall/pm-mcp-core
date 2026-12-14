/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.forgejo;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.CiProvider;
import de.planmarshall.provider.ci.CodeSearch;
import de.planmarshall.provider.ci.GrantedTarget;
import de.planmarshall.provider.ci.Identity;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.IssueComment;
import de.planmarshall.provider.ci.IssueRef;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.MergeOutcome;
import de.planmarshall.provider.ci.OrganisationRepositories;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.PullRequestClosure;
import de.planmarshall.provider.ci.PullRequestCreation;
import de.planmarshall.provider.ci.PullRequestLookup;
import de.planmarshall.provider.ci.PullRequestObservation;
import de.planmarshall.provider.ci.PullRequestRef;
import de.planmarshall.provider.ci.QueueMembership;
import de.planmarshall.provider.ci.RepositoryFile;
import de.planmarshall.provider.ci.RepositoryLabels;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.ci.RunCancellation;
import de.planmarshall.provider.ci.TokenKind;
import de.planmarshall.provider.ci.UnsupportedOperation;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Result;
import org.jspecify.annotations.Nullable;

/**
 * Forgejo as a CI provider: {@code ci.whoami}, {@code ci.issue-view}, {@code ci.issue-comment}, {@code ci.pr-view} and
 * {@code ci.pr-observe} on the native variant, over the shared HTTP base and {@link ForgejoClient}.
 * <p>
 * The provider is bound to one web origin and one credential. An issue, a pull request or a repository on another
 * origin, or of another forge, is {@link Result.Outcome#REJECTED} before anything is sent.
 * <p>
 * {@code ci.pr-observe} reads the pull request itself (its state, its base, its author and, when merged, its merge
 * commit) and derives {@code behind} from the forge's own fields: {@code true} when the merge base Forgejo reports is
 * not the head commit of the base branch, {@code false} when it is, and {@code null} while Forgejo has not computed
 * {@code mergeable} or {@code merge_base} yet. No compare endpoint is called (module ADR
 * {@code provider-forgejo/001}). Forgejo has no merge queue, so {@code merge_queue_required} is {@code null} and
 * {@code queue_state} is {@code NOT_QUEUED}; Forgejo's auto-merge is scheduled outside the fields this read uses, so it
 * is unobservable through {@code ci.pr-observe} and changes neither value (module ADR {@code provider-forgejo/001}).
 * <p>
 * {@code ci.whoami} reads {@code GET /user} and answers the token kind {@code forgejo_access_token}; Forgejo has no
 * GitHub App, so the identity carries no operator login and the login the read reports is the operator's.
 * <p>
 * Every other operation of the closed list — the merge, the enqueue, the queue membership, the check read, the
 * pull-request creation, body edit, find, close and run cancel of PLAN-PV-03 and PLAN-PV-04, and the four granted reads
 * of PLAN-PV-07 — answers the contract's closed {@link UnsupportedOperation unsupported} value until PLAN-PV-08 maps
 * it: this provider never answers one of them with an empty success or a failure of its own.
 *
 * @since 0.1
 */
public final class ForgejoCiProvider implements CiProvider {

    /** The provider id, equal to the derived fact {@code ci_provider} and the credential key. */
    public static final String PROVIDER_ID = "forgejo";

    /** The web path of an issue of a repository, for the comment URL a consumer shows. */
    @SuppressWarnings("java:S1075") // the forge's fixed web grammar, not a configurable endpoint
    private static final String WEB_ISSUE_PATH = "/issues/";
    /** The web anchor of an issue comment, the forge's own. */
    private static final String COMMENT_ANCHOR = "#issuecomment-";

    private final String origin;
    private final HttpClient http;

    /**
     * @param origin the forge's web origin the provider is bound to
     * @param http   the HTTP base on the {@code /api/v1/} endpoint, authenticated with the credential
     * @throws IllegalArgumentException if the origin is not an https origin without a path
     */
    public ForgejoCiProvider(String origin, HttpClient http) {
        this.origin = RepositoryRef.normaliseOrigin(Objects.requireNonNull(origin, "origin"));
        this.http = Objects.requireNonNull(http, "http");
    }

    @Override
    public String id() {
        return PROVIDER_ID;
    }

    @Override
    public Result<Identity> whoami(@Nullable RepositoryRef repository) {
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        Result<ForgejoClient.UserIdentity> user = client(repository).user();
        if (!user.isOk()) {
            return user.asFailure();
        }
        Result<Map<String, String>> permissions = permissions(repository);
        if (!permissions.isOk()) {
            return permissions.asFailure();
        }
        ForgejoClient.UserIdentity identity = Objects.requireNonNull(user.value());
        return Result.ok(Identity.builder().login(identity.login()).userId(identity.id())
                .tokenKind(TokenKind.FORGEJO_ACCESS_TOKEN).operatorLogin(null)
                .permissions(Objects.requireNonNull(permissions.value())).scopes(List.of()).expiresAt(null)
                .build());
    }

    @Override
    public Result<Issue> issueView(IssueRef issue) {
        Optional<String> refusal = refusalFor(issue.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        return client(issue.repository()).issue(issue.number());
    }

    @Override
    public Result<IssueComment> issueComment(IssueRef issue, String body) {
        Optional<String> refusal = refusalFor(issue.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (body.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "a comment body is never blank");
        }
        RepositoryRef repository = issue.repository();
        Result<String> id = client(repository).issueComment(issue.number(), body);
        if (!id.isOk()) {
            return id.asFailure();
        }
        String commentId = Objects.requireNonNull(id.value());
        return Result.ok(new IssueComment(commentId, repository.origin() + "/" + repository.ownerOrPath() + "/"
                + repository.name() + WEB_ISSUE_PATH + issue.number() + COMMENT_ANCHOR + commentId));
    }

    @Override
    public Result<PullRequest> prView(PullRequestRef pullRequest) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        ForgejoClient client = client(repository);
        Result<ForgejoClient.PullRequestPayload> read = client.pullRequest(pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        ForgejoClient.PullRequestPayload payload = Objects.requireNonNull(read.value());
        Result<ForgejoClient.FilesRead> files = client.pullRequestFiles(pullRequest.number());
        if (!files.isOk()) {
            return afterPullRequestRead(files, "the pull-request file listing is not visible to the credential");
        }
        Result<ForgejoClient.RepositoryView> base = client.repository();
        if (!base.isOk()) {
            return afterPullRequestRead(base, "the repository is not visible to the credential");
        }
        ForgejoClient.RepositoryView baseView = Objects.requireNonNull(base.value());
        ForgejoClient.FilesRead listing = Objects.requireNonNull(files.value());
        Head head = head(payload, baseView);
        return Result.ok(PullRequest.builder().state(payload.state()).title(payload.title()).body(payload.body())
                .author(payload.author())
                .baseBranch(payload.baseBranch()).headBranch(payload.headBranch()).headSha(payload.headSha())
                .headRepositoryRef(head.repositoryRef()).headWritable(head.writable())
                .changedPaths(listing.paths())
                .pathCompleteness(completeness(listing, payload.changedFiles()))
                .build());
    }

    @Override
    public Result<PullRequestObservation> prObserve(PullRequestRef pullRequest) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        Result<ForgejoClient.PullRequestPayload> read = client(repository).pullRequest(pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        ForgejoClient.PullRequestPayload payload = Objects.requireNonNull(read.value());
        return Result.ok(PullRequestObservation.builder().prState(payload.state())
                .baseBranch(payload.baseBranch()).queueState(PullRequestObservation.QueueState.NOT_QUEUED)
                .behind(behindOf(payload).orElse(null)).mergeQueueRequired(null)
                .mergeCommitSha(payload.merged() ? payload.mergeCommitSha() : null)
                .headSha(payload.headSha()).observedAt(Instant.now())
                .build());
    }

    @Override
    public Result<MergeOutcome> merge(PullRequestRef pullRequest, String expectedHeadSha, MergeMethod method) {
        return UnsupportedOperation.of("ci.merge");
    }

    @Override
    public Result<MergeOutcome> enqueue(PullRequestRef pullRequest, String expectedHeadSha) {
        return UnsupportedOperation.of("ci.enqueue");
    }

    @Override
    public Result<QueueMembership> queueMembership(PullRequestRef pullRequest) {
        return UnsupportedOperation.of("ci.queue-membership");
    }

    @Override
    public Result<CheckRuns> checks(RepositoryRef repository, String commitSha) {
        return UnsupportedOperation.of("ci.checks");
    }

    @Override
    public Result<PullRequestCreation.Created> createPullRequest(PullRequestCreation creation) {
        return UnsupportedOperation.of("ci.pr-create");
    }

    @Override
    public Result<PullRequestCreation.Created> editPullRequestBody(PullRequestRef pullRequest, String body) {
        return UnsupportedOperation.of("ci.pr-create");
    }

    @Override
    public Result<PullRequestLookup> findPullRequests(RepositoryRef repository, String headBranch,
            @Nullable String headOwner) {
        return UnsupportedOperation.of("ci.pr-find");
    }

    @Override
    public Result<PullRequestClosure> closePullRequest(PullRequestRef pullRequest, String reason) {
        return UnsupportedOperation.of("ci.pr-close");
    }

    @Override
    public Result<RunCancellation> cancelRun(RepositoryRef repository, String commitSha) {
        return UnsupportedOperation.of("ci.cancel-run");
    }

    @Override
    public Result<OrganisationRepositories> orgRepos(GrantedTarget target) {
        return UnsupportedOperation.of("ci.org-repos");
    }

    @Override
    public Result<CodeSearch> codeSearch(GrantedTarget target, String query) {
        return UnsupportedOperation.of("ci.code-search");
    }

    @Override
    public Result<RepositoryFile> repoFile(GrantedTarget target, String path, String ref) {
        return UnsupportedOperation.of("ci.repo-file");
    }

    @Override
    public Result<RepositoryLabels> labels(GrantedTarget target) {
        return UnsupportedOperation.of("ci.labels");
    }

    /**
     * The three-valued {@code behind} of one pull-request read: {@code null} while Forgejo has not computed the merge
     * base or has not answered whether the pull request is mergeable, {@code true} when the reported merge base is not
     * the head commit of the base branch, and {@code false} when it is (module ADR {@code provider-forgejo/001}).
     *
     * @param payload the pull-request read
     * @return the three-valued {@code behind}
     */
    private static Optional<Boolean> behindOf(ForgejoClient.PullRequestPayload payload) {
        if (payload.mergeable() == null || payload.mergeBase() == null || payload.baseSha() == null) {
            return Optional.empty();
        }
        return Optional.of(!payload.mergeBase().equals(payload.baseSha()));
    }

    /**
     * The head of a pull request and whether the credential can push to it: the addressed repository for a pull request
     * of the repository itself, writable with the {@code push} permission on the head or the base; the fork for a pull
     * request from another repository, writable when the credential may push to the fork itself, or when the pull
     * request allows a maintainer to edit it and the credential may push to the base; none and not writable when the
     * answer carries no head repository, or carries a name that is no repository on this origin (fail closed: an
     * unreadable head is never writable).
     * <p>
     * The repository of the pull request itself is recognised by the forge's own spelling of its full name
     * ({@code baseView.fullName()}), compared case-insensitively with the head's: Forgejo looks a repository up
     * case-insensitively and reports the stored spelling, so a request that named the repository in other case must not
     * read as a fork.
     *
     * @param payload the pull-request read
     * @param baseView the base repository as the credential sees it
     * @return the head
     */
    private Head head(ForgejoClient.PullRequestPayload payload, ForgejoClient.RepositoryView baseView) {
        Optional<String> headName = payload.headRepositoryName();
        if (headName.isEmpty()) {
            return new Head(null, false);
        }
        Optional<RepositoryRef> headRepository = repositoryOf(headName.get());
        if (headRepository.isEmpty()) {
            return new Head(null, false);
        }
        boolean sameRepository = baseView.fullName().equalsIgnoreCase(headName.get());
        boolean writable = Boolean.TRUE.equals(payload.headPush())
                || (baseView.permission().push() && (sameRepository || payload.allowMaintainerEdit()));
        return new Head(headRepository.get(), writable);
    }

    /** The head of a pull request and whether the credential can push to it. */
    private record Head(@Nullable RepositoryRef repositoryRef, boolean writable) {
    }

    /**
     * The completeness of the changed paths: {@code PAGE_CAP} when the local page cap stopped a full page, which comes
     * first because the read then ended before Forgejo's own count could be compared; {@code PROVIDER_RESULT_CAP} when
     * every page was read but the forge listed fewer paths than the pull request reports as changed; {@code COMPLETE}
     * otherwise.
     */
    private static PullRequest.PathCompleteness completeness(ForgejoClient.FilesRead listing,
            @Nullable Integer changedFiles) {
        if (listing.pageCap()) {
            return PullRequest.PathCompleteness.PAGE_CAP;
        }
        Integer total = listing.total() != null ? listing.total() : changedFiles;
        return total != null && listing.paths().size() < total
                ? PullRequest.PathCompleteness.PROVIDER_RESULT_CAP
                : PullRequest.PathCompleteness.COMPLETE;
    }

    /**
     * The failure of a read that follows the pull-request read. The pull request exists, so a {@code 404} of the
     * secondary read is no {@link Result.Outcome#NOT_FOUND}, which means that the pull request does not exist; it is
     * {@link Result.Outcome#FAILED} with a fixed reason that carries no remote text. Every other outcome is kept.
     */
    private static <T, R> Result<R> afterPullRequestRead(Result<T> secondary, String notFoundReason) {
        return secondary.outcome() == Result.Outcome.NOT_FOUND ? Result.of(Result.Outcome.FAILED, notFoundReason)
                : secondary.asFailure();
    }

    /**
     * @param repository the repository the identity reports on, or {@code null}
     * @return the credential's permissions on the repository by their Forgejo names; empty when no repository is named
     */
    private Result<Map<String, String>> permissions(@Nullable RepositoryRef repository) {
        if (repository == null) {
            return Result.ok(Map.of());
        }
        Result<ForgejoClient.RepositoryView> view = client(repository).repository();
        if (!view.isOk()) {
            return view.asFailure();
        }
        ForgejoClient.Permission permission = Objects.requireNonNull(view.value()).permission();
        var byName = new LinkedHashMap<String, String>();
        byName.put("admin", String.valueOf(permission.admin()));
        byName.put("pull", String.valueOf(permission.pull()));
        byName.put("push", String.valueOf(permission.push()));
        return Result.ok(Map.copyOf(byName));
    }

    private Optional<String> refusalFor(@Nullable RepositoryRef repository) {
        if (repository == null
                || (PROVIDER_ID.equals(repository.forge()) && origin.equals(repository.origin()))) {
            return Optional.empty();
        }
        String reason = PROVIDER_ID.equals(repository.forge())
                ? "the repository is on another origin"
                : "the repository is on the forge " + repository.forge();
        return Optional.of(reason);
    }

    /**
     * @param repository the repository the operation addresses, or {@code null} for the identity read alone
     * @return the client of that repository, or the identity-only client when none is named
     */
    private ForgejoClient client(@Nullable RepositoryRef repository) {
        return repository == null ? new ForgejoClient(http)
                : new ForgejoClient(http, repository.ownerOrPath() + "/" + repository.name());
    }

    /**
     * @param fullName a repository's {@code owner/name}
     * @return the repository on this provider's origin; empty when the value is no such pair
     */
    private Optional<RepositoryRef> repositoryOf(String fullName) {
        int slash = fullName.indexOf('/');
        if (slash < 1 || slash == fullName.length() - 1) {
            return Optional.empty();
        }
        try {
            return Optional.of(RepositoryRef.builder().forge(PROVIDER_ID).origin(origin)
                    .ownerOrPath(fullName.substring(0, slash)).name(fullName.substring(slash + 1)).build());
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }
}
