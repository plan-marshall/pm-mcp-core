/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.BaseRefPort;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * The base ref of a project and the base stamp of {@code init.classify} (PM-ARCH-5; Phase Workflows § Initial Setup,
 * Base Stamp). The base ref is the branch of the remote, fetched before it is read, and the local branch in a project
 * without a push remote. A fetch that fails refuses nothing: the commit fetched last counts, or the local branch where
 * none was ever fetched, and the facts say {@value #BASE_NOT_FETCHED}.
 * <p>
 * The two halves are apart because a fetch can take long: {@link #baseRef} runs before the plan is locked, and
 * {@link #stamp} writes what it found in the transaction of the plan.
 *
 * @since 0.1
 */
@UtilityClass
public class BaseStamp {

    /** The fact of a base whose fetch failed. */
    public static final String BASE_NOT_FETCHED = "base_not_fetched";

    /** What the base ref names. */
    public sealed interface BaseRef permits Found, Unmet {
    }

    /**
     * @param commit     the commit of the base ref
     * @param notFetched whether its fetch failed, so that the commit may be older than the remote's
     * @since 0.1
     */
    public record Found(String commit, boolean notFetched) implements BaseRef {

        /** @throws NullPointerException if the commit is {@code null} */
        public Found {
            Objects.requireNonNull(commit, "commit");
        }
    }

    /**
     * The project has no base to plan on: the condition {@code precondition_unmet}.
     *
     * @param reason what is missing or what git answered
     * @since 0.1
     */
    public record Unmet(String reason) implements BaseRef {
    }

    /**
     * Reads the base ref. Called without a lock held, because it fetches.
     *
     * @param branch the base branch
     * @param refs   the repository of the project
     * @return the commit; {@link Unmet} where neither the remote's branch nor the local one exists or git cannot say
     */
    public static BaseRef baseRef(String branch, BaseRefPort refs) {
        Objects.requireNonNull(branch, "branch");
        Objects.requireNonNull(refs, "refs");
        try {
            if (!refs.hasPushRemote()) {
                return found(refs.localTip(branch), false, branch);
            }
            var fetched = fetched(branch, refs);
            var remote = refs.remoteTip(branch);
            return found(remote.isPresent() ? remote : refs.localTip(branch), !fetched || remote.isEmpty(), branch);
        } catch (IOException e) {
            return new Unmet("the base branch '%s' cannot be read: %s".formatted(branch, e.getMessage()));
        }
    }

    private static boolean fetched(String branch, BaseRefPort refs) {
        try {
            refs.fetch(branch);
            return true;
        } catch (IOException _) {
            // no refusal: the result says that the base was not fetched
            return false;
        }
    }

    private static BaseRef found(Optional<String> commit, boolean notFetched, String branch) {
        return commit.<BaseRef>map(tip -> new Found(tip, notFetched)).orElseGet(() -> new Unmet(
                "neither the remote nor the project has the base branch '%s'".formatted(branch)));
    }

    /**
     * Writes the stamp once. A plan that has one keeps it, so a re-entered state never moves the base of a plan that is
     * being made.
     *
     * @param scope       the plan scope
     * @param transaction the transaction of the plan, which the caller commits
     * @param base        the base ref
     * @return the {@code main_sha} of the plan
     * @throws IllegalStateException if the plan has no status
     */
    public static String stamp(JournalScope scope, ScopeTransaction transaction, Found base) {
        Objects.requireNonNull(base, "base");
        var store = new WorkflowStatusStore(Objects.requireNonNull(scope, "scope"));
        var recorded = store.read(Objects.requireNonNull(transaction, "transaction"))
                .orElseThrow(() -> new IllegalStateException("The plan has no status: " + scope.scopeId())).mainSha();
        if (recorded.isPresent()) {
            return recorded.get();
        }
        store.update(transaction, status -> stamped(status, base));
        return base.commit();
    }

    private static WorkflowStatus stamped(WorkflowStatus status, Found base) {
        var stamped = status.withMainSha(base.commit());
        return base.notFetched() ? stamped.withFact(BASE_NOT_FETCHED) : stamped;
    }
}
