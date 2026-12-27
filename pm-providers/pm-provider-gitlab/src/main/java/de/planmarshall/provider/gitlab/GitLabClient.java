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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.provider.ci.ChangedFile;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.RepositoryFile;
import de.planmarshall.provider.ci.RepositoryLabels;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.PagedResult;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.Result;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A thin GitLab REST client ({@code /api/v4}) for the merge path, the review operations of the native variant and
 * the CI operations: merge and merge-train add bound to the expected head {@code sha}, merge-request discussions
 * (list, reply, resolve), job traces, the token identity read behind
 * {@link de.planmarshall.provider.ci.CiProvider#whoami}, and the issue read, issue comment and merge-request read
 * of the CI contract.
 * <p>
 * The merge-request read behind {@link de.planmarshall.provider.ci.CiProvider#prView} is three REST reads: the merge
 * request itself ({@link #mergeRequest(long)}), its changed paths through the paginated diffs endpoint of GitLab
 * 15.7 and later ({@link #mergeRequestDiffs(long)}, at most {@value #MAX_PAGES} pages of 100 diffs), and a project
 * by its id with the credential's access level on it ({@link #project(String)}).
 *
 * @since 0.1
 */
public final class GitLabClient {

    /** The page-size suffix of the paged reads that use it (GitLab's maximum page). */
    private static final String PAGE_SIZE = "&per_page=100";
    /** Page cap of paginated reads (100 entries per page). */
    static final int MAX_PAGES = 50;
    /** Maximum distinct source projects resolved per {@link #mergeRequests(String)} call. */
    static final int MAX_SOURCE_PROJECTS = MAX_PAGES;
    /** The access level from which a member can push: Developer. */
    static final int DEVELOPER_ACCESS = 30;
    private static final String PROJECTS = "projects/";
    private static final String MERGE_REQUESTS = "/merge_requests/";
    private static final String ACCESS_LEVEL = "access_level";
    private static final String STATE = "state";
    private static final String STATUS = "status";
    private static final String DESCRIPTION = "description";
    private static final String WEB_URL = "web_url";
    private static final String PATH_WITH_NAMESPACE = "path_with_namespace";
    private static final String NOTES = "/notes";
    private static final String NOTE_WITHOUT_ID = "note response without id";
    private static final String TITLE = "title";
    /** The member name of a label's or a tree entry's name in GitLab's wire format. */
    private static final String MEMBER_NAME = "name";
    /** The member name of a user's login in GitLab's wire format. */
    private static final String USERNAME = "username";
    /** The member name of an author object in GitLab's wire format. */
    private static final String AUTHOR = "author";
    /** The most digits of a {@code changes_count} that is read as a plain number. */
    private static final int CHANGES_COUNT_DIGITS = 9;
    /** The status with which {@code personal_access_tokens/self} refuses a token of another type. */
    private static final int NOT_A_PERSONAL_ACCESS_TOKEN = 400;
    /** The statuses with which GitLab refuses a merge or a merge-train add for its own reason. */
    private static final Set<Integer> REFUSAL_STATUSES = Set.of(400, 405, 406, 409, 422);
    /** Page cap of the label read (100 labels per page). */
    static final int MAX_LABEL_PAGES = 10;
    /** Page cap of the code-search read (100 matches per page). */
    static final int MAX_SEARCH_PAGES = 10;
    /** The tree entry mode of a directory. */
    private static final String MODE_DIRECTORY = "040000";
    /** The tree entry mode of a submodule. */
    private static final String MODE_SUBMODULE = "160000";
    /** The tree entry mode of a symbolic link. */
    private static final String MODE_SYMLINK = "120000";

    private final HttpClient http;
    private final String project;

    /**
     * A note of a discussion.
     *
     * @param id         the note id
     * @param author     the author's username
     * @param body       the body
     * @param resolvable whether the note can be resolved
     * @param resolved   whether it is resolved
     */
    @Builder
    public record Note(String id, String author, String body, boolean resolvable, boolean resolved) {
    }

    /**
     * A merge-request discussion.
     *
     * @param id    the discussion id
     * @param notes the notes in order
     */
    public record Discussion(String id, List<Note> notes) {

        /**
         * @return whether every resolvable note is resolved
         */
        public boolean resolved() {
            return notes.stream().filter(Note::resolvable).allMatch(Note::resolved);
        }
    }

    /**
     * The identity behind the token. A token that is no personal access token has no token record: its
     * {@code id}, {@code name} and {@code scopes} are empty, and {@code active} is the state of its user.
     *
     * @param id        the token id, empty when the token is no personal access token
     * @param name      the token name, empty when the token is no personal access token
     * @param userId    the user the token acts as
     * @param scopes    the scopes, empty when GitLab does not report them
     * @param active    whether the token (or, without a token record, its user) is active
     * @param expiresAt the expiry date, {@code null} when none or unknown
     */
    @Builder
    public record TokenIdentity(String id, String name, String userId, List<String> scopes, boolean active,
    @Nullable String expiresAt) {
    }

    /**
     * One merge-request read: the fields of {@code GET projects/{id}/merge_requests/{iid}}.
     *
     * @param state              the state; {@code locked} is {@link PullRequest.State#CLOSED}
     * @param title              the title
     * @param body               the description, empty when the merge request has none
     * @param author             the login of the merge request's author
     * @param baseBranch         the target branch
     * @param headBranch         the source branch
     * @param headSha            the head commit
     * @param mergeStatus        GitLab's {@code detailed_merge_status}; {@code null} when the answer carries none
     * @param mergeCommitSha     the merge commit; {@code null} unless the merge request is merged
     * @param sourceProjectRef   the id of the source project; {@code null} when GitLab no longer knows it
     * @param targetProjectId    the id of the target project
     * @param allowCollaboration whether the author allows the members of the target project to push to the source
     *                           branch
     * @param changesCount       GitLab's {@code changes_count} where it is a plain number; {@code null} for every
     *                           other answer: {@code <n>+}, which GitLab writes when one of its diff limits (files,
     *                           lines or bytes) cut the list, an empty one, which it writes while it still counts, and
     *                           an absent one. Its diff APIs list no file past a limit
     */
    @Builder
    public record MergeRequestPayload(PullRequest.State state, String title, String body, String author,
    String baseBranch, String headBranch, String headSha, @Nullable String mergeStatus,
    @Nullable String mergeCommitSha, @Nullable String sourceProjectRef,
    String targetProjectId, boolean allowCollaboration, @Nullable Integer changesCount) {

        /**
         * Whether a list of that many changed files is the whole merge request: only where GitLab states a plain
         * number of changes and the list holds at least as many entries. Every other answer leaves open what GitLab
         * cut, so it is never read as complete.
         *
         * @param entriesRead the number of entries the diffs read returned
         * @return whether GitLab states that the list is whole
         */
        public boolean listsEveryChange(int entriesRead) {
            return changesCount != null && changesCount <= entriesRead;
        }

        /**
         * @return the id of the source project; empty when GitLab no longer knows it (a deleted fork)
         */
        public Optional<String> sourceProject() {
            return Optional.ofNullable(sourceProjectRef);
        }

        /**
         * @return the merge commit; empty unless the merge request is merged
         */
        public Optional<String> mergeCommit() {
            return Optional.ofNullable(mergeCommitSha);
        }

        /**
         * @return whether the source project is another project than the target, or is no longer known
         */
        public boolean fork() {
            return sourceProject().map(id -> !id.equals(targetProjectId)).orElse(true);
        }
    }

    /**
     * A project as the credential sees it.
     *
     * @param path              the full path ({@code group/sub/project})
     * @param developerAccess   whether the credential's access level on the project, as a project or a group member,
     *                          is {@value GitLabClient#DEVELOPER_ACCESS} or above
     * @param mergeTrainsEnabled whether the project uses merge trains; {@code null} where the answer carries no such
     *                          member
     */
    public record Project(String path, boolean developerAccess, @Nullable Boolean mergeTrainsEnabled) {
    }

    /**
     * One merge request of a source branch: its iid, its state and the owner of its source project.
     *
     * @param iid          the merge request's iid
     * @param state        its state
     * @param sourceOwner  the owner namespace of the source project, read from {@code source_project_id};
     *                     {@code null} when absent or unreadable
     */
    public record MergeRequestRow(int iid, PullRequest.State state, @Nullable String sourceOwner) {
    }

    /**
     * The iid and web URL of a created or edited merge request.
     *
     * @param iid the merge request's iid
     * @param url its web URL
     */
    public record CreatedPayload(long iid, String url) {
    }

    /**
     * One pipeline of a head commit, as the cancel decision reads it.
     *
     * @param id     the pipeline id
     * @param name   the pipeline's ref, the name a caller sees
     * @param status the pipeline's status
     * @param sha    the head commit the pipeline belongs to
     */
    @Builder
    public record PipelineEntry(String id, String name, String status, String sha) {
    }

    /**
     * The answer of a merge or merge-train write: whether GitLab took the call, or refused it for its own reason.
     * <p>
     * A refusal stays a value, not a failed {@link Result}: the shared base maps {@code 405}, {@code 406}, {@code 409}
     * and {@code 422} all to {@code REJECTED}, so the adapter could not tell a moved head from a not-mergeable refusal.
     * A credential refusal and a transport failure stay failed results.
     */
    public sealed interface WriteAnswer permits WriteAnswer.Accepted, WriteAnswer.Refused {

        /**
         * GitLab took the call.
         *
         * @param mergeCommitSha the merge commit GitLab reported; {@code null} where it reported none (a fast-forward
         *                       or auto-merge project) and for a merge-train add
         */
        record Accepted(@Nullable String mergeCommitSha) implements WriteAnswer {
        }

        /**
         * GitLab refused the call for its own reason.
         *
         * @param status the HTTP status of the refusal; {@code 0} when the refusal carried none
         * @param reason GitLab's own text, empty when it gave none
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
     * @param http    the HTTP base on the {@code /api/v4/} endpoint
     * @param project the project id or full path ({@code group/project})
     */
    public GitLabClient(HttpClient http, String project) {
        this.http = Objects.requireNonNull(http, "http");
        this.project = PROJECTS + URLEncoder.encode(project, StandardCharsets.UTF_8);
    }

    /**
     * @return the statuses with which GitLab refuses a merge or a merge-train add; the merge call's moved head
     *         ({@code 409}) is an outcome, not a refusal of the closed class, and the merge-train add's {@code 409}
     *         is classified by its follow-up head read (or as a moved head on a marker text)
     */
    static Set<Integer> refusalStatuses() {
        return REFUSAL_STATUSES;
    }

    /**
     * Merges a merge request if its head is still {@code sha}, and makes the squash decision explicit.
     * <p>
     * The request sends {@code squash: true} for a {@link MergeMethod#SQUASH} merge and {@code false} otherwise, so an
     * optional-squash project applies the requested shape instead of its merge request's setting. The method itself is
     * the project's setting, which GitLab's call does not carry.
     * <p>
     * {@code merge_commit_sha} is optional: a fast-forward or auto-merge project returns none, and that is an accepted
     * merge, not a failure. The refusal statuses {@code 400}, {@code 405}, {@code 406}, {@code 409} and {@code 422} are
     * {@link WriteAnswer.Refused} values; a credential refusal and a transport failure stay failed results.
     *
     * @param iid    the merge request iid
     * @param sha    the expected head
     * @param method the requested merge method
     * @return the answer; {@code NOT_FOUND} when no merge request has the iid
     */
    public Result<WriteAnswer> merge(long iid, String sha, MergeMethod method) {
        var body = new LinkedHashMap<String, Object>();
        body.put("sha", sha);
        body.put("squash", method == MergeMethod.SQUASH);
        Response response = http.send("PUT", project + MERGE_REQUESTS + iid + "/merge", Json.write(body), null);
        if (response.isOk()) {
            if (!(Json.parseOrNull(response.body()).orElse(null) instanceof Map<?, ?> answer)) {
                return Result.of(Result.Outcome.FAILED, "the merge answer is no JSON object");
            }
            Optional<String> commit = text(answer, "merge_commit_sha");
            String state = Json.string(answer, STATE).orElse("");
            // a fast-forward or auto-merge project returns no commit and leaves the merge request opened or locked
            if (commit.isEmpty() && !Set.of("merged", "locked", "opened").contains(state)) {
                return Result.of(Result.Outcome.FAILED, "the merge answer names neither a commit nor a merge state");
            }
            return Result.ok(new WriteAnswer.Accepted(commit.orElse(null)));
        }
        return refusalOrFailed(response);
    }

    /**
     * Adds a merge request to the merge train if its head is still {@code sha}.
     * <p>
     * The accepted call is not the answer on its own: the caller reads the branch's merge train
     * ({@link #mergeTrainMembership(long, String)}) before it counts the enqueue.
     *
     * @param iid the merge request iid
     * @param sha the expected head
     * @return the answer; {@code NOT_FOUND} when no merge request has the iid
     */
    public Result<WriteAnswer> mergeTrainAdd(long iid, String sha) {
        Response response = http.send("POST", project + "/merge_trains/merge_requests/" + iid,
                Json.write(Map.of("sha", sha)), null);
        return response.isOk() ? Result.ok(new WriteAnswer.Accepted(null)) : refusalOrFailed(response);
    }

    private static Result<WriteAnswer> refusalOrFailed(Response response) {
        if (response.outcome() == Response.Outcome.HTTP_ERROR && REFUSAL_STATUSES.contains(response.status())) {
            return Result.ok(new WriteAnswer.Refused(response.status(), reasonOf(response.body())));
        }
        return Result.failed(response);
    }

    /** GitLab's own reason in an error body: {@code message} or {@code error}. */
    private static String reasonOf(String body) {
        Object json = Json.parseOrNull(body).orElse(null);
        for (String key : List.of("message", "error")) {
            Optional<String> reason = text(json, key);
            if (reason.isPresent()) {
                return reason.get();
            }
        }
        return "";
    }

    /**
     * Lists the discussions of a merge request.
     *
     * @param iid the merge request iid
     * @return the discussions; {@code complete} is {@code false} at the page cap
     */
    public Result<List<Discussion>> discussions(long iid) {
        PagedResult pages = http.getAll(project + MERGE_REQUESTS + iid + "/discussions?per_page=100", MAX_PAGES);
        if (pages.pages().isEmpty()) {
            return Result.failed(pages.last());
        }
        var discussions = new ArrayList<Discussion>();
        for (String page : pages.pages()) {
            for (Object discussion : Json.list(Json.parseOrNull(page).orElse(null))) {
                discussions.add(discussion(discussion));
            }
        }
        return Result.ok(List.copyOf(discussions), pages.complete());
    }

    /**
     * Replies to a discussion.
     *
     * @param iid          the merge request iid
     * @param discussionId the discussion id
     * @param body         the reply body
     * @return the note id
     */
    public Result<String> reply(long iid, String discussionId, String body) {
        Response response = http.send("POST", discussionPath(iid, discussionId) + NOTES,
                Json.write(Map.of("body", body)), null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return Json.string(Json.parseOrNull(response.body()).orElse(null), "id").map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, NOTE_WITHOUT_ID));
    }

    /**
     * Resolves a discussion.
     *
     * @param iid          the merge request iid
     * @param discussionId the discussion id
     * @return whether the discussion is resolved afterwards
     */
    public Result<Boolean> resolve(long iid, String discussionId) {
        Response response = http.send("PUT", discussionPath(iid, discussionId) + "?resolved=true", null,
                null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return Result.ok(discussion(Json.parseOrNull(response.body()).orElse(null)).resolved());
    }

    /**
     * Reads the log of a job.
     *
     * @param jobId the job id
     * @return the trace text
     */
    public Result<String> jobTrace(long jobId) {
        Response response = http.get(project + "/jobs/" + jobId + "/trace");
        return response.isOk() ? Result.ok(response.body()) : Result.failed(response);
    }

    /**
     * Reads the identity of the token: {@code GET /personal_access_tokens/self}, and for a token that is no
     * personal access token (the OAuth token of a {@code glab} login, which GitLab refuses there with
     * {@code 400} "requires token type to be a personal access token") {@code GET /user}.
     *
     * @return the identity; {@code AUTH_FAILED} for an invalid token
     */
    public Result<TokenIdentity> tokenIdentity() {
        Response response = http.get("personal_access_tokens/self");
        if (response.outcome() == Response.Outcome.HTTP_ERROR && response.status() == NOT_A_PERSONAL_ACCESS_TOKEN) {
            return userIdentity();
        }
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        var scopes = Json.list(json, "scopes").stream().map(String::valueOf).toList();
        return Result.ok(TokenIdentity.builder()
                .id(Json.string(json, "id").orElse(""))
                .name(Json.string(json, "name").orElse(""))
                .userId(Json.string(json, "user_id").orElse(""))
                .scopes(scopes)
                .active(Json.bool(json, "active"))
                .expiresAt(Json.string(json, "expires_at").orElse(null))
                .build());
    }

    /** The identity of a token without a token record: the user it acts as ({@code GET /user}). */
    private Result<TokenIdentity> userIdentity() {
        Response response = http.get("user");
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        return Json.string(json, "id")
                .map(userId -> Result.ok(TokenIdentity.builder()
                        .id("")
                        .name("")
                        .userId(userId)
                        .scopes(List.of())
                        .active("active".equals(Json.string(json, STATE).orElse("")))
                        .expiresAt(null)
                        .build()))
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "user response without id"));
    }

    /**
     * Reads one issue by its iid.
     *
     * @param iid the issue iid; a merge-request iid is no issue iid, because GitLab numbers the two apart
     * @return the issue's fields
     */
    public Result<Issue> issue(long iid) {
        Response response = http.get(project + "/issues/" + iid);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        if (json == null) {
            return Result.of(Result.Outcome.FAILED, "the issue response is not JSON");
        }
        Optional<String> title = Json.string(json, TITLE).filter(value -> !value.isBlank());
        Optional<String> state = Json.string(json, STATE).filter(value -> !value.isBlank());
        Optional<String> url = Json.string(json, WEB_URL).filter(value -> !value.isBlank());
        if (title.isEmpty() || state.isEmpty() || url.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the issue response carries no title, state or URL");
        }
        var labels = Json.list(json, "labels").stream().map(String::valueOf).toList();
        var assignees = Json.list(json, "assignees").stream().map(assignee -> Json.string(assignee, USERNAME))
                .flatMap(Optional::stream).toList();
        return Result.ok(Issue.builder().title(title.get()).body(Json.string(json, DESCRIPTION).orElse(""))
                .labels(labels)
                .milestone(Json.string(json, "milestone", TITLE).filter(value -> !value.isBlank()).orElse(null))
                .assignees(assignees).state(state.get()).url(url.get()).build());
    }

    /**
     * Posts a comment on an issue.
     *
     * @param iid  the issue iid
     * @param body the comment body
     * @return the note id
     */
    public Result<String> issueComment(long iid, String body) {
        Response response = http.send("POST", project + "/issues/" + iid + NOTES,
                Json.write(Map.of("body", body)), null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return Json.string(Json.parseOrNull(response.body()).orElse(null), "id").map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, NOTE_WITHOUT_ID));
    }

    /**
     * Reads one merge request by its iid.
     *
     * @param iid the merge-request iid; an issue iid is answered {@code NOT_FOUND} by GitLab unless a merge request
     *            has the same iid, because GitLab numbers the two apart
     * @return the merge request's fields; {@code FAILED} when the body is not JSON, lacks a required member or names
     *         a state outside {@code opened}, {@code closed}, {@code merged} and {@code locked}
     */
    public Result<MergeRequestPayload> mergeRequest(long iid) {
        Response response = http.get(project + MERGE_REQUESTS + iid);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<PullRequest.State> state = Json.string(json, STATE).flatMap(GitLabClient::stateOf);
        Optional<String> title = text(json, TITLE);
        Optional<String> author = text(json, AUTHOR, USERNAME);
        Optional<String> baseBranch = text(json, "target_branch");
        Optional<String> headBranch = text(json, "source_branch");
        Optional<String> headSha = text(json, "sha");
        Optional<String> targetProjectId = text(json, "target_project_id");
        if (state.isEmpty() || title.isEmpty() || author.isEmpty() || baseBranch.isEmpty() || headBranch.isEmpty()
                || headSha.isEmpty() || targetProjectId.isEmpty()) {
            return Result.of(Result.Outcome.FAILED,
                    "the merge request response carries no state, title, author, branches, sha or target project");
        }
        return Result.ok(MergeRequestPayload.builder().state(state.get()).title(title.get())
                .body(Json.string(json, DESCRIPTION).orElse("")).author(author.get())
                .baseBranch(baseBranch.get()).headBranch(headBranch.get()).headSha(headSha.get())
                .mergeStatus(text(json, "detailed_merge_status").orElse(null))
                .mergeCommitSha(text(json, "merge_commit_sha").orElse(null))
                .sourceProjectRef(text(json, "source_project_id").orElse(null)).targetProjectId(targetProjectId.get())
                .allowCollaboration(Json.bool(json, "allow_collaboration"))
                .changesCount(Json.string(json, "changes_count").flatMap(GitLabClient::plainCount).orElse(null))
                .build());
    }

    /**
     * @param changesCount GitLab's {@code changes_count}
     * @return the count where the text is digits alone; empty for {@code <n>+}, an empty text and anything else
     */
    private static Optional<Integer> plainCount(String changesCount) {
        boolean digits = !changesCount.isEmpty() && changesCount.length() <= CHANGES_COUNT_DIGITS
                && changesCount.chars().allMatch(character -> character >= '0' && character <= '9');
        return digits ? Optional.of(Integer.valueOf(changesCount)) : Optional.empty();
    }

    /**
     * Reads whether a merge request holds an active car of its target branch's merge train: {@code GET
     * projects/{id}/merge_trains/{branch}}, the branch-scoped read, restricted to the active cars so a completed car
     * cannot report a merged merge request as queued.
     *
     * @param iid          the merge-request iid
     * @param targetBranch the merge request's target branch
     * @return whether the train lists an active car of that merge request; {@code complete} is {@code false} when the
     *         page cap cut the list, so the caller never reads a cut list as "not queued"
     */
    public Result<Boolean> mergeTrainMembership(long iid, String targetBranch) {
        PagedResult pages = http.getAll(project + "/merge_trains/"
                + URLEncoder.encode(targetBranch, StandardCharsets.UTF_8) + "?scope=active&per_page=100", MAX_PAGES);
        if (pages.pages().isEmpty()) {
            return Result.failed(pages.last());
        }
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> cars)) {
                return Result.of(Result.Outcome.FAILED, "a merge-train page is not a JSON array");
            }
            boolean member = cars.stream().anyMatch(car -> text(car, "merge_request", "iid")
                    .flatMap(GitLabClient::level).filter(held -> held == iid).isPresent());
            if (member) {
                return Result.ok(Boolean.TRUE, pages.complete());
            }
        }
        return Result.ok(Boolean.FALSE, pages.complete());
    }

    /**
     * Reads the changed paths of a merge request, 100 diffs per page, through the paginated
     * {@code GET projects/{id}/merge_requests/{iid}/diffs} of GitLab 15.7 and later.
     *
     * @param iid the merge-request iid
     * @return the changed files in GitLab's order, each with its {@code old_path}; {@code complete} is {@code false} when the page cap (or a
     *         next link outside the origin) cut the list; {@code FAILED} when a page is not a JSON array or a diff
     *         carries no usable {@code new_path}, because the read compares no count against the list and a dropped
     *         diff would otherwise read as {@code complete}
     */
    public Result<List<ChangedFile>> mergeRequestDiffs(long iid) {
        PagedResult pages = http.getAll(project + MERGE_REQUESTS + iid + "/diffs?per_page=100", MAX_PAGES);
        if (!pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var changed = new ArrayList<ChangedFile>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> diffs)) {
                return Result.of(Result.Outcome.FAILED, "a merge-request diffs page is not a JSON array");
            }
            for (Object diff : diffs) {
                Optional<String> path = fileName(diff, "new_path");
                if (path.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a merge-request diff carries no new path");
                }
                changed.add(new ChangedFile(path.get(), fileName(diff, "old_path").orElse(null),
                        Json.bool(diff, "renamed_file")));
            }
        }
        return Result.ok(List.copyOf(changed), pages.complete());
    }

    /**
     * Reads a project by its id: {@code GET projects/{id}}, with the credential's access level from its
     * {@code permissions} member.
     *
     * @param id the project id
     * @return the project's path and whether the credential has Developer access or more on it, as a project or a
     *         group member ({@code false} when the response carries neither level); {@code FAILED} when the body
     *         carries no path
     */
    public Result<Project> project(String id) {
        Response response = http.get(PROJECTS + URLEncoder.encode(id, StandardCharsets.UTF_8));
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<String> path = text(json, PATH_WITH_NAMESPACE);
        if (path.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the project response carries no path");
        }
        int level = Math.max(accessLevel(json, "project_access"), accessLevel(json, "group_access"));
        return Result.ok(new Project(path.get(), level >= DEVELOPER_ACCESS,
                Json.at(json, "merge_trains_enabled").map(Boolean.TRUE::equals).orElse(null)));
    }

    /**
     * Reads the checks of one commit ({@code ci.checks}): the commit statuses, which carry the external statuses, and
     * the jobs of the commit's pipelines.
     *
     * @param commitSha the commit whose checks are read
     * @return the checks with the completeness of the read; {@code FAILED} when an entry lacks a required member
     */
    public Result<CheckRuns> checks(String commitSha) {
        Result<List<CheckRuns.Check>> statuses = commitStatuses(commitSha);
        if (!statuses.isOk()) {
            return statuses.asFailure();
        }
        Result<List<CheckRuns.Check>> jobs = pipelineJobs(commitSha);
        if (!jobs.isOk()) {
            return jobs.asFailure();
        }
        var checks = new ArrayList<CheckRuns.Check>();
        checks.addAll(Objects.requireNonNull(statuses.value()));
        checks.addAll(Objects.requireNonNull(jobs.value()));
        CheckRuns runs = statuses.complete() && jobs.complete() ? CheckRuns.complete(checks)
                : CheckRuns.incomplete(checks, "the check read reached its page cap");
        return Result.ok(runs, runs.completeness().complete());
    }

    /** The external and pipeline statuses of a commit ({@code GET .../repository/commits/{sha}/statuses}). */
    private Result<List<CheckRuns.Check>> commitStatuses(String commitSha) {
        PagedResult pages = http.getAll(project + "/repository/commits/"
                + URLEncoder.encode(commitSha, StandardCharsets.UTF_8) + "/statuses?per_page=100", MAX_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var checks = new ArrayList<CheckRuns.Check>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> statuses)) {
                return Result.of(Result.Outcome.FAILED, "a commit-status page is not a JSON array");
            }
            for (Object entry : statuses) {
                Optional<String> name = text(entry, "name");
                Optional<String> status = text(entry, STATUS);
                if (name.isEmpty() || status.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a commit status carries no name or status");
                }
                checks.add(check(name.get(), status.get()));
            }
        }
        return Result.ok(List.copyOf(checks), pages.complete());
    }

    /** The jobs of the commit's pipelines ({@code GET .../pipelines?sha=} then each pipeline's jobs). */
    private Result<List<CheckRuns.Check>> pipelineJobs(String commitSha) {
        PagedResult pipelines = http.getAll(project + "/pipelines?sha="
                + URLEncoder.encode(commitSha, StandardCharsets.UTF_8) + PAGE_SIZE, MAX_PAGES);
        if (pipelines.pages().isEmpty() || !pipelines.last().isOk()) {
            return Result.failed(pipelines.last());
        }
        var checks = new ArrayList<CheckRuns.Check>();
        boolean complete = pipelines.complete();
        for (String page : pipelines.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
                return Result.of(Result.Outcome.FAILED, "a pipeline page is not a JSON array");
            }
            for (Object pipeline : entries) {
                Optional<String> id = text(pipeline, "id");
                if (id.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a pipeline carries no id");
                }
                Result<List<CheckRuns.Check>> jobs = pipelineJobsOf(id.get());
                if (!jobs.isOk()) {
                    return jobs.asFailure();
                }
                checks.addAll(Objects.requireNonNull(jobs.value()));
                complete = complete && jobs.complete();
            }
        }
        return Result.ok(List.copyOf(checks), complete);
    }

    private Result<List<CheckRuns.Check>> pipelineJobsOf(String pipelineId) {
        PagedResult pages = http.getAll(project + "/pipelines/" + pipelineId + "/jobs?per_page=100", MAX_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var checks = new ArrayList<CheckRuns.Check>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> jobs)) {
                return Result.of(Result.Outcome.FAILED, "a pipeline-jobs page is not a JSON array");
            }
            for (Object job : jobs) {
                Optional<String> name = text(job, "name");
                Optional<String> status = text(job, STATUS);
                if (name.isEmpty() || status.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a pipeline job carries no name or status");
                }
                checks.add(check(name.get(), status.get()));
            }
        }
        return Result.ok(List.copyOf(checks), pages.complete());
    }

    private static CheckRuns.Check check(String name, String status) {
        return new CheckRuns.Check(name, checkState(status), checkConclusion(status));
    }

    private static CheckRuns.State checkState(String status) {
        return switch (status) {
            case "created", "waiting_for_resource", "preparing", "pending", "scheduled" ->
                CheckRuns.State.QUEUED;
            case "running" -> CheckRuns.State.IN_PROGRESS;
            case "success", "failed", "canceled", "skipped", "manual" -> CheckRuns.State.COMPLETED;
            default -> CheckRuns.State.UNKNOWN;
        };
    }

    private static CheckRuns.Conclusion checkConclusion(String status) {
        return switch (status) {
            case "success" -> CheckRuns.Conclusion.SUCCESS;
            case "failed" -> CheckRuns.Conclusion.FAILURE;
            case "canceled" -> CheckRuns.Conclusion.CANCELLED;
            case "skipped" -> CheckRuns.Conclusion.SKIPPED;
            case "manual" -> CheckRuns.Conclusion.ACTION_REQUIRED;
            default -> CheckRuns.Conclusion.NONE;
        };
    }

    /**
     * Creates a merge request ({@code POST /projects/{id}/merge_requests}). A draft is GitLab's {@code Draft:} title
     * prefix, because the create call carries no draft member.
     *
     * @param sourceBranch the source branch
     * @param targetBranch the target branch
     * @param title        the title
     * @param body         the description
     * @param draft        whether the merge request is a draft
     * @return the merge request's iid and URL; a branch that already has an open merge request is {@code REJECTED}
     */
    public Result<CreatedPayload> createMergeRequest(String sourceBranch, String targetBranch, String title,
            String body, boolean draft) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("source_branch", sourceBranch);
        payload.put("target_branch", targetBranch);
        payload.put(TITLE, draft ? "Draft: " + title : title);
        payload.put(DESCRIPTION, body);
        return created(http.send("POST", project + "/merge_requests", Json.write(payload), null));
    }

    /**
     * Edits the description of a merge request ({@code PUT /projects/{id}/merge_requests/{iid}}).
     *
     * @param iid  the merge request iid
     * @param body the description
     * @return the merge request's iid and URL
     */
    public Result<CreatedPayload> editMergeRequestBody(long iid, String body) {
        return created(http.send("PUT", project + MERGE_REQUESTS + iid,
                Json.write(Map.of(DESCRIPTION, body)), null));
    }

    /**
     * Closes a merge request without merging it ({@code PUT .../merge_requests/{iid}} with {@code state_event:
     * close}).
     *
     * @param iid the merge request iid
     * @return whether the close was accepted
     */
    public Result<Boolean> closeMergeRequest(long iid) {
        Response response = http.send("PUT", project + MERGE_REQUESTS + iid,
                Json.write(Map.of("state_event", "close")), null);
        return response.isOk() ? Result.ok(Boolean.TRUE) : Result.failed(response);
    }

    /**
     * Posts a note on a merge request ({@code POST /projects/{id}/merge_requests/{iid}/notes}), the comment that names
     * the reason of a close.
     *
     * @param iid  the merge request iid
     * @param body the note body
     * @return the note id
     */
    public Result<String> mergeRequestComment(long iid, String body) {
        Response response = http.send("POST", project + MERGE_REQUESTS + iid + NOTES,
                Json.write(Map.of("body", body)), null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return Json.string(Json.parseOrNull(response.body()).orElse(null), "id").map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, NOTE_WITHOUT_ID));
    }

    /**
     * One existing note on a merge request, as the close retry checks.
     *
     * @param id   the note id
     * @param body the note body
     */
    public record NoteRow(String id, String body) {
    }

    /**
     * Lists notes of one merge request ({@code GET /projects/{id}/merge_requests/{iid}/notes}), bounded by
     * {@value #MAX_LABEL_PAGES} pages.
     *
     * @param iid the merge request iid
     * @return the notes, with {@link Result#complete()} {@code false} if the page cap cut the read
     */
    public Result<List<NoteRow>> mergeRequestNotes(long iid) {
        PagedResult pages = http.getAll(project + MERGE_REQUESTS + iid + NOTES
                + "?sort=desc&order_by=created_at&per_page=100", MAX_LABEL_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var rows = new ArrayList<NoteRow>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> notes)) {
                return Result.of(Result.Outcome.FAILED, "a note list page is not a JSON array");
            }
            for (Object note : notes) {
                Optional<String> id = text(note, "id");
                if (id.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, NOTE_WITHOUT_ID);
                }
                rows.add(new NoteRow(id.get(), Json.string(note, "body").orElse("")));
            }
        }
        return Result.ok(List.copyOf(rows), pages.complete());
    }

    private static Result<CreatedPayload> created(Response response) {
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<Long> iid = text(json, "iid").flatMap(GitLabClient::longValue);
        Optional<String> url = text(json, WEB_URL);
        if (iid.isEmpty() || !validIid(iid.get()) || url.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the merge-request answer carries no valid iid or URL");
        }
        return Result.ok(new CreatedPayload(iid.get(), url.get()));
    }

    /**
     * Lists the merge requests of one source branch in every state ({@code GET
     * /projects/{id}/merge_requests?source_branch=...}).
     *
     * @param sourceBranch the source branch
     * @return the merge requests; {@code complete} is {@code false} when the page cap cut the list
     */
    public Result<List<MergeRequestRow>> mergeRequests(String sourceBranch) {
        PagedResult pages = http.getAll(project + "/merge_requests?source_branch="
                + URLEncoder.encode(sourceBranch, StandardCharsets.UTF_8) + "&state=all&per_page=100", MAX_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var rows = new ArrayList<MergeRequestRow>();
        var sourceOwnersByProjectId = new HashMap<String, Optional<String>>();
        for (String page : pages.pages()) {
            Result<Boolean> parsed = appendMergeRequestPage(page, rows, sourceOwnersByProjectId);
            if (!parsed.isOk()) {
                return parsed.asFailure();
            }
        }
        return Result.ok(List.copyOf(rows), pages.complete());
    }

    private Result<Boolean> appendMergeRequestPage(String page, List<MergeRequestRow> rows,
            Map<String, Optional<String>> cache) {
        if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> mergeRequests)) {
            return Result.of(Result.Outcome.FAILED, "a merge-request list page is not a JSON array");
        }
        for (Object mergeRequest : mergeRequests) {
            Result<MergeRequestRow> row = parseMergeRequestRow(mergeRequest, cache);
            if (!row.isOk()) {
                return row.asFailure();
            }
            rows.add(Objects.requireNonNull(row.value()));
        }
        return Result.ok(Boolean.TRUE);
    }

    private Result<MergeRequestRow> parseMergeRequestRow(Object mergeRequest,
            Map<String, Optional<String>> cache) {
        Optional<Integer> iid = text(mergeRequest, "iid").flatMap(GitLabClient::level);
        Optional<PullRequest.State> state = text(mergeRequest, STATE).flatMap(GitLabClient::stateOf);
        if (iid.isEmpty() || !validIid(iid.get()) || state.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "a merge-request list entry carries no iid or no known state");
        }
        Result<Optional<String>> owner = resolveSourceOwner(mergeRequest, cache);
        if (!owner.isOk()) {
            return owner.asFailure();
        }
        return Result.ok(new MergeRequestRow(iid.get(), state.get(), Objects.requireNonNull(owner.value()).orElse(null)));
    }

    private Result<Optional<String>> resolveSourceOwner(Object mergeRequest,
            Map<String, Optional<String>> cache) {
        Optional<String> sourceProjectId = text(mergeRequest, "source_project_id");
        if (sourceProjectId.isEmpty()) {
            return Result.ok(Optional.empty());
        }
        String id = sourceProjectId.get();
        if (cache.containsKey(id)) {
            return Result.ok(cache.get(id));
        }
        if (cache.size() >= MAX_SOURCE_PROJECTS) {
            return Result.ok(Optional.empty());
        }
        return sourceProjectNamespace(id, cache);
    }

    private Result<Optional<String>> sourceProjectNamespace(String id, Map<String, Optional<String>> cache) {
        Response response = http.get(PROJECTS + URLEncoder.encode(id, StandardCharsets.UTF_8));
        if (!response.isOk()) {
            if (response.outcome() == Response.Outcome.HTTP_ERROR
                    && (response.status() == 404 || response.status() == 403)) {
                cache.put(id, Optional.empty());
                return Result.ok(Optional.empty());
            }
            return Result.failed(response);
        }
        Optional<String> owner = text(Json.parseOrNull(response.body()).orElse(null), PATH_WITH_NAMESPACE)
                .flatMap(GitLabClient::namespaceOf);
        cache.put(id, owner);
        return Result.ok(owner);
    }

    /**
     * Reads the state of one merge request ({@code GET /projects/{id}/merge_requests/{iid}}).
     *
     * @param iid the merge request iid
     * @return the state; {@code FAILED} when the answer carries no usable state
     */
    public Result<PullRequest.State> mergeRequestState(long iid) {
        Response response = http.get(project + MERGE_REQUESTS + iid);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return text(Json.parseOrNull(response.body()).orElse(null), STATE).flatMap(GitLabClient::stateOf)
                .map(Result::ok).orElseGet(
                () -> Result.of(Result.Outcome.FAILED, "the merge request answer carries no usable state"));
    }

    /**
     * Lists the pipelines of one head commit ({@code GET /projects/{id}/pipelines?sha=}).
     *
     * @param commitSha the head commit
     * @return the pipelines; {@code complete} is {@code false} when the page cap cut the list
     */
    public Result<List<PipelineEntry>> pipelines(String commitSha) {
        PagedResult pages = http.getAll(project + "/pipelines?sha="
                + URLEncoder.encode(commitSha, StandardCharsets.UTF_8) + PAGE_SIZE, MAX_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var entries = new ArrayList<PipelineEntry>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> pipelines)) {
                return Result.of(Result.Outcome.FAILED, "a pipeline page is not a JSON array");
            }
            for (Object pipeline : pipelines) {
                Optional<String> id = text(pipeline, "id");
                Optional<String> status = text(pipeline, STATUS);
                Optional<String> sha = text(pipeline, "sha");
                if (id.isEmpty() || status.isEmpty() || sha.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a pipeline carries no id, status or sha");
                }
                entries.add(PipelineEntry.builder().id(id.get()).name(text(pipeline, "ref").orElse(""))
                        .status(status.get()).sha(sha.get()).build());
            }
        }
        return Result.ok(List.copyOf(entries), pages.complete());
    }

    /**
     * Cancels one pipeline ({@code POST /projects/{id}/pipelines/{id}/cancel}).
     *
     * @param pipelineId the pipeline id
     * @return whether the cancel was accepted
     */
    public Result<Boolean> cancelPipeline(String pipelineId) {
        Response response = http.send("POST", project + "/pipelines/" + pipelineId + "/cancel", null, null);
        return response.isOk() ? Result.ok(Boolean.TRUE) : Result.failed(response);
    }

    /**
     * One repository of a group's project list: the group path and the project name the forge reports.
     *
     * @param pathWithNamespace the project's full path ({@code group/sub/project})
     */
    public record GroupProject(String pathWithNamespace) {
    }

    /**
     * The group's projects a read saw, with the completeness of the read.
     *
     * @param projects     the projects in GitLab's order
     * @param completeness whether the read is complete, or the bound that cut it
     */
    public record GroupRead(List<GroupProject> projects, CheckRuns.Completeness completeness) {

        /**
         * @param projects     the projects
         * @param completeness the completeness of the read
         */
        public GroupRead {
            projects = List.copyOf(projects);
        }
    }

    /**
     * One match of a group's code search: the project id GitLab reports, the path and the matched excerpt. GitLab
     * names the project by its id only, so the caller resolves the project path.
     *
     * @param projectId the id of the project the match lives in
     * @param path      the path of the matched file in the project
     * @param excerpt   the matched excerpt; empty where the answer carries none
     */
    public record SearchHit(String projectId, String path, String excerpt) {
    }

    /**
     * The matches of a group's code search a read saw, with the completeness of the read.
     *
     * @param hits         the matches in GitLab's order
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
     * Lists the projects of a group ({@code GET /groups/{id}/projects}). A group the credential cannot see answers
     * {@code 404}, which is {@link CheckRuns.Completeness#NOT_VISIBLE} and not an error.
     *
     * @param group the group path
     * @return the projects with the completeness of the read
     */
    public Result<GroupRead> groupProjects(String group) {
        PagedResult pages = http.getAll("groups/" + URLEncoder.encode(group, StandardCharsets.UTF_8)
                + "/projects?include_subgroups=true&with_shared=false" + PAGE_SIZE, MAX_PAGES);
        if (pages.pages().isEmpty()) {
            Response failed = pages.last();
            return failed.outcome() == Response.Outcome.HTTP_ERROR && (failed.status() == 404 || failed.status() == 403)
                    ? Result.ok(new GroupRead(List.of(), CheckRuns.Completeness.NOT_VISIBLE), false)
                    : Result.failed(failed);
        }
        if (!pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var projects = new ArrayList<GroupProject>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
                return Result.of(Result.Outcome.FAILED, "a group project page is not a JSON array");
            }
            for (Object entry : entries) {
                Optional<String> path = text(entry, PATH_WITH_NAMESPACE);
                if (path.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a group project carries no path");
                }
                projects.add(new GroupProject(path.get()));
            }
        }
        var groupRead = new GroupRead(projects, pages.complete() ? CheckRuns.Completeness.COMPLETE
                : CheckRuns.Completeness.PAGE_CAP);
        return Result.ok(groupRead, groupRead.completeness().complete());
    }

    /**
     * Reads the label list of this client's project ({@code GET /projects/{id}/labels}).
     *
     * @return the label names with the completeness of the read
     */
    public Result<RepositoryLabels> labels() {
        return RepositoryLabels.read(http.getAll(project + "/labels?per_page=100", MAX_LABEL_PAGES));
    }

    /**
     * Searches the blobs of a group ({@code GET /groups/{id}/search?scope=blobs}). A GitLab instance whose group search
     * is unavailable (basic search without the group scope, or a refused feature) answers {@code 4xx}, which is
     * {@link Result.Outcome#REJECTED} with GitLab's reason and never an empty answer.
     *
     * @param group the group path
     * @param query the search text
     * @return the matches with the completeness of the read
     */
    public Result<SearchAnswer> groupCodeSearch(String group, String query) {
        PagedResult pages = http.getAll("groups/" + URLEncoder.encode(group, StandardCharsets.UTF_8)
                + "/search?scope=blobs&search=" + URLEncoder.encode(query, StandardCharsets.UTF_8) + PAGE_SIZE,
                MAX_SEARCH_PAGES);
        if (pages.pages().isEmpty()) {
            return Result.failed(pages.last());
        }
        if (!pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var hits = new ArrayList<SearchHit>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
                return Result.of(Result.Outcome.FAILED, "a code-search page is not a JSON array");
            }
            for (Object entry : entries) {
                Optional<String> projectId = text(entry, "project_id");
                Optional<String> path = text(entry, "path");
                if (projectId.isEmpty() || path.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a code-search match carries no project or path");
                }
                hits.add(new SearchHit(projectId.get(), path.get(), text(entry, "data").orElse("")));
            }
        }
        var answer = new SearchAnswer(hits, pages.complete() ? CheckRuns.Completeness.COMPLETE
                : CheckRuns.Completeness.PAGE_CAP);
        return Result.ok(answer, answer.completeness().complete());
    }

    /**
     * Reads one file of this client's project at a ref ({@code GET
     * /projects/{id}/repository/files/{path}?ref=}). The entry is classified from its directory's tree first, because
     * the file read hands out a symbolic link's target as content: a directory, a symbolic link and a submodule are the
     * closed {@link RepositoryFile.Refusal refusals} and are never followed.
     *
     * @param path the file path
     * @param ref  the ref the file is read at
     * @return the file; {@code NOT_FOUND} when the ref or the path does not resolve; {@code REJECTED} for an entry that
     *         is no file
     */
    public Result<RepositoryFile> repositoryFile(String path, String ref) {
        Result<String> entry = entryCompleteness(path, ref);
        if (!entry.isOk()) {
            return entry.asFailure();
        }
        Response response = http.get(filePath(path) + "?ref=" + URLEncoder.encode(ref, StandardCharsets.UTF_8));
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return fileOf(response.body(), path, ref, Objects.requireNonNull(entry.value()));
    }

    /**
     * Classifies the entry the file read would address, from its directory's tree read, which is paged like every
     * other read: the blob identity of a plain blob, {@code REJECTED} with the closed refusal for a directory, a
     * symbolic link and a submodule, and {@code NOT_FOUND} for an entry the ref does not hold. A listing the page
     * bound cut is a failure, never a definitive absence: the entry may lie beyond the bound. The identity travels to
     * the file read, so a ref that moves between the two reads cannot hand out an entry of another kind.
     */
    private Result<String> entryCompleteness(String path, String ref) {
        int slash = path.lastIndexOf('/');
        String directory = slash < 0 ? "" : path.substring(0, slash);
        String name = path.substring(slash + 1);
        PagedResult pages = http.getAll(treeTarget(directory, ref), MAX_PAGES);
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
                return Result.of(Result.Outcome.FAILED, "a repository-tree page is not a JSON array");
            }
            for (Object entry : entries) {
                if (name.equals(Json.string(entry, MEMBER_NAME).orElse(""))) {
                    return entryAnswer(entry);
                }
            }
        }
        return pages.complete() ? Result.of(Result.Outcome.NOT_FOUND, path + "@" + ref)
                : Result.of(Result.Outcome.FAILED, "the directory listing reached its page cap");
    }

    /** @return the tree read of one directory at a ref, its page size asked for */
    private String treeTarget(String directory, String ref) {
        return project + "/repository/tree?ref=" + URLEncoder.encode(ref, StandardCharsets.UTF_8)
                + (directory.isEmpty() ? "" : "&path=" + URLEncoder.encode(directory, StandardCharsets.UTF_8))
                + PAGE_SIZE;
    }

    /**
     * @param entry one tree entry
     * @return the blob identity of a plain blob, or the closed refusal of a directory, a submodule and a symbolic link
     */
    private static Result<String> entryAnswer(Object entry) {
        Optional<String> mode = text(entry, "mode");
        Optional<String> type = text(entry, "type");
        if (MODE_DIRECTORY.equals(mode.orElse("")) || "tree".equals(type.orElse(""))) {
            return Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.DIRECTORY.detail());
        }
        if (MODE_SUBMODULE.equals(mode.orElse("")) || "commit".equals(type.orElse(""))) {
            return Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.SUBMODULE.detail());
        }
        if (MODE_SYMLINK.equals(mode.orElse(""))) {
            return Result.of(Result.Outcome.REJECTED, RepositoryFile.Refusal.SYMBOLIC_LINK.detail());
        }
        return text(entry, "id").map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "a tree entry carries no blob identity"));
    }

    private static Result<RepositoryFile> fileOf(String body, String path, String ref, String expectedBlobId) {
        Object json = Json.parseOrNull(body).orElse(null);
        Optional<String> objectId = text(json, "blob_id");
        if (objectId.isPresent() && !expectedBlobId.equals(objectId.get())) {
            // the ref moved between the classification and the read: the content is not the classified entry's
            return Result.of(Result.Outcome.REJECTED, "the entry changed while it was read");
        }
        return RepositoryFile.read(path, ref, objectId.orElse(null),
                text(json, "encoding").orElse(null), Json.string(json, "content").orElse(null));
    }

    /**
     * @return the file-read path of the project, the whole file path URL-encoded, a space as {@code %20} never
     *         {@code +}
     */
    private String filePath(String path) {
        return project + "/repository/files/"
                + URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static boolean validIid(long iid) {
        return iid >= 1 && iid <= Integer.MAX_VALUE;
    }

    /**
     * The namespace (owner or group/subgroup path) of a project's {@code path_with_namespace}, or empty when the path
     * carries no namespace separator.
     */
    private static Optional<String> namespaceOf(String pathWithNamespace) {
        int slash = pathWithNamespace.lastIndexOf('/');
        return slash < 1 ? Optional.empty() : Optional.of(pathWithNamespace.substring(0, slash));
    }

    private static Optional<Long> longValue(String value) {
        try {
            return Optional.of(Long.parseLong(value));
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    private static int accessLevel(@Nullable Object json, String kind) {
        return Json.string(json, "permissions", kind, ACCESS_LEVEL).flatMap(GitLabClient::level).orElse(0);
    }

    private static Optional<Integer> level(String value) {
        try {
            return Optional.of(Integer.parseInt(value));
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    private static Optional<PullRequest.State> stateOf(String state) {
        return switch (state) {
            case "opened" -> Optional.of(PullRequest.State.OPEN);
            case "merged" -> Optional.of(PullRequest.State.MERGED);
            case "closed", "locked" -> Optional.of(PullRequest.State.CLOSED);
            default -> Optional.empty();
        };
    }

    /** The name of a file, which can be white space alone. */
    private static Optional<String> fileName(@Nullable Object json, String key) {
        return Json.string(json, key).filter(value -> !value.isEmpty());
    }

    private static Optional<String> text(@Nullable Object json, String... keys) {
        return Json.string(json, keys).filter(value -> !value.isBlank());
    }

    private String discussionPath(long iid, String discussionId) {
        return project + MERGE_REQUESTS + iid + "/discussions/" + URLEncoder.encode(discussionId, StandardCharsets.UTF_8);
    }

    private static Discussion discussion(Object json) {
        var notes = Json.list(json, "notes").stream()
                .map(note -> Note.builder()
                        .id(Json.string(note, "id").orElse(""))
                        .author(Json.string(note, AUTHOR, USERNAME).orElse(""))
                        .body(Json.string(note, "body").orElse(""))
                        .resolvable(Json.bool(note, "resolvable"))
                        .resolved(Json.bool(note, "resolved"))
                        .build())
                .toList();
        return new Discussion(Json.string(json, "id").orElse(""), notes);
    }
}
