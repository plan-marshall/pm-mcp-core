/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.http.Result;

/**
 * A CI provider of one forge, implemented by that forge's adapter and registered under its {@link #id()} in the
 * {@link CiProviders} registry.
 * <p>
 * Every operation returns the closed {@link Result} of the shared HTTP base. A refusal of the operation itself is
 * {@link Result.Outcome#REJECTED} with the provider's reason, kept apart from {@link Result.Outcome#AUTH_FAILED} and
 * {@link Result.Outcome#PERMISSION_DENIED} (a credential refusal), {@link Result.Outcome#NOT_FOUND},
 * {@link Result.Outcome#RATE_LIMITED} with its reset instant where the provider names one that can be read ({@code resetAt} is
 * absent otherwise, also for an instant in a form the client does not read), and {@link Result.Outcome#FAILED} (no usable answer).
 * A provider is bound to one origin and one credential; an issue, a pull request, or a repository named to
 * {@code whoami}, that is on another origin (or of another forge) is refused as {@link Result.Outcome#REJECTED} before
 * anything is sent.
 * <p>
 * The operations are:
 * <ul>
 * <li>{@code ci.whoami} ({@link #whoami(RepositoryRef)}): the identity of the credential;</li>
 * <li>{@code ci.issue-view} ({@link #issueView(IssueRef)}): one issue; it keeps its guard that a number naming a pull
 * request is not read as an issue, and {@link #prView(PullRequestRef)} is the read for a pull request;</li>
 * <li>{@code ci.issue-comment} ({@link #issueComment(IssueRef, String)}): one comment on an issue;</li>
 * <li>{@code ci.pr-view} ({@link #prView(PullRequestRef)}): one pull request (a merge request on GitLab);</li>
 * <li>{@code ci.pr-observe} ({@link #prObserve(PullRequestRef)}): the re-observing read of one pull request;</li>
 * <li>{@code ci.merge} ({@link #merge(PullRequestRef, String, MergeMethod)}): the merge of one pull request, bound to
 * the expected head;</li>
 * <li>{@code ci.enqueue} ({@link #enqueue(PullRequestRef, String)}): adding one pull request to the base branch's merge
 * queue, bound to the expected head, counted only from the membership read;</li>
 * <li>{@code ci.queue-membership} ({@link #queueMembership(PullRequestRef)}): whether one pull request is in the base
 * branch's queue now;</li>
 * <li>{@code ci.checks} ({@link #checks(RepositoryRef, String)}): the checks of one commit, with the completeness of the
 * read, which an incomplete read never reports as green;</li>
 * <li>{@code ci.pr-create} ({@link #createPullRequest(PullRequestCreation)} and
 * {@link #editPullRequestBody(PullRequestRef, String)}): creating a pull request and re-rendering the body of a recorded
 * one;</li>
 * <li>{@code ci.pr-find} ({@link #findPullRequests(RepositoryRef, String, String)}): the pull requests of one head
 * branch, in every state;</li>
 * <li>{@code ci.pr-close} ({@link #closePullRequest(PullRequestRef, String)}): closing one pull request with a comment
 * that names the reason, never merging it;</li>
 * <li>{@code ci.cancel-run} ({@link #cancelRun(RepositoryRef, String)}): cancelling the unfinished runs of one head
 * commit;</li>
 * <li>{@code ci.org-repos} ({@link #orgRepos(GrantedTarget)}): the repositories of an organisation (GitHub) or group
 * (GitLab), with the completeness of the read;</li>
 * <li>{@code ci.code-search} ({@link #codeSearch(GrantedTarget, String)}): a code search restricted to an organisation
 * or group, with the completeness of the read;</li>
 * <li>{@code ci.repo-file} ({@link #repoFile(GrantedTarget, String, String)}): one file of a repository at a named ref,
 * with its object identity and the completeness of the read;</li>
 * <li>{@code ci.labels} ({@link #labels(GrantedTarget)}): the label list of one repository, with the completeness of
 * the read.</li>
 * </ul>
 *
 * A provider that cannot perform an operation of the list answers the closed {@link UnsupportedOperation unsupported}
 * value, never a silent default.
 * <p>
 * The four granted reads address a {@link GrantedTarget}: the organisation, group or repository an operator's grant
 * names. The provider takes the checked target as given and never reads a grant itself; it refuses a repository of
 * another origin, and a target that is not the operation's kind, before anything is sent. Each of the four answers the
 * {@link CheckRuns.Completeness completeness of the read}, so a list the page bound, the provider's cap or the
 * credential's visibility shortened is never presented as the whole population (the module ADR
 * {@code provider-ci/023}). Whenever a read's value carries its own completeness (whether
 * {@link CheckRuns.Completeness} or a {@code complete()} flag), {@link Result#complete()} mirrors that completeness.
 *
 * The closed list of the operations, with the owner of every name the specification names and this contract does not
 * carry yet, is the table of the module's developer guide ({@code provider-ci.adoc} § The Closed List of the CI
 * Operations). An operation is added to this interface only as a row of that list.
 *
 * @since 0.1
 */
