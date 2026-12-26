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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.provider.ci.ChangedFile;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.ResponseWithHeaders;
import de.planmarshall.provider.http.Result;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A thin Forgejo REST client ({@code /api/v1}) for the CI operations of the native variant: the identity read behind
 * {@code ci.whoami}, the issue read and the issue comment behind {@code ci.issue-view} and {@code ci.issue-comment},
 * and the pull-request read with its changed paths behind {@code ci.pr-view} and {@code ci.pr-observe}.
 * <p>
 * The client speaks the wire format of Forgejo and of the Gitea lineage it forked, which Codeberg serves; it reads the
 * {@code /api/v1/user}, {@code /api/v1/repos/{owner}/{repo}/issues/{index}} and
 * {@code /api/v1/repos/{owner}/{repo}/issues/{index}/comments} resources of deliverable 1 and the
 * {@code /api/v1/repos/{owner}/{repo}/pulls/{index}}, its {@code /files} listing and the repository read of
 * deliverable 2. The changed-path listing is its own paged read ({@code ?limit=100&page=N}), because Forgejo emits no
 * {@code Link} header: the read ends at the first page shorter than the limit, and a page cap that stopped a full page
 * is reported, never presented as the whole list.
 * <p>
 * A response that lacks a member the operation requires is {@link Result.Outcome#FAILED}, never a defaulted value; the
 * detail names the missing member and carries no remote text. The client adds no token, no credential and no request
 * body to a detail.
 *
 * @since 0.1
 */
public final class ForgejoClient {

    /** The page size of the changed-path listing (the largest page Forgejo serves). */
    static final int PAGE_SIZE = 100;
    /** The page cap of the changed-path listing. */
    static final int MAX_PAGES = 50;
    /** The page size of the list reads (the largest page the forge serves by default). */
    static final int LIST_PAGE_SIZE = 50;
    /** The page cap of the list reads. */
    static final int MAX_LIST_PAGES = 50;

    private static final String STATE = "state";
    private static final String TITLE = "title";
    private static final String BODY = "body";
    private static final String LOGIN = "login";
    private static final String USER = "user";
    private static final String HTML_URL = "html_url";
    private static final String LABELS = "labels";
    private static final String MILESTONE = "milestone";
    private static final String ASSIGNEES = "assignees";
    private static final String PULL_REQUEST = "pull_request";
    private static final String BASE = "base";
    private static final String HEAD = "head";
    private static final String REF = "ref";
    private static final String SHA = "sha";
    private static final String REPO = "repo";
    private static final String FULL_NAME = "full_name";
    private static final String MERGEABLE = "mergeable";
    private static final String MERGE_BASE = "merge_base";
    /** The member and state name Forgejo spells {@code merged}. */
    private static final String MERGED = "merged";
    private static final String MERGE_COMMIT_SHA = "merge_commit_sha";
    private static final String CHANGED_FILES = "changed_files";
    private static final String ALLOW_MAINTAINER_EDIT = "allow_maintainer_edit";
    private static final String PERMISSIONS = "permissions";
    private static final String PUSH = "push";
    /** The header of the total count a paged listing reports. */
    private static final String TOTAL_COUNT = "x-total-count";
    /** The header with which Forgejo states whether another page follows. */
    private static final String HAS_MORE = "x-hasmore";
    @SuppressWarnings("java:S1075") // the forge's fixed REST path segment, not a configurable endpoint
    private static final String ISSUES_PATH = "/issues/";
    private static final String COMMENTS_PATH = "/comments";
    @SuppressWarnings("java:S1075") // the forge's fixed REST path segment, not a configurable endpoint
    private static final String PULLS_PATH = "/pulls/";
    /** The prefix of a refusal of a pull-request answer that lacks a required member. */
    private static final String NO_PULL_REQUEST_MEMBER = "the pull-request response carries no ";

    /**
     * The identity of the credential ({@code GET /user}).
     *
     * @param id    the user id, the string form of Forgejo's numeric {@code id}
     * @param login the login the credential acts as
     */
    public record UserIdentity(String id, String login) {
    }

    /**
     * The changed files of one pull request, with the page cap of the read.
     *
     * @param files   the files in Forgejo's order, a renamed one with its {@code previous_filename}
     * @param pageCap whether the page cap cut the list, so it is not the whole list
     * @param total   the total count the forge reported for the list ({@code X-Total-Count}); {@code null} when it
     *                reports none, in which case the caller has no count of its own
     */
    public record FilesRead(List<ChangedFile> files, boolean pageCap, @Nullable Integer total) {

        /**
         * @param files   the files
         * @param pageCap whether the page cap cut the list
         * @param total   the total count the forge reported, or {@code null}
         */
        public FilesRead {
            files = List.copyOf(files);
        }

        /** @return the changed paths, a renamed file with its new and its old one */
        public List<String> paths() {
            return ChangedFile.paths(files);
        }
    }

    /**
     * One pull-request read: the members of {@code GET /repos/{owner}/{repo}/pulls/{index}} that the CI contract uses.
     * <p>
     * {@code mergeable} and {@code mergeBase} are the fields from which {@code behind} is derived, and both are
     * {@code null} while Forgejo has not computed them: Forgejo fills them asynchronously, so a fresh pull request
     * reports no {@code merge_base} yet. {@code changedFiles} is Forgejo's own count of the change and is the reference
     * against which the changed-path listing is checked when the listing reports no {@code X-Total-Count} of its own.
     *
     * @param state               the state of the pull request
     * @param title               the title
     * @param body                the body, empty when the pull request carries none
     * @param author              the login of the pull request's author
     * @param baseBranch          the base branch ({@code base.ref})
     * @param baseSha             the head commit of the base branch ({@code base.sha}); {@code null} when the forge
     *                            reports none, as a closed pull request whose base branch was deleted can
     * @param headBranch          the head branch ({@code head.ref})
     * @param headSha             the head commit of the pull request ({@code head.sha})
     * @param headRepository      the head repository's full name ({@code head.repo.full_name}); {@code null} when the
     *                            answer carries none
     * @param headPush            whether the credential may push to the head repository
     *                            ({@code head.repo.permissions.push}); {@code null} when the answer carries none
     * @param mergeable           whether Forgejo reports the pull request mergeable; {@code null} while it has not
     *                            computed it
     * @param mergeBase           the merge base of the two branches; {@code null} while Forgejo has not computed it
     * @param merged              whether the pull request was merged; a member the answer must carry
     * @param mergeCommitSha      the merge commit; {@code null} unless it is merged
     * @param changedFiles        Forgejo's count of the changed files; {@code null} when the answer carries none, in
     *                            which case the listing is not checked against it
     * @param allowMaintainerEdit whether the pull request allows a maintainer of the target to edit the head
     */
    @Builder
    public record PullRequestPayload(PullRequest.State state, String title, String body, String author,
    String baseBranch, @Nullable String baseSha, String headBranch, String headSha,
    @Nullable String headRepository, @Nullable Boolean headPush, @Nullable Boolean mergeable,
    @Nullable String mergeBase, boolean merged, @Nullable String mergeCommitSha, @Nullable Integer changedFiles,
    boolean allowMaintainerEdit) {

        /**
         * @return the merge commit; empty unless the pull request is merged
         */
        public Optional<String> mergeCommit() {
            return Optional.ofNullable(mergeCommitSha);
        }

        /**
         * @return the head repository's full name; empty when the answer carries none
         */
        public Optional<String> headRepositoryName() {
            return Optional.ofNullable(headRepository);
        }
    }

    /**
     * The repository as the credential sees it.
     *
     * @param fullName   the repository's full name ({@code owner/name})
     * @param permission the credential's permissions on the repository
     */
    public record RepositoryView(String fullName, Permission permission) {
    }

    /**
     * The three permissions Forgejo reports for a repository ({@code permissions}).
     *
     * @param admin whether the credential may administer the repository
     * @param pull  whether the credential may read (pull) the repository
     * @param push  whether the credential may push to the repository
     */
    public record Permission(boolean admin, boolean pull, boolean push) {
    }

    private final HttpClient http;
    private final String repository;

    /**
     * An identity-only client: it reads {@code GET /user} and addresses no repository. The operations that read a
     * repository refuse to run on it, because it has none.
     *
     * @param http the HTTP base on the {@code /api/v1/} endpoint, authenticated with the credential
     */
    public ForgejoClient(HttpClient http) {
        this.http = Objects.requireNonNull(http, "http");
        this.repository = "";
    }

    /**
     * @param http       the HTTP base on the {@code /api/v1/} endpoint, authenticated with the credential
     * @param repository the repository's {@code owner/name}
     */
    public ForgejoClient(HttpClient http, String repository) {
        this.http = Objects.requireNonNull(http, "http");
        this.repository = "repos/" + repositoryPath(Objects.requireNonNull(repository, "repository"));
    }

    /**
     * @param repository the repository's {@code owner/name}
     * @return the path Forgejo addresses, each segment encoded on its own
     * @throws IllegalArgumentException if the value is not one {@code owner/name} pair
     */
    private static String repositoryPath(String repository) {
        int slash = repository.indexOf('/');
        if (slash < 1 || slash == repository.length() - 1 || repository.indexOf('/', slash + 1) >= 0) {
            throw new IllegalArgumentException("a Forgejo repository is one owner/name pair");
        }
        return URLEncoder.encode(repository.substring(0, slash), StandardCharsets.UTF_8) + "/"
                + URLEncoder.encode(repository.substring(slash + 1), StandardCharsets.UTF_8);
    }

    /**
     * Reads the identity of the credential: {@code GET /user}.
     *
     * @return the identity; {@code AUTH_FAILED} for an invalid token
     */
    public Result<UserIdentity> user() {
        Response response = http.get("user");
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<String> id = text(json, "id");
        Optional<String> login = text(json, LOGIN);
        if (id.isEmpty() || login.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the user response carries no id or login");
        }
        return Result.ok(new UserIdentity(id.get(), login.get()));
    }

    /**
     * Reads one issue: {@code GET /repos/{owner}/{repo}/issues/{index}}.
     * <p>
     * Forgejo serves a pull request through the issue resource and marks it with the {@code pull_request} member, so an
     * answer that carries that member is {@link Result.Outcome#REJECTED} "is a pull request", never read as an issue.
     *
     * @param index the issue index
     * @return the issue; {@code NOT_FOUND} when no issue has the index
     */
    public Result<Issue> issue(int index) {
        Response response = http.get(repositoryOrFail() + ISSUES_PATH + index);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        if (json == null) {
            return Result.of(Result.Outcome.FAILED, "the issue response is not JSON");
        }
        if (Json.at(json, PULL_REQUEST).isPresent()) {
            return Result.of(Result.Outcome.REJECTED, "is a pull request");
        }
        Optional<String> title = text(json, TITLE).filter(value -> !value.isBlank());
        Optional<String> state = text(json, STATE).filter(value -> !value.isBlank());
        Optional<String> url = text(json, HTML_URL).filter(value -> !value.isBlank());
        if (title.isEmpty() || state.isEmpty() || url.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the issue response carries no title, state or URL");
        }
        var labels = Json.list(json, LABELS).stream().map(label -> Json.string(label, "name"))
                .flatMap(Optional::stream).toList();
        var assignees = Json.list(json, ASSIGNEES).stream().map(assignee -> Json.string(assignee, LOGIN))
                .flatMap(Optional::stream).toList();
        return Result.ok(Issue.builder().title(title.get()).body(Json.string(json, BODY).orElse(""))
                .labels(labels)
                .milestone(Json.string(json, MILESTONE, TITLE).filter(value -> !value.isBlank()).orElse(null))
                .assignees(assignees).state(state.get()).url(url.get()).build());
    }

    /**
     * Posts a comment on an issue: {@code POST /repos/{owner}/{repo}/issues/{index}/comments}.
     * <p>
     * The issue is read first ({@link #issue(int)}), so a number that names a pull request is
     * {@link Result.Outcome#REJECTED} "is a pull request" and no comment is posted; a failed read is its outcome, never
     * a post.
     *
     * @param index the issue index
     * @param body  the comment body
     * @return the posted comment's id
     */
    public Result<String> issueComment(int index, String body) {
        Result<Issue> issue = issue(index);
        if (!issue.isOk()) {
            return issue.asFailure();
        }
        Response response = http.send("POST",
                repositoryOrFail() + ISSUES_PATH + index + COMMENTS_PATH,
                Json.write(Map.of(BODY, body)), null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return text(Json.parseOrNull(response.body()).orElse(null), "id")
                .map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "the comment response carries no id"));
    }

    /**
     * Reads one pull request: {@code GET /repos/{owner}/{repo}/pulls/{index}}.
     *
     * @param index the pull-request index
     * @return the pull request; {@code NOT_FOUND} when no pull request has the index; {@code FAILED} when the body is
     *         not JSON or lacks a required member
     */
    public Result<PullRequestPayload> pullRequest(int index) {
        Response response = http.get(repositoryOrFail() + PULLS_PATH + index);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<Boolean> mergedFlag = Json.at(json, MERGED).filter(Boolean.class::isInstance)
                .map(Boolean.class::cast);
        boolean merged = Boolean.TRUE.equals(mergedFlag.orElse(null));
        Optional<PullRequest.State> state = Json.string(json, STATE).flatMap(read -> stateOf(read, merged));
        Optional<String> title = text(json, TITLE);
        Optional<String> author = Json.string(json, USER, LOGIN).filter(value -> !value.isBlank());
        Optional<String> baseBranch = Json.string(json, BASE, REF).filter(value -> !value.isBlank());
        Optional<String> baseSha = Json.string(json, BASE, SHA).filter(value -> !value.isBlank());
        Optional<String> headBranch = Json.string(json, HEAD, REF).filter(value -> !value.isBlank());
        Optional<String> headSha = Json.string(json, HEAD, SHA).filter(value -> !value.isBlank());
        if (state.isEmpty() || title.isEmpty() || author.isEmpty() || baseBranch.isEmpty()
                || headBranch.isEmpty() || headSha.isEmpty()) {
            return Result.of(Result.Outcome.FAILED,
                    NO_PULL_REQUEST_MEMBER + "state, title, author, branches or commits");
        }
        if (mergedFlag.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, NO_PULL_REQUEST_MEMBER + "merged flag");
        }
        return Result.ok(PullRequestPayload.builder().state(state.get()).title(title.get())
                .body(Json.string(json, BODY).orElse("")).author(author.get())
                .baseBranch(baseBranch.get()).baseSha(baseSha.orElse(null)).headBranch(headBranch.get())
                .headSha(headSha.get())
                .headRepository(Json.string(json, HEAD, REPO, FULL_NAME).filter(value -> !value.isBlank()).orElse(null))
                .headPush(Json.at(json, HEAD, REPO, PERMISSIONS, PUSH).map(Boolean.TRUE::equals).orElse(null))
                .mergeable(Json.at(json, MERGEABLE).map(Boolean.TRUE::equals).orElse(null))
                .mergeBase(Json.string(json, MERGE_BASE).filter(value -> !value.isBlank()).orElse(null))
                .merged(merged)
                .mergeCommitSha(Json.string(json, MERGE_COMMIT_SHA).filter(value -> !value.isBlank()).orElse(null))
                .changedFiles(count(json, CHANGED_FILES).orElse(null))
                .allowMaintainerEdit(Json.bool(json, ALLOW_MAINTAINER_EDIT))
                .build());
    }

    /**
     * Reads the changed paths of one pull request: {@code GET /repos/{owner}/{repo}/pulls/{index}/files}, one page of
     * {@value #PAGE_SIZE} entries requested at a time.
     * <p>
     * The forge caps the page size it serves (Forgejo serves at most 50 by default), so a page shorter than the
     * requested limit is not the end on its own: the read follows the {@code X-HasMore} answer while the forge reports
     * it, ends at the first page shorter than the limit only when the answer carries none, and stops when the
     * accumulated files reach the {@code X-Total-Count} the forge reported. A full page at the page cap is
     * {@link FilesRead#pageCap()} {@code true}. The files keep Forgejo's order; the {@code X-Total-Count} the read
     * reports is the count the adapter compares against (the pull request's {@code changed_files} when the answer
     * carries none).
     *
     * @param index the pull-request index
     * @return the files, whether the page cap cut them and the total the forge reported; {@code FAILED} when a page is
     *         not a JSON array or an entry carries no file name
     */
    public Result<FilesRead> pullRequestFiles(int index) {
        var files = new ArrayList<ChangedFile>();
        Integer total = null;
        for (int page = 1; page <= MAX_PAGES; page++) {
            Result<FilesPage> read = filesPage(index, page);
            if (!read.isOk()) {
                return read.asFailure();
            }
            FilesPage filesPage = Objects.requireNonNull(read.value());
            files.addAll(filesPage.files());
            if (filesPage.total() != null) {
                total = filesPage.total();
            }
            if (endsRead(filesPage, total, files.size())) {
                return Result.ok(new FilesRead(files, false, total));
            }
        }
        return Result.ok(new FilesRead(files, true, total));
    }

    /**
     * @param page      the page just read
     * @param total     the total the forge reported, or {@code null}
     * @param collected the files collected so far
     * @return whether the read ends at this page: an empty page makes no progress, an explicit {@code X-HasMore: false}
     *         is the forge's end, and a page shorter than the limit ends the read only when no total names more
     */
    private static boolean endsRead(FilesPage page, @Nullable Integer total, int collected) {
        if (page.files().isEmpty()) {
            return true;
        }
        if (page.endReported() && !page.hasMore()) {
            return true;
        }
        boolean totalSaysMore = total != null && collected < total;
        return !totalSaysMore && !page.hasMore();
    }

    /**
     * One page of the changed-file listing, with the paging the forge reported for it.
     *
     * @param files       the page's files in the forge's order
     * @param total       the total the forge reported for the list; {@code null} when it reported none
     * @param endReported whether the answer carried an {@code X-HasMore} header
     * @param hasMore     whether another page follows: the header's value where it was reported, otherwise whether the
     *                    page was full (which is no end of the read on its own)
     */
    private record FilesPage(List<ChangedFile> files, @Nullable Integer total, boolean endReported, boolean hasMore) {

        /**
         * @param files       the files
         * @param total       the total, or {@code null}
         * @param endReported whether the answer carried an {@code X-HasMore} header
         * @param hasMore     whether another page follows
         */
        FilesPage {
            files = List.copyOf(files);
        }
    }

    /**
     * @param index the pull-request index
     * @param page  the page to read
     * @return the page; {@code FAILED} when the answer is not a JSON array or an entry carries no file name
     */
    private Result<FilesPage> filesPage(int index, int page) {
        ResponseWithHeaders answer = http.getWithHeaders(repositoryOrFail() + PULLS_PATH + index + "/files?limit="
                + PAGE_SIZE + "&page=" + page);
        Response response = answer.response();
        if (!response.isOk()) {
            return Result.failed(response);
        }
        if (!(Json.parseOrNull(response.body()).orElse(null) instanceof List<?> entries)) {
            return Result.of(Result.Outcome.FAILED, "a changed-file page is not a JSON array");
        }
        var files = new ArrayList<ChangedFile>();
        for (Object entry : entries) {
            Optional<String> path = Json.string(entry, "filename").filter(value -> !value.isEmpty());
            if (path.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a changed-file entry carries no file name");
            }
            files.add(new ChangedFile(path.get(),
                    Json.string(entry, "previous_filename").filter(value -> !value.isEmpty()).orElse(null),
                    text(entry, "status").filter("renamed"::equals).isPresent()));
        }
        Optional<Boolean> header = answer.header(HAS_MORE).map(Boolean::parseBoolean);
        boolean hasMore = header.orElse(entries.size() >= PAGE_SIZE);
        return Result.ok(new FilesPage(files,
                answer.header(TOTAL_COUNT).flatMap(ForgejoClient::integer).orElse(null), header.isPresent(), hasMore));
    }

    /**
     * Reads the repository: {@code GET /repos/{owner}/{repo}}, with the credential's permissions on it.
     *
     * @return the repository's full name and whether the credential may push; {@code FAILED} when the body carries no
     *         full name
     */
    public Result<RepositoryView> repository() {
        Response response = http.get(repositoryOrFail());
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<String> fullName = text(json, FULL_NAME);
        if (fullName.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the repository response carries no full name");
        }
        return Result.ok(new RepositoryView(fullName.get(), new Permission(
                Json.bool(json, PERMISSIONS, "admin"), Json.bool(json, PERMISSIONS, "pull"),
                Json.bool(json, PERMISSIONS, PUSH))));
    }

    /**
     * @return the path Forgejo addresses for the client's repository
     * @throws IllegalStateException when the client is the identity-only one, which addresses none
     */
    private String repositoryOrFail() {
        if (repository.isEmpty()) {
            throw new IllegalStateException("the client addresses no repository");
        }
        return repository;
    }

    /**
     * @param state Forgejo's state name
     * @return the contract's state; empty for a name Forgejo does not document
     */
    static Optional<PullRequest.State> stateOf(String state) {
        return switch (state) {
            case "open", "opened" -> Optional.of(PullRequest.State.OPEN);
            case "closed" -> Optional.of(PullRequest.State.CLOSED);
            case MERGED -> Optional.of(PullRequest.State.MERGED);
            default -> Optional.empty();
        };
    }

    /**
     * The contract's state of one pull-request answer: Forgejo reports a merged pull request as {@code closed} with
     * {@code merged} {@code true}, so the merge bit decides between {@link PullRequest.State#MERGED} and
     * {@link PullRequest.State#CLOSED}.
     *
     * @param state  Forgejo's state name
     * @param merged whether Forgejo reports the pull request merged
     * @return the contract's state; empty for a name Forgejo does not document
     */
    static Optional<PullRequest.State> stateOf(String state, boolean merged) {
        return stateOf(state).map(read -> read == PullRequest.State.CLOSED && merged
                ? PullRequest.State.MERGED : read);
    }

    /**
     * The answer of a merge call: accepted with the optional merge commit, or refused with its HTTP status and text.
     *
     * @param accepted        whether the forge took the merge
     * @param mergeCommitSha  the merge commit Forgejo reported; {@code null} when absent or not accepted
     * @param status          the refusal's HTTP status; {@code 0} when accepted
     * @param reason          the refusal's text; empty when accepted
     */
    @Builder
    public record MergeAnswer(boolean accepted, @Nullable String mergeCommitSha, int status, String reason) {

        /**
         * @param mergeCommitSha the merge commit, or {@code null}
         * @return the accepted answer
         */
        public static MergeAnswer accepted(@Nullable String mergeCommitSha) {
            return new MergeAnswer(true, mergeCommitSha, 0, "");
        }

        /**
         * @param status the refusal status
         * @param reason the refusal text
         * @return the refused answer
         */
        public static MergeAnswer refused(int status, String reason) {
            return new MergeAnswer(false, null, status, reason);
        }
    }

    /**
     * Merges one pull request bound to the expected head ({@code POST /repos/{owner}/{repo}/pulls/{index}/merge}).
     *
     * @param index           the pull-request index
     * @param expectedHeadSha the expected head commit ({@code head_commit_id})
     * @param method          the merge method ({@code Do})
     * @return the answer; a {@code 4xx} refusal other than {@code 401}, {@code 403} and {@code 404} is an
     *         {@code OK} refused value; {@code NOT_FOUND} when the pull request does not exist
     */
    public Result<MergeAnswer> merge(int index, String expectedHeadSha, MergeMethod method) {
        var body = Map.<String, Object>of("Do", method.wireName(), "head_commit_id", expectedHeadSha);
        Response response = http.send("POST", repositoryOrFail() + PULLS_PATH + index + "/merge",
                Json.write(body), null);
        if (response.isOk()) {
            Object json = Json.parseOrNull(response.body()).orElse(null);
            return Result.ok(MergeAnswer.accepted(
                    Json.string(json, MERGE_COMMIT_SHA).filter(value -> !value.isBlank()).orElse(null)));
        }
        if (response.outcome() == Response.Outcome.HTTP_ERROR && isRefusalStatus(response.status())) {
            return Result.ok(MergeAnswer.refused(response.status(), errorText(response)));
        }
        return Result.failed(response);
    }

    /**
     * @param status an HTTP status
     * @return whether the status is a refusal of the operation (not an authentication, permission or absence answer)
     */
    private static boolean isRefusalStatus(int status) {
        return status >= 400 && status < 500 && status != 401 && status != 403 && status != 404;
    }

    /**
     * One commit status of a commit.
     *
     * @param context the status context (its name)
     * @param status  Forgejo's status name ({@code pending}, {@code success}, {@code error}, {@code failure},
     *                {@code warning})
     * @param detail  the description, empty when absent
     */
    public record StatusRow(String context, String status, String detail) {
    }

    /**
     * The statuses of one commit read and whether the page cap cut them.
     *
     * @param statuses the statuses in Forgejo's order
     * @param pageCap  whether the page cap cut the list
     */
    public record StatusesRead(List<StatusRow> statuses, boolean pageCap) {
    }

    /**
     * Reads the latest commit status of each context of one commit ({@code GET
     * /repos/{owner}/{repo}/commits/{ref}/statuses}). Forgejo returns the status history, not one current row per
     * context, so the read keeps the newest row per context: the one with the highest id when the answer carries ids,
     * otherwise the first seen (the endpoint's newest-first order).
     *
     * @param commitSha the commit
     * @return the latest status per context; {@code FAILED} when a page is no JSON array or an entry lacks its context
     *         or status
     */
    public Result<StatusesRead> commitStatuses(String commitSha) {
        var latest = new LinkedHashMap<String, StatusRow>();
        var ids = new LinkedHashMap<String, Long>();
        int entriesSeen = 0;
        Integer total = null;
        boolean complete = false;
        for (int page = 1; page <= MAX_LIST_PAGES; page++) {
            Result<ListPage> read = listPage(repositoryOrFail() + "/commits/"
                    + URLEncoder.encode(commitSha, StandardCharsets.UTF_8) + "/statuses", page);
            if (!read.isOk()) {
                return read.asFailure();
            }
            ListPage listPage = Objects.requireNonNull(read.value());
            for (Object entry : listPage.entries()) {
                Optional<String> context = text(entry, "context");
                Optional<String> status = text(entry, "status");
                if (context.isEmpty() || status.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a commit status carries no context or status");
                }
                entriesSeen++;
                latestStatus(latest, ids, context.get(),
                        new StatusRow(context.get(), status.get(), Json.string(entry, "description").orElse("")),
                        Json.at(entry, "id").filter(Number.class::isInstance).map(Number.class::cast)
                                .map(Number::longValue).orElse(null));
            }
            if (listPage.total() != null) {
                total = listPage.total();
            }
            if (endsList(listPage, entriesSeen, total)) {
                complete = total == null || entriesSeen >= total;
                break;
            }
        }
        return Result.ok(new StatusesRead(List.copyOf(latest.values()), !complete));
    }

    private static void latestStatus(Map<String, StatusRow> latest, Map<String, Long> ids, String context,
            StatusRow row, @Nullable Long id) {
        if (latest.putIfAbsent(context, row) == null) {
            if (id != null) {
                ids.put(context, id);
            }
            return;
        }
        Long previous = ids.get(context);
        if (id != null && (previous == null || id > previous)) {
            latest.put(context, row);
            ids.put(context, id);
        }
    }

    /**
     * One pull request of the repository list.
     *
     * @param number          the pull-request number
     * @param state           the contract state
     * @param headRef         the head branch ({@code head.ref})
     * @param headRepository  the head repository's full name ({@code head.repo.full_name}); {@code null} when absent
     */
    @Builder
    public record PullRequestRow(int number, PullRequest.State state, String headRef,
    @Nullable String headRepository) {
    }

    /**
     * The pull requests listed and whether the page cap cut the list.
     *
     * @param rows     the rows in Forgejo's order
     * @param complete whether the list is complete
     */
    public record PullRequestRowsRead(List<PullRequestRow> rows, boolean complete) {
    }

    /**
     * Lists the pull requests of the repository in the given state ({@code GET
     * /repos/{owner}/{repo}/pulls?state=...}). The read is paged by {@value #LIST_PAGE_SIZE} entries up to
     * {@value #MAX_LIST_PAGES} pages: a read still open at the page cap without the forge's total confirming it is
     * reported incomplete, so a repository with more than 2,500 open pull requests ends an {@code open} read
     * incomplete and {@code ci.pr-create} refuses with {@code FAILED}.
     *
     * @param state Forgejo's state filter ({@code open} or {@code all})
     * @return the rows; {@code FAILED} when a page is no JSON array or an entry lacks a required member
     */
    public Result<PullRequestRowsRead> pullRequests(String state) {
        var rows = new ArrayList<PullRequestRow>();
        Integer total = null;
        boolean complete = false;
        for (int page = 1; page <= MAX_LIST_PAGES; page++) {
            Result<ListPage> read = listPage(repositoryOrFail() + "/pulls?state=" + state, page);
            if (!read.isOk()) {
                return read.asFailure();
            }
            ListPage listPage = Objects.requireNonNull(read.value());
            for (Object entry : listPage.entries()) {
                Result<PullRequestRow> row = pullRequestRow(entry);
                if (!row.isOk()) {
                    return row.asFailure();
                }
                rows.add(Objects.requireNonNull(row.value()));
            }
            if (listPage.total() != null) {
                total = listPage.total();
            }
            if (endsList(listPage, rows.size(), total)) {
                complete = total == null || rows.size() >= total;
                break;
            }
        }
        return Result.ok(new PullRequestRowsRead(List.copyOf(rows), complete));
    }

    private static Result<PullRequestRow> pullRequestRow(Object entry) {
        if (!(entry instanceof Map<?, ?> map)) {
            return Result.of(Result.Outcome.FAILED, "a pull-request entry is not a JSON object");
        }
        Object json = map;
        Optional<Integer> number = count(json, "number");
        Optional<String> stateName = text(json, STATE);
        Optional<String> headRef = text(json, HEAD, REF);
        if (number.isEmpty() || stateName.isEmpty() || headRef.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "a pull-request entry carries no number, state or head");
        }
        Optional<PullRequest.State> state = stateOf(stateName.get(), Json.bool(json, MERGED));
        if (state.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "a pull-request entry carries an unknown state");
        }
        String headRepository = text(json, HEAD, REPO, FULL_NAME).orElse(null);
        return Result.ok(new PullRequestRow(number.get(), state.get(), headRef.get(), headRepository));
    }

    /**
     * Creates one pull request ({@code POST /repos/{owner}/{repo}/pulls}).
     *
     * @param headBranch the head branch
     * @param baseBranch the base branch
     * @param title      the title
     * @param body       the body, empty for none
     * @param draft      whether it is a draft; Forgejo's create call carries no draft member, so a draft request is
     *                   {@code REJECTED} before anything is sent
     * @return the created pull request; {@code REJECTED} for a draft request or the forge's refusal (for example an
     *         existing open pull request of the head); {@code FAILED} when the answer carries no number or URL
     */
    public Result<CreatedPullRequest> createPullRequest(String headBranch, String baseBranch, String title, String body,
            boolean draft) {
        if (draft) {
            return Result.of(Result.Outcome.REJECTED,
                    "Forgejo creates a draft only through a configured title prefix");
        }
        var payload = new LinkedHashMap<String, Object>();
        payload.put(HEAD, headBranch);
        payload.put(BASE, baseBranch);
        payload.put(TITLE, title);
        payload.put(BODY, body);
        Response response = http.send("POST", repositoryOrFail() + "/pulls", Json.write(payload), null);
        return createdPullRequest(response);
    }

    /**
     * Edits the body of one pull request ({@code PATCH /repos/{owner}/{repo}/pulls/{index}}).
     *
     * @param index the pull-request index
     * @param body  the body to write
     * @return the edited pull request; {@code FAILED} when the answer carries no number or URL
     */
    public Result<CreatedPullRequest> editPullRequest(int index, String body) {
        Response response = http.send("PATCH", repositoryOrFail() + PULLS_PATH + index,
                Json.write(Map.of(BODY, body)), null);
        return createdPullRequest(response);
    }

    /**
     * One pull request the forge created or edited.
     *
     * @param number the pull-request number
     * @param url    the web URL ({@code html_url})
     */
    public record CreatedPullRequest(int number, String url) {
    }

    private static Result<CreatedPullRequest> createdPullRequest(Response response) {
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<Integer> number = count(json, "number");
        Optional<String> url = text(json, HTML_URL);
        if (number.isEmpty() || url.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the pull-request answer carries no number or URL");
        }
        return Result.ok(new CreatedPullRequest(number.get(), url.get()));
    }

    /**
     * Posts a comment on a pull request, which Forgejo serves through the issue comments endpoint
     * ({@code POST /repos/{owner}/{repo}/issues/{index}/comments}).
     *
     * @param index the pull-request index
     * @param body  the comment body
     * @return the posted comment's id
     */
    public Result<String> pullRequestComment(int index, String body) {
        Response response = http.send("POST", repositoryOrFail() + ISSUES_PATH + index + COMMENTS_PATH,
                Json.write(Map.of(BODY, body)), null);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        return text(Json.parseOrNull(response.body()).orElse(null), "id").map(Result::ok)
                .orElseGet(() -> Result.of(Result.Outcome.FAILED, "the comment response carries no id"));
    }

    /**
     * Closes one pull request, leaving its head branch alone ({@code PATCH /repos/{owner}/{repo}/pulls/{index}}).
     *
     * @param index the pull-request index
     * @return whether the close was accepted
     */
    public Result<Boolean> closePullRequest(int index) {
        Response response = http.send("PATCH", repositoryOrFail() + PULLS_PATH + index,
                Json.write(Map.of(STATE, "closed")), null);
        return response.isOk() ? Result.ok(Boolean.TRUE) : Result.failed(response);
    }

    /**
     * One comment of an issue or pull request.
     *
     * @param id   the comment id
     * @param body the comment body
     */
    public record CommentRow(String id, String body) {
    }

    /**
     * Lists the comments of an issue or pull request newest-first ({@code GET
     * /repos/{owner}/{repo}/issues/{index}/comments}). Forgejo returns all issue comments in ascending creation order
     * in one answer and ignores pagination, so the read is one request and the rows are reversed.
     *
     * @param index the issue or pull-request index
     * @return the comments newest-first; {@code FAILED} when the answer is no JSON array or an entry carries no id
     */
    public Result<List<CommentRow>> issueComments(int index) {
        Response response = http.get(repositoryOrFail() + ISSUES_PATH + index + COMMENTS_PATH);
        if (!response.isOk()) {
            return Result.failed(response);
        }
        if (!(Json.parseOrNull(response.body()).orElse(null) instanceof List<?> entries)) {
            return Result.of(Result.Outcome.FAILED, "a comment list page is not a JSON array");
        }
        var rows = new ArrayList<CommentRow>();
        for (Object entry : entries) {
            Optional<String> id = entry == null ? Optional.empty() : text(entry, "id");
            if (id.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a comment entry carries no id");
            }
            rows.add(new CommentRow(id.get(), Json.string(entry, BODY).orElse("")));
        }
        return Result.ok(List.copyOf(rows.reversed()));
    }

    /**
     * One repository of an organisation read.
     *
     * @param owner the owner login
     * @param name  the repository name
     */
    public record OrganisationRow(String owner, String name) {
    }

    /**
     * The organisation repository read.
     *
     * @param repositories the repositories in Forgejo's order
     * @param completeness the completeness of the read
     */
    public record OrganisationRead(List<OrganisationRow> repositories,
    CheckRuns.Completeness completeness) {
    }

    /**
     * Lists the repositories of an organisation ({@code GET /orgs/{org}/repos}).
     *
     * @param organisation the organisation login
     * @return the repositories; an organisation the credential cannot see ({@code 404} or {@code 403}) is
     *         {@code NOT_VISIBLE} with an empty list
     */
    public Result<OrganisationRead> organisationRepositories(String organisation) {
        String path = "orgs/" + URLEncoder.encode(organisation, StandardCharsets.UTF_8) + "/repos";
        var repositories = new ArrayList<OrganisationRow>();
        Integer total = null;
        boolean complete = false;
        for (int page = 1; page <= MAX_LIST_PAGES; page++) {
            Result<ListPage> read = listPage(path, page);
            if (!read.isOk()) {
                if (page == 1 && isInvisible(read.outcome())) {
                    return Result.ok(new OrganisationRead(List.of(),
                            CheckRuns.Completeness.NOT_VISIBLE), false);
                }
                return read.asFailure();
            }
            ListPage listPage = Objects.requireNonNull(read.value());
            Result<List<OrganisationRow>> pageRows = organisationRows(listPage.entries());
            if (!pageRows.isOk()) {
                return pageRows.asFailure();
            }
            repositories.addAll(Objects.requireNonNull(pageRows.value()));
            if (listPage.total() != null) {
                total = listPage.total();
            }
            if (endsList(listPage, repositories.size(), total)) {
                complete = total == null || repositories.size() >= total;
                break;
            }
        }
        return Result.ok(new OrganisationRead(List.copyOf(repositories),
                complete ? CheckRuns.Completeness.COMPLETE
                        : CheckRuns.Completeness.PAGE_CAP), complete);
    }

    private static boolean isInvisible(Result.Outcome outcome) {
        return outcome == Result.Outcome.NOT_FOUND || outcome == Result.Outcome.PERMISSION_DENIED;
    }

    private static Result<List<OrganisationRow>> organisationRows(List<Object> entries) {
        var rows = new ArrayList<OrganisationRow>();
        for (Object entry : entries) {
            Result<OrganisationRow> row = organisationRow(entry);
            if (!row.isOk()) {
                return row.asFailure();
            }
            rows.add(Objects.requireNonNull(row.value()));
        }
        return Result.ok(rows);
    }

    private static Result<OrganisationRow> organisationRow(Object entry) {
        Optional<String> fullName = text(entry, FULL_NAME);
        if (fullName.isEmpty() || !fullName.get().contains("/")) {
            return Result.of(Result.Outcome.FAILED, "an organisation repository carries no owner or name");
        }
        String full = fullName.get();
        int slash = full.indexOf('/');
        return Result.ok(new OrganisationRow(full.substring(0, slash), full.substring(slash + 1)));
    }

    /**
     * One content entry of a repository at a ref.
     *
     * @param type     Forgejo's entry type ({@code file}, {@code dir}, {@code symlink}, {@code submodule})
     * @param objectId the blob identity ({@code sha}); {@code null} when absent
     * @param encoding the content encoding; {@code null} when absent
     * @param content  the encoded content; {@code null} when absent
     */
    public record ContentEntry(String type, @Nullable String objectId, @Nullable String encoding,
    @Nullable String content) {
    }

    /**
     * Reads one content entry at a ref ({@code GET /repos/{owner}/{repo}/contents/{path}?ref=}).
     *
     * @param path the plain relative path
     * @param ref  the ref
     * @return the entry; {@code FAILED} when the answer is not a JSON object or carries no type
     */
    public Result<ContentEntry> contents(String path, String ref) {
        String encoded = Arrays.stream(path.split("/"))
                .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20"))
                .reduce((a, b) -> a + "/" + b).orElse("");
        Response response = http.get(repositoryOrFail() + "/contents/" + encoded + "?ref="
                + URLEncoder.encode(ref, StandardCharsets.UTF_8));
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        if (json instanceof List<?>) {
            return Result.ok(new ContentEntry("dir", null, null, null));
        }
        Optional<String> type = text(json, "type");
        if (type.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "the contents answer carries no type");
        }
        return Result.ok(new ContentEntry(type.get(), text(json, SHA).orElse(null),
                Json.string(json, "encoding").orElse(null), Json.string(json, "content").orElse(null)));
    }

    /**
     * The label read of one repository.
     *
     * @param labels   the label names in Forgejo's order
     * @param complete whether the list is complete
     */
    public record LabelsRead(List<String> labels, boolean complete) {
    }

    /**
     * Lists the labels of the repository ({@code GET /repos/{owner}/{repo}/labels}).
     *
     * @return the label names; {@code FAILED} when a page is no JSON array or an entry carries no name
     */
    public Result<LabelsRead> labels() {
        var labels = new ArrayList<String>();
        Integer total = null;
        boolean complete = false;
        for (int page = 1; page <= MAX_LIST_PAGES; page++) {
            Result<ListPage> read = listPage(repositoryOrFail() + "/labels", page);
            if (!read.isOk()) {
                return read.asFailure();
            }
            ListPage listPage = Objects.requireNonNull(read.value());
            for (Object entry : listPage.entries()) {
                Optional<String> name = text(entry, "name");
                if (name.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a label carries no name");
                }
                labels.add(name.get());
            }
            if (listPage.total() != null) {
                total = listPage.total();
            }
            if (endsList(listPage, labels.size(), total)) {
                complete = total == null || labels.size() >= total;
                break;
            }
        }
        return Result.ok(new LabelsRead(List.copyOf(labels), complete), complete);
    }

    private record ListPage(List<Object> entries, boolean hasMore, @Nullable Integer total, boolean endReported) {
        ListPage {
            entries = List.copyOf(entries);
        }
    }

    private Result<ListPage> listPage(String path, int page) {
        String separator = path.contains("?") ? "&" : "?";
        ResponseWithHeaders answer = http.getWithHeaders(path + separator + "limit=" + LIST_PAGE_SIZE + "&page="
                + page);
        Response response = answer.response();
        if (!response.isOk()) {
            return Result.failed(response);
        }
        if (!(Json.parseOrNull(response.body()).orElse(null) instanceof List<?> entries)) {
            return Result.of(Result.Outcome.FAILED, "a list page is not a JSON array");
        }
        for (Object entry : entries) {
            if (entry == null) {
                return Result.of(Result.Outcome.FAILED, "a list entry is null");
            }
        }
        Optional<Boolean> header = answer.header(HAS_MORE).map(Boolean::parseBoolean);
        boolean hasMore = header.orElse(entries.size() >= LIST_PAGE_SIZE);
        return Result.ok(new ListPage(new ArrayList<>(entries), hasMore,
                answer.header(TOTAL_COUNT).flatMap(ForgejoClient::integer).orElse(null), header.isPresent()));
    }

    private static boolean endsList(ListPage page, int collected, @Nullable Integer total) {
        if (page.entries().isEmpty()) {
            return true;
        }
        if (total != null && collected < total) {
            return false;
        }
        if (page.endReported() && !page.hasMore()) {
            return true;
        }
        return total != null || !page.hasMore();
    }

    private static String errorText(Response response) {
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<String> reason = Json.string(json, "message").filter(value -> !value.isBlank())
                .or(() -> Json.string(json, "error").filter(value -> !value.isBlank()));
        return reason.orElseGet(() -> response.detail().isEmpty() ? "HTTP " + response.status() : response.detail());
    }

    /**
     * @return the string at the path, numbers in their JSON form; empty when absent
     */
    private static Optional<String> text(@Nullable Object root, String... keys) {
        return Json.string(root, keys).filter(value -> !value.isBlank());
    }

    /** @return the integer in a header value; empty when it is not a number */
    private static Optional<Integer> integer(String value) {
        try {
            return Optional.of(Integer.parseInt(value.trim()));
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    /** @return the integer at the path; empty when absent or not a number */
    private static Optional<Integer> count(@Nullable Object root, String key) {
        return Json.at(root, key).filter(Number.class::isInstance).map(Number.class::cast).map(Number::intValue);
    }
}
