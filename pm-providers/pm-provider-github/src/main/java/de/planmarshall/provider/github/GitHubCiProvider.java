/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.ci.ChangedFile;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.CiProvider;
import de.planmarshall.provider.ci.CodeSearch;
import de.planmarshall.provider.ci.CodeSearchMatch;
import de.planmarshall.provider.ci.GrantedTarget;
import de.planmarshall.provider.ci.Identity;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.IssueComment;
import de.planmarshall.provider.ci.IssueRef;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.MergeOutcome;
import de.planmarshall.provider.ci.MergeRefusal;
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
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.ResponseWithHeaders;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.TokenSource;

/**
 * GitHub as a CI provider: {@code ci.whoami}, {@code ci.issue-view}, {@code ci.issue-comment}, {@code ci.pr-view} and
 * {@code ci.pr-observe} on the native variant, over the shared HTTP base and {@link GitHubClient}.
 * <p>
 * {@code ci.pr-observe} reads the pull request through the GraphQL observation document — the REST read carries
 * neither GitHub's merge state nor its queue entry — and the base branch's rules through the branch-rules REST read.
 * {@code behind} is the merge state three-valued ({@code BEHIND} is {@code true}, {@code UNKNOWN} is {@code null}, the
 * rest {@code false}); a base branch whose rules the credential may not read is {@code merge_queue_required} {@code
 * null}, and a pull request with no queue entry on such a base is {@code queue_state} {@code UNOBSERVABLE}, because no
 * field of the pull request reports an ejection.
 * <p>
 * {@code ci.pr-view} reads the pull request, its changed files and, where it decides the answer, the {@code push}
 * fact of the repository, for every state: {@code closed} with {@code merged: true} is
 * {@link PullRequest.State#MERGED}. The head is writable for a head in the base repository when the credential can
 * push there; for a fork head when the author allows maintainer edits and the credential can push to the base; never
 * for a head repository GitHub no longer knows, nor for a repository whose {@code push} fact the credential cannot
 * read ({@code 404}). An App provider reads the {@code push} fact with the user access token, the credential that
 * authors the writes; a token provider with its own token. Once the pull request has been read, a {@code 404} of its
 * changed files is {@link de.planmarshall.provider.http.Result.Outcome#FAILED}, never {@code NOT_FOUND}, which says
 * that the pull request does not exist. The changed-path list is
 * {@link PullRequest.PathCompleteness#PAGE_CAP} when the page cap cut it, and
 * {@link PullRequest.PathCompleteness#PROVIDER_RESULT_CAP} when every page was read but GitHub listed fewer files
 * than the pull request changes.
 * <p>
 * A provider is bound to one web origin and one credential. A personal access token acts with its own user and
 * reports its kind from the token prefix and its expiry from the {@code github-authentication-token-expiration}
 * response header, read in the {@code yyyy-MM-dd HH:mm:ss z} form and in the ISO and offset forms of the same
 * instant; a header the adapter cannot read is reported as no expiry, never as an error. A GitHub App acts with two
 * identities, its bot identity and the operator whose user access token authors the writes.
 *
 * @since 0.1
 */
public final class GitHubCiProvider implements CiProvider, AutoCloseable {

    /** The provider id, equal to the derived fact {@code ci_provider} and the credential key. */
    public static final String PROVIDER_ID = "github";

