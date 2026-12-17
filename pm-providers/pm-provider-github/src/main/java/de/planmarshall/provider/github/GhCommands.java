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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import de.planmarshall.provider.http.Json;
import org.jspecify.annotations.Nullable;

/**
 * The argument vectors of the {@code gh} CLI variant, composed server-side from a closed set of operations.
 * <p>
 * The vectors mirror {@code GlabCommands} for the operations both CLI variants share
 * (merge, enqueue, the review-thread read with its reply and resolve, the job log read, the token identity,
 * pull-request creation) and add the operations {@code GlabCommands} lacks (the pull-request view and list, the close
 * with its comment, the run cancel, the check read and the code-scanning reads of the {@code gh api} REST and GraphQL
 * endpoints). Every vector is a list of arguments, never a shell string. A repository, a number, a branch, an owner,
 * a commit, an identifier and a comment are validated before they are placed in the vector: no value may start with
 * {@code -} and be read as a flag, and a repository is exactly one {@code owner/name} pair. A body is never an
 * argument: it travels on standard input ({@code --body-file -} for {@code gh pr create}, {@code --input -} for the
 * GraphQL mutations).
 * <p>
 * The class runs nothing: the execution of a CLI job belongs to the assembly.
 *
 * @since 0.1
 */
public final class GhCommands {

