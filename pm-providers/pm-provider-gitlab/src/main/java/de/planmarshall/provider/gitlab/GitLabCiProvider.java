/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.gitlab;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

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
import de.planmarshall.provider.http.Result;
import org.jspecify.annotations.Nullable;

/**
 * GitLab as a CI provider: {@code ci.whoami}, {@code ci.issue-view}, {@code ci.issue-comment}, {@code ci.pr-view} and
 * {@code ci.pr-observe} on the native variant, over the shared HTTP base and {@link GitLabClient}.
 * <p>
 * {@code ci.pr-observe} reads the merge request (its {@code detailed_merge_status}, its author and, when merged, its
 * merge commit), the target project (its {@code merge_trains_enabled} is {@code merge_queue_required}) and, on a
 * project that uses merge trains, the target branch's merge train for this merge request's car. {@code behind} is
 * {@code detailed_merge_status} three-valued: {@code need_rebase} is {@code true}, and every other status
 * ({@code mergeable} included) and an answer without the member is {@code null} (module ADR {@code provider-ci/014});
 * {@code merge_queue_required} is {@code null} where the project states none. A car of the train is {@code QUEUED}
 * whatever the merge request's state; without one, a merge request that is no longer open is {@code NOT_QUEUED},
 * because it cannot be waiting in a queue, and an open one whose train setting or train read cannot decide the question
 * is {@code UNOBSERVABLE} (module ADR {@code provider-ci/018}).
 * <p>
 * {@code ci.pr-view} reads the merge request, its diffs and the projects that decide the head, for every state:
 * {@code opened} is {@link PullRequest.State#OPEN}, {@code merged} {@link PullRequest.State#MERGED}, {@code closed}
 * and {@code locked} {@link PullRequest.State#CLOSED}. The head is writable for a same-project merge request when the
 * credential has Developer access or more on the project; for a fork when the author allows collaboration and the
 * credential has Developer access or more on the target project; never for a source project GitLab no longer knows.
 * The changed-path list is {@link PullRequest.PathCompleteness#PAGE_CAP} when the page cap cut it. Once the merge
 * request has been read, a {@code 404} of a later read (the diffs endpoint of GitLab before 15.7, the target
 * project the credential cannot see) is {@link de.planmarshall.provider.http.Result.Outcome#FAILED} with a fixed
 * reason, never {@code NOT_FOUND}, which says that the merge request does not exist. The one {@code 404} of a later
 * read that is a value is the source-project read of a fork: a deleted or hidden fork gives an absent head
 * repository that is not writable. Every other non-{@code OK} outcome of a later read is propagated.
 * <p>
 * A provider is bound to one web origin and one credential. The acting identity is the token identity the client
 * already reads ({@code personal_access_tokens/self}, with the {@code GET /user} fallback for a token that is no
 * personal access token); the kind is the one the provider reports through that identity and its user.
 *
 * @since 0.1
 */
public final class GitLabCiProvider implements CiProvider {

    /** The provider id, equal to the derived fact {@code ci_provider} and the credential key. */
    public static final String PROVIDER_ID = "gitlab";

    private static final String PROJECT_PATH = "projects/";
    /** The reason of a {@code 404} of the diffs read after the merge request was read: the endpoint is missing. */
    private static final String DIFFS_UNAVAILABLE =
            "the merge-request diffs endpoint is unavailable; GitLab 15.7 or later is required";
    /** The reason of a {@code 404} of a project read after the merge request was read. */
    private static final String PROJECT_UNAVAILABLE =
            "a project of the merge request is not visible to the credential";
    /** The web path of the issue of a project, for the comment URL a consumer shows. */
    @SuppressWarnings("java:S1075") // the forge's fixed web grammar, not a configurable endpoint
    private static final String WEB_ISSUE_PATH = "/-/issues/";
    /** The statuses with which GitLab refuses a merge or a merge-train add and whose body the follow-up read decides. */
    private static final Set<Integer> AMBIGUOUS_REFUSAL_STATUSES = Set.of(405, 422);
    /** The refusal texts with which GitLab answers that the head moved since the barrier evaluated it. */
    private static final List<String> HEAD_MOVED_MARKERS =
            List.of("sha does not match head", "branch was modified");
    /**
     * The qualifiers a granted code search must not carry: the read is restricted to the granted group, and a second
     * organisation, repository or user qualifier would widen or divert the search.
     */
    private static final Pattern FOREIGN_QUALIFIER = Pattern.compile("(?is)(?:^|\\s)(?:org|repo|user):");
    /** The pipeline statuses of a run that has finished, so a cancel of that head leaves it untouched. */
    private static final Set<String> FINISHED_PIPELINE_STATUSES =
            Set.of("success", "failed", "canceled", "skipped");

    private final String origin;
    private final HttpClient http;
    private final Set<MergeMethod> mergeMethodsAllowed;

