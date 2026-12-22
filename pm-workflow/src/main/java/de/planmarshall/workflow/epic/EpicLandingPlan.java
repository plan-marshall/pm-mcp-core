/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.EpicLandingPort.Dispatch;
import de.planmarshall.core.spi.EpicLandingPort.DispatchRequest;
import de.planmarshall.core.spi.EpicLandingPort.LandingAttempt;
import de.planmarshall.core.spi.EpicLandingPort.OpenPullRequest;
import de.planmarshall.workflow.plan.PlanFacts;

/**
 * The composition of one epic landing (Model Work § Epic Landing): one landing covers every pending
 * ledger change whatever epic made it, never a per-epic pull request; a repeated landing reuses the open pull request
 * of the epic branch and opens no duplicate; the title and the body are composed from the {@link EpicLandingSnapshot},
 * never from plan artifacts; the gate is the required CI checks only (no plan pre-merge barrier and no review bot);
 * the landing follows the project's landing in force ({@code landing.pull-request} and {@code landing.files} compose
 * one pull request, {@code landing.main} composes a push of the branch's commits onto the base branch with no pull
 * request and no merge dispatch, its base-branch completion observation owed to the assembly and never read from the
 * push command's exit code); and the dispatch to {@code ci.merge} or {@code ci.enqueue} bound to the snapshot's head is
 * called through {@link EpicLandingPort}, never copied here.
 * <p>
 * A snapshot with a path that is not a ledger path is refused naming the path ({@link Refused#NOT_A_LEDGER_PATH}); an
 * empty snapshot has nothing to land ({@link NothingToLand}).
 *
 * @since 0.1
 */
@UtilityClass
public class EpicLandingPlan {

    /** The fixed branch of the shared epic worktree and of its landing pull request. */
    public static final String EPIC_BRANCH = "pm-mcp/epics";

    /** The project's landing variant that opens one pull request. */
    public static final String LANDING_PULL_REQUEST = "landing.pull-request";

    /** The project's landing variant that pushes the branch onto the base branch with no pull request. */
    public static final String LANDING_MAIN = "landing.main";

    /** The project's landing variant under which a ledger is still landed as one pull request. */
    public static final String LANDING_FILES = "landing.files";

    private static final String TITLE_PREFIX = "chore(epic): land epic ledger";