public interface CiProvider {

    /**
     * @return the provider id, matching the provider id pattern; it equals the value of the derived fact
     *         {@code ci_provider} and the credential key ({@code github}, {@code gitlab} or {@code forgejo})
     */
    String id();

    /**
     * The operation {@code ci.whoami}: the identity of the credential.
     *
     * @param repository the repository whose permissions the identity reports; {@code null} when no repository is
     *                   named, in which case the permissions are empty
     * @return the identity; no value for a credential or transport outcome, and {@code REJECTED} when the repository
     *         names another origin or another forge
     */
    Result<Identity> whoami(@Nullable RepositoryRef repository);

    /**
     * The operation {@code ci.issue-view}: one issue by its reference.
     * <p>
     * A consumer obtains the {@link IssueRef} from {@link ForgeUrl#issue()}, which is present exactly for an issue URL.
     *
     * @param issue the issue
     * @return the issue; GitHub answers {@code REJECTED} "is a pull request" when the number names a pull request,
     *         and GitLab answers {@code NOT_FOUND} when no issue exists, including when a merge request has that
     *         number; {@code REJECTED} when the issue is on another origin
     */
    Result<Issue> issueView(IssueRef issue);

    /**
     * The operation {@code ci.issue-comment}: one comment on an issue.
     * <p>
     * GitHub reads the issue with the credential that authors the comment and answers {@code REJECTED} "is a pull
     * request" without posting when its number names a pull request; a failed read is its outcome, never a post.
     * GitLab posts to {@code issues/{iid}/notes}, which addresses an issue by GitLab's own numbering: a merge-request
     * iid is also the iid of some issue there, so the adapter posts and the reference type is the protection (module
     * ADR 010).
     *
     * @param issue the issue
     * @param body  the comment body
     * @return the posted comment; {@code REJECTED} when the issue is on another origin, when the body is blank, or on
     *         GitHub when the number names a pull request
     */
    Result<IssueComment> issueComment(IssueRef issue, String body);

    /**
     * The operation {@code ci.pr-view}: one pull request (a merge request on GitLab) by its reference.
     * <p>
     * A pull request that is not open is a value, not a refusal: a closed or merged pull request is
     * {@link Result.Outcome#OK} with its {@link PullRequest#state() state}. A changed-path list the forge cut short is
     * reported by the {@link PullRequest#pathCompleteness() completeness value}, never presented as the whole list.
     * A consumer obtains the {@link PullRequestRef} from {@link ForgeUrl#pullRequest()}, which is present exactly for a
     * pull-request URL.
     *
     * @param pullRequest the pull request
     * @return the pull request; {@code NOT_FOUND} when no pull request has the number; on GitHub that includes a
     *         number that names an issue, and on GitLab a number that names an issue and no merge request, because
     *         GitLab numbers the two apart and an issue iid equal to a merge-request iid reads that merge request;
     *         {@code FAILED} when a read that follows the pull-request read (the changed files, the diffs or the
     *         target project) answers {@code 404}, never {@code NOT_FOUND}, which says that the pull request does
     *         not exist; two {@code 404} answers of a later read are no failure and read as an {@code OK} value: the
     *         push-fact read of GitHub (the credential cannot see the repository, so the head is not writable) and
     *         the source-project read of a GitLab fork (a deleted or hidden fork, so the head repository is absent
     *         and the head is not writable); every other non-{@code OK} outcome of a later read is propagated;
     *         {@code REJECTED} when the pull request is on another origin or of another forge, before anything is
     *         sent
     */
    Result<PullRequest> prView(PullRequestRef pullRequest);

