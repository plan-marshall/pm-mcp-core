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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.provider.ci.Issue;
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
     * The changed paths of one pull request, with the page cap of the read.
     *
     * @param paths   the paths in Forgejo's order
     * @param pageCap whether the page cap cut the list, so it is not the whole list
     * @param total   the total count the forge reported for the list ({@code X-Total-Count}); {@code null} when it
     *                reports none, in which case the caller has no count of its own
     */
    public record FilesRead(List<String> paths, boolean pageCap, @Nullable Integer total) {

        /**
         * @param paths   the paths
         * @param pageCap whether the page cap cut the list
         * @param total   the total count the forge reported, or {@code null}
         */
        public FilesRead {
            paths = List.copyOf(paths);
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
    private final @Nullable String repository;

    /**
     * An identity-only client: it reads {@code GET /user} and addresses no repository. The operations that read a
     * repository refuse to run on it, because it has none.
     *
     * @param http the HTTP base on the {@code /api/v1/} endpoint, authenticated with the credential
     */
    public ForgejoClient(HttpClient http) {
        this.http = Objects.requireNonNull(http, "http");
        this.repository = null;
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
        Response response = http.get(repositoryOrFail() + "/issues/" + index);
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
        Response response = http.send("POST", repositoryOrFail() + "/issues/" + index + "/comments",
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
        Response response = http.get(repositoryOrFail() + "/pulls/" + index);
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
     * accumulated paths reach the {@code X-Total-Count} the forge reported. A full page at the page cap is
     * {@link FilesRead#pageCap()} {@code true}. The paths keep Forgejo's order; the {@code X-Total-Count} the read
     * reports is the count the adapter compares against (the pull request's {@code changed_files} when the answer
     * carries none).
     *
     * @param index the pull-request index
     * @return the paths, whether the page cap cut them and the total the forge reported; {@code FAILED} when a page is
     *         not a JSON array or an entry carries no file name
     */
    public Result<FilesRead> pullRequestFiles(int index) {
        var paths = new ArrayList<String>();
        Integer total = null;
        for (int page = 1; page <= MAX_PAGES; page++) {
            Result<FilesPage> read = filesPage(index, page);
            if (!read.isOk()) {
                return read.asFailure();
            }
            FilesPage filesPage = Objects.requireNonNull(read.value());
            paths.addAll(filesPage.paths());
            if (filesPage.total() != null) {
                total = filesPage.total();
            }
            if (endsRead(filesPage, total, paths.size())) {
                return Result.ok(new FilesRead(paths, false, total));
            }
        }
        return Result.ok(new FilesRead(paths, true, total));
    }

    /**
     * @param page      the page just read
     * @param total     the total the forge reported, or {@code null}
     * @param collected the paths collected so far
     * @return whether the read ends at this page: an empty page makes no progress, an explicit {@code X-HasMore: false}
     *         is the forge's end, and a page shorter than the limit ends the read only when no total names more
     */
    private static boolean endsRead(FilesPage page, @Nullable Integer total, int collected) {
        if (page.paths().isEmpty()) {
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
     * @param paths       the page's paths in the forge's order
     * @param total       the total the forge reported for the list; {@code null} when it reported none
     * @param endReported whether the answer carried an {@code X-HasMore} header
     * @param hasMore     whether another page follows: the header's value where it was reported, otherwise whether the
     *                    page was full (which is no end of the read on its own)
     */
    private record FilesPage(List<String> paths, @Nullable Integer total, boolean endReported, boolean hasMore) {

        /**
         * @param paths       the paths
         * @param total       the total, or {@code null}
         * @param endReported whether the answer carried an {@code X-HasMore} header
         * @param hasMore     whether another page follows
         */
        FilesPage {
            paths = List.copyOf(paths);
        }
    }

    /**
     * @param index the pull-request index
     * @param page  the page to read
     * @return the page; {@code FAILED} when the answer is not a JSON array or an entry carries no file name
     */
    private Result<FilesPage> filesPage(int index, int page) {
        ResponseWithHeaders answer = http.getWithHeaders(repositoryOrFail() + "/pulls/" + index + "/files?limit="
                + PAGE_SIZE + "&page=" + page);
        Response response = answer.response();
        if (!response.isOk()) {
            return Result.failed(response);
        }
        if (!(Json.parseOrNull(response.body()).orElse(null) instanceof List<?> entries)) {
            return Result.of(Result.Outcome.FAILED, "a changed-file page is not a JSON array");
        }
        var paths = new ArrayList<String>();
        for (Object entry : entries) {
            Optional<String> path = Json.string(entry, "filename").filter(value -> !value.isEmpty());
            if (path.isEmpty()) {
                return Result.of(Result.Outcome.FAILED, "a changed-file entry carries no file name");
            }
            paths.add(path.get());
        }
        Optional<Boolean> header = answer.header(HAS_MORE).map(Boolean::parseBoolean);
        boolean hasMore = header.orElse(entries.size() >= PAGE_SIZE);
        return Result.ok(new FilesPage(paths,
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
        if (repository == null) {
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

    /** @return the string at the path, numbers in their JSON form; empty when absent */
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
