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

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The answer of {@code ci.checks}: the checks of one commit, each with its name, its state and its conclusion, and the
 * completeness of the read.
 * <p>
 * A read is {@link Completeness#COMPLETE} only when every page was read and the credential could read the check runs
 * of the commit. A credential the forge refuses for the Checks API (a fine-grained personal access token, for example)
 * gets the commit statuses and the check suites the credential can see, and the answer is
 * {@link Completeness#INCOMPLETE} with the {@link #cause() cause}: the read is then never a green one, however green
 * the statuses it did see. {@link #green()} is the only accessor a consumer reads to decide whether the checks pass:
 * it answers {@code false} for every incomplete read and when no check was seen (module ADR {@code provider-ci/020}).
 * {@link #hasChecks()} reports separately whether any check was seen, leaving the consumer to decide what an absent
 * check means.
 * <p>
 * {@link Completeness} is the completeness of every read of this contract, not only of the check read: the four
 * granted reads ({@code ci.org-repos}, {@code ci.code-search}, {@code ci.repo-file} and {@code ci.labels}) answer it
 * too, with the bound that cut the read as the value itself ({@link Completeness#PAGE_CAP},
 * {@link Completeness#PROVIDER_RESULT_CAP} or {@link Completeness#NOT_VISIBLE}), so a cut read is a value of the type
 * and never a whole one (module ADR {@code provider-ci/023}).
 *
 * @param checks       the checks the read saw, in the provider's order; never {@code null}, empty when the commit has
 *                     none
 * @param completeness whether the read is complete
 * @param cause        the cause of an incomplete read; {@code null} exactly when the read is complete
 * @since 0.1
 */
public record CheckRuns(List<Check> checks, Completeness completeness, @Nullable String cause) {

    /**
     * The closed completeness of a read of this contract: {@link #COMPLETE}, or an incomplete read whose value names
     * the bound that cut it.
     */
    public enum Completeness {
        /** Every page was read and every answered page was readable. */
        COMPLETE,
        /**
         * The read is incomplete for a cause the value does not classify: the {@link CheckRuns#cause() cause of the
         * check read} names it, and it never counts as a green check. The four granted reads answer one of the bounds
         * below instead; a read of them that cannot name its bound does not answer this value.
         */
        INCOMPLETE,
        /** The read is incomplete: it stopped at the server's compiled page bound. */
        PAGE_CAP,
        /**
         * The read is incomplete: the provider capped the result or flagged its own answer as incomplete (its
         * {@code incomplete_results} flag, or a file it returns no content for).
         */
        PROVIDER_RESULT_CAP,
        /**
         * The read is incomplete: repositories the credential cannot see (an organisation whose installation is
         * missing), where the provider reports them.
         */
        NOT_VISIBLE;

        /**
         * @return whether the read is complete
         */
        public boolean complete() {
            return this == COMPLETE;
        }
    }

    /** The closed state of one check. */
    public enum State {
        /** The check is queued. */
        QUEUED,
        /** The check is running. */
        IN_PROGRESS,
        /** The check has finished; its conclusion says how. */
        COMPLETED,
        /** The forge reported a state outside the documented set. */
        UNKNOWN
    }

    /** The closed conclusion of one check; {@link #NONE} for a check that has not finished. */
    public enum Conclusion {
        /** The check passed. */
        SUCCESS,
        /** The check failed. */
        FAILURE,
        /** The check finished without a verdict of its own. */
        NEUTRAL,
        /** The check was cancelled. */
        CANCELLED,
        /** The check was skipped. */
        SKIPPED,
        /** The check timed out. */
        TIMED_OUT,
        /** The check needs an operator act before it can pass. */
        ACTION_REQUIRED,
        /** The check is stale. */
        STALE,
        /** The check failed to start. */
        STARTUP_FAILURE,
        /** The check has not finished, so it states no conclusion. */
        NONE
    }

    /**
     * One check of a commit.
     *
     * @param name       the check's name, never blank
     * @param state      the check's state
     * @param conclusion the check's conclusion
     */
    public record Check(String name, State state, Conclusion conclusion) {

        /**
         * @param name       the name
         * @param state      the state
         * @param conclusion the conclusion
         */
        public Check {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("a check carries a name");
            }
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(conclusion, "conclusion");
        }
    }

    /**
     * @param checks       the checks
     * @param completeness the completeness
     * @param cause        the cause of an incomplete read
     */
    public CheckRuns {
        checks = List.copyOf(Objects.requireNonNull(checks, "checks"));
        Objects.requireNonNull(completeness, "completeness");
        if (completeness == Completeness.INCOMPLETE && (cause == null || cause.isBlank())) {
            throw new IllegalArgumentException("an incomplete check read carries its cause");
        }
        if (completeness == Completeness.COMPLETE) {
            cause = null;
        }
    }

    /** @return a complete read of the checks */
    public static CheckRuns complete(List<Check> checks) {
        return new CheckRuns(checks, Completeness.COMPLETE, null);
    }

    /**
     * @param checks the checks the incomplete read saw
     * @param cause  the cause, never blank
     * @return an incomplete read
     */
    public static CheckRuns incomplete(List<Check> checks, String cause) {
        return new CheckRuns(checks, Completeness.INCOMPLETE, cause);
    }

    /**
     * Whether at least one check was seen and all seen checks pass. An incomplete read is never green, however green
     * the checks it did see, and a complete empty check list is never green: the caller decides via {@link #hasChecks()}
     * what an absent check means (module ADR {@code provider-ci/020}).
     *
     * @return {@code true} only for a complete read with at least one check whose every check finished with a passing
     *         conclusion
     */
    public boolean green() {
        return completeness == Completeness.COMPLETE && !checks.isEmpty() && checks.stream().allMatch(CheckRuns::passes);
    }

    /**
     * Whether the read saw at least one check.
     *
     * @return {@code true} when {@link #checks()} is non-empty
     */
    public boolean hasChecks() {
        return !checks.isEmpty();
    }

    private static boolean passes(Check check) {
        if (check.state() != State.COMPLETED) {
            return false;
        }
        return switch (check.conclusion()) {
            case SUCCESS, NEUTRAL, SKIPPED -> true;
            default -> false;
        };
    }
}