    /**
     * The operation {@code ci.pr-observe}: the re-observing read of one pull request (a merge request on GitLab).
     * <p>
     * The observation re-reads the forge on every call: no cache, no memo, so two calls are two reads. It returns the
     * state of the pull request, its base branch, its queue state, whether the head branch lacks commits of the base
     * ({@code null} where the forge reports none), whether the base requires the merge queue ({@code null} where the
     * forge states none or the credential may not read it), the merge commit when it is merged, and the head commit.
     * <p>
     * A response that lacks a member the observation requires is {@link Result.Outcome#FAILED}, never a defaulted
     * value. A pull request the forge does not know is {@link Result.Outcome#NOT_FOUND}; a reference on another origin
     * or of another forge is {@link Result.Outcome#REJECTED} before anything is sent.
     *
     * @param pullRequest the pull request
     * @return the observation
     */
    Result<PullRequestObservation> prObserve(PullRequestRef pullRequest);

    /**
     * The operation {@code ci.merge}: the merge of one pull request (a merge request on GitLab) with the expected merge
     * method, bound to the head the barrier evaluated.
     * <p>
     * The expected head travels to the forge in the merge request itself where the forge accepts it, so the bind is the
     * forge's and not a check followed by a call. The merge counts as merged only from {@link #prObserve(PullRequestRef)},
     * so this operation answers {@link MergeOutcome.Kind#ACCEPTED} and never {@code merged}; the merge commit is
     * optional, because a fast-forward or auto-merge GitLab project returns none.
     * <p>
     * A head the forge reports as moved is {@link MergeOutcome.Kind#HEAD_MOVED}; a refused merge is
     * {@link MergeOutcome.Kind#NOT_MERGEABLE} with its {@link MergeRefusal closed class}, classified by the forge's
     * status-and-text table plus one follow-up read on an ambiguous refusal. A method the forge's derived fact
     * {@code merge_methods_allowed} does not allow is {@link MergeRefusal#METHOD_NOT_ALLOWED} before anything is sent.
     * <p>
     * No operation merges on a branch name alone and none merges through an administrator override.
     *
     * @param pullRequest     the pull request
     * @param expectedHeadSha the head commit the barrier evaluated; never blank
     * @param method          the merge method
     * @return the outcome; {@code REJECTED} when the pull request is on another origin or the expected head is blank,
     *         before anything is sent; {@code NOT_FOUND} when the forge does not know the pull request
     */
    Result<MergeOutcome> merge(PullRequestRef pullRequest, String expectedHeadSha, MergeMethod method);

    /**
     * The operation {@code ci.enqueue}: adding one pull request (a merge request on GitLab) to the base branch's merge
     * queue, bound to the head the barrier evaluated.
     * <p>
     * The forge's accepted call is never the answer on its own: the operation reads the queue membership itself after
     * an accepted call (the same read as {@link #queueMembership(PullRequestRef)}) and answers
     * {@link MergeOutcome.Kind#ENQUEUED} only when that read finds the pull request.
     * {@link MergeOutcome.Kind#ENQUEUED_INDETERMINATE} is the answer when the membership read is empty or fails, and is
     * never counted as enqueued. A moved head is {@link MergeOutcome.Kind#HEAD_MOVED} and reads no membership; a
     * refused enqueue is {@link MergeOutcome.Kind#NOT_MERGEABLE} with its closed class.
     *
     * @param pullRequest     the pull request
     * @param expectedHeadSha the head commit the barrier evaluated; never blank
     * @return the outcome; {@code REJECTED} when the pull request is on another origin or the expected head is blank,
     *         before anything is sent; {@code NOT_FOUND} when the forge does not know the pull request
     */
    Result<MergeOutcome> enqueue(PullRequestRef pullRequest, String expectedHeadSha);

    /**
     * The operation {@code ci.queue-membership}: whether one pull request (a merge request on GitLab) is in the base
     * branch's queue now.
     * <p>
     * The read is its own operation and returns the membership with its completeness: a read the page cap cut is
     * {@code complete} {@code false}, never presented as "not queued".
     *
     * @param pullRequest the pull request
     * @return the membership; {@code REJECTED} when the pull request is on another origin, before anything is sent;
     *         {@code NOT_FOUND} when the forge does not know the pull request
     */
    Result<QueueMembership> queueMembership(PullRequestRef pullRequest);