    /** The repository shape: one owner and one name, each a plain path segment. */
    private static final Pattern REPOSITORY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,99}/[A-Za-z0-9][A-Za-z0-9._-]{0,99}");
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9][A-Za-z0-9.-]*(:\\d{1,5})?");
    private static final Pattern OWNER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,99}");
    private static final Pattern BRANCH = Pattern.compile("[A-Za-z0-9._/][A-Za-z0-9._/-]{0,254}");
    private static final Pattern SHA = Pattern.compile("[0-9a-fA-F]{7,64}");
    private static final Pattern THREAD_ID = Pattern.compile("[A-Za-z0-9_=-]{1,128}");
    private static final int MAX_TEXT_LENGTH = 4096;
    private static final String REPO_FLAG = "--repo";
    private static final String VIEW_FIELDS = "state,baseRefName,headRefName,headRefOid,mergeable,mergeStateStatus,"
            + "isInMergeQueue,mergeCommit,reviewDecision,statusCheckRollup,url";
    private static final String LIST_FIELDS = "number,state,url,headRepositoryOwner,headRefName";
    private static final String REVIEW_THREADS_QUERY = "query($owner:String!,$name:String!,$number:Int!){"
            + "repository(owner:$owner,name:$name){pullRequest(number:$number){reviewThreads(first:100){nodes{"
            + "id isResolved comments(first:100){nodes{author{login} body path line}}}}}}}}";
    private static final String REPLY_MUTATION = "mutation($threadId:ID!,$body:String!){"
            + "addPullRequestReviewThreadReply(input:{pullRequestReviewThreadId:$threadId,body:$body}){"
            + "comment{id body}}}";
    private static final String RESOLVE_MUTATION = "mutation($threadId:ID!){"
            + "resolveReviewThread(input:{threadId:$threadId}){thread{id isResolved}}}";

    private final String hostname;
    private final String repository;
    private final String repoSlug;

    /**
     * A {@code gh} invocation.
     *
     * @param argv  the argument vector, starting with {@code gh}
     * @param stdin the payload written to standard input; {@code null} when none
     */
    public record Invocation(List<String> argv, @Nullable String stdin) {

        /**
         * @param argv  the argument vector
         * @param stdin the standard input payload
         */
        public Invocation {
            argv = List.copyOf(argv);
        }
    }

    /**
     * @param hostname   the GitHub host ({@code github.com} or the GitHub Enterprise host)
     * @param repository the repository's {@code owner/name}
     * @throws IllegalArgumentException if the hostname is not a host name or the repository is not one
     *                                  {@code owner/name} pair
     */
    public GhCommands(String hostname, String repository) {
        this.hostname = requireMatch(HOST, hostname, "hostname");
        this.repository = requireMatch(REPOSITORY, repository, "repository");
        this.repoSlug = this.hostname + "/" + this.repository;
    }

    /**
     * @param number the pull-request number
     * @param sha    the expected head commit
     * @return the merge invocation, with the head bound by {@code --match-head-commit}
     */
    public Invocation merge(long number, String sha) {
        var argv = new ArrayList<>(List.of("gh", "pr", "merge", Long.toString(positive(number)),
                REPO_FLAG, repoSlug, "--match-head-commit", requireMatch(SHA, sha, "sha")));
        return new Invocation(argv, null);
    }

    /**
     * @param number the pull-request number
     * @param sha    the expected head commit
     * @return the merge-queue enqueue invocation, with auto-merge and the head bound by
     *         {@code --match-head-commit}
     */
    public Invocation enqueue(long number, String sha) {
        var argv = new ArrayList<>(List.of("gh", "pr", "merge", Long.toString(positive(number)),
                REPO_FLAG, repoSlug, "--auto", "--match-head-commit", requireMatch(SHA, sha, "sha")));
        return new Invocation(argv, null);
    }

    /**
     * @param number the pull-request number
     * @return the paginated review-thread read invocation over GraphQL
     */
    public Invocation reviewThreads(long number) {
        var argv = new ArrayList<>(graphqlBase());
        argv.addAll(List.of("-F", "owner=" + repositoryOwner(), "-F", "name=" + repositoryName(), "-F",
                "number=" + positive(number)));
        return new Invocation(argv, null);
    }

    /**
     * @param number   the pull-request number
     * @param threadId the review thread id
     * @param body     the reply, sent on standard input
     * @return the review-thread reply invocation
     */
    public Invocation reply(long number, String threadId, String body) {
        requireMatch(THREAD_ID, threadId, "threadId");
        Objects.requireNonNull(body, "body");
        positive(number);
        var variables = new LinkedHashMap<String, Object>();
        variables.put("threadId", threadId);
        variables.put("body", body);
        return graphqlMutation(REPLY_MUTATION, variables);
    }

    /**
     * @param number   the pull-request number
     * @param threadId the review thread id
     * @return the review-thread resolve invocation
     */
    public Invocation resolve(long number, String threadId) {
        requireMatch(THREAD_ID, threadId, "threadId");
        positive(number);
        var variables = new LinkedHashMap<String, Object>();
        variables.put("threadId", threadId);
        return graphqlMutation(RESOLVE_MUTATION, variables);
    }

    /**
     * @param jobId the job id
     * @return the job log read invocation
     */
    public Invocation jobTrace(long jobId) {
        return read(List.of("repos/" + repository + "/actions/jobs/" + positive(jobId) + "/logs"));
    }

    /**
     * @return the token identity invocation
     */
    public Invocation tokenIdentity() {
        return read(List.of("user"));
    }

    /**
     * @param sourceBranch the head branch
     * @param targetBranch the base branch
     * @param title        the title
     * @param body         the body, sent on standard input
     * @param draft        whether the pull request is a draft
     * @return the pull-request creation invocation
     */
    public Invocation createPullRequest(String sourceBranch, String targetBranch, String title, String body,
            boolean draft) {
        String source = requireMatch(BRANCH, sourceBranch, "sourceBranch");
        String target = requireMatch(BRANCH, targetBranch, "targetBranch");
        String checkedTitle = requireArgumentText(title, "title");
        Objects.requireNonNull(body, "body");
        var argv = new ArrayList<>(List.of("gh", "pr", "create", REPO_FLAG, repoSlug, "--head", source,
                "--base", target, "--title", checkedTitle, "--body-file", "-"));
        if (draft) {
            argv.add("--draft");
        }
        return new Invocation(argv, body);
    }

    /**
     * @param number the pull-request number
     * @return the pull-request view invocation with the observation fields
     */
    public Invocation prView(long number) {
        return new Invocation(List.of("gh", "pr", "view", Long.toString(positive(number)), REPO_FLAG, repoSlug,
                "--json", VIEW_FIELDS), null);
    }

    /**
     * @param headBranch the head branch
     * @param headOwner  the owner of the head repository, or {@code null} for the repository's own owner
     * @return the pull-request list invocation filtered by head branch
     */
    public Invocation prList(String headBranch, @Nullable String headOwner) {
        String branch = requireMatch(BRANCH, headBranch, "headBranch");
        String head = headOwner == null || headOwner.isBlank()
                ? branch
                : requireMatch(OWNER, headOwner, "headOwner") + ":" + branch;
        return new Invocation(List.of("gh", "pr", "list", REPO_FLAG, repoSlug, "--head", head, "--state", "all",
                "--json", LIST_FIELDS), null);
    }

    /**
     * @param number  the pull-request number
     * @param comment the close comment
     * @return the pull-request close invocation with {@code --comment}
     */
    public Invocation prClose(long number, String comment) {
        String checkedComment = requireArgumentText(comment, "comment");
        return new Invocation(List.of("gh", "pr", "close", Long.toString(positive(number)), REPO_FLAG, repoSlug,
                "--comment", checkedComment), null);
    }

    /**
     * @param runId the run id
     * @return the run cancel invocation
     */
    public Invocation runCancel(long runId) {
        return new Invocation(List.of("gh", "run", "cancel", Long.toString(positive(runId)), REPO_FLAG, repoSlug),
                null);
    }

    /**
     * @param commitSha the commit whose checks are read
     * @return the paginated check-runs read invocation
     */
    public Invocation checkRead(String commitSha) {
        String sha = requireMatch(SHA, commitSha, "commitSha");
        return read(List.of("repos/" + repository + "/commits/" + sha + "/check-runs?per_page=100", "--paginate"));
    }

    /**
     * @param ref the Git reference the alerts are read for
     * @return the open code-scanning alerts read invocation
     */
    public Invocation codeScanningAlerts(String ref) {
        String checkedRef = requireEncodedValue(ref, "ref");
        return read(List.of("repos/" + repository + "/code-scanning/alerts?state=open&ref=" + checkedRef,
                "--paginate"));
    }

    /**
     * @param alertNumber the alert number
     * @return the code-scanning alert instances read invocation
     */
    public Invocation codeScanningAlertInstances(long alertNumber) {
        return read(List.of("repos/" + repository + "/code-scanning/alerts/" + positive(alertNumber)
                + "/instances?per_page=100", "--paginate"));
    }

    /**
     * @param ref      the Git reference
     * @param toolName the code-scanning tool name
     * @return the code-scanning analyses read invocation
     */
    public Invocation codeScanningAnalyses(String ref, String toolName) {
        String checkedRef = requireEncodedValue(ref, "ref");
        String tool = requireArgumentText(toolName, "toolName");
        return read(List.of("repos/" + repository + "/code-scanning/analyses?ref=" + checkedRef
                + "&tool_name=" + URLEncoder.encode(tool, StandardCharsets.UTF_8), "--paginate"));
    }

    private List<String> graphqlBase() {
        return new ArrayList<>(List.of("gh", "api", "graphql", "--paginate", "-f", "query=" + REVIEW_THREADS_QUERY));
    }

    private Invocation graphqlMutation(String query, Map<String, Object> variables) {
        var argv = new ArrayList<>(List.of("gh", "api", "graphql", "--method", "POST", "--input", "-"));
        var payload = new LinkedHashMap<String, Object>();
        payload.put("query", query);
        payload.put("variables", variables);
        return new Invocation(argv, Json.write(payload));
    }

    private Invocation read(List<String> arguments) {
        var argv = base();
        argv.addAll(arguments);
        return new Invocation(argv, null);
    }

    private List<String> base() {
        return new ArrayList<>(List.of("gh", "api", "--hostname", hostname));
    }

    private String repositoryOwner() {
        return repository.substring(0, repository.indexOf('/'));
    }

    private String repositoryName() {
        return repository.substring(repository.indexOf('/') + 1);
    }

    private static long positive(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException("id must be positive: " + id);
        }
        return id;
    }

    private static String requireArgumentText(@Nullable String value, String name) {
        if (value == null || value.isBlank() || value.length() > MAX_TEXT_LENGTH || value.startsWith("-")) {
            throw new IllegalArgumentException("invalid " + name);
        }
        return value;
    }

    private static String requireEncodedValue(@Nullable String value, String name) {
        String checked = requireArgumentText(value, name);
        return URLEncoder.encode(checked, StandardCharsets.UTF_8);
    }

    private static String requireMatch(Pattern pattern, @Nullable String value, String name) {
        if (value == null || !pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid " + name);
        }
        return value;
    }
}