    /**
     * A provider without the project's derived fact {@code merge_methods_allowed}: it cannot know which merge methods
     * the project allows, so a merge write is refused with {@link MergeRefusal#METHOD_NOT_ALLOWED} before anything is
     * sent (fail closed). The reads, the enqueue and the membership read are unaffected. A caller that holds the fact
     * uses the three-argument constructor.
     *
     * @param origin the forge's web origin the provider is bound to
     * @param http   the HTTP base on the {@code /api/v4/} origin, authenticated with the credential
     * @throws IllegalArgumentException if the origin is not an https origin without a path
     */
    public GitLabCiProvider(String origin, HttpClient http) {
        this(origin, http, Set.of());
    }

    /**
     * @param origin              the forge's web origin the provider is bound to
     * @param http                the HTTP base on the {@code /api/v4/} origin, authenticated with the credential
     * @param mergeMethodsAllowed the merge methods the project's derived fact {@code merge_methods_allowed} names; a
     *                            requested method outside it is {@link MergeRefusal#METHOD_NOT_ALLOWED} before anything
     *                            is sent
     * @throws IllegalArgumentException if the origin is not an https origin without a path
     */
    public GitLabCiProvider(String origin, HttpClient http, Set<MergeMethod> mergeMethodsAllowed) {
        this.origin = RepositoryRef.normaliseOrigin(Objects.requireNonNull(origin, "origin"));
        this.http = Objects.requireNonNull(http, "http");
        this.mergeMethodsAllowed = Set.copyOf(Objects.requireNonNull(mergeMethodsAllowed, "mergeMethodsAllowed"));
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
        GitLabClient client = client(repository);
        Result<GitLabClient.TokenIdentity> token = client.tokenIdentity();
        if (!token.isOk()) {
            return token.asFailure();
        }
        Response user = http.get("user");
        if (!user.isOk()) {
            return Result.failed(user);
        }
        Object json = Json.parseOrNull(user.body()).orElse(null);
        Optional<String> login = Json.string(json, "username").filter(value -> !value.isBlank());
        if (login.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the user response carries no username");
        }
        Result<Map<String, String>> permissions = permissions(repository);
        if (!permissions.isOk()) {
            return permissions.asFailure();
        }
        GitLabClient.TokenIdentity identity = Objects.requireNonNull(token.value());
        Optional<String> userId = Json.string(json, "id").filter(value -> !value.isBlank())
                .or(() -> Optional.of(identity.userId()).filter(value -> !value.isBlank()));
        if (userId.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the user response carries no id");
        }
        return Result.ok(Identity.builder().login(login.get())
                .userId(userId.get())
                .tokenKind(kindOf(identity, login.get(), Json.bool(json, "bot")))
                .permissions(Objects.requireNonNull(permissions.value()))
                .scopes(identity.scopes())
                .expiresAt(Optional.ofNullable(identity.expiresAt()).flatMap(GitLabCiProvider::instantOf).orElse(null))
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
        String noteId = Objects.requireNonNull(id.value());
        return Result.ok(new IssueComment(noteId, repository.origin() + "/" + repository.ownerOrPath() + "/"
                + repository.name() + WEB_ISSUE_PATH + issue.number() + "#note_" + noteId));
    }

    @Override
    public Result<PullRequest> prView(PullRequestRef pullRequest) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        GitLabClient client = client(repository);
        Result<GitLabClient.MergeRequestPayload> read = client.mergeRequest(pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitLabClient.MergeRequestPayload payload = Objects.requireNonNull(read.value());
        Result<List<ChangedFile>> diffs = client.mergeRequestDiffs(pullRequest.number());
        if (!diffs.isOk()) {
            return afterMergeRequestRead(diffs, DIFFS_UNAVAILABLE);
        }
        Result<Head> head = head(repository, client, payload);
        if (!head.isOk()) {
            return afterMergeRequestRead(head, PROJECT_UNAVAILABLE);
        }
        Head resolved = Objects.requireNonNull(head.value());
        List<ChangedFile> changed = Objects.requireNonNull(diffs.value());
        return Result.ok(PullRequest.builder().state(payload.state()).title(payload.title()).body(payload.body())
                .author(payload.author())
                .baseBranch(payload.baseBranch()).headBranch(payload.headBranch()).headSha(payload.headSha())
                .headRepositoryRef(resolved.repositoryRef()).headWritable(resolved.writable())
                .changedPaths(ChangedFile.paths(changed))
                .pathCompleteness(completeness(diffs.complete(),
                        !payload.listsEveryChange(changed.size()) || !ChangedFile.nameEveryPath(changed)))
                .build());
    }

    @Override
    public Result<PullRequestObservation> prObserve(PullRequestRef pullRequest) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        GitLabClient client = client(repository);
        Result<GitLabClient.MergeRequestPayload> read = client.mergeRequest(pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitLabClient.MergeRequestPayload payload = Objects.requireNonNull(read.value());
        Result<GitLabClient.Project> project = client.project(payload.targetProjectId());
        if (!project.isOk()) {
            return afterMergeRequestRead(project, PROJECT_UNAVAILABLE);
        }
        @Nullable Boolean queueRequired = Objects.requireNonNull(project.value()).mergeTrainsEnabled();
        Result<PullRequestObservation.QueueState> queue = queueState(client, pullRequest.number(), payload,
                queueRequired);
        if (!queue.isOk()) {
            return queue.asFailure();
        }
        return Result.ok(PullRequestObservation.builder().prState(payload.state())
                .baseBranch(payload.baseBranch()).queueState(Objects.requireNonNull(queue.value()))
                .behind(behindOf(payload.mergeStatus())).mergeQueueRequired(queueRequired)
                .mergeCommitSha(payload.mergeCommitSha()).headSha(payload.headSha()).observedAt(Instant.now())
                .build());
    }

    @Override
    public Result<MergeOutcome> merge(PullRequestRef pullRequest, String expectedHeadSha, MergeMethod method) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (expectedHeadSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the expected head is never blank");
        }
        // GitLab's merge call carries no method: the project's setting decides, and the derived fact names what it allows
        if (!mergeMethodsAllowed.contains(method)) {
            return Result.ok(MergeOutcome.notMergeable(MergeRefusal.METHOD_NOT_ALLOWED));
        }
        GitLabClient client = client(repository);
        Result<GitLabClient.WriteAnswer> answer = client.merge(pullRequest.number(), expectedHeadSha, method);
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        return Result.ok(outcomeOf(client, answer.value(), pullRequest.number()));
    }

