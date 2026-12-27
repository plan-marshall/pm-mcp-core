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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.ci.ChangedFile;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.QueueMembership;
import de.planmarshall.provider.ci.RepositoryFile;
import de.planmarshall.provider.ci.RepositoryLabels;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.PagedResult;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.ResponseWithHeaders;
import de.planmarshall.provider.http.Result;

/**
 * The native GitHub operations: the identity, issue and pull-request reads of the CI contract, and the review and
 * merge path (review threads, resolve, merge-queue enqueue) through fixed GraphQL documents shipped as resources, and
 * comment posting through REST. Every body travels in memory as a request payload.
 * <p>
 * The pull-request read ({@link #pullRequest(String, String, int)}) is three REST reads: the pull request itself,
 * its changed files through the {@code Link} pagination of the shared HTTP base ({@link #pullRequestFiles(String,
 * String, int)}, at most {@value #MAX_FILE_PAGES} pages of 100 files), and the {@code push} fact of a repository
 * ({@link #canPush(String, String)}).
 *
 * @since 0.1
 */
public final class GitHubClient {

    /** The GraphQL path relative to {@code https://api.github.com/}. */
    public static final String GRAPHQL_PATH = "graphql";
    private static final String PAGE_INFO = "pageInfo";
    /** The member name of a connection's node list in GitHub's GraphQL wire format. */
    private static final String NODES = "nodes";
    /** The member name of a connection's next-page flag in GitHub's GraphQL wire format. */
    private static final String HAS_NEXT_PAGE = "hasNextPage";
    /** Page cap of the review-thread read (100 threads per page). */
    static final int MAX_THREAD_PAGES = 20;
    /**
     * Page cap of the changed-files read: 30 pages of 100 files reach the 3000 files GitHub lists for one pull
     * request at most.
     */
    static final int MAX_FILE_PAGES = 30;
    /** Page cap of the merge-queue read (100 entries per page). */
    static final int MAX_QUEUE_PAGES = 10;
    private static final String REPOS = "repos/";
    private static final String ORGS = "orgs/";
    private static final String PULLS = "/pulls/";
    private static final String STATE = "state";
    private static final String STATUS = "status";
    private static final String MERGED = "merged";
    private static final String TITLE = "title";
    private static final String LOGIN = "login";
    /** The member name of the head object of a pull request in GitHub's wire format. */
    private static final String HEAD = "head";
    /** The member name of a repository object in GitHub's wire format. */
    private static final String REPO = "repo";
    /** The member name of the base object of a pull request in GitHub's wire format. */
    private static final String BASE = "base";
    /** The member name of the repository object of a GraphQL answer. */
    private static final String MEMBER_REPOSITORY = "repository";
    /** The member name of the pull-request object of a GraphQL answer. */
    private static final String MEMBER_PULL_REQUEST = "pullRequest";
    /** The GraphQL variable name of the repository owner. */
    private static final String MEMBER_OWNER = "owner";
    /** The member name of the repository name, in GitHub's JSON and in the GraphQL variables. */
    private static final String MEMBER_NAME = "name";
    /** The member name of a pull-request number in the GraphQL variables. */
    private static final String MEMBER_NUMBER = "number";
    /** The member of an issue answer that marks a pull request. */
    private static final String PULL_REQUEST = "pull_request";
    private static final String ISSUES = "/issues/";
    private static final String COMMENTS = "/comments?per_page=100";
    private static final String NOT_JSON = "the issue response is not JSON";
    /** The branch-rules read of GitHub's REST API. */
    private static final String RULES = "/rules/branches";
    /** The rule type with which a base branch requires the merge queue. */
    private static final String MERGE_QUEUE_RULE = "merge_queue";
    /** Page cap of the branch-rules read (100 rules per page). */
    static final int MAX_RULE_PAGES = 5;
    /** Page cap of the check-run read (100 runs per page). */
    static final int MAX_CHECK_PAGES = 20;
    /** Page cap of the workflow-run read (100 runs per page). */
    static final int MAX_RUN_PAGES = 10;
    /** Page cap of the organisation-repository read (100 repositories per page). */
    static final int MAX_ORGANISATION_PAGES = 50;
    /** Page cap of the label read (100 labels per page). */
    static final int MAX_LABEL_PAGES = 10;
    /** Page cap of the code-search read (100 matches per page, GitHub's 1000-result limit). */
    static final int MAX_SEARCH_PAGES = 10;
    /** Page cap of a code scanning read (100 alerts, instances or analyses per page). */
    static final int MAX_CODE_SCANNING_PAGES = 10;
    /** The code scanning REST path below a repository. */
    private static final String CODE_SCANNING = "/code-scanning/";
    private static final String PATCH = "PATCH";
    private static final String MESSAGE = "message";
    private static final String ERROR = "error";
    private static final String PER_PAGE_100 = "&per_page=100";
    private static final String MOST_RECENT_INSTANCE = "most_recent_instance";
    /**
     * The media type of the code search: GitHub answers the matched {@code text_matches} segments only for it, and the
     * excerpt of a match travels there.
     */
    private static final Map<String, String> TEXT_MATCH_HEADERS =
            Map.of("Accept", "application/vnd.github.text-match+json");
    /** The permission read of the repository, its pull requests and its commit statuses. */
    private static final String COMMITS = "/commits/";
    private static final String CHECK_RUNS = "/check-runs?filter=latest&per_page=100";
    private static final String STATUS_PATH = "/status";
    private static final String CHECK_SUITES = "/check-suites";
    private static final String ACTIONS_RUNS = "/actions/runs?per_page=100&head_sha=";

    /** The statuses with which GitHub refuses a merge for its own reason, kept apart from a credential refusal. */
    private static final Set<Integer> MERGE_REFUSAL_STATUSES = Set.of(405, 409, 422);
    /** The {@code Link} relation carrying GitHub's last comment page (the newest comments). */
    private static final Pattern LAST_LINK = Pattern.compile("<([^>]+)>\\s*;[^,]*rel=\"?last\"?");
    /** The newest comments one close-retry read covers (one page of 100); a longer list is the cut outcome. */
    static final int NEWEST_COMMENT_BOUND = 100;
    /** The check-run conclusions that report a failed required check for the merge refusal. */
    private static final Set<String> FAILED_CHECK_RUN_CONCLUSIONS =
            Set.of("FAILURE", "TIMED_OUT", "STARTUP_FAILURE");
    private static final String JSON_TRUE = "true";
    private static final String JSON_FALSE = "false";
    private static final String CHECK_RUN = "CheckRun";
    private static final String STATUS_CONTEXT = "StatusContext";
    private static final int REQUIRED_PENDING = 1;
    private static final int REQUIRED_FAILED = 2;

    static final String REVIEW_THREADS = document("review-threads");
    static final String RESOLVE_REVIEW_THREAD = document("resolve-review-thread");
    static final String ENQUEUE_PULL_REQUEST = document("enqueue-pull-request");
    static final String MERGE_QUEUE_ENTRIES = document("merge-queue-entries");
    static final String PULL_REQUEST_OBSERVATION = document("pull-request-observation");

    private final HttpClient http;
    private final String graphqlPath;
    private final boolean appInstallationCredential;

    /**
     * The App's own identity, from {@code GET /app}.
     *
     * @param slug the App's slug, the name its bot user login is built from
     * @param id   the App's id
     */
    public record AppIdentity(String slug, String id) {
    }

    /**
     * One issue read: its fields and whether the number names a pull request.
     *
     * @param issue       the issue's fields
     * @param pullRequest whether the number names a pull request (GitHub answers one through the issue endpoint)
     */
    public record IssuePayload(Issue issue, boolean pullRequest) {
    }

    /**
     * The repository the head branch of a pull request lives in.
     *
     * @param owner the owner login
     * @param name  the repository name
     */
    public record HeadRepository(String owner, String name) {
    }

    /**
     * One pull-request read: the fields of {@code GET repos/{owner}/{repo}/pulls/{n}}.
     *
     * @param state               the state; {@code closed} with {@code merged: true} is {@link PullRequest.State#MERGED}
     * @param title               the title
     * @param body                the body, empty when the pull request has none
     * @param author              the login of the pull request's author, as GitHub reports it ({@code ghost} for a
     *                            deleted account)
     * @param baseBranch          the base ref
     * @param headBranch          the head ref
     * @param headSha             the head commit
     * @param headRepositoryRef   the head repository; {@code null} when GitHub no longer knows it (a deleted fork)
     * @param fork                whether the head repository is another repository than the base
     * @param maintainerCanModify whether the author allows the maintainers of the base to push to the head
     * @param changedFiles        the number of files the pull request changes, as GitHub counts them
     * @param nodeId              the pull request's GraphQL node id, which {@code enqueue} needs; {@code null} when the
     *                            answer carries none
     */
    @Builder
    public record PullRequestPayload(PullRequest.State state, String title, String body, String author,
    String baseBranch, String headBranch, String headSha, @Nullable HeadRepository headRepositoryRef,
    boolean fork, boolean maintainerCanModify, int changedFiles, @Nullable String nodeId) {

        /**
         * @return the head repository; empty when GitHub no longer knows it (a deleted fork)
         */
        public Optional<HeadRepository> headRepository() {
            return Optional.ofNullable(headRepositoryRef);
        }
    }

    /**
     * A review comment.
     *
     * @param id         the node id
     * @param databaseId the REST id
     * @param author     the author login, {@code null} for a deleted account
     * @param body       the body
     * @param createdAt  the creation instant (ISO-8601)
     */
    @Builder
    public record ReviewComment(String id, String databaseId, @Nullable String author, String body, String createdAt) {
    }

    /**
     * A review thread of a pull request.
     *
     * @param id       the node id
     * @param resolved whether it is resolved
     * @param outdated whether its position is outdated
     * @param path     the file path
     * @param line     the line, {@code null} when outdated or file-level
     * @param comments the first comments of the thread
     * @param complete whether {@code comments} holds every comment
     */
    @Builder
    public record ReviewThread(String id, boolean resolved, boolean outdated, String path, @Nullable String line,
    List<ReviewComment> comments, boolean complete) {
    }

    /**
     * The answer of a merge or enqueue write: whether the forge took the call, or refused it for its own reason.
     * <p>
     * A refusal stays a value, not a failed {@link Result}: the shared base maps {@code 405}, {@code 406}, {@code 409}
     * and {@code 422} all to {@code REJECTED}, so the adapter could not tell a moved head from a not-mergeable refusal.
     * A credential refusal and a transport failure stay failed results.
     */
    public sealed interface WriteAnswer permits WriteAnswer.Accepted, WriteAnswer.Refused {

        /**
         * The forge took the call.
         *
         * @param mergeCommitSha the merge commit the forge reported; {@code null} where it reported none (a
         *                       fast-forward or auto-merge project) and for an enqueue
         */
        record Accepted(@Nullable String mergeCommitSha) implements WriteAnswer {
        }

        /**
         * The forge refused the call for its own reason.
         *
         * @param status the HTTP status of the refusal; {@code 0} when the refusal carried none (a GraphQL error)
         * @param reason the forge's own text, empty when it gave none
         */
        record Refused(int status, String reason) implements WriteAnswer {

            /**
             * @param status the status
             * @param reason the text
             */
            public Refused {
                reason = reason == null ? "" : reason;
            }
        }
    }

