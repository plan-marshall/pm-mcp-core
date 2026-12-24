/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.validation.SelfReviewSubmission;
import de.planmarshall.core.store.IntentRecord;

/**
 * The facts of the task {@code review-requirement} in {@code finalize.self-review} and the check of its submission
 * against the plan's records (PM-WF-29; Phase Workflows § Self-Review Submission, § Change Map item 6).
 * <p>
 * The review judges the change against the intent record, so its facts carry that record, the plan's own calls and
 * the change map. The map is review context only: it is never a criterion and it blocks nothing, whatever its state.
 * A map that is {@code indeterminate} is carried as such with its cause, and the intent record and the own calls are
 * there all the same. The class is the one reader of the change map outside its own classes.
 * <p>
 * A conflict item of the submission names an own call by the identifier of its decision-log record ({@code D-<n>} at
 * {@code execute.own-call}). {@link #validate} hands exactly the identifiers of the plan's recorded own calls to the
 * check of {@link SelfReviewSubmission}, so an item naming a recorded own call is accepted, and one naming an
 * identifier the plan does not record as an own call, an unknown one or the record of another decision point, is
 * refused {@code invalid_link_args} with the item named.
 *
 * @since 0.1
 */
@UtilityClass
public final class SelfReviewFacts {

    /** The role of the task the facts are for. */
    public static final String ROLE = "review-requirement";

    /** The fact that carries the intent record. */
    public static final String INTENT_RECORD = "intent_record";

    /** The fact that carries the plan's own calls. */
    public static final String OWN_CALLS = "own_calls";

    /**
     * @param intentRecord the intent record of the plan
     * @param ownCalls     the own calls of the plan ({@link OwnCallsSection#of(List)})
     * @param changeMap    the change map as last computed, in whatever state
     * @return the facts of the task: {@value #INTENT_RECORD} with the record, {@value #OWN_CALLS} with every own call
     *         as data, shortcuts first, and {@value ChangeMap#FACT_NAME} with the map as the finalize facts carry it
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Map<String, Object> of(IntentRecord intentRecord, List<OwnCallsSection.Listed> ownCalls,
            ChangeMap changeMap) {
        Objects.requireNonNull(intentRecord, "intentRecord");
        Objects.requireNonNull(ownCalls, "ownCalls");
        Objects.requireNonNull(changeMap, "changeMap");
        var facts = new LinkedHashMap<String, Object>();
        facts.put(INTENT_RECORD, intentRecord);
        facts.put(OWN_CALLS, OwnCallsSection.asFacts(ownCalls));
        facts.putAll(changeMap.asFacts());
        return Collections.unmodifiableMap(facts);
    }

    /**
     * @param ownCalls the own calls of the plan
     * @return the identifiers of their decision-log records
     * @throws NullPointerException if the list is {@code null}
     */
    public static Set<String> ownCallIds(List<OwnCallsSection.Listed> ownCalls) {
        Objects.requireNonNull(ownCalls, "ownCalls");
        return ownCalls.stream().map(listed -> listed.recorded().decisionId())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Checks a submission of the task against the plan's intent record and its recorded own calls.
     *
     * @param submission   the submitted criteria, unclaimed behaviours and conflicts
     * @param intentRecord the intent record of the plan
     * @param ownCalls     the own calls of the plan
     * @return the accepted round outcome, or the refusal naming the item
     * @throws NullPointerException if an argument is {@code null}
     */
    public static SelfReviewSubmission.Outcome validate(SelfReviewSubmission submission, IntentRecord intentRecord,
            List<OwnCallsSection.Listed> ownCalls) {
        return SelfReviewSubmission.validate(submission, intentRecord, ownCallIds(ownCalls));
    }
}