    /**
     * The operation {@code ci.checks}: the checks of one commit of a repository, each with its name, its state and its
     * conclusion.
     * <p>
     * GitHub always attempts the check-run read first. A credential the forge refuses for the Checks API (a
     * fine-grained personal access token cannot call it) gets what the credential can see - the commit statuses and the
     * check suites - and the answer is {@link CheckRuns.Completeness#INCOMPLETE} with its cause. An incomplete read is
     * never green, however green the checks it did see: {@link CheckRuns#green()} answers {@code false} for it, and
     * answers {@code false} for an empty complete list too while {@link CheckRuns#hasChecks()} tells whether any check
     * was seen. A page cap is incomplete too, never complete.
     * <p>
     * A response that lacks a required member is {@link Result.Outcome#FAILED}, never a defaulted value. A reference on
     * another origin or of another forge, and a blank commit, are {@link Result.Outcome#REJECTED} before anything is
     * sent.
     *
     * @param repository the repository whose commit is read
     * @param commitSha  the commit whose checks are read; never blank
     * @return the checks with the completeness of the read
     */
    Result<CheckRuns> checks(RepositoryRef repository, String commitSha);

    /**
     * The operation {@code ci.pr-create}: opening one pull request (a merge request on GitLab), written with the
     * credential the specification names for writes.
     * <p>
     * A branch that already has an open pull request is the forge's refusal, mapped to {@link Result.Outcome#REJECTED}
     * with its detail, never to a second pull request. A creation on another origin or of another forge is
     * {@link Result.Outcome#REJECTED} before anything is sent.
     *
     * @param creation the pull request to open
     * @return the new pull request's reference and URL
     */
    Result<PullRequestCreation.Created> createPullRequest(PullRequestCreation creation);

    /**
     * The operation {@code ci.pr-create}, the edit act: re-rendering the body of a recorded pull request, the write
     * {@code finalize.open-pr} performs on a re-fire.
     *
     * @param pullRequest the recorded pull request
     * @param body        the body to write, empty to clear it
     * @return the edited pull request's reference and URL
     */
    Result<PullRequestCreation.Created> editPullRequestBody(PullRequestRef pullRequest, String body);

    /**
     * The operation {@code ci.pr-find}: the pull requests of one head branch of one repository, in every state.
     * <p>
     * None found is an empty list, never {@link Result.Outcome#NOT_FOUND}. A list the forge cut at its page cap is
     * {@link PullRequestLookup#complete()} {@code false}. A fork's head is addressed by its owner: the head owner is
     * the owner of the branch's repository.
     *
     * @param repository the repository the branch belongs to
     * @param headBranch the head branch, never blank
     * @param headOwner  the owner of the head repository, or {@code null} for the repository's own owner
     * @return the pull requests of the branch and whether the list is complete
     */
    Result<PullRequestLookup> findPullRequests(RepositoryRef repository, String headBranch,
            @Nullable String headOwner);

    /**
     * The operation {@code ci.pr-close}: closing one pull request (a merge request on GitLab) with a comment that names
     * the reason, never merging it and leaving its head branch alone.
     * <p>
     * The comment carries the {@link PullRequestClosure#CLOSE_MARKER} marker and is posted first, with the pull request
     * closed afterwards. An already-closed pull request is {@link PullRequestClosure.Outcome#ALREADY_CLOSED}, and a
     * retry reads the state first and checks the bounded newest-first existing comments before posting when still
     * open so it normally posts no second reason comment; a cut newest-first comment read that shows no marker posts
     * the marked comment once and closes, reusing the comment id when a marker was already found. The
     * no-second-comment guarantee is bounded to the comment window the read covers (newest 100 on GitHub, the page
     * bound on GitLab): a marker outside that window is missed and the retry posts the comment again. A merged pull request is
     * {@link Result.Outcome#REJECTED} and is not touched. A posted comment whose close failed is
     * {@link PullRequestClosure.Outcome#COMMENT_POSTED_CLOSE_FAILED} carrying the posted comment's id. A pull request on
     * another origin is {@link Result.Outcome#REJECTED} before anything is sent, and a blank reason is
     * {@link Result.Outcome#REJECTED} too.
     *
     * @param pullRequest the pull request to close
     * @param reason      the comment that names the reason; never blank
     * @return the closed outcome with the posted comment's id
     */
    Result<PullRequestClosure> closePullRequest(PullRequestRef pullRequest, String reason);