    /**
     * One pull-request observation read: the fields of the GraphQL observation document, which the REST pull-request
     * read does not carry.
     *
     * @param state                the state of the pull request
     * @param baseBranch           the base ref name
     * @param headSha              the head commit
     * @param mergeStateStatus     GitHub's own merge state ({@code BEHIND}, {@code CLEAN}, {@code BLOCKED},
     *                             {@code DIRTY}, {@code DRAFT}, {@code HAS_HOOKS}, {@code UNKNOWN} or
     *                             {@code UNSTABLE}); {@code null} when the answer carries none
     * @param inMergeQueue         whether the pull request holds a merge-queue entry
     * @param mergeCommitSha       the merge commit; {@code null} unless the pull request is merged
     * @param reviewDecision       GitHub's review decision ({@code REVIEW_REQUIRED}, {@code APPROVED},
     *                             {@code CHANGES_REQUESTED}); {@code null} when the answer carries none
     * @param statusCheckRollupState the combined status of the head commit's check rollup ({@code PENDING},
     *                             {@code EXPECTED}, {@code SUCCESS}, {@code FAILURE} or {@code ERROR});
     *                             {@code null} when the answer carries none
     * @param requiredCheckPending whether at least one required check of the head commit is pending or expected;
     *                             {@code null} when the answer does not name the required checks
     * @param requiredCheckFailed  whether at least one required check of the head commit failed or errored;
     *                             {@code null} when the answer does not name the required checks (no contexts, an
     *                             absent or truncated required flag list, a context kind the read does not know, a
     *                             required check without its status, or a completed required check without its
     *                             conclusion)
     */
    @Builder
    public record ObservationPayload(PullRequest.State state, String baseBranch, String headSha,
    @Nullable String mergeStateStatus, boolean inMergeQueue, @Nullable String mergeCommitSha,
    @Nullable String reviewDecision, @Nullable String statusCheckRollupState,
    @Nullable Boolean requiredCheckPending, @Nullable Boolean requiredCheckFailed) {

        /**
         * @return the merge commit; empty unless the pull request is merged
         */
        public Optional<String> mergeCommit() {
            return Optional.ofNullable(mergeCommitSha);
        }
    }

    /**
     * Whether the rules of a base branch require the merge queue, as GitHub's branch-rules read answers it.
     */
    public enum BranchRules {
        /** A {@code merge_queue} rule is among the branch's rules. */
        MERGE_QUEUE_REQUIRED,
        /** The branch's rules carry no {@code merge_queue} rule. */
        MERGE_QUEUE_NOT_REQUIRED,
        /**
         * The rules cannot be read: the credential may not read them ({@code 403}) or the branch rules are not
         * available ({@code 404}). No permission is added to the App's list for them.
         */
        UNREADABLE
    }

    /**
     * One pull request the pull-request list read returns: GitHub's number and its state.
     *
     * @param number the pull request's number
     * @param state  its state
     */
    public record PullRequestRow(int number, PullRequest.State state) {
    }

    /**
     * The number and web URL of a created or edited pull request.
     *
     * @param number the pull request's number
     * @param url    its web URL
     */
    public record CreatedPayload(int number, String url) {
    }

    /**
     * One workflow run of a head commit, as the cancel decision reads it.
     *
     * @param id      the run id
     * @param name    the run's name
     * @param status  the run's status ({@code queued}, {@code in_progress}, {@code completed}, ...)
     * @param headSha the head commit the run belongs to
     */
    @Builder
    public record RunEntry(String id, String name, String status, String headSha) {
    }

    /**
     * @param http        the HTTP base on the API endpoint, authenticated with an installation token
     * @param graphqlPath the GraphQL path relative to the API base ({@link #GRAPHQL_PATH}, or
     *                    {@code ../graphql} for an Enterprise base {@code /api/v3/})
     */
    public GitHubClient(HttpClient http, String graphqlPath) {
        this(http, graphqlPath, false);
    }

    /**
     * @param http                      the HTTP base on the API endpoint, authenticated with an App installation token
     * @param graphqlPath               the GraphQL path relative to the API base
     * @param appInstallationCredential whether the credential is a GitHub App installation token
     */
    GitHubClient(HttpClient http, String graphqlPath, boolean appInstallationCredential) {
        this.http = Objects.requireNonNull(http, "http");
        this.graphqlPath = Objects.requireNonNull(graphqlPath, "graphqlPath");
        this.appInstallationCredential = appInstallationCredential;
    }

    /**
     * @return the statuses with which GitHub refuses a merge or an enqueue; the moved head ({@code 409}) is an outcome,
     *         not a refusal of the closed class
     */
    static Set<Integer> refusalStatuses() {
        return MERGE_REFUSAL_STATUSES;
    }

    /**
     * Lists every review thread of a pull request.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull request number
     * @return the threads; {@code complete} is {@code false} when the page cap was reached
     */
    public Result<List<ReviewThread>> reviewThreads(String owner, String name, int number) {
        var threads = new ArrayList<ReviewThread>();
        @Nullable Object cursor = null;
        for (int page = 0; page < MAX_THREAD_PAGES; page++) {
            var variables = new LinkedHashMap<String, Object>();
            variables.put(MEMBER_OWNER, owner);
            variables.put(MEMBER_NAME, name);
            variables.put(MEMBER_NUMBER, number);
            variables.put("cursor", cursor);
            Result<Object> data = graphql(REVIEW_THREADS, variables);
            if (!data.isOk()) {
                return data.asFailure();
            }
            Object connection = Json.at(Objects.requireNonNull(data.value()), MEMBER_REPOSITORY, MEMBER_PULL_REQUEST,
                    "reviewThreads").orElse(null);
            if (connection == null) {
                return Result.of(Result.Outcome.NOT_FOUND, owner + "/" + name + "#" + number);
            }
            Json.list(connection, NODES).forEach(node -> threads.add(thread(node)));
            if (!Json.bool(connection, PAGE_INFO, HAS_NEXT_PAGE)) {
                return Result.ok(List.copyOf(threads), true);
            }
            cursor = Json.string(connection, PAGE_INFO, "endCursor").orElse(null);
        }
        return Result.ok(List.copyOf(threads), false);
    }

    /**
     * Resolves a review thread.
     *
     * @param threadId the thread's node id
     * @return whether the thread is resolved afterwards
     */
    public Result<Boolean> resolveReviewThread(String threadId) {
        var variables = new LinkedHashMap<String, Object>();
        variables.put("threadId", threadId);
        Result<Object> data = graphql(RESOLVE_REVIEW_THREAD, variables);
        if (!data.isOk()) {
            return data.asFailure();
        }
        return Result.ok(Json.bool(Objects.requireNonNull(data.value()), "resolveReviewThread", "thread",
                "isResolved"));
    }

    /**
     * Adds a pull request to the merge queue, bound to the expected head commit.
     * <p>
     * The accepted call is not the answer on its own: the caller reads the queue membership ({@link
     * #mergeQueueEntries(String, String, String, int)}) before it counts the enqueue. A GraphQL refusal is a
     * {@link WriteAnswer.Refused} with status {@code 0}, so the adapter can classify its text; a transport failure stays
     * a failed result.
     *
     * @param pullRequestId   the pull request's node id
     * @param expectedHeadOid the head commit the barrier evaluated; a moved head is refused
     * @return the answer; {@code NOT_FOUND} when the pull request does not exist
     */
    public Result<WriteAnswer> enqueue(String pullRequestId, String expectedHeadOid) {
        var variables = new LinkedHashMap<String, Object>();
        variables.put("pullRequestId", pullRequestId);
        variables.put("expectedHeadOid", expectedHeadOid);
        Result<Object> data = graphql(ENQUEUE_PULL_REQUEST, variables);
        if (!data.isOk()) {
            return data.outcome() == Result.Outcome.REJECTED
                    ? Result.ok(new WriteAnswer.Refused(0, data.detail())) : data.asFailure();
        }
        Object entry = Json.at(Objects.requireNonNull(data.value()), "enqueuePullRequest", "mergeQueueEntry")
                .orElse(null);
        if (entry == null) {
            return Result.ok(new WriteAnswer.Refused(0, "enqueue returned no merge queue entry"));
        }
        return Result.ok(new WriteAnswer.Accepted(null));
    }

    /**
     * Merges a pull request, bound to the expected head commit and with the requested merge method
     * ({@code PUT /repos/{owner}/{repo}/pulls/{number}/merge}).
     * <p>
     * The expected head and the method travel in the merge request itself, so the bind is GitHub's: a {@code 409} is
     * GitHub's moved-head answer. The refusal statuses {@code 405}, {@code 409} and {@code 422} are
     * {@link WriteAnswer.Refused} values, kept apart from a credential refusal ({@code 401}, {@code 403}) and a failure,
     * which stay failed results.
     *
     * @param owner           the repository owner
     * @param name            the repository name
     * @param number          the pull-request number
     * @param expectedHeadSha the head commit the barrier evaluated
     * @param method          the merge method
     * @return the answer; {@code NOT_FOUND} when the pull request does not exist
     */
    public Result<WriteAnswer> merge(String owner, String name, int number, String expectedHeadSha,
            MergeMethod method) {
        var body = new LinkedHashMap<String, Object>();
        body.put("sha", expectedHeadSha);
        body.put("merge_method", method.wireName());
        Response response = http.send("PUT", REPOS + owner + "/" + name + PULLS + number + "/merge",
                Json.write(body), null);
        if (response.outcome() == Response.Outcome.OK) {
            if (!(Json.parseOrNull(response.body()).orElse(null) instanceof Map<?, ?> answer)) {
                return Result.of(Result.Outcome.FAILED, "the merge answer is no JSON object");
            }
            Optional<String> commit = text(answer, "sha");
            if (commit.isEmpty() && !Json.bool(answer, MERGED)) {
                return Result.of(Result.Outcome.FAILED, "the merge answer names neither a commit nor a merge");
            }
            return Result.ok(new WriteAnswer.Accepted(commit.orElse(null)));
        }
        if (response.outcome() == Response.Outcome.HTTP_ERROR
                && MERGE_REFUSAL_STATUSES.contains(response.status())) {
            return Result.ok(new WriteAnswer.Refused(response.status(), reasonOf(response.body())));
        }
        return Result.failed(response);
    }

    /**
     * Reads whether a pull request holds an entry of a branch's merge queue ({@code repository.mergeQueue(branch:)
     * .entries}, paged).
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param branch the base branch whose queue is read
     * @param number the pull-request number the membership names
     * @return the membership; {@code complete} is {@code false} when the page cap was reached; {@code NOT_FOUND} when
     *         the repository or the branch's queue answer is absent
     */
    public Result<QueueMembership> mergeQueueEntries(String owner, String name, String branch, int number) {
        @Nullable Object cursor = null;
        for (int page = 0; page < MAX_QUEUE_PAGES; page++) {
            var variables = new LinkedHashMap<String, Object>();
            variables.put(MEMBER_OWNER, owner);
            variables.put(MEMBER_NAME, name);
            variables.put("branch", branch);
            variables.put("cursor", cursor);
            Result<Object> data = graphql(MERGE_QUEUE_ENTRIES, variables);
            if (!data.isOk()) {
                return data.asFailure();
            }
            Object answer = Objects.requireNonNull(data.value());
            if (!(answer instanceof Map<?, ?> root) || !root.containsKey(MEMBER_REPOSITORY)) {
                return Result.of(Result.Outcome.NOT_FOUND, owner + "/" + name + "@" + branch);
            }
            Object connection = Json.at(root, MEMBER_REPOSITORY, "mergeQueue", "entries").orElse(null);
            if (connection == null) {
                // the branch has no merge queue: a confirmed absence, not an unknown one
                return Result.ok(QueueMembership.absent(true));
            }
            boolean member = Json.list(connection, NODES).stream()
                    .anyMatch(node -> Json.string(node, MEMBER_PULL_REQUEST, MEMBER_NUMBER)
                            .flatMap(GitHubClient::count).filter(held -> held == number).isPresent());
            if (member) {
                // the entry is found, but a page that has a successor was not read to the queue's end
                boolean complete = !Json.bool(connection, PAGE_INFO, HAS_NEXT_PAGE);
                return Result.ok(QueueMembership.queued(complete), complete);
            }
            if (!Json.bool(connection, PAGE_INFO, HAS_NEXT_PAGE)) {
                return Result.ok(QueueMembership.absent(true));
            }
            cursor = Json.string(connection, PAGE_INFO, "endCursor").orElse(null);
        }
        return Result.ok(QueueMembership.absent(false), false);
    }

    /** The provider's own reason in an error body: {@code message} (GitHub) or {@code error}. */
    private static String reasonOf(String body) {
        Object json = Json.parseOrNull(body).orElse(null);
        for (String key : List.of(MESSAGE, ERROR)) {
            Optional<String> reason = Json.string(json, key).filter(value -> !value.isBlank());
            if (reason.isPresent()) {
                return reason.get();
            }
        }
        return "";
    }