    /** The message of a required pull-request repository, the parameter name the null contract names. */
    private static final String REPOSITORY = "repository";
    private static final String ORGANISATION = "organisation";
    /** The reason of a {@code 404} of the files read after the pull request was read. */
    private static final String FILES_UNAVAILABLE =
            "the changed-files read of the pull request answered not found";
    /** The statuses with which GitHub refuses a merge or an enqueue and whose body the follow-up read decides. */
    private static final Set<Integer> AMBIGUOUS_REFUSAL_STATUSES = Set.of(405, 422);
    private static final Set<String> DISALLOWED_OPERATORS = Set.of("OR", "NOT");
    private static final Set<String> DISALLOWED_QUALIFIERS = Set.of("org", "repo", "user");
    /** The refusal texts with which GitHub answers that the head moved since the barrier evaluated it. */
    private static final List<String> HEAD_MOVED_MARKERS =
            List.of("head branch was modified", "expected head oid");
    private static final String TOKEN_HEADER_PREFIX_FINE_GRAINED = "github_pat_";
    private static final String TOKEN_HEADER_PREFIX_CLASSIC = "ghp_";
    private static final String SCOPES_HEADER = "x-oauth-scopes";
    private static final String EXPIRY_HEADER = "github-authentication-token-expiration";
    private static final DateTimeFormatter GITHUB_EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss z", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT);
    private static final List<DateTimeFormatter> GITHUB_OFFSET_FORMATS = List.of(
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss xx", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss xxx", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxx", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxxx", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT));

    private record InstallationKey(String owner, @Nullable String repository) {
    }

    private record GrantedClientKey(String owner, @Nullable String repository, GitHubOperation operation) {
    }

    private record GrantedTokenClient(AtomicReference<String> bearerToken, HttpClient http, GitHubClient client) {
    }

    private final String origin;
    private final HttpClient http;
    private final GitHubClient client;
    @Nullable
    private final TokenSource tokens;
    @Nullable
    private final GitHubClient appClient;
    @Nullable
    private final HttpClient userHttp;
    @Nullable
    private final InstallationTokens installationTokens;
    private final Map<InstallationKey, Long> grantedInstallations = new ConcurrentHashMap<>();
    private final Map<GrantedClientKey, GrantedTokenClient> grantedClients = new ConcurrentHashMap<>();

    private GitHubCiProvider(String origin, HttpClient http, GitHubClient client, @Nullable TokenSource tokens,
            @Nullable GitHubClient appClient, @Nullable HttpClient userHttp,
            @Nullable InstallationTokens installationTokens) {
        this.origin = RepositoryRef.normaliseOrigin(Objects.requireNonNull(origin, "origin"));
        this.http = Objects.requireNonNull(http, "http");
        this.client = Objects.requireNonNull(client, "client");
        this.tokens = tokens;
        this.appClient = appClient;
        this.userHttp = userHttp;
        this.installationTokens = installationTokens;
    }

    /**
     * A provider acting with a personal access token or another token credential.
     *
     * @param origin the forge's web origin the provider is bound to
     * @param http   the HTTP base on the API origin, authenticated with the token
     * @param tokens the token source, read to name the token kind
     * @return the provider
     * @throws IllegalArgumentException if the origin is not an https origin without a path
     */
    public static GitHubCiProvider forToken(String origin, HttpClient http, TokenSource tokens) {
        return new GitHubCiProvider(origin, http, new GitHubClient(http, GitHubClient.GRAPHQL_PATH),
                Objects.requireNonNull(tokens, "tokens"), null, null, null);
    }

    /**
     * A provider acting as a GitHub App: the App JWT for its own identity and the user access token for the
     * operator's login and for every write. Without {@link InstallationTokens}, granted reads are refused rather than
     * served by the repository installation token.
     *
     * @param origin    the forge's web origin the provider is bound to
     * @param http      the HTTP base on the API origin, authenticated with an installation token for the reads
     * @param appClient the GitHub client on the App-JWT-authenticated API
     * @param userHttp  the HTTP base authenticated with the user access token
     * @return the provider
     * @throws IllegalArgumentException if the origin is not an https origin without a path
     */
    public static GitHubCiProvider forApp(String origin, HttpClient http, GitHubClient appClient, HttpClient userHttp) {
        return forApp(origin, http, appClient, userHttp, null);
    }

    /**
     * A provider acting as a GitHub App with an {@link InstallationTokens} minter for organisation-scoped granted
     * reads, the App JWT for installation lookups and its own identity, and the user access token for writes.
     *
     * @param origin             the forge's web origin the provider is bound to
     * @param http               the HTTP base on the API origin, authenticated with a repository installation token
     * @param appClient          the GitHub client on the App-JWT-authenticated API
     * @param userHttp           the HTTP base authenticated with the user access token
     * @param installationTokens minter for organisation-scoped tokens of granted reads, or {@code null} when none
     * @return the provider
     * @throws IllegalArgumentException if the origin is not an https origin without a path
     */
    public static GitHubCiProvider forApp(String origin, HttpClient http, GitHubClient appClient, HttpClient userHttp,
            @Nullable InstallationTokens installationTokens) {
        return new GitHubCiProvider(origin, http, new GitHubClient(http, GitHubClient.GRAPHQL_PATH), null,
                appClient, userHttp, installationTokens);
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
        return appClient == null ? tokenIdentity(repository) : appIdentity(repository);
    }

    @Override
    public Result<Issue> issueView(IssueRef issue) {
        Optional<String> refusal = refusalFor(issue);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        Result<GitHubClient.IssuePayload> payload = client.issue(issue.repository().ownerOrPath(),
                issue.repository().name(), issue.number());
        if (!payload.isOk()) {
            return payload.asFailure();
        }
        var read = Objects.requireNonNull(payload.value());
        return read.pullRequest() ? Result.of(Result.Outcome.REJECTED, "is a pull request")
                : Result.ok(read.issue());
    }

    @Override
    public Result<IssueComment> issueComment(IssueRef issue, String body) {
        Optional<String> refusal = refusalFor(issue);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (body.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "a comment body is never blank");
        }
        RepositoryRef repository = issue.repository();
        GitHubClient reader = userClient();
        // the guard needs the pull_request member alone; the issue's other fields do not decide the comment (ADR
        // provider-ci/011)
        Result<Boolean> pullRequest = reader.isPullRequest(repository.ownerOrPath(), repository.name(),
                issue.number());
        if (!pullRequest.isOk()) {
            return pullRequest.asFailure();
        }
        if (Boolean.TRUE.equals(pullRequest.value())) {
            return Result.of(Result.Outcome.REJECTED, "is a pull request");
        }
        Result<String> id = reader.postComment(repository.ownerOrPath(), repository.name(), issue.number(), body);
        if (!id.isOk()) {
            return id.asFailure();
        }
        String commentId = Objects.requireNonNull(id.value());
        return Result.ok(new IssueComment(commentId, repository.origin() + "/" + repository.ownerOrPath() + "/"
                + repository.name() + "/issues/" + issue.number() + "#issuecomment-" + commentId));
    }

    @Override
    public Result<PullRequest> prView(PullRequestRef pullRequest) {
        // a pull-request reference always carries its repository; refusalFor also accepts the absent one of whoami
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository(), REPOSITORY);
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        String owner = repository.ownerOrPath();
        String name = repository.name();
        Result<GitHubClient.PullRequestPayload> read = client.pullRequest(owner, name, pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitHubClient.PullRequestPayload payload = Objects.requireNonNull(read.value());
        Result<List<ChangedFile>> files = client.pullRequestFiles(owner, name, pullRequest.number());
        if (!files.isOk()) {
            // the pull request exists, so a 404 of its files is no NOT_FOUND: it names a missing pull request
            return files.outcome() == Result.Outcome.NOT_FOUND
                    ? Result.of(Result.Outcome.FAILED, FILES_UNAVAILABLE)
                    : files.asFailure();
        }
        // The head repository names come from the response; they are validated as plain path segments before they
        // address a request, and the refusal names no remote text.
        Optional<RepositoryRef> head;
        try {
            head = payload.headRepository().map(headRepository -> RepositoryRef.builder()
                    .forge(PROVIDER_ID)
                    .origin(origin)
                    .ownerOrPath(headRepository.owner())
                    .name(headRepository.name())
                    .build());
        } catch (IllegalArgumentException _) {
            return Result.of(Result.Outcome.FAILED, "the head repository is no repository name");
        }
        Result<Boolean> writable = headWritable(repository, payload);
        if (!writable.isOk()) {
            return writable.asFailure();
        }
        List<ChangedFile> changed = Objects.requireNonNull(files.value());
        return Result.ok(PullRequest.builder().state(payload.state()).title(payload.title()).body(payload.body())
                .author(payload.author())
                .baseBranch(payload.baseBranch()).headBranch(payload.headBranch()).headSha(payload.headSha())
                .headRepositoryRef(head.orElse(null)).headWritable(Objects.requireNonNull(writable.value()))
                .changedPaths(ChangedFile.paths(changed)).pathCompleteness(completeness(files.complete(), changed,
                payload.changedFiles()))
                .build());
    }

    @Override
    public Result<PullRequestObservation> prObserve(PullRequestRef pullRequest) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository(), REPOSITORY);
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        String owner = repository.ownerOrPath();
        String name = repository.name();
        Result<GitHubClient.ObservationPayload> read = client.pullRequestObservation(owner, name,
                pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitHubClient.ObservationPayload payload = Objects.requireNonNull(read.value());
        Result<GitHubClient.BranchRules> rules = client.branchRules(owner, name, payload.baseBranch());
        if (!rules.isOk()) {
            return rules.asFailure();
        }
        @Nullable Boolean queueRequired = mergeQueueRequired(rules.value());
        return Result.ok(PullRequestObservation.builder().prState(payload.state())
                .baseBranch(payload.baseBranch()).queueState(queueState(payload, queueRequired))
                .behind(behindOf(payload.mergeStateStatus())).mergeQueueRequired(queueRequired)
                .mergeCommitSha(payload.mergeCommitSha()).headSha(payload.headSha()).observedAt(Instant.now())
                .build());
    }

    @Override
    public Result<MergeOutcome> merge(PullRequestRef pullRequest, String expectedHeadSha, MergeMethod method) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository(), REPOSITORY);
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (expectedHeadSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the expected head is never blank");
        }
        String owner = repository.ownerOrPath();
        String name = repository.name();
        // the write credential is the user access token of an App, the token of a token provider otherwise
        Result<GitHubClient.WriteAnswer> answer = userClient().merge(owner, name, pullRequest.number(),
                expectedHeadSha, method);
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        return Result.ok(outcomeOf(answer.value(), owner, name, pullRequest.number(), expectedHeadSha));
    }

    @Override
    public Result<MergeOutcome> enqueue(PullRequestRef pullRequest, String expectedHeadSha) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository(), REPOSITORY);
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (expectedHeadSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the expected head is never blank");
        }
        String owner = repository.ownerOrPath();
        String name = repository.name();
        // enqueue needs the pull request's GraphQL node id, which the REST read carries as node_id
        Result<GitHubClient.PullRequestPayload> read = client.pullRequest(owner, name, pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        @Nullable String nodeId = Objects.requireNonNull(read.value()).nodeId();
        if (nodeId == null || nodeId.isBlank()) {
            return Result.of(Result.Outcome.FAILED, "the pull request answer carries no node id");
        }
        Result<GitHubClient.WriteAnswer> answer = userClient().enqueue(nodeId, expectedHeadSha);
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        if (answer.value() instanceof GitHubClient.WriteAnswer.Refused(var status, var reason)) {
            return Result.ok(refusedOutcome(status, reason, owner, name, pullRequest.number(), expectedHeadSha));
        }
        // the accepted call is never the answer: the membership read counts the enqueue, and a moved head read none
        Result<QueueMembership> membership = queueMembership(pullRequest);
        return Result.ok(membership.isOk() && Objects.requireNonNull(membership.value()).queued()
                ? MergeOutcome.enqueued() : MergeOutcome.enqueuedIndeterminate());
    }

    @Override
    public Result<QueueMembership> queueMembership(PullRequestRef pullRequest) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository(), REPOSITORY);
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        String owner = repository.ownerOrPath();
        String name = repository.name();
        Result<GitHubClient.PullRequestPayload> read = client.pullRequest(owner, name, pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        return client.mergeQueueEntries(owner, name, Objects.requireNonNull(read.value()).baseBranch(),
                pullRequest.number());
    }

    @Override
    public Result<CheckRuns> checks(RepositoryRef repository, String commitSha) {
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (commitSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the commit is never blank");
        }
        // the check read is a read of the installation token, narrowed to the check read's permission set
        return client.checks(repository.ownerOrPath(), repository.name(), commitSha);
    }

    @Override
    public Result<PullRequestCreation.Created> createPullRequest(PullRequestCreation creation) {
        Optional<String> refusal = refusalFor(creation.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        RepositoryRef repository = creation.repository();
        // every write runs with the user access token
        Result<GitHubClient.CreatedPayload> answer = userClient().createPullRequest(repository.ownerOrPath(),
                repository.name(), creation.headBranch(), creation.baseBranch(), creation.title(), creation.body(),
                creation.draft());
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        return Result.ok(created(repository, Objects.requireNonNull(answer.value())));
    }

    @Override
    public Result<PullRequestCreation.Created> editPullRequestBody(PullRequestRef pullRequest, String body) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository(), REPOSITORY);
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        Result<GitHubClient.CreatedPayload> answer = userClient().editPullRequestBody(repository.ownerOrPath(),
                repository.name(), pullRequest.number(), body);
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        return Result.ok(created(repository, Objects.requireNonNull(answer.value())));
    }

    @Override
    public Result<PullRequestLookup> findPullRequests(RepositoryRef repository, String headBranch,
            @Nullable String headOwner) {
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (headBranch.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the head branch is never blank");
        }
        String owner = headOwner == null || headOwner.isBlank() ? repository.ownerOrPath() : headOwner;
        Result<List<GitHubClient.PullRequestRow>> rows = client.pullRequests(repository.ownerOrPath(),
                repository.name(), owner, headBranch);
        if (!rows.isOk()) {
            return rows.asFailure();
        }
        var entries = Objects.requireNonNull(rows.value()).stream()
                .map(row -> new PullRequestLookup.Entry(new PullRequestRef(repository, row.number()), row.state()))
                .toList();
        var lookup = new PullRequestLookup(entries, rows.complete());
        return Result.ok(lookup, lookup.complete());
    }

    @Override
    public Result<PullRequestClosure> closePullRequest(PullRequestRef pullRequest, String reason) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository(), REPOSITORY);
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (reason.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the reason is never blank");
        }
        String owner = repository.ownerOrPath();
        String name = repository.name();
        GitHubClient writer = userClient();
        // a retry reads the state first, so it posts no second comment when closed or when a marked comment exists
        Result<PullRequest.State> state = writer.pullRequestState(owner, name, pullRequest.number());
        if (!state.isOk()) {
            return state.asFailure();
        }
        return switch (Objects.requireNonNull(state.value())) {
            case MERGED -> Result.of(Result.Outcome.REJECTED, "is merged");
            case CLOSED -> Result.ok(PullRequestClosure.alreadyClosed());
            case OPEN -> commentThenClose(writer, owner, name, pullRequest.number(), reason);
        };
    }

    private static Result<PullRequestClosure> commentThenClose(GitHubClient writer, String owner, String name,
            int number, String reason) {
        Result<List<GitHubClient.CommentRow>> existing = writer.issueComments(owner, name, number);
        if (!existing.isOk()) {
            return existing.asFailure();
        }
        Optional<String> existingId = Objects.requireNonNull(existing.value()).stream()
                .filter(row -> PullRequestClosure.matchesCloseReason(row.body(), reason))
                .map(GitHubClient.CommentRow::id)
                .findFirst();
        String commentId;
        if (existingId.isPresent()) {
            commentId = existingId.get();
        } else {
            Result<String> comment = writer.postComment(owner, name, number,
                    PullRequestClosure.markedReason(reason));
            if (!comment.isOk()) {
                return comment.asFailure();
            }
            commentId = Objects.requireNonNull(comment.value());
        }
        Result<Boolean> close = writer.closePullRequest(owner, name, number);
        return close.isOk() ? Result.ok(PullRequestClosure.closed(commentId))
                : Result.ok(PullRequestClosure.commentPostedCloseFailed(commentId));
    }

    @Override
    public Result<RunCancellation> cancelRun(RepositoryRef repository, String commitSha) {
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (commitSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the commit is never blank");
        }
        String owner = repository.ownerOrPath();
        String name = repository.name();
        GitHubClient writer = userClient();
        Result<List<GitHubClient.RunEntry>> runs = writer.workflowRuns(owner, name, commitSha);
        if (!runs.isOk()) {
            return runs.asFailure();
        }
        if (!runs.complete()) {
            // a cut list would miss runs of the head: fail closed rather than cancel a part of them
            return Result.of(Result.Outcome.FAILED, "the workflow-run read reached its page cap");
        }
        var cancelled = new ArrayList<RunCancellation.Run>();
        var finished = new ArrayList<RunCancellation.Run>();
        var uncancelled = new ArrayList<RunCancellation.Uncancelled>();
        for (GitHubClient.RunEntry entry : Objects.requireNonNull(runs.value())) {
            if (commitSha.equals(entry.headSha())) {
                cancelOne(writer, owner, name, entry, cancelled, finished, uncancelled);
            }
        }
        return Result.ok(new RunCancellation(cancelled, finished, uncancelled));
    }

    private static void cancelOne(GitHubClient writer, String owner, String name, GitHubClient.RunEntry entry,
            List<RunCancellation.Run> cancelled, List<RunCancellation.Run> finished,
            List<RunCancellation.Uncancelled> uncancelled) {
        var run = new RunCancellation.Run(entry.id(), entry.name());
        if ("completed".equals(entry.status())) {
            finished.add(run);
            return;
        }
        Result<Boolean> cancel = writer.cancelRun(owner, name, entry.id());
        if (cancel.isOk()) {
            cancelled.add(run);
        } else {
            uncancelled.add(new RunCancellation.Uncancelled(entry.id(), entry.name(), cancel.detail()));
        }
    }

    @Override
    public Result<OrganisationRepositories> orgRepos(GrantedTarget target) {
        Optional<String> refusal = organisationRefusal(target);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        String organisation = ((GrantedTarget.Organisation) target).name();
        Result<GitHubClient> readClient = grantedClient(organisation, null, GitHubOperation.GRANTED_READ);
        if (!readClient.isOk()) {
            return readClient.asFailure();
        }
        Result<GitHubClient.OrganisationRead> read = Objects.requireNonNull(readClient.value())
                .organisationRepositories(organisation);
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitHubClient.OrganisationRead page = Objects.requireNonNull(read.value());
        var repositories = new ArrayList<RepositoryRef>();
        for (GitHubClient.RepositorySlug slug : page.repositories()) {
            Result<RepositoryRef> repository = repositoryOf(slug);
            if (!repository.isOk()) {
                return repository.asFailure();
            }
            repositories.add(Objects.requireNonNull(repository.value()));
        }
        var result = new OrganisationRepositories(repositories, page.completeness());
        return Result.ok(result, result.completeness().complete());
    }

    @Override
    public Result<CodeSearch> codeSearch(GrantedTarget target, String query) {
        Optional<String> refusal = organisationRefusal(target);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (query.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the search text is never blank");
        }
        Optional<String> qualifier = queryRefusal(query);
        if (qualifier.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, qualifier.get());
        }
        // the organisation qualifier is the provider's, so the search cannot leave the granted target
        String organisation = ((GrantedTarget.Organisation) target).name();
        Result<GitHubClient> readClient = grantedClient(organisation, null, GitHubOperation.GRANTED_READ);
        if (!readClient.isOk()) {
            return readClient.asFailure();
        }
        Result<GitHubClient.SearchAnswer> read = Objects.requireNonNull(readClient.value())
                .codeSearch(query + " org:" + organisation);
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitHubClient.SearchAnswer answer = Objects.requireNonNull(read.value());
        var matches = new ArrayList<CodeSearchMatch>();
        for (GitHubClient.SearchHit hit : answer.hits()) {
            Result<RepositoryRef> repository = repositoryOf(new GitHubClient.RepositorySlug(hit.owner(), hit.name()));
            if (!repository.isOk()) {
                return repository.asFailure();
            }
            matches.add(new CodeSearchMatch(Objects.requireNonNull(repository.value()), hit.path(), hit.excerpt()));
        }
        var result = new CodeSearch(matches, answer.completeness());
        return Result.ok(result, result.completeness().complete());
    }

    @Override
    public Result<RepositoryFile> repoFile(GrantedTarget target, String path, String ref) {
        Result<RepositoryRef> repository = oneRepository(target);
        if (!repository.isOk()) {
            return repository.asFailure();
        }
        Optional<String> refusal = RepositoryFile.readRefusal(path, ref);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        RepositoryRef addressed = Objects.requireNonNull(repository.value());
        Result<GitHubClient> readClient = grantedClient(addressed.ownerOrPath(), addressed.name(),
                GitHubOperation.GRANTED_READ);
        if (!readClient.isOk()) {
            return readClient.asFailure();
        }
        return Objects.requireNonNull(readClient.value()).repositoryFile(addressed.ownerOrPath(), addressed.name(),
                path, ref);
    }

    @Override
    public Result<RepositoryLabels> labels(GrantedTarget target) {
        Result<RepositoryRef> repository = oneRepository(target);
        if (!repository.isOk()) {
            return repository.asFailure();
        }
        RepositoryRef addressed = Objects.requireNonNull(repository.value());
        Result<GitHubClient> readClient = grantedClient(addressed.ownerOrPath(), addressed.name(),
                GitHubOperation.LABELS_READ);
        if (!readClient.isOk()) {
            return readClient.asFailure();
        }
        return Objects.requireNonNull(readClient.value()).labels(addressed.ownerOrPath(), addressed.name());
    }

    private Result<GitHubClient> grantedClient(String owner, @Nullable String repository, GitHubOperation operation) {
        if (appClient == null) {
            return Result.ok(client);
        }
        if (installationTokens == null) {
            return Result.of(Result.Outcome.REJECTED, "the App has no organisation installation");
        }
        var target = new InstallationKey(owner, repository);
        Result<Long> installationId = installationIdFor(target);
        if (!installationId.isOk()) {
            return installationId.asFailure();
        }
        Result<InstallationTokens.InstallationToken> minted = mintGrantedTokenWithRetry(target,
                Objects.requireNonNull(installationId.value()), repository, operation);
        if (!minted.isOk()) {
            return minted.asFailure();
        }
        String token = Objects.requireNonNull(minted.value()).token();
        GrantedTokenClient cached = grantedClients.computeIfAbsent(new GrantedClientKey(owner, repository, operation),
                _ -> newGrantedClient(token));
        cached.bearerToken().set(token);
        return Result.ok(cached.client());
    }

    private Result<InstallationTokens.InstallationToken> mintGrantedTokenWithRetry(InstallationKey target,
            long initialInstallationId, @Nullable String repository, GitHubOperation operation) {
        Result<InstallationTokens.InstallationToken> minted = mintGrantedToken(initialInstallationId, repository,
                operation);
        if (minted.outcome() != Result.Outcome.NOT_FOUND) {
            return minted;
        }
        // Only invalidate when minting reports a retired installation; rate limits and transient errors keep the cache.
        grantedInstallations.remove(target, initialInstallationId);
        Result<Long> refreshed = installationIdFor(target);
        if (!refreshed.isOk()) {
            return refreshed.asFailure();
        }
        return mintGrantedToken(Objects.requireNonNull(refreshed.value()), repository, operation);
    }

    private Result<InstallationTokens.InstallationToken> mintGrantedToken(long installationId,
            @Nullable String repository, GitHubOperation operation) {
        InstallationTokens minter = Objects.requireNonNull(installationTokens);
        return repository == null
                ? minter.organisationToken(installationId, operation)
                : minter.token(installationId, repository, operation);
    }

    private GrantedTokenClient newGrantedClient(String initialToken) {
        var bearerToken = new AtomicReference<>(initialToken);
        var scopedHttp = new HttpClient(http.endpoint(), () -> Optional.of(bearerToken.get()),
                InstallationTokens.HEADERS);
        return new GrantedTokenClient(bearerToken, scopedHttp,
                new GitHubClient(scopedHttp, GitHubClient.GRAPHQL_PATH, true));
    }

    @Override
    public void close() {
        grantedClients.values().forEach(entry -> entry.http().close());
        grantedClients.clear();
    }

    private Result<Long> installationIdFor(InstallationKey target) {
        Long cached = grantedInstallations.get(target);
        if (cached != null) {
            return Result.ok(cached);
        }
        GitHubClient lookupClient = Objects.requireNonNull(appClient);
        Result<Long> lookup = target.repository() == null
                ? lookupClient.organisationInstallationId(target.owner())
                : lookupClient.repositoryInstallationId(target.owner(), target.repository());
        if (lookup.isOk()) {
            long id = Objects.requireNonNull(lookup.value());
            grantedInstallations.putIfAbsent(target, id);
            return Result.ok(id);
        }
        if (lookup.outcome() == Result.Outcome.NOT_FOUND) {
            String scope = target.repository() == null ? ORGANISATION : REPOSITORY;
            return Result.of(Result.Outcome.REJECTED, "the App has no installation for the " + scope);
        }
        return lookup.asFailure();
    }

    /**
     * @param target a granted target
     * @return the reason an organisation read refuses it; empty for an organisation
     */
    private static Optional<String> organisationRefusal(GrantedTarget target) {
        if (!(target instanceof GrantedTarget.Organisation organisation)) {
            return Optional.of("the read names an organisation, not one repository");
        }
        return organisation.name().contains("/") ? Optional.of("a GitHub organisation is one name")
                : Optional.empty();
    }

    /**
     * Allow-lists a caller's granted search query: only plain terms and balanced double-quoted phrases are permitted,
     * with no parentheses, no {@code OR} or {@code NOT} boolean operators, no backslash escapes and no {@code org:},
     * {@code repo:} or {@code user:} qualifiers, so GitHub's query precedence cannot escape or swallow the appended
     * organisation qualifier (module ADR {@code provider-github/001}).
     *
     * @param query the search text
     * @return the reason the query is refused; empty when the query fits the allow-list
     */
    private static Optional<String> queryRefusal(String query) {
        int index = skipWhitespace(query, 0);
        while (index < query.length()) {
            int next = nextAllowedTokenEnd(query, index);
            if (next < 0) {
                return Optional.of(query.charAt(index) == '"'
                        ? "the query carries an unclosed or malformed quote"
                        : "the query carries no grouping, operator or scope qualifier of its own");
            }
            index = skipWhitespace(query, next);
        }
        return Optional.empty();
    }

    private static int skipWhitespace(String text, int start) {
        int index = start;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    private static int nextAllowedTokenEnd(String query, int index) {
        if (query.charAt(index) == '"') {
            return quotedPhraseEnd(query, index);
        }
        int end = index;
        while (end < query.length() && !Character.isWhitespace(query.charAt(end))) {
            end++;
        }
        return isAllowedPlainTerm(query.substring(index, end)) ? end : -1;
    }

    private static int quotedPhraseEnd(String query, int start) {
        int close = query.indexOf('"', start + 1);
        if (close <= start + 1) {
            return -1;
        }
        if (close + 1 < query.length() && !Character.isWhitespace(query.charAt(close + 1))) {
            return -1;
        }
        return query.substring(start + 1, close).indexOf('\\') >= 0 ? -1 : close + 1;
    }

    private static boolean isAllowedPlainTerm(String token) {
        if (token.indexOf('"') >= 0 || token.indexOf('(') >= 0 || token.indexOf(')') >= 0
                || token.indexOf('\\') >= 0) {
            return false;
        }
        if (DISALLOWED_OPERATORS.contains(token.toUpperCase(Locale.ROOT))) {
            return false;
        }
        int colon = token.indexOf(':');
        if (colon > 0) {
            String prefix = token.substring(0, colon).toLowerCase(Locale.ROOT);
            while (!prefix.isEmpty()
                    && (prefix.charAt(0) == '-' || prefix.charAt(0) == '+' || prefix.charAt(0) == '!')) {
                prefix = prefix.substring(1);
            }
            return !DISALLOWED_QUALIFIERS.contains(prefix);
        }
        return true;
    }

    /**
     * @param target a granted target
     * @return the repository of a repository read, or the refusal of a target that is no repository of this provider
     */
    private Result<RepositoryRef> oneRepository(GrantedTarget target) {
        if (target instanceof GrantedTarget.Repository(RepositoryRef repository)) {
            Optional<String> refusal = refusalFor(repository);
            return refusal.isPresent() ? Result.of(Result.Outcome.REJECTED, refusal.get())
                    : Result.ok(repository);
        }
        return Result.of(Result.Outcome.REJECTED, "the read names one repository, not an organisation");
    }

    /**
     * @param slug a repository GitHub named
     * @return the repository reference of this provider's forge and origin; {@code FAILED} when the names are no
     *         repository path
     */
    private Result<RepositoryRef> repositoryOf(GitHubClient.RepositorySlug slug) {
        try {
            return Result.ok(RepositoryRef.builder().forge(PROVIDER_ID).origin(origin)
                    .ownerOrPath(slug.owner()).name(slug.name()).build());
        } catch (IllegalArgumentException _) {
            return Result.of(Result.Outcome.FAILED, "a read named no repository path");
        }
    }

    private static PullRequestCreation.Created created(RepositoryRef repository, GitHubClient.CreatedPayload payload) {
        return new PullRequestCreation.Created(new PullRequestRef(repository, payload.number()), payload.url());
    }

    private MergeOutcome outcomeOf(GitHubClient.WriteAnswer answer, String owner, String name, int number,
            String expectedHeadSha) {
        return switch (answer) {
            case GitHubClient.WriteAnswer.Accepted(var commit) -> MergeOutcome.accepted(commit);
            case GitHubClient.WriteAnswer.Refused(var status, var reason) ->
                refusedOutcome(status, reason, owner, name, number, expectedHeadSha);
        };
    }

    /**
     * Classifies a refused write: the moved-head fast path first ({@code 409} or one of the marker texts), then the
     * forge's table row, then one follow-up observation read for an ambiguous status or a GraphQL enqueue refusal
     * (status {@code 0}). A status-{@code 0} refusal whose observation reports a head other than the expected head is
     * a moved head; a failed read and no marker is {@link MergeRefusal#UNKNOWN}.
     */
    private MergeOutcome refusedOutcome(int status, String reason, String owner, String name, int number,
            String expectedHeadSha) {
        if (headMoved(status, reason)) {
            return MergeOutcome.headMoved();
        }
        Optional<MergeRefusal> row = MergeRefusal.bySignature(PROVIDER_ID, status, reason);
        if (row.isPresent()) {
            return MergeOutcome.notMergeable(row.get());
        }
        if (!AMBIGUOUS_REFUSAL_STATUSES.contains(status) && status != 0) {
            return MergeOutcome.notMergeable(MergeRefusal.UNKNOWN);
        }
        Result<GitHubClient.ObservationPayload> observation = client.pullRequestObservation(owner, name, number);
        if (!observation.isOk()) {
            return MergeOutcome.notMergeable(MergeRefusal.UNKNOWN);
        }
        GitHubClient.ObservationPayload payload = Objects.requireNonNull(observation.value());
        if (status == 0 && !expectedHeadSha.equals(payload.headSha())) {
            return MergeOutcome.headMoved();
        }
        return MergeOutcome.notMergeable(refusalOf(payload));
    }

    private static boolean headMoved(int status, String reason) {
        if (status == 409) {
            return true;
        }
        String lowered = reason.toLowerCase(Locale.ROOT);
        return HEAD_MOVED_MARKERS.stream().anyMatch(lowered::contains);
    }

    /**
     * The refusal the follow-up read yields: the pull request's state decides {@code closed} and {@code merged}, and
     * GitHub's merge state the rest. {@code UNSTABLE} is read as {@code checks_failed} and {@code HAS_HOOKS} as
     * {@code blocked}; a {@code BLOCKED} state is read from the review decision and the REQUIRED checks of the head:
     * {@code REVIEW_REQUIRED} is {@code review_required}, a required pending or expected check is
     * {@code checks_pending}, a required failed or errored check is {@code checks_failed}, and anything else — a
     * non-required check, no required check, or a source that does not name the required checks — is
     * {@code blocked}. A state the mapping does not recognise is {@code unknown}.
     */
    private static MergeRefusal refusalOf(GitHubClient.ObservationPayload payload) {
        if (payload.state() == PullRequest.State.CLOSED) {
            return MergeRefusal.CLOSED;
        }
        if (payload.state() == PullRequest.State.MERGED) {
            return MergeRefusal.MERGED;
        }
        @Nullable String mergeState = payload.mergeStateStatus();
        if (mergeState == null) {
            return MergeRefusal.UNKNOWN;
        }
        return switch (mergeState) {
            case "BEHIND" -> MergeRefusal.BEHIND;
            case "DIRTY" -> MergeRefusal.CONFLICT;
            case "DRAFT" -> MergeRefusal.DRAFT;
            case "BLOCKED" -> blockedRefusal(payload);
            case "UNSTABLE" -> MergeRefusal.CHECKS_FAILED;
            case "HAS_HOOKS" -> MergeRefusal.BLOCKED;
            default -> MergeRefusal.UNKNOWN;
        };
    }

    /**
     * The refusal of a {@code BLOCKED} pull request: {@code review_required} when {@code reviewDecision} is
     * {@code REVIEW_REQUIRED}, {@code checks_pending} only when a required check of the head is pending or expected,
     * {@code checks_failed} only
     * when a required check failed or errored, and {@code blocked} otherwise. A source that does not name the required
     * checks leaves the answer {@code blocked}, never {@code checks_pending} or {@code checks_failed}.
     *
     * @param payload the follow-up observation of a {@code BLOCKED} pull request
     * @return the refusal its review decision and required checks name, or {@code blocked}
     */
    private static MergeRefusal blockedRefusal(GitHubClient.ObservationPayload payload) {
        if ("REVIEW_REQUIRED".equals(payload.reviewDecision())) {
            return MergeRefusal.REVIEW_REQUIRED;
        }
        var pending = payload.requiredCheckPending();
        var failed = payload.requiredCheckFailed();
        if (pending == null || failed == null) {
            return MergeRefusal.BLOCKED;
        }
        if (Boolean.TRUE.equals(pending)) {
            return MergeRefusal.CHECKS_PENDING;
        }
        if (Boolean.TRUE.equals(failed)) {
            return MergeRefusal.CHECKS_FAILED;
        }
        return MergeRefusal.BLOCKED;
    }

    /**
     * The queue state GitHub reports. An entry is {@code QUEUED}, whatever the state: the forge is the only authority
     * on an entry it still lists. Without an entry, a pull request that is no longer open is {@code NOT_QUEUED}
     * whatever the base's rules say, because a merged or closed pull request cannot be waiting in a queue. An open pull
     * request without an entry is {@code NOT_QUEUED} only when the base branch's rules were read and require no queue;
     * where they require one, an ejection and an entry not yet made are indistinguishable, and where they could not be
     * read the requirement itself is unknown, so both are {@code UNOBSERVABLE} — GitHub reports an ejection through no
     * field of the pull request itself (settled at the grilling of 2026-12-11; module ADR {@code provider-ci/018}).
     */
    private static PullRequestObservation.QueueState queueState(GitHubClient.ObservationPayload payload,
            @Nullable Boolean queueRequired) {
        if (payload.inMergeQueue()) {
            return PullRequestObservation.QueueState.QUEUED;
        }
        if (payload.state() != PullRequest.State.OPEN) {
            return PullRequestObservation.QueueState.NOT_QUEUED;
        }
        return Boolean.FALSE.equals(queueRequired) ? PullRequestObservation.QueueState.NOT_QUEUED
                : PullRequestObservation.QueueState.UNOBSERVABLE;
    }

    /**
     * @param rules the branch-rules read of GitHub
     * @return whether the base requires the merge queue; {@code null} where the credential may not read it
     */
    private static @Nullable Boolean mergeQueueRequired(GitHubClient.BranchRules rules) {
        return switch (rules) {
            case MERGE_QUEUE_REQUIRED -> Boolean.TRUE;
            case MERGE_QUEUE_NOT_REQUIRED -> Boolean.FALSE;
            case UNREADABLE -> null;
        };
    }

    /**
     * GitHub's merge state as the three-valued {@code behind}: {@code BEHIND} and {@code DIRTY} say the head lacks
     * commits of the base (a merge commit that cannot be created cleanly needs base commits the head does not hold),
     * the mergeable states {@code CLEAN}, {@code UNSTABLE} and {@code HAS_HOOKS} say it does not, and {@code BLOCKED},
     * {@code DRAFT} and {@code UNKNOWN} say nothing about ancestry — as an absent member — so they are {@code null}
     * (module ADR {@code provider-ci/014}).
     */
    private static @Nullable Boolean behindOf(@Nullable String mergeStateStatus) {
        if (mergeStateStatus == null) {
            return null;
        }
        return switch (mergeStateStatus) {
            case "BEHIND", "DIRTY" -> Boolean.TRUE;
            case "CLEAN", "UNSTABLE", "HAS_HOOKS" -> Boolean.FALSE;
            default -> null;
        };
    }

    /**
     * The {@code push} fact the head is writable by: none for a head repository GitHub no longer knows or for a fork
     * whose author allows no maintainer edits, the base repository's for a fork, the head repository's otherwise.
     */
    private Result<Boolean> headWritable(RepositoryRef base, GitHubClient.PullRequestPayload payload) {
        Optional<GitHubClient.HeadRepository> head = payload.headRepository();
        if (head.isEmpty() || payload.fork() && !payload.maintainerCanModify()) {
            return Result.ok(false);
        }
        GitHubClient reader = userClient();
        Result<Boolean> push = payload.fork() ? reader.canPush(base.ownerOrPath(), base.name())
                : reader.canPush(head.get().owner(), head.get().name());
        // a repository the credential cannot see states no push fact for it: not writable, fail closed (ADR 007)
        return push.outcome() == Result.Outcome.NOT_FOUND ? Result.ok(false) : push;
    }

    private static PullRequest.PathCompleteness completeness(boolean allPagesRead, List<ChangedFile> listed,
            int changedFiles) {
        if (!allPagesRead) {
            return PullRequest.PathCompleteness.PAGE_CAP;
        }
        return listed.size() < changedFiles || !ChangedFile.nameEveryPath(listed)
                ? PullRequest.PathCompleteness.PROVIDER_RESULT_CAP
                : PullRequest.PathCompleteness.COMPLETE;
    }

    /**
     * @return the client acting as the credential that authors the writes: the user access token of an App
     *         provider, the provider's own token otherwise
     */
    private GitHubClient userClient() {
        return userHttp == null ? client
                : new GitHubClient(Objects.requireNonNull(userHttp, "userHttp"), GitHubClient.GRAPHQL_PATH);
    }

    private Optional<String> refusalFor(IssueRef issue) {
        return refusalFor(issue.repository());
    }

    private Optional<String> refusalFor(@Nullable RepositoryRef repository) {
        if (repository == null) {
            return Optional.empty();
        }
        if (!PROVIDER_ID.equals(repository.forge())) {
            return Optional.of("the repository is on the forge " + repository.forge());
        }
        if (!origin.equals(repository.origin())) {
            return Optional.of("the repository is on another origin");
        }
        return Optional.empty();
    }

    private Result<Identity> tokenIdentity(@Nullable RepositoryRef repository) {
        Optional<String> token = Objects.requireNonNull(tokens, "tokens").token();
        if (token.isEmpty()) {
            return Result.of(Result.Outcome.AUTH_FAILED, "no GitHub credential is available");
        }
        Optional<TokenKind> kind = kindOf(token.get());
        if (kind.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the token prefix names no GitHub token kind");
        }
        ResponseWithHeaders user = http.getWithHeaders("user");
        if (!user.isOk()) {
            return Result.failed(user.response());
        }
        Object json = Json.parseOrNull(user.response().body()).orElse(null);
        Optional<String> login = Json.string(json, "login").filter(value -> !value.isBlank());
        Optional<String> userId = Json.string(json, "id").filter(value -> !value.isBlank());
        if (login.isEmpty() || userId.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the user response carries no login or id");
        }
        Result<Map<String, String>> permissions = permissions(repository);
        if (!permissions.isOk()) {
            return permissions.asFailure();
        }
        return Result.ok(Identity.builder().login(login.get()).userId(userId.get()).tokenKind(kind.get())
                .permissions(Objects.requireNonNull(permissions.value()))
                .scopes(user.header(SCOPES_HEADER).map(GitHubCiProvider::scopes).orElse(List.of()))
                .expiresAt(user.header(EXPIRY_HEADER).flatMap(GitHubCiProvider::instantOf).orElse(null)).build());
    }

    private Result<Identity> appIdentity(@Nullable RepositoryRef repository) {
        Result<GitHubClient.AppIdentity> app = Objects.requireNonNull(appClient, "appClient").app();
        if (!app.isOk()) {
            return app.asFailure();
        }
        String slug = Objects.requireNonNull(app.value()).slug();
        String botLogin = slug + "[bot]";
        Response bot = http.get("users/" + URLEncoder.encode(botLogin, StandardCharsets.UTF_8));
        if (!bot.isOk()) {
            return Result.failed(bot);
        }
        Optional<String> botId = Json.string(Json.parseOrNull(bot.body()).orElse(null), "id")
                .filter(value -> !value.isBlank());
        if (botId.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the bot user response carries no id");
        }
        ResponseWithHeaders user = Objects.requireNonNull(userHttp, "userHttp").getWithHeaders("user");
        if (!user.isOk()) {
            return Result.failed(user.response());
        }
        Optional<String> operatorLogin = Json.string(Json.parseOrNull(user.response().body()).orElse(null), "login")
                .filter(value -> !value.isBlank());
        if (operatorLogin.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the user response carries no login");
        }
        Result<Map<String, String>> permissions = permissions(repository);
        if (!permissions.isOk()) {
            return permissions.asFailure();
        }
        return Result.ok(Identity.builder().login(botLogin).userId(botId.get()).tokenKind(TokenKind.GITHUB_APP)
                .operatorLogin(operatorLogin.get()).permissions(Objects.requireNonNull(permissions.value()))
                .scopes(List.of()).build());
    }

    private Result<Map<String, String>> permissions(@Nullable RepositoryRef repository) {
        if (repository == null) {
            return Result.ok(Map.of());
        }
        Response response = http.get("repos/" + repository.ownerOrPath() + "/" + repository.name());
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object permissions = Json.at(Json.parseOrNull(response.body()).orElse(null), "permissions").orElse(null);
        if (!(permissions instanceof Map<?, ?> map)) {
            return Result.ok(Map.of());
        }
        var byName = new LinkedHashMap<String, String>();
        map.forEach((name, level) -> byName.put(String.valueOf(name), String.valueOf(level)));
        return Result.ok(Map.copyOf(byName));
    }

    private static Optional<TokenKind> kindOf(String token) {
        if (token.startsWith(TOKEN_HEADER_PREFIX_FINE_GRAINED)) {
            return Optional.of(TokenKind.GITHUB_FINE_GRAINED_PAT);
        }
        if (token.startsWith(TOKEN_HEADER_PREFIX_CLASSIC)) {
            return Optional.of(TokenKind.GITHUB_CLASSIC_PAT);
        }
        return Optional.empty();
    }

    private static List<String> scopes(String header) {
        return Arrays.stream(header.split(",")).map(String::trim).filter(scope -> !scope.isEmpty()).toList();
    }

    private static Optional<Instant> instantOf(String value) {
        try {
            return Optional.of(ZonedDateTime.parse(value, GITHUB_EXPIRY_FORMAT).toInstant());
        } catch (DateTimeParseException _) {
            return instantFromOffset(value);
        }
    }

    private static Optional<Instant> instantFromOffset(String value) {
        for (DateTimeFormatter format : GITHUB_OFFSET_FORMATS) {
            try {
                return Optional.of(OffsetDateTime.parse(value, format).toInstant());
            } catch (DateTimeParseException _) {
                // the value is not in this offset form; try the next one
            }
        }
        return instantOrEmpty(value);
    }

    private static Optional<Instant> instantOrEmpty(String value) {
        try {
            return Optional.of(Instant.parse(value));
        } catch (DateTimeParseException _) {
            return Optional.empty();
        }
    }
}
