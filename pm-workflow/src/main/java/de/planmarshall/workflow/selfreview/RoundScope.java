/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.findings.FixDiffReader;
import de.planmarshall.core.findings.FixDiffReader.Answer;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Failed;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.FixDiffReader.Unresolved;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.SelfReviewRoundLog;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;

/**
 * What the next round of the self-review covers (PM-WF-28): the whole change, what changed since the last reviewed
 * round, or nothing, because a commit the round needs cannot be read.
 *
 * @since 0.1
 */
public sealed interface RoundScope {

    /** A scope a round can be opened over. */
    sealed interface Reviewable extends RoundScope permits Full, Delta {
    }

    /**
     * The round covers the whole change.
     *
     * @param reason why it is not a delta round
     * @since 0.1
     */
    record Full(Reason reason) implements Reviewable {

        /** @throws NullPointerException if the reason is {@code null} */
        public Full {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * The round covers what changed since the last reviewed round.
     *
     * @param anchor  the reviewed head of that round
     * @param changed the files that changed since, with their hunks
     * @since 0.1
     */
    record Delta(String anchor, List<ChangedFile> changed) implements Reviewable {

        /** @throws NullPointerException if a component is {@code null} */
        public Delta {
            Objects.requireNonNull(anchor, "anchor");
            changed = List.copyOf(Objects.requireNonNull(changed, "changed"));
        }
    }

    /**
     * No round can be opened. The step fails with this error; it neither widens the round nor skips it.
     *
     * @param error  the name of the error
     * @param detail the revision that does not resolve, or why the repository gave no answer
     * @since 0.1
     */
    record Unresolvable(Error error, String detail) implements RoundScope {

        /** @throws NullPointerException if a component is {@code null} */
        public Unresolvable {
            Objects.requireNonNull(error, "error");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /** Why a round covers the whole change. */
    enum Reason {
        /** No round has reviewed the change. */
        FIRST_ROUND("first_round"),
        /** The last reviewed round was a clean delta, which never closes the step. */
        CLEAN_DELTA("clean_delta"),
        /** The branch was rebased: the last reviewed head is no ancestor of this one. */
        ANCHOR_NOT_ANCESTOR("anchor_not_ancestor"),
        /** Nothing changed since the last reviewed round, so a delta round would review nothing. */
        NOTHING_CHANGED("nothing_changed"),
        /** The stored rounds cannot all be read, so none of them is an anchor. */
        HISTORY_UNREADABLE("history_unreadable");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in the facts of a round */
        public String wireName() {
            return wireName;
        }
    }

    /** Which commit cannot be read. */
    enum Error {
        /** The base commit of the plan, against which every hunk is measured. */
        BASE_UNRESOLVABLE("base_unresolvable"),
        /** The head of the last reviewed round. */
        ANCHOR_UNRESOLVABLE("anchor_unresolvable");

        private final String wireName;

        Error(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the error of the step */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Decides what the next round covers. The caller has fetched the base branch before.
     *
     * @param history the stored rounds of the plan
     * @param base    the base commit of the plan
     * @param head    the head to review
     * @param git     reads the commits
     * @return the scope of the next round
     */
    static RoundScope next(SelfReviewRoundLog.Lines history, String base, String head, FixDiffReader git) {
        Objects.requireNonNull(history, "history");
        var unresolvable = unresolvable(Error.BASE_UNRESOLVABLE, git.mergeBase(base, head));
        if (unresolvable.isPresent()) {
            return unresolvable.get();
        }
        if (!history.refused().isEmpty() || history.tornTailOffset() != null) {
            return new Full(Reason.HISTORY_UNREADABLE);
        }
        var last = history.rounds().stream().filter(round -> round.outcome() == Outcome.REVIEWED)
                .reduce((_, later) -> later);
        if (last.isEmpty()) {
            return new Full(Reason.FIRST_ROUND);
        }
        if (last.get().scope() == SelfReviewRoundRecord.Scope.DELTA && last.get().verdict() != RoundOutcome.FINDINGS) {
            return new Full(Reason.CLEAN_DELTA);
        }
        return since(last.get().headAtCompletion(), head, git);
    }

    private static RoundScope since(String anchor, String head, FixDiffReader git) {
        var ancestor = git.mergeBase(anchor, head);
        if (ancestor instanceof Read<String>(var found)) {
            if (!found.equals(anchor)) {
                return new Full(Reason.ANCHOR_NOT_ANCESTOR);
            }
            var changed = git.diff(anchor, head, List.of());
            if (changed instanceof Read<List<ChangedFile>>(var files)) {
                return files.isEmpty() ? new Full(Reason.NOTHING_CHANGED) : new Delta(anchor, files);
            }
            return unresolvable(Error.ANCHOR_UNRESOLVABLE, changed).orElseThrow();
        }
        return unresolvable(Error.ANCHOR_UNRESOLVABLE, ancestor).orElseThrow();
    }

    private static <T> Optional<RoundScope> unresolvable(Error error, Answer<T> answer) {
        return switch (answer) {
            case Read<T> _ -> Optional.empty();
            case Unresolved<T>(var revision) -> Optional.of(new Unresolvable(error, revision));
            case Failed<T>(var detail) -> Optional.of(new Unresolvable(error, detail));
        };
    }
}
