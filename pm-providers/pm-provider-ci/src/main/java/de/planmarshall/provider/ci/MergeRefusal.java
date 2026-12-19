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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;

/**
 * The closed class of a provider's refusal of a merge or of an enqueue ({@code finalize.merge-refused}'s
 * {@code facts.reason}): {@code conflict}, {@code behind}, {@code queue_required}, {@code checks_pending},
 * {@code checks_failed}, {@code review_required}, {@code blocked}, {@code draft}, {@code method_not_allowed},
 * {@code closed}, {@code merged} and {@code unknown}.
 * <p>
 * A refusal is classified by a status-and-text table per forge plus one follow-up read on an ambiguous refusal: a
 * {@code 405} or {@code 422} body alone cannot tell {@code behind}, {@code queue_required}, {@code closed},
 * {@code merged}, {@code checks_pending} or {@code draft} apart, so the adapter re-reads the pull request once before
 * it classifies; a {@code 409} whose text no row classifies takes one follow-up head read on a forge whose {@code 409}
 * may name another cause (Forgejo's merge, GitLab's merge-train add), never {@code head_moved} by status alone. A
 * refusal neither the table nor the follow-up read recognises is {@link #UNKNOWN}.
 * <p>
 * The table is data ({@link #rows()}), so a test walks it row by row: a refusal status a provider can answer without a
 * row of its forge — other than a status the one follow-up read alone classifies (GitLab's {@code 422} and merge-train
 * {@code 409}) or the documented {@code 409} moved-head outcomes without a row (GitHub's REST merge and GitLab's merge)
 * — fails the walk, and a row no provider answers fails it too. A row's {@code status} is the HTTP status the refusal
 * carries; a refusal a forge answers without an HTTP status (GitHub's GraphQL enqueue error) carries no row and is
 * classified by the one follow-up read. The recorded rows are the contract's reading of each forge; where no recorded
 * response shows a body, the ADR of the closed class names the row an assumption.
 *
 * @since 0.1
 */
public enum MergeRefusal {

    /** The head conflicts with the base; the base changed a path the head changes. */
    CONFLICT("conflict"),
    /** The head lacks commits of the base and must be rebased before the merge. */
    BEHIND("behind"),
    /** The base branch requires the merge queue. */
    QUEUE_REQUIRED("queue_required"),
    /** A check of the head has not finished. */
    CHECKS_PENDING("checks_pending"),
    /** A required check of the head is red. */
    CHECKS_FAILED("checks_failed"),
    /** The base requires an approving review the head does not hold. */
    REVIEW_REQUIRED("review_required"),
    /** A protection rule of the base blocks the merge for another reason. */
    BLOCKED("blocked"),
    /** The pull request is a draft. */
    DRAFT("draft"),
    /** The forge does not allow the requested merge method. */
    METHOD_NOT_ALLOWED("method_not_allowed"),
    /** The pull request was closed since the barrier observed it. */
    CLOSED("closed"),
    /** The pull request was merged since the barrier observed it. */
    MERGED("merged"),
    /** No row of the forge's table and no follow-up read recognises the refusal. */
    UNKNOWN("unknown");

    /** The forge id of GitHub, the key of its rows. */
    public static final String GITHUB = "github";
    /** The forge id of GitLab, the key of its rows. */
    public static final String GITLAB = "gitlab";
    /** The forge id of Forgejo, the key of its rows. */
    public static final String FORGEJO = "forgejo";

    private static final String NOT_ALLOWED_FRAGMENT = "not allowed";
    private static final List<Row> ROWS = rowsOf();

    private final String wireName;

    MergeRefusal(String wireName) {
        this.wireName = wireName;
    }

    /**
     * @return the name of the member in {@code finalize.merge-refused}'s {@code facts.reason}
     */
    public String wireName() {
        return wireName;
    }

    /**
     * One row of a forge's status-and-text table.
     *
     * @param forge    the forge id ({@link #GITHUB} or {@link #GITLAB})
     * @param status   the HTTP status the refusal carries
     * @param fragment the part of the forge's refusal text the row matches, lower case
     * @param refusal  the member the refusal maps to
     */
    @Builder
    public record Row(String forge, int status, String fragment, MergeRefusal refusal) {
    }

    /**
     * @return every row of every forge's table, in a fixed order
     */
    public static List<Row> rows() {
        return ROWS;
    }