    @Override
    public Result<MergeOutcome> enqueue(PullRequestRef pullRequest, String expectedHeadSha) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (expectedHeadSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the expected head is never blank");
        }
        GitLabClient client = client(repository);
        Result<GitLabClient.WriteAnswer> answer = client.mergeTrainAdd(pullRequest.number(), expectedHeadSha);
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        if (answer.value() instanceof GitLabClient.WriteAnswer.Refused(var status, var reason)) {
            return Result.ok(enqueueRefusalOutcome(client, status, reason, pullRequest.number(), expectedHeadSha));
        }
        // the accepted call is never the answer: the merge train's cars count the enqueue
        Result<QueueMembership> membership = queueMembership(pullRequest);
        return Result.ok(membership.isOk() && Objects.requireNonNull(membership.value()).queued()
                ? MergeOutcome.enqueued() : MergeOutcome.enqueuedIndeterminate());
    }

    @Override
    public Result<QueueMembership> queueMembership(PullRequestRef pullRequest) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        GitLabClient client = client(repository);
        Result<GitLabClient.MergeRequestPayload> read = client.mergeRequest(pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        Result<Boolean> membership = client.mergeTrainMembership(pullRequest.number(),
                Objects.requireNonNull(read.value()).baseBranch());
        if (!membership.isOk()) {
            // a 404 can mean an unavailable route or a hidden project: the absence is not complete
            return membership.outcome() == Result.Outcome.NOT_FOUND
                    ? Result.ok(QueueMembership.absent(false), false) : membership.asFailure();
        }
        boolean queued = Boolean.TRUE.equals(membership.value());
        QueueMembership value = queued ? QueueMembership.queued(membership.complete())
                : QueueMembership.absent(membership.complete());
        return Result.ok(value, value.complete());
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
        return client(repository).checks(commitSha);
    }

    @Override
    public Result<PullRequestCreation.Created> createPullRequest(PullRequestCreation creation) {
        Optional<String> refusal = refusalFor(creation.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        RepositoryRef repository = creation.repository();
        Result<GitLabClient.CreatedPayload> answer = client(repository).createMergeRequest(creation.headBranch(),
                creation.baseBranch(), creation.title(), creation.body(), creation.draft());
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        return Result.ok(created(repository, Objects.requireNonNull(answer.value())));
    }

    @Override
    public Result<PullRequestCreation.Created> editPullRequestBody(PullRequestRef pullRequest, String body) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        Result<GitLabClient.CreatedPayload> answer = client(repository).editMergeRequestBody(pullRequest.number(), body);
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
        // GitLab's source_branch filter matches the branch name only, so the entries are narrowed by the source
        // project's owner namespace read from source_project_id: unattributed rows fail closed and mark incomplete
        String owner = headOwner == null || headOwner.isBlank() ? repository.ownerOrPath() : headOwner;
        Result<List<GitLabClient.MergeRequestRow>> rows = client(repository).mergeRequests(headBranch);
        if (!rows.isOk()) {
            return rows.asFailure();
        }
        var entries = new ArrayList<PullRequestLookup.Entry>();
        boolean unattributed = false;
        for (GitLabClient.MergeRequestRow row : Objects.requireNonNull(rows.value())) {
            if (row.sourceOwner() == null) {
                unattributed = true;
            } else if (owner.equalsIgnoreCase(row.sourceOwner())) {
                entries.add(new PullRequestLookup.Entry(new PullRequestRef(repository, row.iid()), row.state()));
            }
        }
        var lookup = new PullRequestLookup(entries, rows.complete() && !unattributed);
        return Result.ok(lookup, lookup.complete());
    }

    @Override
    public Result<PullRequestClosure> closePullRequest(PullRequestRef pullRequest, String reason) {
        RepositoryRef repository = pullRequest.repository();
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (reason.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the reason is never blank");
        }
        GitLabClient client = client(repository);
        // a retry reads the state first, so it posts no second comment
        Result<PullRequest.State> state = client.mergeRequestState(pullRequest.number());
        if (!state.isOk()) {
            return state.asFailure();
        }
        return switch (Objects.requireNonNull(state.value())) {
            case MERGED -> Result.of(Result.Outcome.REJECTED, "is merged");
            case CLOSED -> Result.ok(PullRequestClosure.alreadyClosed());
            case OPEN -> commentThenClose(client, pullRequest.number(), reason);
        };
    }

    private static Result<PullRequestClosure> commentThenClose(GitLabClient client, long iid, String reason) {
        Result<List<GitLabClient.NoteRow>> existing = client.mergeRequestNotes(iid);
        if (!existing.isOk()) {
            return existing.asFailure();
        }
        Optional<String> existingId = Objects.requireNonNull(existing.value()).stream()
                .filter(row -> PullRequestClosure.matchesCloseReason(row.body(), reason))
                .map(GitLabClient.NoteRow::id)
                .findFirst();
        String commentId;
        if (existingId.isPresent()) {
            commentId = existingId.get();
        } else {
            Result<String> comment = client.mergeRequestComment(iid, PullRequestClosure.markedReason(reason));
            if (!comment.isOk()) {
                return comment.asFailure();
            }
            commentId = Objects.requireNonNull(comment.value());
        }
        Result<Boolean> close = client.closeMergeRequest(iid);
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
        GitLabClient client = client(repository);
        Result<List<GitLabClient.PipelineEntry>> pipelines = client.pipelines(commitSha);
        if (!pipelines.isOk()) {
            return pipelines.asFailure();
        }
        if (!pipelines.complete()) {
            return Result.of(Result.Outcome.FAILED, "the pipeline read reached its page cap");
        }
        var cancelled = new ArrayList<RunCancellation.Run>();
        var finished = new ArrayList<RunCancellation.Run>();
        var uncancelled = new ArrayList<RunCancellation.Uncancelled>();
        for (GitLabClient.PipelineEntry pipeline : Objects.requireNonNull(pipelines.value())) {
            if (commitSha.equals(pipeline.sha())) {
                cancelOne(client, pipeline, cancelled, finished, uncancelled);
            }
        }
        return Result.ok(new RunCancellation(cancelled, finished, uncancelled));
    }

    private static void cancelOne(GitLabClient client, GitLabClient.PipelineEntry pipeline,
            List<RunCancellation.Run> cancelled, List<RunCancellation.Run> finished,
            List<RunCancellation.Uncancelled> uncancelled) {
        var run = new RunCancellation.Run(pipeline.id(), pipeline.name());
        if (FINISHED_PIPELINE_STATUSES.contains(pipeline.status())) {
            finished.add(run);
            return;
        }
        Result<Boolean> cancel = client.cancelPipeline(pipeline.id());
        if (cancel.isOk()) {
            cancelled.add(run);
        } else {
            uncancelled.add(new RunCancellation.Uncancelled(pipeline.id(), pipeline.name(), cancel.detail()));
        }
    }

    @Override
    public Result<OrganisationRepositories> orgRepos(GrantedTarget target) {
        Optional<String> refusal = organisationRefusal(target);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        String group = ((GrantedTarget.Organisation) target).name();
        Result<GitLabClient.GroupRead> read = client(null).groupProjects(group);
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitLabClient.GroupRead page = Objects.requireNonNull(read.value());
        var repositories = new ArrayList<RepositoryRef>();
        for (GitLabClient.GroupProject project : page.projects()) {
            Optional<RepositoryRef> repository = repositoryOf(project.pathWithNamespace());
            if (repository.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a group project names no repository path");
            }
            repositories.add(repository.get());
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
        Optional<String> qualifier = qualifierRefusal(query);
        if (qualifier.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, qualifier.get());
        }
        String group = ((GrantedTarget.Organisation) target).name();
        GitLabClient client = client(null);
        Result<GitLabClient.SearchAnswer> read = client.groupCodeSearch(group, query);
        if (!read.isOk()) {
            return read.asFailure();
        }
        GitLabClient.SearchAnswer answer = Objects.requireNonNull(read.value());
        var repositoriesByProject = new LinkedHashMap<String, Result<RepositoryRef>>();
        var matches = new ArrayList<CodeSearchMatch>();
        for (GitLabClient.SearchHit hit : answer.hits()) {
            Result<RepositoryRef> repository = repositoriesByProject.computeIfAbsent(hit.projectId(),
                    id -> projectRepository(client, id));
            if (!repository.isOk()) {
                // a failed project read keeps its own outcome, with the reset instant of a rate limit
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
        return client(Objects.requireNonNull(repository.value())).repositoryFile(path, ref);
    }

    @Override
    public Result<RepositoryLabels> labels(GrantedTarget target) {
        Result<RepositoryRef> repository = oneRepository(target);
        if (!repository.isOk()) {
            return repository.asFailure();
        }
        return client(Objects.requireNonNull(repository.value())).labels();
    }

    /**
     * @param target a granted target
     * @return the reason an organisation read refuses it; empty for an organisation
     */
    private static Optional<String> organisationRefusal(GrantedTarget target) {
        return target instanceof GrantedTarget.Organisation ? Optional.empty()
                : Optional.of("the read names an organisation, not one repository");
    }

    /**
     * The qualifiers a caller's own query must not carry: the read is restricted to the granted group, and a second
     * organisation, repository or user qualifier would let the search leave it.
     *
     * @param query the search text
     * @return the reason the query is refused; empty when it carries no qualifier
     */
    private static Optional<String> qualifierRefusal(String query) {
        return FOREIGN_QUALIFIER.matcher(query).find()
                ? Optional.of("the query carries no search qualifier of its own")
                : Optional.empty();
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
     * @param client    the group's client
     * @param projectId the project id a search match names
     * @return the repository of that project path, or the failed read of the project
     */
    private Result<RepositoryRef> projectRepository(GitLabClient client, String projectId) {
        Result<GitLabClient.Project> project = client.project(projectId);
        if (!project.isOk()) {
            return project.asFailure();
        }
        return repositoryOf(Objects.requireNonNull(project.value()).path())
                .map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "a search match names no project path"));
    }

    private static PullRequestCreation.Created created(RepositoryRef repository, GitLabClient.CreatedPayload payload) {
        if (payload.iid() < 1) {
            throw new IllegalArgumentException("a merge request iid is at least 1");
        }
        return new PullRequestCreation.Created(new PullRequestRef(repository, (int) payload.iid()), payload.url());
    }

    private MergeOutcome outcomeOf(GitLabClient client, GitLabClient.WriteAnswer answer, long iid) {
        return switch (answer) {
            case GitLabClient.WriteAnswer.Accepted(var commit) -> MergeOutcome.accepted(commit);
            case GitLabClient.WriteAnswer.Refused(var status, var reason) ->
                refusedOutcome(client, status, reason, iid);
        };
    }

    private MergeOutcome refusedOutcome(GitLabClient client, int status, String reason, long iid) {
        return headMoved(status, reason) ? MergeOutcome.headMoved()
                : MergeOutcome.notMergeable(refusalOf(client, status, reason, iid));
    }

    /**
     * The enqueue's refusal: a merge train the project does not offer is {@link MergeRefusal#QUEUE_REQUIRED} where the
     * merge is refused, because the base then requires the queue; on the enqueue call the dispatch already chose the
     * queue, so the refusal says the queue it chose is not available — a state no retry repairs — and it is
     * {@link MergeRefusal#BLOCKED}, the hand-back (module ADR {@code provider-ci/019}).
     */
    private MergeOutcome enqueueRefusalOutcome(GitLabClient client, int status, String reason, long iid,
            String expectedHeadSha) {
        MergeOutcome outcome = status == 409 ? enqueue409Outcome(client, reason, iid, expectedHeadSha)
                : refusedOutcome(client, status, reason, iid);
        return outcome.refusal() == MergeRefusal.QUEUE_REQUIRED
                ? MergeOutcome.notMergeable(MergeRefusal.BLOCKED) : outcome;
    }

    /**
     * Classifies a {@code 409} of the merge-train add: a moved-head marker text or a table row decides first;
     * otherwise one follow-up read of the merge request compares its head with the expected head, so a moved head is
     * {@code head_moved} and an unchanged or unreadable head is {@code unknown} — never {@code head_moved} by status
     * alone. The merge call keeps its documented reading (its {@code 409} is {@code head_moved} without a read).
     */
    private static MergeOutcome enqueue409Outcome(GitLabClient client, String reason, long iid,
            String expectedHeadSha) {
        if (movedHeadText(reason)) {
            return MergeOutcome.headMoved();
        }
        Optional<MergeRefusal> row = MergeRefusal.bySignature(PROVIDER_ID, 409, reason);
        if (row.isPresent()) {
            return MergeOutcome.notMergeable(row.get());
        }
        Result<GitLabClient.MergeRequestPayload> read = client.mergeRequest(iid);
        if (!read.isOk()) {
            return MergeOutcome.notMergeable(MergeRefusal.UNKNOWN);
        }
        return Objects.requireNonNull(read.value()).headSha().equals(expectedHeadSha)
                ? MergeOutcome.notMergeable(MergeRefusal.UNKNOWN)
                : MergeOutcome.headMoved();
    }

    private static boolean headMoved(int status, String reason) {
        return status == 409 || movedHeadText(reason);
    }

    private static boolean movedHeadText(String reason) {
        String lowered = reason.toLowerCase(Locale.ROOT);
        return HEAD_MOVED_MARKERS.stream().anyMatch(lowered::contains);
    }

    /**
     * Classifies a refusal: the forge's table row first, then one follow-up read of the merge request for an ambiguous
     * status, and {@link MergeRefusal#UNKNOWN} for a case neither recognises.
     */
    private static MergeRefusal refusalOf(GitLabClient client, int status, String reason, long iid) {
        Optional<MergeRefusal> row = MergeRefusal.bySignature(PROVIDER_ID, status, reason);
        if (row.isPresent()) {
            return row.get();
        }
        if (AMBIGUOUS_REFUSAL_STATUSES.contains(status)) {
            Result<GitLabClient.MergeRequestPayload> read = client.mergeRequest(iid);
            if (read.isOk()) {
                return refusalOf(Objects.requireNonNull(read.value()));
            }
        }
        return MergeRefusal.UNKNOWN;
    }

    /**
     * The refusal the follow-up read yields: the merge request's state decides {@code closed} and {@code merged}, and
     * GitLab's detailed merge status the rest; a status the catalogue maps to no refusal, and one it does not know,
     * are {@code unknown}.
     */
    private static MergeRefusal refusalOf(GitLabClient.MergeRequestPayload payload) {
        if (payload.state() == PullRequest.State.CLOSED) {
            return MergeRefusal.CLOSED;
        }
        if (payload.state() == PullRequest.State.MERGED) {
            return MergeRefusal.MERGED;
        }
        return statusAnswer(payload.mergeStatus()).map(StatusAnswer::refusal).orElse(MergeRefusal.UNKNOWN);
    }

    /**
     * The queue state GitLab reports: {@code NOT_QUEUED} when the project states that it uses no merge trains;
     * {@code QUEUED} when the target branch's merge train holds a car of this merge request — the car is the value, so
     * it is tested before the read's completeness; {@code NOT_QUEUED} when a merge request that is still open has no
     * car on a complete read, and when the merge request is no longer open at all, because it cannot be waiting in a
     * queue; {@code UNOBSERVABLE} for an open merge request whose train setting or train read could not decide the
     * question (module ADR {@code provider-ci/018}).
     */
    private static Result<PullRequestObservation.QueueState> queueState(GitLabClient client, long iid,
            GitLabClient.MergeRequestPayload payload, @Nullable Boolean queueRequired) {
        if (Boolean.TRUE.equals(queueRequired)) {
            Result<Boolean> membership = client.mergeTrainMembership(iid, payload.baseBranch());
            if (!membership.isOk()) {
                if (membership.outcome() != Result.Outcome.NOT_FOUND
                        && membership.outcome() != Result.Outcome.PERMISSION_DENIED) {
                    return membership.asFailure();
                }
            } else if (Boolean.TRUE.equals(membership.value())) {
                return Result.ok(PullRequestObservation.QueueState.QUEUED);
            } else if (membership.complete()) {
                return Result.ok(PullRequestObservation.QueueState.NOT_QUEUED);
            }
        } else if (Boolean.FALSE.equals(queueRequired)) {
            return Result.ok(PullRequestObservation.QueueState.NOT_QUEUED);
        }
        return Result.ok(payload.state() == PullRequest.State.OPEN
                ? PullRequestObservation.QueueState.UNOBSERVABLE
                : PullRequestObservation.QueueState.NOT_QUEUED);
    }

    /**
     * One {@code detailed_merge_status} GitLab documents, with the answers the adapter derives from it.
     *
     * @param status  GitLab's {@code detailed_merge_status}
     * @param behind  {@code true} where the status proves the head lacks base commits, {@code false} where it proves the
     *                opposite, {@code null} where it says nothing about ancestry
     * @param refusal the refusal the status states, {@link MergeRefusal#UNKNOWN} where it states none
     */
    record StatusAnswer(String status, @Nullable Boolean behind, MergeRefusal refusal) {
    }

    /**
     * GitLab's documented {@code detailed_merge_status} values and the answer each one gives; {@code blocked_status} and
     * {@code external_status_checks} are the names an older GitLab answers. Only {@code need_rebase} proves that the
     * head lacks base commits: every other status (including {@code mergeable}, because GitLab documents no evaluation
     * order and merge-commit projects can report {@code mergeable} when behind) says nothing about ancestry.
     */
    private static final List<StatusAnswer> STATUS_ANSWERS = List.of(
            new StatusAnswer("need_rebase", Boolean.TRUE, MergeRefusal.BEHIND),
            new StatusAnswer("mergeable", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("approvals_syncing", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("blocked_status", null, MergeRefusal.BLOCKED),
            new StatusAnswer("checking", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("ci_must_pass", null, MergeRefusal.CHECKS_FAILED),
            new StatusAnswer("ci_still_running", null, MergeRefusal.CHECKS_PENDING),
            new StatusAnswer("commits_status", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("conflict", null, MergeRefusal.CONFLICT),
            new StatusAnswer("discussions_not_resolved", null, MergeRefusal.BLOCKED),
            new StatusAnswer("draft_status", null, MergeRefusal.DRAFT),
            new StatusAnswer("external_status_checks", null, MergeRefusal.CHECKS_PENDING),
            new StatusAnswer("jira_association_missing", null, MergeRefusal.BLOCKED),
            new StatusAnswer("locked_lfs_files", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("locked_paths", null, MergeRefusal.BLOCKED),
            new StatusAnswer("merge_request_blocked", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("merge_time", null, MergeRefusal.BLOCKED),
            new StatusAnswer("not_approved", null, MergeRefusal.REVIEW_REQUIRED),
            new StatusAnswer("not_open", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("preparing", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("requested_changes", null, MergeRefusal.REVIEW_REQUIRED),
            new StatusAnswer("security_policy_pipeline_check", null, MergeRefusal.UNKNOWN),
            new StatusAnswer("security_policy_violations", null, MergeRefusal.BLOCKED),
            new StatusAnswer("status_checks_must_pass", null, MergeRefusal.CHECKS_PENDING),
            new StatusAnswer("title_regex", null, MergeRefusal.BLOCKED),
            new StatusAnswer("unchecked", null, MergeRefusal.UNKNOWN));

    /**
     * GitLab's detailed merge status as the three-valued {@code behind}: {@code need_rebase} is {@code true}, and
     * every other status ({@code mergeable} included) — and an answer without the member — is {@code null}, because no
     * other status proves ancestry (module ADR {@code provider-ci/014}).
     */
    private static @Nullable Boolean behindOf(@Nullable String mergeStatus) {
        Optional<StatusAnswer> answer = statusAnswer(mergeStatus);
        if (answer.isEmpty()) {
            return null;
        }
        return answer.get().behind();
    }

    /**
     * @return the catalogue of GitLab's documented {@code detailed_merge_status} values, in the documented order
     */
    static List<StatusAnswer> statusAnswers() {
        return STATUS_ANSWERS;
    }

    /**
     * @param mergeStatus GitLab's {@code detailed_merge_status}, {@code null} where the answer carries none
     * @return the catalogue's answer for the status, empty where GitLab does not document it
     */
    private static Optional<StatusAnswer> statusAnswer(@Nullable String mergeStatus) {
        return mergeStatus == null ? Optional.empty()
                : STATUS_ANSWERS.stream().filter(answer -> answer.status().equals(mergeStatus)).findFirst();
    }

    /**
     * The completeness of the changed paths: {@code PAGE_CAP} when the local page cap stopped the read, which comes
     * first because the read then ended before GitLab's diff limit could be seen; {@code PROVIDER_RESULT_CAP} when the
     * merge request does not state that the list is whole: its {@code changes_count} is no plain number
     * ({@code 87+}, empty, absent) or is greater than the number of entries read; {@code COMPLETE} otherwise.
     */
    private static PullRequest.PathCompleteness completeness(boolean allPagesRead, boolean providerResultCap) {
        if (!allPagesRead) {
            return PullRequest.PathCompleteness.PAGE_CAP;
        }
        return providerResultCap ? PullRequest.PathCompleteness.PROVIDER_RESULT_CAP
                : PullRequest.PathCompleteness.COMPLETE;
    }

    /**
     * The failure of a read that follows the merge-request read. The merge request exists, so a {@code 404} of the
     * secondary read (the diffs endpoint does not exist before GitLab 15.7, a project may be hidden from the
     * credential) is no {@link Result.Outcome#NOT_FOUND}, which means that the merge request does not exist; it is
     * {@link Result.Outcome#FAILED} with a fixed reason that carries no remote text. Every other outcome is kept.
     */
    private static <T, R> Result<R> afterMergeRequestRead(Result<T> secondary, String notFoundReason) {
        return secondary.outcome() == Result.Outcome.NOT_FOUND ? Result.of(Result.Outcome.FAILED, notFoundReason)
                : secondary.asFailure();
    }

    /**
     * The head of a merge request and whether the credential can push to it.
     *
     * @param repositoryRef the repository the source branch lives in; {@code null} when GitLab no longer knows it
     * @param writable      whether the credential can push to the source branch
     */
    private record Head(@Nullable RepositoryRef repositoryRef, boolean writable) {
    }

    /**
     * The head of a merge request: the addressed repository for a same-project merge request, writable with
     * Developer access on it; the source project for a fork, writable when the author allows collaboration and the
     * credential has Developer access on the target project; none and not writable for a source project GitLab no
     * longer knows.
     */
    private Result<Head> head(RepositoryRef base, GitLabClient client, GitLabClient.MergeRequestPayload payload) {
        if (!payload.fork()) {
            Result<GitLabClient.Project> project = client.project(payload.targetProjectId());
            return project.isOk()
                    ? Result.ok(new Head(base, Objects.requireNonNull(project.value()).developerAccess()))
                    : project.asFailure();
        }
        Optional<String> sourceId = payload.sourceProject();
        if (sourceId.isEmpty()) {
            return Result.ok(new Head(null, false));
        }
        Result<GitLabClient.Project> source = client.project(sourceId.get());
        if (source.outcome() == Result.Outcome.NOT_FOUND) {
            return Result.ok(new Head(null, false));
        }
        if (!source.isOk()) {
            return source.asFailure();
        }
        Optional<RepositoryRef> sourceRepository = repositoryOf(Objects.requireNonNull(source.value()).path());
        if (sourceRepository.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the source project path is no repository path");
        }
        if (!payload.allowCollaboration()) {
            return Result.ok(new Head(sourceRepository.get(), false));
        }
        Result<GitLabClient.Project> target = client.project(payload.targetProjectId());
        if (!target.isOk()) {
            return target.asFailure();
        }
        return Result.ok(new Head(sourceRepository.get(),
                Objects.requireNonNull(target.value()).developerAccess()));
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

    private GitLabClient client(@Nullable RepositoryRef repository) {
        String project = repository == null ? "" : projectPath(repository);
        return new GitLabClient(http, project);
    }

    /** @return the GitLab project path {@code group/sub/project} the API addresses */
    @SuppressWarnings("java:S1075") // the GitLab project-path grammar, not a configurable endpoint
    private static String projectPath(RepositoryRef repository) {
        return repository.ownerOrPath() + "/" + repository.name();
    }

    /** @return the repository of a GitLab project path {@code group/sub/project}; empty when it is no such path */
    private Optional<RepositoryRef> repositoryOf(String path) {
        int slash = path.lastIndexOf('/');
        if (slash < 1) {
            return Optional.empty();
        }
        try {
            return Optional.of(RepositoryRef.builder()
                    .forge(PROVIDER_ID)
                    .origin(origin)
                    .ownerOrPath(path.substring(0, slash))
                    .name(path.substring(slash + 1))
                    .build());
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    private Result<Map<String, String>> permissions(@Nullable RepositoryRef repository) {
        if (repository == null) {
            return Result.ok(Map.of());
        }
        String path = PROJECT_PATH + URLEncoder.encode(projectPath(repository), StandardCharsets.UTF_8);
        Response response = http.get(path);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object permissions = Json.at(Json.parseOrNull(response.body()).orElse(null), "permissions").orElse(null);
        if (!(permissions instanceof Map<?, ?> map)) {
            return Result.ok(Map.of());
        }
        var byName = new LinkedHashMap<String, String>();
        map.forEach((name, value) -> Json.string(value, "access_level")
                .ifPresent(level -> byName.put(String.valueOf(name), level)));
        return Result.ok(Map.copyOf(byName));
    }

    private static TokenKind kindOf(GitLabClient.TokenIdentity token, String login, boolean bot) {
        if (token.id().isEmpty()) {
            return TokenKind.GITLAB_OAUTH_TOKEN;
        }
        if (bot && login.startsWith("project_")) {
            return TokenKind.GITLAB_PROJECT_TOKEN;
        }
        if (bot && login.startsWith("group_")) {
            return TokenKind.GITLAB_GROUP_TOKEN;
        }
        return TokenKind.GITLAB_PERSONAL_TOKEN;
    }

    private static Optional<Instant> instantOf(String value) {
        try {
            return Optional.of(Instant.parse(value));
        } catch (DateTimeParseException _) {
            return instantFromDate(value);
        }
    }

    private static Optional<Instant> instantFromDate(String value) {
        try {
            return Optional.of(LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant());
        } catch (DateTimeParseException _) {
            return Optional.empty();
        }
    }
}