    /**
     * Reads one pull request for the observation ({@code ci.pr-observe}) through the fixed GraphQL document: its
     * state, the base ref, the head commit, GitHub's merge state, the review decision, the head commit's check rollup
     * state with its contexts and each context's required flag (read into {@code requiredCheckPending} and
     * {@code requiredCheckFailed}; {@code null} when the source does not name them), its merge-queue entry and its
     * merge commit. The REST pull-request read carries
     * neither the merge state nor the queue entry, which is why the observation is GraphQL (module ADR
     * {@code provider-ci/015}).
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull-request number
     * @return the observation's fields; {@code NOT_FOUND} when the pull request does not exist; {@code FAILED} when
     *         the answer lacks a required member or is no JSON object
     */
    public Result<ObservationPayload> pullRequestObservation(String owner, String name, int number) {
        var variables = new LinkedHashMap<String, Object>();
        variables.put(MEMBER_OWNER, owner);
        variables.put(MEMBER_NAME, name);
        variables.put(MEMBER_NUMBER, number);
        Result<Object> data = graphql(PULL_REQUEST_OBSERVATION, variables);
        if (!data.isOk()) {
            return data.asFailure();
        }
        Object answer = Objects.requireNonNull(data.value());
        if (!(answer instanceof Map<?, ?> root) || !root.containsKey(MEMBER_REPOSITORY)) {
            return Result.of(Result.Outcome.FAILED, "the observation response carries no repository member");
        }
        Object pullRequest = Json.at(root, MEMBER_REPOSITORY, MEMBER_PULL_REQUEST).orElse(null);
        if (pullRequest == null) {
            return Result.of(Result.Outcome.NOT_FOUND, owner + "/" + name + "#" + number);
        }
        Optional<PullRequest.State> state = Json.string(pullRequest, STATE).flatMap(GitHubClient::observationState);
        Optional<String> baseBranch = text(pullRequest, "baseRefName");
        Optional<String> headSha = text(pullRequest, "headRefOid");
        if (state.isEmpty() || baseBranch.isEmpty() || headSha.isEmpty()) {
            return Result.of(Result.Outcome.FAILED,
                    "the observation response carries no state, base ref or head commit");
        }
        @Nullable String mergeStateStatus = Json.string(pullRequest, "mergeStateStatus")
                .filter(value -> !value.isBlank()).orElse(null);
        @Nullable String mergeCommitSha = text(pullRequest, "mergeCommit", "oid").orElse(null);
        @Nullable String reviewDecision = Json.string(pullRequest, "reviewDecision")
                .filter(value -> !value.isBlank()).orElse(null);
        @Nullable Object rollup = Json.list(pullRequest, "commits", NODES).stream()
                .findFirst()
                .flatMap(node -> Json.at(node, "commit", "statusCheckRollup"))
                .orElse(null);
        @Nullable String statusCheckRollupState = rollup == null ? null
                : Json.string(rollup, STATE).filter(value -> !value.isBlank()).orElse(null);
        Optional<Integer> requiredFlags = requiredChecksOf(rollup);
        @Nullable Boolean requiredPending = requiredFlags.map(mask -> (mask & REQUIRED_PENDING) != 0).orElse(null);
        @Nullable Boolean requiredFailed = requiredFlags.map(mask -> (mask & REQUIRED_FAILED) != 0).orElse(null);
        return Result.ok(ObservationPayload.builder().state(state.get()).baseBranch(baseBranch.get())
                .headSha(headSha.get()).mergeStateStatus(mergeStateStatus)
                .inMergeQueue(Json.at(pullRequest, "mergeQueueEntry").isPresent()).mergeCommitSha(mergeCommitSha)
                .reviewDecision(reviewDecision).statusCheckRollupState(statusCheckRollupState)
                .requiredCheckPending(requiredPending).requiredCheckFailed(requiredFailed).build());
    }

    /**
     * Reads the required checks of the head commit's check rollup from its contexts into a flag mask: empty when the
     * source does not name every check's required flag — an absent contexts connection, a truncated page
     * ({@code hasNextPage: true}), a node without {@code isRequired}, a context kind the read does not know, a
     * required check without its status, or a completed required check without its conclusion — never a guessed list.
     */
    private static Optional<Integer> requiredChecksOf(@Nullable Object rollup) {
        Optional<List<?>> nodes = contextNodes(rollup);
        if (nodes.isEmpty()) {
            return Optional.empty();
        }
        int mask = 0;
        for (Object node : nodes.get()) {
            int flag = requiredNodeFlag(node);
            if (flag < 0) {
                return Optional.empty();
            }
            mask |= flag;
        }
        return Optional.of(mask);
    }

    private static Optional<List<?>> contextNodes(@Nullable Object rollup) {
        Object contexts = Json.at(rollup, "contexts").orElse(null);
        if (!(contexts instanceof Map<?, ?>)
                || !JSON_FALSE.equals(Json.string(contexts, PAGE_INFO, HAS_NEXT_PAGE).orElse(""))) {
            return Optional.empty();
        }
        return Json.at(contexts, NODES).orElse(null) instanceof List<?> nodes ? Optional.of(nodes)
                : Optional.empty();
    }

    private static int requiredNodeFlag(Object node) {
        String required = Json.string(node, "isRequired").orElse("");
        if (!JSON_TRUE.equals(required) && !JSON_FALSE.equals(required)) {
            return -1;
        }
        String type = Json.string(node, "__typename").orElse("");
        if (!CHECK_RUN.equals(type) && !STATUS_CONTEXT.equals(type)) {
            return -1;
        }
        if (JSON_FALSE.equals(required)) {
            return 0;
        }
        return CHECK_RUN.equals(type) ? requiredCheckRunFlag(node) : requiredStatusContextFlag(node);
    }

    private static int requiredCheckRunFlag(Object node) {
        String status = Json.string(node, STATUS).orElse("");
        if (status.isBlank()) {
            return -1;
        }
        if (!"COMPLETED".equals(status)) {
            return REQUIRED_PENDING;
        }
        String conclusion = Json.string(node, "conclusion").orElse("");
        if (conclusion.isBlank()) {
            return -1;
        }
        return FAILED_CHECK_RUN_CONCLUSIONS.contains(conclusion) ? REQUIRED_FAILED : 0;
    }

    private static int requiredStatusContextFlag(Object node) {
        String state = Json.string(node, STATE).orElse("");
        if (state.isBlank()) {
            return -1;
        }
        if ("PENDING".equals(state) || "EXPECTED".equals(state)) {
            return REQUIRED_PENDING;
        }
        return "FAILURE".equals(state) || "ERROR".equals(state) ? REQUIRED_FAILED : 0;
    }

