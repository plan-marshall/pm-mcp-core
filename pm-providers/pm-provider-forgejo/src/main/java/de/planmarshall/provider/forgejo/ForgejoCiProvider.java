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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.provider.ci.ChangedFile;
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
 * The finalize operations of PLAN-PV-03 and PLAN-PV-04 — merge, enqueue, queue membership, checks, pull-request
 * creation, body edit, find and close — and the granted reads of PLAN-PV-07 — org-repos, repo-file and labels — are
 * implemented by their Forgejo mappings above. {@code ci.cancel-run} (no known run-cancel endpoint) and
 * {@code ci.code-search} (no known instance search API) answer the contract's closed
 * {@link UnsupportedOperation unsupported} value.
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

    /** The refusal states of the pull request the follow-up read decides when no text classifies them (`405`, `422`). */
    private static final Set<Integer> AMBIGUOUS_REFUSAL_STATUSES = Set.of(405, 422);
    /** The refusal texts with which Forgejo answers that the head moved since the barrier evaluated it. */
    private static final List<String> HEAD_MOVED_MARKERS =
            List.of("head branch was modified", "expected head oid", "head_commit_id", "head was modified");

    @Override
    public Result<MergeOutcome> merge(PullRequestRef pullRequest, String expectedHeadSha, MergeMethod method) {
        Optional<String> refusal = refusalFor(pullRequest.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (expectedHeadSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the expected head is never blank");
        }
        Result<ForgejoClient.MergeAnswer> answer = client(pullRequest.repository())
                .merge(pullRequest.number(), expectedHeadSha, method);
        if (!answer.isOk()) {
            return answer.asFailure();
        }
        ForgejoClient.MergeAnswer value = Objects.requireNonNull(answer.value());
        if (value.accepted()) {
            return Result.ok(MergeOutcome.accepted(value.mergeCommitSha()));
        }
        return Result.ok(refusalOutcome(client(pullRequest.repository()), pullRequest, value, expectedHeadSha));
    }

    /**
     * Classifies a refused merge: a moved-head text decides without a read, the table comes next, and an unclassified
     * {@code 409} takes one follow-up read of the pull request whose head against the expected head decides
     * {@code head_moved}, {@code conflict} or {@code unknown} — never {@code head_moved} by status alone. An unclassified
     * {@code 405}/{@code 422} re-reads the pull request's state, as before.
     */
    private static MergeOutcome refusalOutcome(ForgejoClient client, PullRequestRef pullRequest,
            ForgejoClient.MergeAnswer answer, String expectedHeadSha) {
        if (movedHeadText(answer.reason())) {
            return MergeOutcome.headMoved();
        }
        Optional<MergeRefusal> row = MergeRefusal.bySignature(PROVIDER_ID, answer.status(), answer.reason());
        if (row.isPresent()) {
            return MergeOutcome.notMergeable(row.get());
        }
        if (answer.status() == 409) {
            return refusalOfHead(client, pullRequest.number(), expectedHeadSha);
        }
        if (AMBIGUOUS_REFUSAL_STATUSES.contains(answer.status())) {
            return refusalOfState(client, pullRequest.number());
        }
        return MergeOutcome.notMergeable(MergeRefusal.UNKNOWN);
    }

    private static MergeOutcome refusalOfHead(ForgejoClient client, int number, String expectedHeadSha) {
        Optional<ForgejoClient.PullRequestPayload> payload = reread(client, number);
        if (payload.isEmpty()) {
            return MergeOutcome.notMergeable(MergeRefusal.UNKNOWN);
        }
        return payload.get().headSha().equals(expectedHeadSha)
                ? MergeOutcome.notMergeable(MergeRefusal.CONFLICT)
                : MergeOutcome.headMoved();
    }

    private static MergeOutcome refusalOfState(ForgejoClient client, int number) {
        Optional<ForgejoClient.PullRequestPayload> payload = reread(client, number);
        if (payload.isEmpty()) {
            return MergeOutcome.notMergeable(MergeRefusal.UNKNOWN);
        }
        return switch (payload.get().state()) {
            case CLOSED -> MergeOutcome.notMergeable(MergeRefusal.CLOSED);
            case MERGED -> MergeOutcome.notMergeable(MergeRefusal.MERGED);
            case OPEN -> MergeOutcome.notMergeable(MergeRefusal.UNKNOWN);
        };
    }

    private static Optional<ForgejoClient.PullRequestPayload> reread(ForgejoClient client, int number) {
        Result<ForgejoClient.PullRequestPayload> read = client.pullRequest(number);
        return read.isOk() ? Optional.of(Objects.requireNonNull(read.value())) : Optional.empty();
    }

    private static boolean movedHeadText(String reason) {
        String lowered = reason.toLowerCase(Locale.ROOT);
        return HEAD_MOVED_MARKERS.stream().anyMatch(lowered::contains);
    }

    @Override
    public Result<MergeOutcome> enqueue(PullRequestRef pullRequest, String expectedHeadSha) {
        Optional<String> refusal = refusalFor(pullRequest.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (expectedHeadSha.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the expected head is never blank");
        }
        // Forgejo has no merge queue: the dispatch chose a queue the forge does not have, which no retry repairs.
        return Result.ok(MergeOutcome.notMergeable(MergeRefusal.BLOCKED));
    }

    @Override
    public Result<QueueMembership> queueMembership(PullRequestRef pullRequest) {
        Optional<String> refusal = refusalFor(pullRequest.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        // Forgejo has no merge queue, so the queue is empty and the read is complete without a request.
        return Result.ok(QueueMembership.absent(true));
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
        Result<ForgejoClient.StatusesRead> read = client(repository).commitStatuses(commitSha);
        if (!read.isOk()) {
            return read.asFailure();
        }
        ForgejoClient.StatusesRead value = Objects.requireNonNull(read.value());
        List<CheckRuns.Check> checks = value.statuses().stream()
                .map(status -> new CheckRuns.Check(status.context(), stateOf(status.status()),
                        conclusionOf(status.status())))
                .toList();
        CheckRuns result = value.pageCap()
                ? new CheckRuns(checks, CheckRuns.Completeness.PAGE_CAP, "the check read reached its page cap")
                : CheckRuns.complete(checks);
        return Result.ok(result, result.completeness().complete());
    }

    private static CheckRuns.State stateOf(String status) {
        return switch (status.toLowerCase(Locale.ROOT)) {
            case "pending", "running", "in_progress" -> CheckRuns.State.QUEUED;
            case "success", "failure", "error", "warning" -> CheckRuns.State.COMPLETED;
            default -> CheckRuns.State.UNKNOWN;
        };
    }

    private static CheckRuns.Conclusion conclusionOf(String status) {
        return switch (status.toLowerCase(Locale.ROOT)) {
            case "success" -> CheckRuns.Conclusion.SUCCESS;
            case "failure", "error" -> CheckRuns.Conclusion.FAILURE;
            case "warning" -> CheckRuns.Conclusion.NEUTRAL;
            default -> CheckRuns.Conclusion.NONE;
        };
    }

    @Override
    public Result<PullRequestCreation.Created> createPullRequest(PullRequestCreation creation) {
        Optional<String> refusal = refusalFor(creation.repository());
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (creation.draft()) {
            return Result.of(Result.Outcome.REJECTED,
                    "Forgejo creates a draft only through a configured title prefix");
        }
        RepositoryRef repository = creation.repository();
        ForgejoClient client = client(repository);
        Result<ForgejoClient.PullRequestRowsRead> existing = client.pullRequests("open");
        if (!existing.isOk()) {
            return existing.asFailure();
        }
        ForgejoClient.PullRequestRowsRead rows = Objects.requireNonNull(existing.value());
        if (!rows.complete()) {
            return Result.of(Result.Outcome.FAILED,
                    "the open-pull-request read reached its page cap");
        }
        String owner = repository.ownerOrPath();
        boolean openExists = rows.rows().stream()
                .anyMatch(row -> row.state() == PullRequest.State.OPEN
                        && row.headRef().equals(creation.headBranch()) && headOwnerMatches(row, owner));
        if (openExists) {
            return Result.of(Result.Outcome.REJECTED, "an open pull request already exists for the branch");
        }
        Result<ForgejoClient.CreatedPullRequest> created = client.createPullRequest(creation.headBranch(),
                creation.baseBranch(), creation.title(), creation.body(), creation.draft());
        if (!created.isOk()) {
            return created.asFailure();
        }
        ForgejoClient.CreatedPullRequest value = Objects.requireNonNull(created.value());
        return Result.ok(new PullRequestCreation.Created(new PullRequestRef(repository, value.number()),
                value.url()));
    }

    @Override
    public Result<PullRequestCreation.Created> editPullRequestBody(PullRequestRef pullRequest, String body) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository());
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        Result<ForgejoClient.CreatedPullRequest> edited = client(repository)
                .editPullRequest(pullRequest.number(), body);
        if (!edited.isOk()) {
            return edited.asFailure();
        }
        ForgejoClient.CreatedPullRequest value = Objects.requireNonNull(edited.value());
        return Result.ok(new PullRequestCreation.Created(new PullRequestRef(repository, value.number()),
                value.url()));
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
        Result<ForgejoClient.PullRequestRowsRead> read = client(repository).pullRequests("all");
        if (!read.isOk()) {
            return read.asFailure();
        }
        ForgejoClient.PullRequestRowsRead rows = Objects.requireNonNull(read.value());
        var entries = rows.rows().stream()
                .filter(row -> row.headRef().equals(headBranch) && headOwnerMatches(row, owner))
                .map(row -> new PullRequestLookup.Entry(new PullRequestRef(repository, row.number()), row.state()))
                .toList();
        var lookup = new PullRequestLookup(entries, rows.complete());
        return Result.ok(lookup, lookup.complete());
    }

    private static boolean headOwnerMatches(ForgejoClient.PullRequestRow row, String headOwner) {
        return ownerOf(row).equalsIgnoreCase(headOwner);
    }

    private static String ownerOf(ForgejoClient.PullRequestRow row) {
        @Nullable String fullName = row.headRepository();
        if (fullName != null) {
            int slash = fullName.indexOf('/');
            if (slash > 0) {
                return fullName.substring(0, slash);
            }
        }
        return "";
    }

    @Override
    public Result<PullRequestClosure> closePullRequest(PullRequestRef pullRequest, String reason) {
        RepositoryRef repository = Objects.requireNonNull(pullRequest.repository());
        Optional<String> refusal = refusalFor(repository);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        if (reason.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the reason is never blank");
        }
        ForgejoClient client = client(repository);
        Result<ForgejoClient.PullRequestPayload> read = client.pullRequest(pullRequest.number());
        if (!read.isOk()) {
            return read.asFailure();
        }
        return switch (Objects.requireNonNull(read.value()).state()) {
            case MERGED -> Result.of(Result.Outcome.REJECTED, "is merged");
            case CLOSED -> Result.ok(PullRequestClosure.alreadyClosed());
            case OPEN -> commentThenClose(client, pullRequest.number(), reason);
        };
    }

    private static Result<PullRequestClosure> commentThenClose(ForgejoClient client, int number, String reason) {
        Result<List<ForgejoClient.CommentRow>> existing = client.issueComments(number);
        if (!existing.isOk()) {
            return existing.asFailure();
        }
        Optional<String> existingId = Objects.requireNonNull(existing.value()).stream()
                .filter(row -> PullRequestClosure.matchesCloseReason(row.body(), reason))
                .map(ForgejoClient.CommentRow::id)
                .findFirst();
        String commentId;
        if (existingId.isPresent()) {
            commentId = existingId.get();
        } else {
            Result<String> comment = client.pullRequestComment(number, PullRequestClosure.markedReason(reason));
            if (!comment.isOk()) {
                return comment.asFailure();
            }
            commentId = Objects.requireNonNull(comment.value());
        }
        Result<Boolean> close = client.closePullRequest(number);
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
        // Forgejo's API offers no endpoint to cancel an actions run.
        return UnsupportedOperation.of("ci.cancel-run");
    }

    @Override
    public Result<OrganisationRepositories> orgRepos(GrantedTarget target) {
        if (!(target instanceof GrantedTarget.Organisation organisation)) {
            return Result.of(Result.Outcome.REJECTED, "the read names an organisation, not one repository");
        }
        if (organisation.name().contains("/")) {
            return Result.of(Result.Outcome.REJECTED, "a Forgejo organisation is one name");
        }
        Result<ForgejoClient.OrganisationRead> read = new ForgejoClient(http)
                .organisationRepositories(organisation.name());
        if (!read.isOk()) {
            return read.asFailure();
        }
        ForgejoClient.OrganisationRead value = Objects.requireNonNull(read.value());
        var repositories = new ArrayList<RepositoryRef>();
        for (ForgejoClient.OrganisationRow row : value.repositories()) {
            try {
                repositories.add(RepositoryRef.builder().forge(PROVIDER_ID).origin(origin)
                        .ownerOrPath(row.owner()).name(row.name()).build());
            } catch (IllegalArgumentException _) {
                return Result.of(Result.Outcome.FAILED, "a read named no repository path");
            }
        }
        var answer = new OrganisationRepositories(repositories, value.completeness());
        return Result.ok(answer, answer.completeness().complete());
    }

    @Override
    public Result<CodeSearch> codeSearch(GrantedTarget target, String query) {
        if (!(target instanceof GrantedTarget.Organisation organisation)) {
            return Result.of(Result.Outcome.REJECTED, "the read names an organisation, not one repository");
        }
        if (organisation.name().contains("/")) {
            return Result.of(Result.Outcome.REJECTED, "a Forgejo organisation is one name");
        }
        if (query.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the search text is never blank");
        }
        // Forgejo offers no instance-wide code-search API.
        return UnsupportedOperation.of("ci.code-search");
    }

    @Override
    public Result<RepositoryFile> repoFile(GrantedTarget target, String path, String ref) {
        Result<RepositoryRef> repository = oneRepository(target);
        if (!repository.isOk()) {
            return repository.asFailure();
        }
        RepositoryRef addressed = Objects.requireNonNull(repository.value());
        Optional<String> refusal = RepositoryFile.readRefusal(path, ref);
        if (refusal.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refusal.get());
        }
        Result<ForgejoClient.ContentEntry> read = client(addressed).contents(path, ref);
        if (!read.isOk()) {
            return read.asFailure();
        }
        ForgejoClient.ContentEntry entry = Objects.requireNonNull(read.value());
        switch (entry.type()) {
            case "file" -> {
                @Nullable String objectId = entry.objectId();
                if (objectId == null || objectId.isBlank()) {
                    return Result.of(Result.Outcome.FAILED, "the file answer carries no identity");
                }
                if (entry.encoding() == null || entry.content() == null) {
                    var cap = RepositoryFile.builder().path(path).ref(ref).objectId(objectId).content("")
                            .completeness(CheckRuns.Completeness.PROVIDER_RESULT_CAP).build();
                    return Result.ok(cap, false);
                }
                return RepositoryFile.read(path, ref, objectId, entry.encoding(), entry.content());
            }
            case "dir" -> {
                return Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.DIRECTORY.detail());
            }
            case "symlink" -> {
                return Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.SYMBOLIC_LINK.detail());
            }
            case "submodule" -> {
                return Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.SUBMODULE.detail());
            }
            default -> {
                return Result.of(Result.Outcome.FAILED, "the contents answer carries an unknown type");
            }
        }
    }

    @Override
    public Result<RepositoryLabels> labels(GrantedTarget target) {
        Result<RepositoryRef> repository = oneRepository(target);
        if (!repository.isOk()) {
            return repository.asFailure();
        }
        Result<ForgejoClient.LabelsRead> read = client(Objects.requireNonNull(repository.value())).labels();
        if (!read.isOk()) {
            return read.asFailure();
        }
        ForgejoClient.LabelsRead value = Objects.requireNonNull(read.value());
        var labels = new RepositoryLabels(value.labels(), value.complete()
                ? CheckRuns.Completeness.COMPLETE : CheckRuns.Completeness.PAGE_CAP);
        return Result.ok(labels, labels.completeness().complete());
    }

    private Result<RepositoryRef> oneRepository(GrantedTarget target) {
        if (target instanceof GrantedTarget.Repository(RepositoryRef repository)) {
            Optional<String> refusal = refusalFor(repository);
            return refusal.isPresent() ? Result.of(Result.Outcome.REJECTED, refusal.get())
                    : Result.ok(repository);
        }
        return Result.of(Result.Outcome.REJECTED, "the read names one repository, not an organisation");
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
     * every page was read but the forge listed fewer files than the pull request reports as changed, states no count
     * at all (neither the header of the listing nor {@code changed_files}), so that nothing says the list is whole, or
     * lists a renamed file without its old path, as a Gitea before 1.22 does; {@code COMPLETE} otherwise.
     */
    private static PullRequest.PathCompleteness completeness(ForgejoClient.FilesRead listing,
            @Nullable Integer changedFiles) {
        if (listing.pageCap()) {
            return PullRequest.PathCompleteness.PAGE_CAP;
        }
        Integer total = listing.total() != null ? listing.total() : changedFiles;
        return total == null || listing.files().size() < total || !ChangedFile.nameEveryPath(listing.files())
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