    /**
     * Classifies a refusal by its forge's table.
     *
     * @param forge  the forge id the adapter is bound to
     * @param status the HTTP status of the refusal
     * @param text   the refusal text the forge answered, empty when it gave none
     * @return the member of the first matching row; empty when no row matches
     */
    public static Optional<MergeRefusal> bySignature(String forge, int status, String text) {
        String lowered = text.toLowerCase(Locale.ROOT);
        return ROWS.stream()
                .filter(row -> row.forge().equals(forge))
                .filter(row -> row.status() == status)
                .filter(row -> lowered.contains(row.fragment()))
                .map(Row::refusal)
                .findFirst();
    }

    /**
     * @param forge the forge id
     * @return the statuses with a row of that forge's table
     */
    public static Set<Integer> statuses(String forge) {
        var statuses = new TreeSet<Integer>();
        ROWS.stream().filter(row -> row.forge().equals(forge)).map(Row::status).forEach(statuses::add);
        return Set.copyOf(statuses);
    }

    private static List<Row> rowsOf() {
        var rows = new ArrayList<Row>();
        // GitHub's REST merge refusal bodies. A GitHub GraphQL enqueue refusal carries no status and takes the
        // follow-up read; a body no row shows is an assumption of the ADR of the closed class. The failing check's
        // fragment carries the check name's closing quote, so a check *named* "is failing" cannot match this row.
        rows.add(new Row(GITHUB, 405, "\" is failing", CHECKS_FAILED));
        rows.add(new Row(GITHUB, 405, "required status check", CHECKS_PENDING));
        rows.add(new Row(GITHUB, 405, "is expected", CHECKS_PENDING));
        rows.add(new Row(GITHUB, 405, "review required", REVIEW_REQUIRED));
        rows.add(new Row(GITHUB, 405, "approving review", REVIEW_REQUIRED));
        rows.add(new Row(GITHUB, 405, DRAFT.wireName(), DRAFT));
        rows.add(new Row(GITHUB, 405, "merge queue", QUEUE_REQUIRED));
        rows.add(new Row(GITHUB, 405, NOT_ALLOWED_FRAGMENT, METHOD_NOT_ALLOWED));
        rows.add(new Row(GITHUB, 422, NOT_ALLOWED_FRAGMENT, METHOD_NOT_ALLOWED));
        // GitLab's REST merge and merge-train refusal bodies. The disabled merge train's 400 body is a recorded
        // response of GitLabClientTest; every other GitLab row is an assumption of the ADR of the closed class. A
        // GitLab 422 carries no row: the one follow-up read of the merge request's detailed merge status decides it.
        rows.add(new Row(GITLAB, 405, "merge trains are not enabled", QUEUE_REQUIRED));
        rows.add(new Row(GITLAB, 405, "not allowed to merge", BLOCKED));
        rows.add(new Row(GITLAB, 406, "cannot be merged", CONFLICT));
        rows.add(new Row(GITLAB, 406, CONFLICT.wireName(), CONFLICT));
        rows.add(new Row(GITLAB, 400, "merge trains are not enabled", QUEUE_REQUIRED));
        rows.add(new Row(GITLAB, 400, "not mergeable", BLOCKED));
        // Forgejo's merge refusals. No recorded response shows these texts; they are assumptions of the Forgejo
        // refusal ADR (provider-forgejo/003). An unmapped 409 takes the follow-up head read there; any other
        // unmapped text falls to UNKNOWN, never to a guessed class.
        rows.add(new Row(FORGEJO, 405, "\" is failing", CHECKS_FAILED));
        rows.add(new Row(FORGEJO, 405, "required status check", CHECKS_PENDING));
        rows.add(new Row(FORGEJO, 405, "is expected", CHECKS_PENDING));
        rows.add(new Row(FORGEJO, 405, "review required", REVIEW_REQUIRED));
        rows.add(new Row(FORGEJO, 405, "approving review", REVIEW_REQUIRED));
        rows.add(new Row(FORGEJO, 405, DRAFT.wireName(), DRAFT));
        rows.add(new Row(FORGEJO, 405, CONFLICT.wireName(), CONFLICT));
        rows.add(new Row(FORGEJO, 405, "behind", BEHIND));
        rows.add(new Row(FORGEJO, 405, NOT_ALLOWED_FRAGMENT, METHOD_NOT_ALLOWED));
        rows.add(new Row(FORGEJO, 405, "blocked", BLOCKED));
        rows.add(new Row(FORGEJO, 409, CONFLICT.wireName(), CONFLICT));
        rows.add(new Row(FORGEJO, 422, CONFLICT.wireName(), CONFLICT));
        rows.add(new Row(FORGEJO, 422, DRAFT.wireName(), DRAFT));
        rows.add(new Row(FORGEJO, 422, NOT_ALLOWED_FRAGMENT, METHOD_NOT_ALLOWED));
        return List.copyOf(rows);
    }
}