    /**
     * The operation {@code ci.cancel-run}: cancelling the runs of one head commit that are still in progress or
     * queued.
     * <p>
     * Only the runs of the named head are considered: a run of another head is not listed at all, and a finished run is
     * reported as finished and never touched. A run the forge refuses to cancel is reported with its cause.
     *
     * @param repository the repository whose head is read
     * @param commitSha  the head commit whose runs are cancelled; never blank
     * @return the cancelled, finished and uncancelled runs
     */
    Result<RunCancellation> cancelRun(RepositoryRef repository, String commitSha);

    /**
     * The operation {@code ci.org-repos}: the repositories of an organisation (GitHub) or group (GitLab), with the
     * completeness of the read.
     * <p>
     * The read addresses an {@link GrantedTarget.Organisation organisation} and only that one: a
     * {@link GrantedTarget.Repository repository} target is {@link Result.Outcome#REJECTED} before anything is sent,
     * because a repository list is no repository read. A list the page bound stopped is
     * {@link CheckRuns.Completeness#PAGE_CAP}; an organisation whose installation is missing, or a group the credential
     * cannot see, is {@link CheckRuns.Completeness#NOT_VISIBLE} and never an error, because the forge reports the
     * absence as a visibility answer.
     *
     * @param target the organisation or group the grant names
     * @return the repositories with the completeness of the read
     */
    Result<OrganisationRepositories> orgRepos(GrantedTarget target);

    /**
     * The operation {@code ci.code-search}: a code search restricted to an organisation (GitHub) or group (GitLab).
     * <p>
     * The read addresses an {@link GrantedTarget.Organisation organisation} and only that one; the provider adds the
     * organisation's qualifier to the query, so the search cannot leave the granted target, and a query that carries
     * its own organisation, repository or user qualifier is {@link Result.Outcome#REJECTED} before anything is sent,
     * as is a {@link GrantedTarget.Repository repository} target. The provider's incomplete-results flag and its cap on
     * search results are
     * {@link CheckRuns.Completeness#PROVIDER_RESULT_CAP}, a read the page bound cut is
     * {@link CheckRuns.Completeness#PAGE_CAP}. A forge whose group search is unavailable answers
     * {@link Result.Outcome#REJECTED} with the provider's reason, never an empty result.
     *
     * @param target the organisation or group the grant names
     * @param query  the search text; never blank
     * @return the matches with the completeness of the read
     */
    Result<CodeSearch> codeSearch(GrantedTarget target, String query);

    /**
     * The operation {@code ci.repo-file}: one file of a repository at a named ref.
     * <p>
     * The read addresses a {@link GrantedTarget.Repository repository}; an {@link GrantedTarget.Organisation
     * organisation} target is {@link Result.Outcome#REJECTED} before anything is sent. A directory, a symbolic link and
     * a submodule are {@link Result.Outcome#REJECTED} with the {@link RepositoryFile.Refusal closed refusal}, and none
     * of them is followed; a path the forge cannot resolve at the ref is {@link Result.Outcome#NOT_FOUND}; a path with
     * a segment outside the repository is {@link Result.Outcome#REJECTED} before anything is sent; a file the forge
     * returns no content for is {@link CheckRuns.Completeness#PROVIDER_RESULT_CAP}, never a cut file.
     *
     * @param target the repository the grant names
     * @param path   the path of the file in the repository; never blank
     * @param ref    the ref (branch, tag or commit) the file is read at; never blank
     * @return the file with its object identity and the completeness of the read
     */
    Result<RepositoryFile> repoFile(GrantedTarget target, String path, String ref);

    /**
     * The operation {@code ci.labels}: the label list of one repository.
     * <p>
     * The read addresses a {@link GrantedTarget.Repository repository}; the label list of the project's own repository
     * needs no grant, but the target shape is the same one, and an {@link GrantedTarget.Organisation organisation}
     * target is {@link Result.Outcome#REJECTED} before anything is sent. A list the page bound cut is
     * {@link CheckRuns.Completeness#PAGE_CAP}, never a repository without labels.
     *
     * @param target the repository the grant names, or the project's own repository
     * @return the label names with the completeness of the read
     */
    Result<RepositoryLabels> labels(GrantedTarget target);
}