    /**
     * Reads the rules of one base branch ({@code GET repos/{owner}/{repo}/rules/branches/{branch}}) and reports
     * whether they require the merge queue. The read follows the {@code Link} pagination of the shared base, so a rule
     * beyond the first page is not missed; a read the page cap cut is {@link BranchRules#UNREADABLE}, because a
     * requirement is stated only after a complete read. A credential that may not read the rules ({@code 403}) or a
     * branch whose rules are not available ({@code 404}) is {@link BranchRules#UNREADABLE} too, a value and not a
     * failure: no permission is added to the App's list for this read.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param branch the base branch
     * @return whether the branch requires the merge queue; {@code FAILED} when a page is no JSON array
     */
    public Result<BranchRules> branchRules(String owner, String name, String branch) {
        PagedResult pages = http.getAll(REPOS + owner + "/" + name + RULES + "/"
                + URLEncoder.encode(branch, StandardCharsets.UTF_8) + "?per_page=100", MAX_RULE_PAGES);
        if (pages.pages().isEmpty()) {
            Response failed = pages.last();
            return failed.outcome() == Response.Outcome.HTTP_ERROR
                    && (failed.status() == 403 || failed.status() == 404)
                    ? Result.ok(BranchRules.UNREADABLE)
                    : Result.failed(failed);
        }
        if (!pages.complete()) {
            return Result.ok(BranchRules.UNREADABLE);
        }
        boolean required = false;
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> rules)) {
                return Result.of(Result.Outcome.FAILED, "the branch-rules response is not a JSON array");
            }
            required = required || rules.stream()
                    .anyMatch(rule -> MERGE_QUEUE_RULE.equals(Json.string(rule, "type").orElse("")));
        }
        return Result.ok(required ? BranchRules.MERGE_QUEUE_REQUIRED : BranchRules.MERGE_QUEUE_NOT_REQUIRED);
    }

    /**
     * Posts a comment on a pull request or issue. The token needs the permission set of
     * {@link GitHubOperation#PULL_REQUEST_COMMENT} for a pull request ({@code pull_requests: write}) and of
     * {@link GitHubOperation#ISSUE_COMMENT} for an issue.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull request or issue number
     * @param body   the comment body
     * @return the comment's REST id
     */
    public Result<String> postComment(String owner, String name, int number, String body) {
        Response response = http.send("POST", REPOS + owner + "/" + name + ISSUES + number + "/comments",
                Json.write(Map.of("body", body)), null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return Json.string(Json.parseOrNull(response.body()).orElse(null), "id").map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "comment response without id"));
    }

    /**
     * One existing comment on a pull request or issue, as the close retry checks.
     *
     * @param id   the comment id
     * @param body the comment body
     */
    public record CommentRow(String id, String body) {
    }

    /**
     * Lists the newest comments on an issue or pull request newest-first ({@code GET
     * /repos/{owner}/{repo}/issues/{number}/comments}): GitHub's list has no direction, so the first page's
     * {@code Link: rel="last"} page is read and, when that last page holds fewer than 100 comments, the page before
     * it as well; the newest 100 comments of the list are returned in reverse (newest-first) order. A first page with
     * no last link is the whole list (module ADR {@code provider-ci/021}). The read is bounded to the newest 100
     * comments: a list serving more is the cut outcome ({@link Result#complete()} {@code false}).
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the issue or pull request number
     * @return the newest comments, with {@link Result#complete()} {@code true} only when the whole list fits the
     *         bound; {@code FAILED} when the last-page link is malformed or lies outside the origin or a page is not a
     *         JSON array or an entry lacks its id
     */
    @SuppressWarnings("java:S1075") // GitHub's fixed REST path grammar, not a configurable endpoint
    public Result<List<CommentRow>> issueComments(String owner, String name, int number) {
        String firstPath = REPOS + owner + "/" + name + ISSUES + number + COMMENTS;
        var first = http.getWithHeaders(firstPath);
        if (!first.response().isOk()) {
            return Result.failed(first.response());
        }
        Result<List<CommentRow>> firstPage = commentRows(first.response().body());
        if (!firstPage.isOk()) {
            return firstPage;
        }
        Result<Optional<URI>> last = lastPage(first);
        if (!last.isOk()) {
            return Result.of(Result.Outcome.FAILED, "the comment read's last link is not a URI");
        }
        if (last.value().isEmpty()) {
            return first.header("link").isPresent()
                    ? Result.of(Result.Outcome.FAILED, "the comment read carries no last page")
                    : firstPage;
        }
        URI lastUri = last.value().get();
        if (!http.endpoint().sameOrigin(lastUri)) {
            return Result.of(Result.Outcome.FAILED, "the comment read's last page lies outside the origin");
        }
        Optional<Integer> page = pageNumber(lastUri);
        if (page.isPresent() && page.get() == 1) {
            return Result.ok(firstPage.value(), true);
        }
        return newestComments(lastUri, page, firstPage.value());
    }

    private Result<List<CommentRow>> newestComments(URI lastUri, Optional<Integer> page,
            List<CommentRow> firstPage) {
        Response lastResponse = http.get(lastUri.toString());
        if (!lastResponse.isOk()) {
            return Result.failed(lastResponse);
        }
        Result<List<CommentRow>> lastPage = commentRows(lastResponse.body());
        if (!lastPage.isOk()) {
            return lastPage;
        }
        var comments = new ArrayList<>(lastPage.value());
        if (page.isPresent()) {
            int previousNumber = page.get() - 1;
            while (comments.size() < NEWEST_COMMENT_BOUND && previousNumber >= 1) {
                Result<List<CommentRow>> older = olderComments(lastUri, previousNumber, firstPage);
                if (!older.isOk()) {
                    return older;
                }
                appendNewestDistinct(comments, older.value());
                if (older.value().isEmpty()) {
                    break;
                }
                previousNumber--;
            }
        }
        return Result.ok(List.copyOf(comments), false);
    }

    /**
     * Appends the newest rows of the older page until the newest-comment bound is reached, dropping an id a shifted
     * page already carries so a comment deleted between the page reads never duplicates a row or crowds out a newer
     * comment.
     */
    private static void appendNewestDistinct(List<CommentRow> comments, List<CommentRow> older) {
        for (CommentRow row : older) {
            if (comments.size() >= NEWEST_COMMENT_BOUND) {
                return;
            }
            if (comments.stream().noneMatch(existing -> existing.id().equals(row.id()))) {
                comments.add(row);
            }
        }
    }

    private Result<List<CommentRow>> olderComments(URI lastUri, int previousNumber, List<CommentRow> firstPage) {
        if (previousNumber <= 1) {
            return Result.ok(firstPage);
        }
        Optional<URI> previousUri = withPage(lastUri, previousNumber);
        if (previousUri.isEmpty()) {
            return Result.ok(List.of());
        }
        Response previousResponse = http.get(previousUri.get().toString());
        if (!previousResponse.isOk()) {
            return Result.failed(previousResponse);
        }
        return commentRows(previousResponse.body());
    }

    private static Optional<Integer> pageNumber(URI uri) {
        String query = uri.getRawQuery();
        if (query == null) {
            return Optional.empty();
        }
        for (String pair : query.split("&")) {
            if (pair.startsWith("page=")) {
                try {
                    int page = Integer.parseInt(pair.substring("page=".length()));
                    return page >= 1 ? Optional.of(page) : Optional.empty();
                } catch (NumberFormatException _) {
                    return Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<URI> withPage(URI uri, int page) {
        String replaced = uri.toString().replaceAll("([?&])page=\\d+", "$1page=" + page);
        try {
            return Optional.of(URI.create(replaced));
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    /**
     * @param answer one page answer
     * @return the {@code rel="last"} URI of the {@code Link} header, empty when the answer carries no last link;
     *         {@code FAILED} when the target is no URI
     */
    private static Result<Optional<URI>> lastPage(ResponseWithHeaders answer) {
        Optional<String> link = answer.header("link");
        if (link.isEmpty()) {
            return Result.ok(Optional.empty());
        }
        Matcher matcher = LAST_LINK.matcher(link.get());
        if (!matcher.find()) {
            return Result.ok(Optional.empty());
        }
        try {
            return Result.ok(Optional.of(URI.create(matcher.group(1))));
        } catch (IllegalArgumentException _) {
            return Result.of(Result.Outcome.FAILED, "the comment read's last link is not a URI");
        }
    }

    private static Result<List<CommentRow>> commentRows(String body) {
        if (!(Json.parseOrNull(body).orElse(null) instanceof List<?> comments)) {
            return Result.of(Result.Outcome.FAILED, "a comment list page is not a JSON array");
        }
        var rows = new ArrayList<CommentRow>();
        for (Object comment : comments) {
            Optional<String> id = text(comment, "id");
            if (id.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a comment entry carries no id");
            }
            rows.add(new CommentRow(id.get(), Json.string(comment, "body").orElse("")));
        }
        return Result.ok(List.copyOf(rows.reversed()));
    }

    /**
     * Reads the App's own identity; the client must be authenticated with the App JWT.
     *
     * @return the App's slug and id; {@code AUTH_FAILED} for a refused App JWT
     */
    public Result<AppIdentity> app() {
        Response response = http.get("app");
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<String> slug = Json.string(json, "slug");
        Optional<String> id = Json.string(json, "id");
        if (slug.isEmpty() || id.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the app response carries no slug or id");
        }
        return Result.ok(new AppIdentity(slug.get(), id.get()));
    }

    /**
     * Reads the installation id of the App on an organisation ({@code GET /orgs/{org}/installation}); the client must
     * be authenticated with the App JWT.
     *
     * @param organisation the organisation login
     * @return the installation id, or {@code NOT_FOUND} when the App has no installation for that organisation
     */
    public Result<Long> organisationInstallationId(String organisation) {
        return installationId(ORGS + URLEncoder.encode(organisation, StandardCharsets.UTF_8) + "/installation");
    }

    /**
     * Reads the installation id of the App covering one repository ({@code GET /repos/{owner}/{repo}/installation});
     * the client must be authenticated with the App JWT.
     *
     * @param owner the repository owner
     * @param name  the repository name
     * @return the installation id, or {@code NOT_FOUND} when the App has no installation covering that repository
     */
    public Result<Long> repositoryInstallationId(String owner, String name) {
        return installationId(REPOS + owner + "/" + name + "/installation");
    }

    private Result<Long> installationId(String path) {
        Response response = http.get(path);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Optional<String> id = Json.string(Json.parseOrNull(response.body()).orElse(null), "id")
                .filter(value -> !value.isBlank());
        if (id.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the installation response carries no id");
        }
        try {
            long parsed = Long.parseLong(id.get());
            if (parsed <= 0) {
                return Result.of(Result.Outcome.FAILED, "the installation response carries an invalid id");
            }
            return Result.ok(parsed);
        } catch (NumberFormatException _) {
            return Result.of(Result.Outcome.FAILED, "the installation response carries no numeric id");
        }
    }

    /**
     * Reads one issue by its number. The token needs the permission set of {@link GitHubOperation#ISSUE_READ}; a
     * public issue of another repository is read without a credential.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the issue number; a pull request number is answered too, and flagged
     * @return the issue's fields and whether it is a pull request
     */
    public Result<IssuePayload> issue(String owner, String name, int number) {
        Response response = http.get(REPOS + owner + "/" + name + ISSUES + number);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        if (json == null) {
            return Result.of(Result.Outcome.FAILED, NOT_JSON);
        }
        Optional<String> title = Json.string(json, TITLE).filter(t -> !t.isBlank());
        Optional<String> state = Json.string(json, STATE).filter(s -> !s.isBlank());
        Optional<String> url = Json.string(json, "html_url").filter(u -> !u.isBlank());
        if (title.isEmpty() || state.isEmpty() || url.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the issue response carries no title, state or URL");
        }
        var labels = Json.list(json, "labels").stream().map(label -> Json.string(label, "name"))
                .flatMap(Optional::stream).toList();
        var assignees = Json.list(json, "assignees").stream().map(assignee -> Json.string(assignee, LOGIN))
                .flatMap(Optional::stream).toList();
        var issue = Issue.builder().title(title.get()).body(Json.string(json, "body").orElse(""))
                .labels(labels)
                .milestone(Json.string(json, "milestone", TITLE).filter(value -> !value.isBlank()).orElse(null))
                .assignees(assignees).state(state.get()).url(url.get()).build();
        return Result.ok(new IssuePayload(issue, Json.at(json, PULL_REQUEST).isPresent()));
    }

    /**
     * Reads whether an issue number names a pull request, the one fact the comment guard needs: the answer is read
     * for its {@code pull_request} member alone, so an issue whose answer lacks a title, a state or a URL is still an
     * issue. The token needs the permission set of {@link GitHubOperation#ISSUE_READ}.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the issue or pull request number
     * @return whether the number is a pull request; {@code FAILED} when the body is not JSON
     */
    public Result<Boolean> isPullRequest(String owner, String name, int number) {
        Response response = http.get(REPOS + owner + "/" + name + ISSUES + number);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        if (json == null) {
            return Result.of(Result.Outcome.FAILED, NOT_JSON);
        }
        return Result.ok(Json.at(json, PULL_REQUEST).isPresent());
    }

    /**
     * Reads one pull request by its number. The token needs the permission set of
     * {@link GitHubOperation#PULL_REQUEST_READ}.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull-request number; an issue number is answered {@code NOT_FOUND} by GitHub
     * @return the pull request's fields; {@code FAILED} when the body is not JSON or lacks a required member
     */
    public Result<PullRequestPayload> pullRequest(String owner, String name, int number) {
        Response response = http.get(REPOS + owner + "/" + name + PULLS + number);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<PullRequest.State> state = Json.string(json, STATE)
                .flatMap(value -> stateOf(value, Json.bool(json, MERGED)));
        Optional<String> title = text(json, TITLE);
        Optional<String> author = text(json, "user", LOGIN);
        Optional<String> baseBranch = text(json, BASE, "ref");
        Optional<String> headBranch = text(json, HEAD, "ref");
        Optional<String> headSha = text(json, HEAD, "sha");
        Optional<Integer> changedFiles = Json.string(json, "changed_files").flatMap(GitHubClient::count);
        if (state.isEmpty() || title.isEmpty() || author.isEmpty() || baseBranch.isEmpty() || headBranch.isEmpty()
                || headSha.isEmpty() || changedFiles.isEmpty()) {
            return Result.of(Result.Outcome.FAILED,
                    "the pull request response carries no state, title, author, base, head or changed-file count");
        }
        @Nullable HeadRepository head = headRepositoryOf(json).orElse(null);
        String baseFullName = text(json, BASE, REPO, "full_name").orElse(owner + "/" + name);
        boolean fork = head != null && !(head.owner() + "/" + head.name()).equalsIgnoreCase(baseFullName);
        return Result.ok(PullRequestPayload.builder().state(state.get()).title(title.get())
                .body(Json.string(json, "body").orElse("")).author(author.get()).baseBranch(baseBranch.get())
                .headBranch(headBranch.get()).headSha(headSha.get()).headRepositoryRef(head).fork(fork)
                .maintainerCanModify(Json.bool(json, "maintainer_can_modify")).changedFiles(changedFiles.get())
                .nodeId(text(json, "node_id").orElse(null))
                .build());
    }

    /**
     * Reads the changed paths of a pull request, 100 files per page, through the {@code Link} pagination. The token
     * needs the permission set of {@link GitHubOperation#PULL_REQUEST_READ}.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull-request number
     * @return the changed files in GitHub's order, a renamed one with its {@code previous_filename}; {@code complete} is {@code false} when the page cap (or a next
     *         link outside the origin) cut the list; {@code FAILED} when a page is not a JSON array or an entry
     *         carries no usable {@code filename}
     */
    public Result<List<ChangedFile>> pullRequestFiles(String owner, String name, int number) {
        PagedResult pages = http.getAll(REPOS + owner + "/" + name + PULLS + number + "/files?per_page=100",
                MAX_FILE_PAGES);
        if (!pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var changed = new ArrayList<ChangedFile>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> files)) {
                return Result.of(Result.Outcome.FAILED, "a changed-files page is not a JSON array");
            }
            for (Object file : files) {
                Optional<String> filename = fileName(file, "filename");
                if (filename.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a changed-files entry carries no usable filename");
                }
                changed.add(new ChangedFile(filename.get(), fileName(file, "previous_filename").orElse(null),
                        text(file, STATUS).filter("renamed"::equals).isPresent()));
            }
        }
        return Result.ok(List.copyOf(changed), pages.complete());
    }

    /**
     * Reads whether the credential can push to a repository: the {@code permissions.push} member of
     * {@code GET repos/{owner}/{repo}}.
     *
     * @param owner the repository owner
     * @param name  the repository name
     * @return whether the credential can push; {@code false} when the response carries no such member;
     *         {@code NOT_FOUND} when the credential cannot see the repository, which the caller reads as not
     *         writable
     */
    public Result<Boolean> canPush(String owner, String name) {
        Response response = http.get(REPOS + owner + "/" + name);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return Result.ok(Json.bool(Json.parseOrNull(response.body()).orElse(null), "permissions", "push"));
    }

    /**
     * Reads the checks of one commit ({@code ci.checks}). The check-run read is always attempted first; a credential
     * GitHub refuses for the Checks API ({@code 403}) gets the commit statuses and the check suites it can see, and the
     * answer is incomplete with its cause. A page cap is incomplete too, never complete.
     *
     * @param owner     the repository owner
     * @param name      the repository name
     * @param commitSha the commit whose checks are read
     * @return the checks with the completeness of the read; {@code FAILED} when a page is no JSON object or an entry
     *         lacks a required member
     */
    public Result<CheckRuns> checks(String owner, String name, String commitSha) {
        PagedResult pages = http.getAll(REPOS + owner + "/" + name + COMMITS + commitSha + CHECK_RUNS,
                MAX_CHECK_PAGES);
        if (pages.pages().isEmpty()) {
            Response failed = pages.last();
            return failed.outcome() == Response.Outcome.HTTP_ERROR && failed.status() == 403
                    ? checksFromStatuses(owner, name, commitSha) : Result.failed(failed);
        }
        if (!pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var checks = new ArrayList<CheckRuns.Check>();
        for (String page : pages.pages()) {
            Result<List<CheckRuns.Check>> pageChecks = checkRunPage(page);
            if (!pageChecks.isOk()) {
                return pageChecks.asFailure();
            }
            checks.addAll(Objects.requireNonNull(pageChecks.value()));
        }
        CheckRuns runs = pages.complete() ? CheckRuns.complete(checks)
                : CheckRuns.incomplete(checks, "the check-run read reached its page cap");
        return Result.ok(runs, runs.completeness().complete());
    }

    private static Result<List<CheckRuns.Check>> checkRunPage(String page) {
        Object json = Json.parseOrNull(page).orElse(null);
        if (json == null || !(Json.at(json, "check_runs").orElse(null) instanceof List<?>)) {
            return Result.of(Result.Outcome.FAILED, "a check-run page carries no check_runs array");
        }
        var checks = new ArrayList<CheckRuns.Check>();
        for (Object run : Json.list(json, "check_runs")) {
            Optional<String> runName = text(run, "name");
            Optional<String> status = text(run, STATUS);
            if (runName.isEmpty() || status.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a check run carries no name or status");
            }
            checks.add(new CheckRuns.Check(runName.get(), checkState(status.get()), conclusionOf(run)));
        }
        return Result.ok(List.copyOf(checks));
    }

    /**
     * The fallback of {@link #checks(String, String, String)}: the commit statuses and the check suites the credential
     * can see, with the incomplete completeness the refused check-run read leaves.
     */
    private Result<CheckRuns> checksFromStatuses(String owner, String name, String commitSha) {
        Response status = http.get(REPOS + owner + "/" + name + COMMITS + commitSha + STATUS_PATH);
        if (!status.isOk()) {
            return Result.failed(status);
        }
        Object json = Json.parseOrNull(status.body()).orElse(null);
        if (json == null) {
            return Result.of(Result.Outcome.FAILED, "the commit-status response is not JSON");
        }
        Result<List<CheckRuns.Check>> statuses = commitStatusChecks(json);
        if (!statuses.isOk()) {
            return statuses.asFailure();
        }
        Response suites = http.get(REPOS + owner + "/" + name + COMMITS + commitSha + CHECK_SUITES);
        var checks = new ArrayList<>(Objects.requireNonNull(statuses.value()));
        if (suites.isOk()) {
            Result<List<CheckRuns.Check>> suiteChecks = suiteChecks(Json.parseOrNull(suites.body()).orElse(null));
            if (!suiteChecks.isOk()) {
                return suiteChecks.asFailure();
            }
            checks.addAll(Objects.requireNonNull(suiteChecks.value()));
        } else if (suites.outcome() != Response.Outcome.HTTP_ERROR
                || (suites.status() != 403 && suites.status() != 404)) {
            return Result.failed(suites);
        }
        CheckRuns runs = CheckRuns.incomplete(checks,
                "the credential cannot read the check runs of the commit; read the commit statuses and check suites");
        return Result.ok(runs, runs.completeness().complete());
    }

    private static Result<List<CheckRuns.Check>> commitStatusChecks(Object json) {
        var checks = new ArrayList<CheckRuns.Check>();
        if (!(Json.at(json, "statuses").orElse(null) instanceof List<?> statuses)) {
            return Result.of(Result.Outcome.FAILED, "the commit-status response carries no statuses array");
        }
        for (Object entry : statuses) {
            Optional<String> context = text(entry, "context");
            Optional<String> state = text(entry, STATE);
            if (context.isEmpty() || state.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a commit status carries no context or state");
            }
            checks.add(new CheckRuns.Check(context.get(), commitStatusState(state.get()),
                    commitStatusConclusion(state.get())));
        }
        return Result.ok(List.copyOf(checks));
    }

    private static Result<List<CheckRuns.Check>> suiteChecks(Object suiteJson) {
        var checks = new ArrayList<CheckRuns.Check>();
        if (!(Json.at(suiteJson, "check_suites").orElse(null) instanceof List<?> suites)) {
            return Result.of(Result.Outcome.FAILED, "the check-suite response carries no check_suites array");
        }
        for (Object suite : suites) {
            Optional<String> suiteName = text(suite, "app", "name");
            Optional<String> suiteStatus = text(suite, STATUS);
            if (suiteName.isEmpty() || suiteStatus.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a check suite carries no app name or status");
            }
            checks.add(new CheckRuns.Check(suiteName.get(), checkState(suiteStatus.get()), conclusionOf(suite)));
        }
        return Result.ok(List.copyOf(checks));
    }

    /**
     * Creates a pull request ({@code POST /repos/{owner}/{repo}/pulls}).
     *
     * @param owner the repository owner
     * @param name  the repository name
     * @param head  the head branch, {@code owner:branch} for a fork's
     * @param base  the base branch
     * @param title the title
     * @param body  the body
     * @param draft whether the pull request is a draft
     * @return the pull request's number and URL; a branch that already has an open pull request is {@code REJECTED}
     *         with GitHub's detail
     */
    public Result<CreatedPayload> createPullRequest(String owner, String name, String head, String base, String title,
            String body, boolean draft) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put(TITLE, title);
        payload.put(HEAD, head);
        payload.put(BASE, base);
        payload.put("body", body);
        payload.put("draft", draft);
        return created(http.send("POST", REPOS + owner + "/" + name + "/pulls", Json.write(payload), null));
    }

    /**
     * Edits the body of a recorded pull request ({@code PATCH /repos/{owner}/{repo}/pulls/{number}}).
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull request number
     * @param body   the body to write
     * @return the pull request's number and URL
     */
    public Result<CreatedPayload> editPullRequestBody(String owner, String name, int number, String body) {
        return created(http.send(PATCH, REPOS + owner + "/" + name + PULLS + number,
                Json.write(Map.of("body", body)), null));
    }

    private static Result<CreatedPayload> created(Response response) {
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<Integer> number = Json.string(json, MEMBER_NUMBER).flatMap(GitHubClient::count);
        Optional<String> url = text(json, "html_url");
        if (number.isEmpty() || number.get() < 1 || url.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the pull-request answer carries no number or URL");
        }
        return Result.ok(new CreatedPayload(number.get(), url.get()));
    }

    /**
     * Lists the pull requests of one head branch in every state ({@code GET
     * /repos/{owner}/{repo}/pulls?head=owner:branch&state=all}).
     *
     * @param owner     the repository owner
     * @param name      the repository name
     * @param headOwner the head repository's owner
     * @param branch    the head branch
     * @return the pull requests; {@code complete} is {@code false} when the page cap cut the list
     */
    public Result<List<PullRequestRow>> pullRequests(String owner, String name, String headOwner, String branch) {
        String head = URLEncoder.encode(headOwner + ":" + branch, StandardCharsets.UTF_8);
        PagedResult pages = http.getAll(REPOS + owner + "/" + name + "/pulls?head=" + head + "&state=all&per_page=100",
                MAX_FILE_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var rows = new ArrayList<PullRequestRow>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> pullRequests)) {
                return Result.of(Result.Outcome.FAILED, "a pull-request list page is not a JSON array");
            }
            for (Object pullRequest : pullRequests) {
                Optional<Integer> number = Json.string(pullRequest, MEMBER_NUMBER).flatMap(GitHubClient::count);
                Optional<PullRequest.State> state = Json.string(pullRequest, STATE)
                        .flatMap(value -> stateOf(value, Json.at(pullRequest, "merged_at").isPresent()));
                if (number.isEmpty() || number.get() < 1 || state.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED,
                            "a pull-request list entry carries no number or no known state");
                }
                rows.add(new PullRequestRow(number.get(), state.get()));
            }
        }
        return Result.ok(List.copyOf(rows), pages.complete());
    }

    /**
     * Reads the state of one pull request ({@code GET /repos/{owner}/{repo}/pulls/{number}}), without the fields the
     * pull-request view needs.
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull request number
     * @return the state; {@code FAILED} when the answer carries no usable state
     */
    public Result<PullRequest.State> pullRequestState(String owner, String name, int number) {
        Response response = http.get(REPOS + owner + "/" + name + PULLS + number);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        return Json.string(json, STATE).flatMap(value -> stateOf(value, Json.bool(json, MERGED)))
                .map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "the pull request answer carries no usable state"));
    }

    /**
     * Closes one pull request without merging it ({@code PATCH /repos/{owner}/{repo}/pulls/{number}} with
     * {@code state: closed}).
     *
     * @param owner  the repository owner
     * @param name   the repository name
     * @param number the pull request number
     * @return whether the close was accepted
     */
    public Result<Boolean> closePullRequest(String owner, String name, int number) {
        Response response = http.send(PATCH, REPOS + owner + "/" + name + PULLS + number,
                Json.write(Map.of(STATE, "closed")), null);
        return response.isOk() ? Result.ok(Boolean.TRUE) : Result.failed(response);
    }

    /**
     * Lists the workflow runs of one head commit ({@code GET /repos/{owner}/{repo}/actions/runs?head_sha={sha}}).
     *
     * @param owner     the repository owner
     * @param name      the repository name
     * @param commitSha the head commit
     * @return the runs; {@code complete} is {@code false} when the page cap cut the list
     */
    public Result<List<RunEntry>> workflowRuns(String owner, String name, String commitSha) {
        PagedResult pages = http.getAll(REPOS + owner + "/" + name + ACTIONS_RUNS
                + URLEncoder.encode(commitSha, StandardCharsets.UTF_8), MAX_RUN_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var runs = new ArrayList<RunEntry>();
        for (String page : pages.pages()) {
            Object json = Json.parseOrNull(page).orElse(null);
            if (json == null || !(Json.at(json, "workflow_runs").orElse(null) instanceof List<?>)) {
                return Result.of(Result.Outcome.FAILED, "a workflow-run page carries no workflow_runs array");
            }
            for (Object run : Json.list(json, "workflow_runs")) {
                Optional<String> id = text(run, "id");
                Optional<String> status = text(run, STATUS);
                Optional<String> headSha = text(run, "head_sha");
                if (id.isEmpty() || status.isEmpty() || headSha.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a workflow run carries no id, status or head commit");
                }
                runs.add(RunEntry.builder().id(id.get()).name(Json.string(run, "name").orElse(""))
                        .status(status.get()).headSha(headSha.get()).build());
            }
        }
        return Result.ok(List.copyOf(runs), pages.complete());
    }

    /**
     * Cancels one workflow run ({@code POST /repos/{owner}/{repo}/actions/runs/{id}/cancel}).
     *
     * @param owner the repository owner
     * @param name  the repository name
     * @param runId the run id
     * @return whether the cancel was accepted
     */
    public Result<Boolean> cancelRun(String owner, String name, String runId) {
        Response response = http.send("POST", REPOS + owner + "/" + name + "/actions/runs/" + runId + "/cancel", null,
                null);
        return response.isOk() ? Result.ok(Boolean.TRUE) : Result.failed(response);
    }

    /**
     * One repository of an organisation's list: the owner and the name the forge reports.
     *
     * @param owner the owner login
     * @param name  the repository name
     */
    public record RepositorySlug(String owner, String name) {
    }

    /**
     * The organisation's repositories a read saw, with the completeness of the read.
     *
     * @param repositories the repositories in GitHub's order
     * @param completeness whether the read is complete, or the bound that cut it
     */
    public record OrganisationRead(List<RepositorySlug> repositories, CheckRuns.Completeness completeness) {

        /**
         * @param repositories the repositories
         * @param completeness the completeness of the read
         */
        public OrganisationRead {
            repositories = List.copyOf(repositories);
        }
    }

    /**
     * One match of a code search: the repository, the path and the matched excerpt.
     *
     * @param owner   the owner login of the matched repository
     * @param name    the name of the matched repository
     * @param path    the path of the matched file
     * @param excerpt the matched excerpt; empty where the answer carries none
     */
    @Builder
    public record SearchHit(String owner, String name, String path, String excerpt) {
    }

    /**
     * The matches of a code search a read saw, with the completeness of the read.
     *
     * @param hits         the matches in GitHub's order
     * @param completeness whether the read is complete, or the bound that cut it
     */
    public record SearchAnswer(List<SearchHit> hits, CheckRuns.Completeness completeness) {

        /**
         * @param hits         the matches
         * @param completeness the completeness of the read
         */
        public SearchAnswer {
            hits = List.copyOf(hits);
        }
    }

    /**
     * Lists the repositories of an organisation ({@code GET /orgs/{org}/repos?type=all}). An organisation the
     * credential cannot see (an installation that does not cover it) answers {@code 404}, which is
     * {@link CheckRuns.Completeness#NOT_VISIBLE} and not an error: the forge reports a visibility answer.
     *
     * @param organisation the organisation login
     * @return the repositories with the completeness of the read
     */
    public Result<OrganisationRead> organisationRepositories(String organisation) {
        PagedResult pages = http.getAll(ORGS + URLEncoder.encode(organisation, StandardCharsets.UTF_8)
                + "/repos?type=all&per_page=100", MAX_ORGANISATION_PAGES);
        if (pages.pages().isEmpty()) {
            Response failed = pages.last();
            return failed.outcome() == Response.Outcome.HTTP_ERROR && (failed.status() == 404 || failed.status() == 403)
                    ? Result.ok(new OrganisationRead(List.of(), CheckRuns.Completeness.NOT_VISIBLE), false)
                    : Result.failed(failed);
        }
        if (!pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        Result<List<RepositorySlug>> read = slugsOf(pages.pages());
        if (!read.isOk()) {
            return read.asFailure();
        }
        List<RepositorySlug> repositories = Objects.requireNonNull(read.value());
        Result<CheckRuns.Completeness> completeness = organisationCompleteness(organisation, pages.complete(),
                repositories.size());
        if (!completeness.isOk()) {
            return completeness.asFailure();
        }
        CheckRuns.Completeness value = Objects.requireNonNull(completeness.value());
        return Result.ok(new OrganisationRead(repositories, value), value.complete());
    }

    /**
     * @param pages the pages of the organisation read
     * @return the repositories they name; {@code FAILED} when a page is no JSON array or an entry carries no owner or
     *         name
     */
    private static Result<List<RepositorySlug>> slugsOf(List<String> pages) {
        var repositories = new ArrayList<RepositorySlug>();
        for (String page : pages) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
                return Result.of(Result.Outcome.FAILED, "an organisation repository page is not a JSON array");
            }
            for (Object entry : entries) {
                Optional<String> owner = text(entry, MEMBER_OWNER, LOGIN);
                Optional<String> name = text(entry, MEMBER_NAME);
                if (owner.isEmpty() || name.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "an organisation repository carries no owner or name");
                }
                repositories.add(new RepositorySlug(owner.get(), name.get()));
            }
        }
        return Result.ok(List.copyOf(repositories));
    }

    /**
     * The completeness of the organisation read: a cut page is {@code PAGE_CAP}; a totals read the credential may not
     * make — a rate limit included, which keeps its own outcome — or one whose total exceeds the list is
     * {@code NOT_VISIBLE}, never a complete list of a population the read cannot show to be whole.
     */
    private Result<CheckRuns.Completeness> organisationCompleteness(String organisation, boolean allPagesRead,
            int listed) {
        if (!allPagesRead) {
            return Result.ok(CheckRuns.Completeness.PAGE_CAP);
        }
        Result<Integer> reported = reportedRepositoryCount(organisation);
        if (reported.outcome() == Result.Outcome.RATE_LIMITED) {
            return reported.asFailure();
        }
        if (reported.isOk() && listed >= Objects.requireNonNull(reported.value())) {
            return Result.ok(CheckRuns.Completeness.COMPLETE);
        }
        if (appInstallationCredential) {
            return installationCompleteness(listed);
        }
        return Result.ok(CheckRuns.Completeness.NOT_VISIBLE);
    }

    /**
     * The App installation's own proof of the whole visible set: the installation's repository read answers
     * {@code repository_selection} and {@code total_count}. Only a selection of {@code all} whose total the listed
     * repositories reach proves the visible set is the whole set the credential can read; a selected subset, an
     * absent member and a total above the list all stay {@code NOT_VISIBLE} (module ADR {@code provider-ci/023}).
     *
     * @param listed the number of repositories the organisation list named
     * @return {@code COMPLETE}, {@code NOT_VISIBLE}, or a failed read (a rate limit keeps its own outcome)
     */
    private Result<CheckRuns.Completeness> installationCompleteness(int listed) {
        Response response = http.get("installation/repositories?per_page=100");
        if (!response.isOk()) {
            if (response.outcome() == Response.Outcome.RATE_LIMITED) {
                return Result.failed(response);
            }
            return Result.ok(CheckRuns.Completeness.NOT_VISIBLE);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<String> selection = Json.string(json, "repository_selection").filter(value -> !value.isBlank());
        Optional<Integer> total = Json.string(json, "total_count").flatMap(GitHubClient::count);
        if (selection.isEmpty() || total.isEmpty() || !"all".equalsIgnoreCase(selection.get())) {
            return Result.ok(CheckRuns.Completeness.NOT_VISIBLE);
        }
        return Result.ok(listed >= total.get() ? CheckRuns.Completeness.COMPLETE
                : CheckRuns.Completeness.NOT_VISIBLE);
    }

    /**
     * Reads the number of repositories GitHub reports for the organisation ({@code GET /orgs/{org}}). Both
     * {@code public_repos} and {@code total_private_repos} must be present: GitHub omits {@code total_private_repos}
     * from an installation-token answer, in which case the read cannot show that no private repository sits outside
     * the installation and fails closed as {@code NOT_VISIBLE}.
     *
     * @param organisation the organisation login
     * @return the reported total, or a failed read when either count is absent
     */
    private Result<Integer> reportedRepositoryCount(String organisation) {
        Response response = http.get(ORGS + URLEncoder.encode(organisation, StandardCharsets.UTF_8));
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<Integer> publicRepos = Json.string(json, "public_repos").flatMap(GitHubClient::count);
        Optional<Integer> privateRepos = Json.string(json, "total_private_repos").flatMap(GitHubClient::count);
        if (publicRepos.isEmpty() || privateRepos.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the organisation answer carries no full repository count");
        }
        return Result.ok(publicRepos.get() + privateRepos.get());
    }

    /**
     * Lists the open code scanning alerts of a Git reference ({@code GET
     * /repos/{owner}/{repo}/code-scanning/alerts?state=open&ref=...}). A repository without code scanning enabled is
     * its own {@link CodeScanningRead.NotEnabled} answer, never an empty list; a {@code 404} saying that no analysis
     * was found is an empty complete list. The token needs {@link GitHubOperation#CODE_SCANNING_READ}.
     *
     * @param owner the repository owner
     * @param name  the repository name
     * @param ref   the Git reference, for example {@code refs/pull/12/merge}
     * @param tools the configured tool names to keep; alerts of other tools are skipped before their members are
     *              validated
     * @return the open alerts of the configured tools with the completeness of the read; {@code FAILED} when a page
     *         is no JSON array or a configured alert lacks a required member
     */
    public Result<CodeScanningRead> codeScanningAlerts(String owner, String name, String ref, Set<String> tools) {
        if (ref.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the code scanning ref is never blank");
        }
        Objects.requireNonNull(tools, "tools");
        String target = REPOS + owner + "/" + name + CODE_SCANNING + "alerts?state=open&ref="
                + URLEncoder.encode(ref, StandardCharsets.UTF_8) + PER_PAGE_100;
        PagedResult pages = http.getAll(target, MAX_CODE_SCANNING_PAGES);
        if (pages.pages().isEmpty()) {
            return emptyOrFailure(pages.last(), List.<CodeScanningAlert>of());
        }
        if (!pages.last().isOk()) {
            return failedOrNotEnabled(pages.last());
        }
        var alerts = new ArrayList<CodeScanningAlert>();
        for (String page : pages.pages()) {
            Result<List<CodeScanningAlert>> parsed = alertPage(page, tools);
            if (!parsed.isOk()) {
                return parsed.asFailure();
            }
            alerts.addAll(Objects.requireNonNull(parsed.value()));
        }
        var answer = new CodeScanningRead.Available<>(List.copyOf(alerts), pages.complete());
        return Result.ok(answer, pages.complete());
    }

    private static Result<List<CodeScanningAlert>> alertPage(String page, Set<String> tools) {
        if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> alerts)) {
            return Result.of(Result.Outcome.FAILED, "a code-scanning alert page is not a JSON array");
        }
        var parsed = new ArrayList<CodeScanningAlert>();
        for (Object alert : alerts) {
            Optional<String> tool = text(alert, "tool", MEMBER_NAME);
            if (tool.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a code-scanning alert carries no tool name");
            }
            if (!tools.contains(tool.get())) {
                continue;
            }
            Result<CodeScanningAlert> one = alertOf(alert);
            if (!one.isOk()) {
                return one.asFailure();
            }
            parsed.add(Objects.requireNonNull(one.value()));
        }
        return Result.ok(List.copyOf(parsed));
    }

    private static Result<CodeScanningAlert> alertOf(Object json) {
        Optional<Integer> number = Json.string(json, MEMBER_NUMBER).flatMap(GitHubClient::count)
                .filter(value -> value >= 1);
        Optional<String> tool = text(json, "tool", MEMBER_NAME);
        Optional<String> ruleId = text(json, "rule", "id");
        Optional<String> path = text(json, MOST_RECENT_INSTANCE, "location", "path");
        Optional<Integer> line = Json.string(json, MOST_RECENT_INSTANCE, "location", "start_line")
                .flatMap(GitHubClient::count).filter(value -> value >= 1);
        Optional<String> message = text(json, MOST_RECENT_INSTANCE, MESSAGE, "text");
        if (number.isEmpty() || tool.isEmpty() || ruleId.isEmpty() || path.isEmpty() || line.isEmpty()
                || message.isEmpty()) {
            return Result.of(Result.Outcome.FAILED,
                    "a code-scanning alert carries no number, tool, rule id, location or message");
        }
        return Result.ok(CodeScanningAlert.builder().number(number.get()).tool(tool.get()).ruleId(ruleId.get())
                .path(path.get()).line(line.get())
                .securitySeverity(text(json, "rule", "security_severity_level").orElse(null))
                .ruleLevel(text(json, "rule", "severity").orElse(null)).message(message.get())
                .help(text(json, "rule", "help").orElse(null)).build());
    }

    /**
     * Lists the instances of one code scanning alert ({@code GET
     * /repos/{owner}/{repo}/code-scanning/alerts/{alert_number}/instances}), the read that tells an alert the pull
     * request raised from one the base branch already has. The token needs
     * {@link GitHubOperation#CODE_SCANNING_READ}.
     *
     * @param owner       the repository owner
     * @param name        the repository name
     * @param alertNumber the alert number, at least 1
     * @return the instances in GitHub's order with the completeness of the read; {@code FAILED} when a page is no JSON
     *         array or an instance lacks its ref or commit
     */
    public Result<CodeScanningRead> codeScanningAlertInstances(String owner, String name, int alertNumber) {
        if (alertNumber < 1) {
            return Result.of(Result.Outcome.REJECTED, "the alert number is at least 1");
        }
        String target = REPOS + owner + "/" + name + CODE_SCANNING + "alerts/" + alertNumber
                + "/instances?per_page=100";
        PagedResult pages = http.getAll(target, MAX_CODE_SCANNING_PAGES);
        if (pages.pages().isEmpty()) {
            return emptyOrFailure(pages.last(), List.<CodeScanningAlert.Instance>of());
        }
        if (!pages.last().isOk()) {
            return failedOrNotEnabled(pages.last());
        }
        var instances = new ArrayList<CodeScanningAlert.Instance>();
        for (String page : pages.pages()) {
            Result<List<CodeScanningAlert.Instance>> parsed = instancePage(page);
            if (!parsed.isOk()) {
                return parsed.asFailure();
            }
            instances.addAll(Objects.requireNonNull(parsed.value()));
        }
        var answer = new CodeScanningRead.Available<>(List.copyOf(instances), pages.complete());
        return Result.ok(answer, pages.complete());
    }

    private static Result<List<CodeScanningAlert.Instance>> instancePage(String page) {
        if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
            return Result.of(Result.Outcome.FAILED, "a code-scanning instance page is not a JSON array");
        }
        var instances = new ArrayList<CodeScanningAlert.Instance>();
        for (Object entry : entries) {
            Optional<String> ref = text(entry, "ref");
            Optional<String> commit = text(entry, "commit_sha");
            if (ref.isEmpty() || commit.isEmpty()) {
                return Result.of(Result.Outcome.FAILED,
                        "a code-scanning alert instance carries no ref or commit");
            }
            instances.add(new CodeScanningAlert.Instance(ref.get(), commit.get()));
        }
        return Result.ok(List.copyOf(instances));
    }

    /**
     * Lists the code scanning analyses of one commit for one tool ({@code GET
     * /repos/{owner}/{repo}/code-scanning/analyses?ref=...&tool_name=...}). A {@code 404} saying that no analysis was
     * found is an empty complete list, not a failure. The token needs {@link GitHubOperation#CODE_SCANNING_READ}.
     *
     * @param owner    the repository owner
     * @param name     the repository name
     * @param ref      the commit or reference the analyses cover
     * @param toolName the SARIF tool name
     * @return the analyses with the completeness of the read; {@code FAILED} when a page is no JSON array or an
     *         analysis lacks its tool, commit or error member
     */
    public Result<CodeScanningRead> codeScanningAnalyses(String owner, String name, String ref, String toolName) {
        if (ref.isBlank() || toolName.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the commit and the tool name are never blank");
        }
        String target = REPOS + owner + "/" + name + CODE_SCANNING + "analyses?ref="
                + URLEncoder.encode(ref, StandardCharsets.UTF_8) + "&tool_name="
                + URLEncoder.encode(toolName, StandardCharsets.UTF_8) + PER_PAGE_100;
        PagedResult pages = http.getAll(target, MAX_CODE_SCANNING_PAGES);
        if (pages.pages().isEmpty()) {
            return emptyOrFailure(pages.last(), List.<CodeScanningAlert.Analysis>of());
        }
        if (!pages.last().isOk()) {
            return failedOrNotEnabled(pages.last());
        }
        var analyses = new ArrayList<CodeScanningAlert.Analysis>();
        for (String page : pages.pages()) {
            Result<List<CodeScanningAlert.Analysis>> parsed = analysisPage(page);
            if (!parsed.isOk()) {
                return parsed.asFailure();
            }
            analyses.addAll(Objects.requireNonNull(parsed.value()));
        }
        var answer = new CodeScanningRead.Available<>(List.copyOf(analyses), pages.complete());
        return Result.ok(answer, pages.complete());
    }

    /**
     * Dismisses one code scanning alert ({@code PATCH /repos/{owner}/{repo}/code-scanning/alerts/{alert_number}} with
     * {@code state: dismissed}, the dismissed reason and the comment). The write uses the operator's user access token
     * and the permission set of {@link GitHubOperation#CODE_SCANNING_DISMISS}.
     *
     * @param owner           the repository owner
     * @param name            the repository name
     * @param alertNumber     the alert number, at least 1
     * @param dismissedReason one of GitHub's dismissal reasons ({@code false positive}, {@code won't fix},
     *                        {@code used in tests}, {@code mitigated})
     * @param comment         the dismissal comment, at most 280 characters
     * @return whether GitHub accepted the dismissal; a refused dismissal stays a failed result, never a success
     */
    public Result<Boolean> dismissCodeScanningAlert(String owner, String name, int alertNumber,
            String dismissedReason, String comment) {
        if (alertNumber < 1) {
            return Result.of(Result.Outcome.REJECTED, "the alert number is at least 1");
        }
        if (dismissedReason.isBlank()) {
            return Result.of(Result.Outcome.REJECTED, "the dismissed reason is never blank");
        }
        var body = new LinkedHashMap<String, Object>();
        body.put(STATE, "dismissed");
        body.put("dismissed_reason", dismissedReason);
        body.put("dismissed_comment", comment);
        Response response = http.send(PATCH, REPOS + owner + "/" + name + CODE_SCANNING + "alerts/" + alertNumber,
                Json.write(body), null);
        return response.isOk() ? Result.ok(Boolean.TRUE) : Result.failed(response);
    }

    private static Result<List<CodeScanningAlert.Analysis>> analysisPage(String page) {
        if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
            return Result.of(Result.Outcome.FAILED, "a code-scanning analysis page is not a JSON array");
        }
        var analyses = new ArrayList<CodeScanningAlert.Analysis>();
        for (Object entry : entries) {
            Optional<String> tool = text(entry, "tool", MEMBER_NAME);
            Optional<String> commit = text(entry, "commit_sha");
            if (tool.isEmpty() || commit.isEmpty() || !(Json.at(entry, ERROR).orElse(null) instanceof String err)) {
                return Result.of(Result.Outcome.FAILED,
                        "a code-scanning analysis carries no tool, commit or error member");
            }
            analyses.add(new CodeScanningAlert.Analysis(tool.get(), commit.get(), !err.isBlank()));
        }
        return Result.ok(List.copyOf(analyses));
    }

    private static <T> Result<CodeScanningRead> emptyOrFailure(Response response, T empty) {
        if (codeScanningNotEnabled(response)) {
            return Result.ok(new CodeScanningRead.NotEnabled(), false);
        }
        if (noAnalysisFound(response)) {
            return Result.ok(new CodeScanningRead.Available<>(empty, true), true);
        }
        return Result.failed(response);
    }

    private static Result<CodeScanningRead> failedOrNotEnabled(Response response) {
        return codeScanningNotEnabled(response) ? Result.ok(new CodeScanningRead.NotEnabled(), false)
                : Result.failed(response);
    }

    private static boolean codeScanningNotEnabled(Response response) {
        if (response.outcome() != Response.Outcome.HTTP_ERROR || response.status() != 403) {
            return false;
        }
        String message = messageOf(response);
        return (message.contains("advanced security") || message.contains("code scanning"))
                && message.contains("not enabled");
    }

    private static boolean noAnalysisFound(Response response) {
        if (response.outcome() != Response.Outcome.HTTP_ERROR || response.status() != 404) {
            return false;
        }
        return messageOf(response).contains("no analysis found");
    }

    private static String messageOf(Response response) {
        return Json.string(Json.parseOrNull(response.body()).orElse(null), MESSAGE).orElse("")
                .toLowerCase(Locale.ROOT);
    }

    /**
     * Reads the label list of one repository ({@code GET /repos/{owner}/{repo}/labels}).
     *
     * @param owner the repository owner
     * @param name  the repository name
     * @return the label names with the completeness of the read
     */
    public Result<RepositoryLabels> labels(String owner, String name) {
        return RepositoryLabels.read(http.getAll(REPOS + owner + "/" + name + "/labels?per_page=100",
                MAX_LABEL_PAGES));
    }

    /**
     * Searches the code of an organisation ({@code GET /search/code}, with the organisation qualifier the caller put in
     * the query). The search is read in the {@code text-match} media type, because the excerpt of a match travels only
     * there. The provider's {@code incomplete_results} flag and a result count above the matches it listed are
     * {@link CheckRuns.Completeness#PROVIDER_RESULT_CAP}; a page bound the caller's cap stopped is
     * {@link CheckRuns.Completeness#PAGE_CAP}.
     *
     * @param query the search text, already restricted to the organisation
     * @return the matches with the completeness of the read
     */
    public Result<SearchAnswer> codeSearch(String query) {
        String target = "search/code?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8) + PER_PAGE_100;
        var hits = new ArrayList<SearchHit>();
        boolean flagged = false;
        boolean capped = false;
        int totalCount = 0;
        Response response = http.getWithHeaders(target, TEXT_MATCH_HEADERS).response();
        int page = 0;
        while (response.isOk()) {
            page++;
            Result<SearchPage> read = searchPageOf(response.body());
            if (!read.isOk()) {
                return read.asFailure();
            }
            SearchPage answer = Objects.requireNonNull(read.value());
            flagged = flagged || answer.incompleteResults();
            totalCount = page == 1 ? answer.totalCount() : totalCount;
            hits.addAll(answer.hits());
            Optional<URI> next = Optional.ofNullable(response.next());
            if (next.isEmpty()) {
                CheckRuns.Completeness completeness = searchCompleteness(flagged, capped, totalCount, hits.size());
                return Result.ok(new SearchAnswer(hits, completeness), completeness.complete());
            }
            if (page >= MAX_SEARCH_PAGES || !http.endpoint().sameOrigin(next.get())) {
                capped = true;
                CheckRuns.Completeness completeness = searchCompleteness(flagged, capped, totalCount, hits.size());
                return Result.ok(new SearchAnswer(hits, completeness), completeness.complete());
            }
            response = http.getWithHeaders(next.get().toString(), TEXT_MATCH_HEADERS).response();
        }
        return Result.failed(response);
    }

    /**
     * One page of a code search, with the members the completeness decision reads.
     *
     * @param totalCount        the result count the forge reports
     * @param incompleteResults whether the forge flagged its own answer as incomplete
     * @param hits              the matches of the page
     */
    private record SearchPage(int totalCount, boolean incompleteResults, List<SearchHit> hits) {
    }

    /**
     * @param body one page of the code search
     * @return the page; {@code FAILED} when the body is no JSON object or carries no count, flag or items array
     */
    private static Result<SearchPage> searchPageOf(String body) {
        Object json = Json.parseOrNull(body).orElse(null);
        if (!(json instanceof Map<?, ?> answer)) {
            return Result.of(Result.Outcome.FAILED, "a code-search page is no JSON object");
        }
        Optional<Integer> totalCount = Json.string(answer, "total_count").flatMap(GitHubClient::count);
        if (totalCount.isEmpty() || Json.at(answer, "incomplete_results").isEmpty()
                || Json.at(answer, "items").isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "a code-search page carries no count, flag or items");
        }
        Result<List<SearchHit>> hits = searchHits(answer);
        if (!hits.isOk()) {
            return hits.asFailure();
        }
        return Result.ok(new SearchPage(totalCount.get(), Json.bool(answer, "incomplete_results"),
                Objects.requireNonNull(hits.value())));
    }

    private static Result<List<SearchHit>> searchHits(Object json) {
        var hits = new ArrayList<SearchHit>();
        for (Object item : Json.list(json, "items")) {
            Optional<String> fullName = text(item, MEMBER_REPOSITORY, "full_name");
            Optional<String> path = text(item, "path");
            if (fullName.isEmpty() || path.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a code-search match carries no repository or path");
            }
            int slash = fullName.get().indexOf('/');
            if (slash < 1 || slash == fullName.get().length() - 1) {
                return Result.of(Result.Outcome.FAILED, "a code-search match names no repository path");
            }
            String excerpt = Json.list(item, "text_matches").stream()
                    .map(fragment -> Json.string(fragment, "fragment").orElse("")).findFirst().orElse("");
            hits.add(new SearchHit(fullName.get().substring(0, slash), fullName.get().substring(slash + 1),
                    path.get(), excerpt));
        }
        return Result.ok(List.copyOf(hits));
    }

    /**
     * The completeness of a search read: the provider's own flag first, because it says the forge shortened its
     * answer; the page bound of this read next, because the read then stopped before the count could be compared;
     * and a result count above the matches listed last, because the forge's own cap on search results shortened the
     * answer without a further page.
     */
    private static CheckRuns.Completeness searchCompleteness(boolean flagged, boolean capped, int totalCount,
            int listed) {
        if (flagged) {
            return CheckRuns.Completeness.PROVIDER_RESULT_CAP;
        }
        if (capped) {
            return CheckRuns.Completeness.PAGE_CAP;
        }
        return totalCount > listed ? CheckRuns.Completeness.PROVIDER_RESULT_CAP : CheckRuns.Completeness.COMPLETE;
    }

    /**
     * Reads one file of a repository at a ref, first pinning {@code ref} to its commit id
     * ({@code GET /repos/{owner}/{repo}/commits/{ref}}), then reading the content
     * ({@code GET /repos/{owner}/{repo}/contents/{path}?ref={sha}}) and verifying the parent tree entry at that same
     * commit ({@code GET /repos/{owner}/{repo}/git/trees/{tree}}) so a symlink resolved by the Contents endpoint as
     * {@code type: file} is still refused via its Git mode {@code 120000} and branch movement between requests cannot
     * mix entries across revisions. A directory, a symbolic link and a submodule are the closed
     * {@link RepositoryFile.Refusal refusals} and are never followed; a file above GitHub's one-megabyte inline limit is
     * answered with an empty content and {@link CheckRuns.Completeness#PROVIDER_RESULT_CAP}. The caller's {@code ref}
     * is preserved on the returned value.
     *
     * @param owner the repository owner
     * @param name  the repository name
     * @param path  the file path
     * @param ref   the ref the file is read at
     * @return the file; {@code NOT_FOUND} when the ref or the path does not resolve; {@code REJECTED} for an entry
     *         that is no file
     */
    public Result<RepositoryFile> repositoryFile(String owner, String name, String path, String ref) {
        Result<String> resolved = commitShaOf(owner, name, ref);
        if (!resolved.isOk()) {
            return resolved.asFailure();
        }
        String commitSha = Objects.requireNonNull(resolved.value());
        Response response = http.get(REPOS + owner + "/" + name + "/contents/" + encodedPath(path) + "?ref="
                + URLEncoder.encode(commitSha, StandardCharsets.UTF_8));
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        if (json instanceof List<?>) {
            return Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.DIRECTORY.detail());
        }
        Optional<String> type = text(json, "type");
        if (type.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the contents answer names no entry type");
        }
        return switch (type.get()) {
            case "file" -> verifyTreeEntryAndReadFile(owner, name, path, ref, commitSha, json);
            case "dir" -> Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.DIRECTORY.detail());
            case "symlink" -> Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.SYMBOLIC_LINK.detail());
            case "submodule" -> Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.SUBMODULE.detail());
            default -> Result.of(Result.Outcome.FAILED, "the contents answer names no file entry");
        };
    }

    private Result<String> commitShaOf(String owner, String name, String ref) {
        String encodedRef = URLEncoder.encode(ref, StandardCharsets.UTF_8).replace("+", "%20");
        Response response = http.get(REPOS + owner + "/" + name + COMMITS + encodedRef);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return text(Json.parseOrNull(response.body()).orElse(null), "sha")
                .map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "the commit answer carries no commit id"));
    }

    private Result<RepositoryFile> verifyTreeEntryAndReadFile(String owner, String name, String path, String ref,
            String commitSha, @Nullable Object contentsJson) {
        int slash = path.lastIndexOf('/');
        String treeSpec = slash < 0 ? commitSha : commitSha + ":" + path.substring(0, slash);
        String entryName = slash < 0 ? path : path.substring(slash + 1);
        String encodedSpec = URLEncoder.encode(treeSpec, StandardCharsets.UTF_8).replace("+", "%20");
        Response treeResponse = http.get(REPOS + owner + "/" + name + "/git/trees/" + encodedSpec);
        if (!treeResponse.isOk()) {
            return Result.failed(treeResponse);
        }
        Object treeJson = Json.parseOrNull(treeResponse.body()).orElse(null);
        if (treeJson == null || !(Json.at(treeJson, "tree").orElse(null) instanceof List<?> entries)) {
            return Result.of(Result.Outcome.FAILED, "the tree answer carries no entries");
        }
        for (Object entry : entries) {
            if (entryName.equals(text(entry, "path").orElse(null))) {
                return verifyTreeModeAndSha(entry, contentsJson, path, ref);
            }
        }
        if (Json.bool(treeJson, "truncated")) {
            return Result.of(Result.Outcome.FAILED, "the parent tree answer was truncated");
        }
        return Result.of(Result.Outcome.FAILED, "the parent tree answer names no file entry");
    }

    private static Result<RepositoryFile> verifyTreeModeAndSha(Object matched, @Nullable Object contentsJson,
            String path, String ref) {
        Optional<String> modeValue = text(matched, "mode");
        Optional<String> treeSha = text(matched, "sha");
        if (modeValue.isEmpty() || treeSha.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the tree entry carries no mode or identity");
        }
        Optional<RepositoryFile.Refusal> refused = treeEntryRefusal(modeValue.get(), text(matched, "type").orElse(""));
        if (refused.isPresent()) {
            return Result.of(Result.Outcome.REJECTED, refused.get().detail());
        }
        Optional<String> contentsSha = text(contentsJson, "sha");
        if (contentsSha.isPresent() && !contentsSha.get().equals(treeSha.get())) {
            return Result.of(Result.Outcome.REJECTED, "the entry changed while it was read");
        }
        return fileOf(contentsJson, path, ref);
    }

    private static Optional<RepositoryFile.Refusal> treeEntryRefusal(String mode, String entryType) {
        if ("120000".equals(mode)) {
            return Optional.of(RepositoryFile.Refusal.SYMBOLIC_LINK);
        }
        if ("040000".equals(mode) || "tree".equals(entryType)) {
            return Optional.of(RepositoryFile.Refusal.DIRECTORY);
        }
        if ("160000".equals(mode) || "commit".equals(entryType)) {
            return Optional.of(RepositoryFile.Refusal.SUBMODULE);
        }
        return Optional.empty();
    }

    /**
     * The file of a {@code type: file} contents answer: its blob identity and its content, decoded from the base64
     * GitHub returns. An encoding other than {@code base64} is the file beyond GitHub's inline limit: it is
     * {@link CheckRuns.Completeness#PROVIDER_RESULT_CAP} with an empty content, never a whole file.
     */
    private static Result<RepositoryFile> fileOf(Object json, String path, String ref) {
        return RepositoryFile.read(path, ref, text(json, "sha").orElse(null),
                text(json, "encoding").orElse(null), Json.string(json, "content").orElse(null));
    }

    /** @return the path with every segment encoded, its separators kept; a space is {@code %20}, never {@code +} */
    private static String encodedPath(String path) {
        return Arrays.stream(path.split("/", -1))
                .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20"))
                .reduce((left, right) -> left + "/" + right).orElse("");
    }

    private static CheckRuns.State checkState(String status) {
        return switch (status) {
            case "queued", "waiting", "pending", "requested" -> CheckRuns.State.QUEUED;
            case "in_progress" -> CheckRuns.State.IN_PROGRESS;
            case "completed" -> CheckRuns.State.COMPLETED;
            default -> CheckRuns.State.UNKNOWN;
        };
    }

    private static CheckRuns.State commitStatusState(String state) {
        return "pending".equals(state) ? CheckRuns.State.IN_PROGRESS : CheckRuns.State.COMPLETED;
    }

    private static CheckRuns.Conclusion commitStatusConclusion(String state) {
        return switch (state) {
            case "success" -> CheckRuns.Conclusion.SUCCESS;
            case "failure", ERROR -> CheckRuns.Conclusion.FAILURE;
            default -> CheckRuns.Conclusion.NONE;
        };
    }

    private static CheckRuns.Conclusion conclusionOf(Object check) {
        Optional<String> conclusion = text(check, "conclusion");
        if (conclusion.isEmpty()) {
            return CheckRuns.Conclusion.NONE;
        }
        return switch (conclusion.get()) {
            case "success" -> CheckRuns.Conclusion.SUCCESS;
            case "failure" -> CheckRuns.Conclusion.FAILURE;
            case "neutral" -> CheckRuns.Conclusion.NEUTRAL;
            case "cancelled" -> CheckRuns.Conclusion.CANCELLED;
            case "skipped" -> CheckRuns.Conclusion.SKIPPED;
            case "timed_out" -> CheckRuns.Conclusion.TIMED_OUT;
            case "action_required" -> CheckRuns.Conclusion.ACTION_REQUIRED;
            case "stale" -> CheckRuns.Conclusion.STALE;
            case "startup_failure" -> CheckRuns.Conclusion.STARTUP_FAILURE;
            default -> CheckRuns.Conclusion.NONE;
        };
    }

    private static Optional<HeadRepository> headRepositoryOf(@Nullable Object json) {
        Optional<String> owner = text(json, HEAD, REPO, MEMBER_OWNER, LOGIN);
        Optional<String> name = text(json, HEAD, REPO, MEMBER_NAME);
        return owner.isPresent() && name.isPresent() ? Optional.of(new HeadRepository(owner.get(), name.get()))
                : Optional.empty();
    }

    private static Optional<PullRequest.State> stateOf(String state, boolean merged) {
        return switch (state) {
            case "open" -> Optional.of(PullRequest.State.OPEN);
            case "closed" -> Optional.of(merged ? PullRequest.State.MERGED : PullRequest.State.CLOSED);
            default -> Optional.empty();
        };
    }

    private static Optional<PullRequest.State> observationState(String state) {
        return switch (state) {
            case "OPEN" -> Optional.of(PullRequest.State.OPEN);
            case "CLOSED" -> Optional.of(PullRequest.State.CLOSED);
            case "MERGED" -> Optional.of(PullRequest.State.MERGED);
            default -> Optional.empty();
        };
    }

    private static Optional<Integer> count(String value) {
        try {
            int count = Integer.parseInt(value);
            return count < 0 ? Optional.empty() : Optional.of(count);
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    /** The name of a file, which can be white space alone. */
    private static Optional<String> fileName(@Nullable Object json, String key) {
        return Json.string(json, key).filter(value -> !value.isEmpty());
    }

    private static Optional<String> text(@Nullable Object json, String... keys) {
        return Json.string(json, keys).filter(value -> !value.isBlank());
    }

    private Result<Object> graphql(String query, Map<String, Object> variables) {
        var request = new LinkedHashMap<String, Object>();
        request.put("query", query);
        request.put("variables", variables);
        Response response = http.send("POST", graphqlPath, Json.write(request), null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        List<Object> errors = Json.list(json, "errors");
        if (!errors.isEmpty()) {
            Object first = errors.getFirst();
            Result.Outcome outcome = switch (Json.string(first, "type").orElse("")) {
                case "NOT_FOUND" -> Result.Outcome.NOT_FOUND;
                case "FORBIDDEN", "INSUFFICIENT_SCOPES", "UNAUTHORIZED" -> Result.Outcome.PERMISSION_DENIED;
                default -> Result.Outcome.REJECTED;
            };
            return Result.of(outcome, Json.string(first, MESSAGE).orElse("GraphQL error"));
        }
        return Json.at(json, "data").map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "GraphQL response without data"));
    }

    private static ReviewThread thread(Object node) {
        var comments = Json.list(node, "comments", NODES).stream()
                .map(comment -> ReviewComment.builder()
                        .id(Json.string(comment, "id").orElse(""))
                        .databaseId(Json.string(comment, "databaseId").orElse(""))
                        .author(Json.string(comment, "author", LOGIN).orElse(null))
                        .body(Json.string(comment, "body").orElse(""))
                        .createdAt(Json.string(comment, "createdAt").orElse(""))
                        .build())
                .toList();
        return ReviewThread.builder()
                .id(Json.string(node, "id").orElse(""))
                .resolved(Json.bool(node, "isResolved"))
                .outdated(Json.bool(node, "isOutdated"))
                .path(Json.string(node, "path").orElse(""))
                .line(Json.string(node, "line").orElse(null))
                .comments(comments)
                .complete(!Json.bool(node, "comments", PAGE_INFO, HAS_NEXT_PAGE))
                .build();
    }

    private static String document(String name) {
        String resource = "graphql/" + name + ".graphql";
        try (InputStream in = GitHubClient.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing GraphQL document " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