    /**
     * The inputs of one landing composition.
     *
     * @param snapshot          the snapshot of the epic branch against the default branch
     * @param landingVariant    the project's landing in force
     * @param requiredChecks    the required CI checks, the whole gate of the landing
     * @param mergeQueueRequired whether the pull request observation requires the merge queue
     * @param archiving         whether the epic archives, so the archived ledger root is a ledger path too
     * @param lastAttempt       what the last landing attempt recorded, or {@code null} when none is known
     */
    @Builder
    public record Request(EpicLandingSnapshot snapshot, String landingVariant, Set<String> requiredChecks,
    boolean mergeQueueRequired, boolean archiving, @Nullable LandingAttempt lastAttempt) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Request {
            Objects.requireNonNull(snapshot, "snapshot");
            Objects.requireNonNull(landingVariant, "landingVariant");
            requiredChecks = Set.copyOf(Objects.requireNonNull(requiredChecks, "requiredChecks"));
        }
    }

    /**
     * What one landing composition answers.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits NothingToLand, Refused, Composed {
    }

    /** The snapshot is empty: there is nothing to land. */
    public record NothingToLand() implements Outcome {
    }

    /**
     * The landing is refused.
     *
     * @param reason the refusal code, {@link #NOT_A_LEDGER_PATH} or {@link #UNKNOWN_LANDING_VARIANT}
     * @param path   the offending path or variant, or {@code null}
     * @since 0.1
     */
    public record Refused(String reason, @Nullable String path) implements Outcome {

        /** A changed path is not a ledger path ({@code LedgerPaths}). */
        public static final String NOT_A_LEDGER_PATH = "not_a_ledger_path";

        /** The project's landing variant is not one of the three closed variants. */
        public static final String UNKNOWN_LANDING_VARIANT = "unknown_landing_variant";

        /** The head's last landing attempt failed and is not retried: the same head lands nothing. */
        public static final String FAILED_HEAD = "failed_head";

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Which landing the composition selects.
     *
     * @since 0.1
     */
    public enum Mode {
        /** One pull request from the epic branch. */
        PULL_REQUEST,
        /** A push of the branch's commits onto the base branch. */
        MAIN_PUSH
    }

    /**
     * The composed landing: one pull request (new or reused) or one base-branch push.
     *
     * @param mode                whether the landing opens or reuses one pull request, or pushes onto the base branch
     * @param title               the pull request title composed from the snapshot
     * @param body                the pull request body composed from the snapshot
     * @param head                the epic branch head
     * @param baseBranch          the base branch
     * @param baseCommit          the base commit the observation was taken at
     * @param commits             the branch commits the landing covers
     * @param epicsTouched        the epics the ledger changes touch
     * @param queueRowsChanged    the queue rows changed
     * @param landingsAdded       the landings added
     * @param inboxRecordsAdded   the inbox records added
     * @param requiredChecks      the required CI checks, the whole gate of the landing
     * @param reusedPullRequest   the open pull request the landing reuses, or {@code null} when it opens one
     * @param dispatch            the merge dispatch called through the port, or {@code null} for a base-branch push
     * @since 0.1
     */
    @Builder
    public record Composed(Mode mode, String title, String body, String head, String baseBranch, String baseCommit,
    List<String> commits, List<String> epicsTouched, List<String> queueRowsChanged, List<String> landingsAdded,
    List<String> inboxRecordsAdded, Set<String> requiredChecks, @Nullable OpenPullRequest reusedPullRequest,
    @Nullable Dispatch dispatch) implements Outcome {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Composed {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(baseBranch, "baseBranch");
            Objects.requireNonNull(baseCommit, "baseCommit");
            commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
            epicsTouched = List.copyOf(Objects.requireNonNull(epicsTouched, "epicsTouched"));
            queueRowsChanged = List.copyOf(Objects.requireNonNull(queueRowsChanged, "queueRowsChanged"));
            landingsAdded = List.copyOf(Objects.requireNonNull(landingsAdded, "landingsAdded"));
            inboxRecordsAdded = List.copyOf(Objects.requireNonNull(inboxRecordsAdded, "inboxRecordsAdded"));
            requiredChecks = Set.copyOf(Objects.requireNonNull(requiredChecks, "requiredChecks"));
        }

        /** @return whether the landing reuses the open pull request instead of opening a duplicate */
        public boolean reusesOpenPullRequest() {
            return reusedPullRequest != null;
        }
    }

    /**
     * Composes one epic landing from the snapshot and the project's landing in force.
     *
     * @param request the composition inputs
     * @param port    the landing observation and dispatch port
     * @return the refusal, the nothing-to-land answer or the composed landing
     */
    public static Outcome compose(Request request, EpicLandingPort port) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(port, "port");
        var snapshot = request.snapshot();
        var stray = snapshot.strayPaths(request.archiving());
        if (!stray.isEmpty()) {
            return new Refused(Refused.NOT_A_LEDGER_PATH, stray.getFirst());
        }
        if (snapshot.isEmpty()) {
            return new NothingToLand();
        }
        var variant = request.landingVariant();
        var mainPush = LANDING_MAIN.equals(variant);
        if (!PlanFacts.Axis.LANDING.variants().contains(variant)) {
            return new Refused(Refused.UNKNOWN_LANDING_VARIANT, variant);
        }
        var lastAttempt = request.lastAttempt();
        if (lastAttempt != null && lastAttempt.failed() && lastAttempt.head().equals(snapshot.head())) {
            return new Refused(Refused.FAILED_HEAD, snapshot.head());
        }
        var epics = List.copyOf(snapshot.changedPathsByEpic().keySet());
        var title = title(epics);
        var body = body(snapshot);
        if (mainPush) {
            return new Composed(Mode.MAIN_PUSH, title, body, snapshot.head(), snapshot.baseBranch(),
                    snapshot.baseCommit(), snapshot.commits(), epics, snapshot.queueRowsChanged(),
                    snapshot.landingsAdded(), snapshot.inboxRecordsAdded(), request.requiredChecks(), null, null);
        }
        var open = port.openPullRequest(EPIC_BRANCH).orElse(null);
        var dispatch = port.dispatch(new DispatchRequest(snapshot.head(), snapshot.baseBranch(),
                request.mergeQueueRequired()));
        return new Composed(Mode.PULL_REQUEST, title, body, snapshot.head(), snapshot.baseBranch(),
                snapshot.baseCommit(), snapshot.commits(), epics, snapshot.queueRowsChanged(),
                snapshot.landingsAdded(), snapshot.inboxRecordsAdded(), request.requiredChecks(), open, dispatch);
    }

    private static String title(List<String> epics) {
        return epics.isEmpty() ? TITLE_PREFIX : TITLE_PREFIX + " (" + String.join(", ", epics) + ")";
    }

    private static String body(EpicLandingSnapshot snapshot) {
        var body = new StringBuilder();
        section(body, "Epics touched", snapshot.changedPathsByEpic().keySet());
        section(body, "Changed paths", snapshot.changedPaths());
        section(body, "Queue rows changed", snapshot.queueRowsChanged());
        section(body, "Landings added", snapshot.landingsAdded());
        section(body, "Inbox records added", snapshot.inboxRecordsAdded());
        return body.toString();
    }

    private static void section(StringBuilder body, String heading, Iterable<String> items) {
        body.append("## ").append(heading).append("\n\n");
        var listed = new TreeSet<String>();
        var order = new ArrayList<String>();
        for (var item : items) {
            if (listed.add(item)) {
                order.add(item);
            }
        }
        if (order.isEmpty()) {
            body.append("- none\n");
        } else {
            for (var item : order) {
                body.append("- ").append(item).append('\n');
            }
        }
        body.append('\n');
    }
}
