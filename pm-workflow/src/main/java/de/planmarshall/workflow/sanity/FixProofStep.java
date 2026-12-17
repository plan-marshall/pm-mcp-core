/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.OutlineRecord;

/**
 * The {@code fix-proof} step of the sanity check over the change ledger (Phase Workflows § Sanity Check, Steps,
 * {@code fix-proof}): for every {@code fix} criterion verified by {@code test}, the criterion's own red run must exist
 * in the change ledger.
 * <p>
 * A red run for a criterion is a build row that ended {@code failed} before the last green run of the plan, run by a
 * task of a deliverable whose {@code satisfies} names the criterion (the row's {@code deliverable_id} names a
 * deliverable of the outline record, {@code D<n>}, {@code D-<n>} or {@code <n>}), with at least one failed test of its
 * listed test files, the file's diff digest unchanged between the red run and the green one. A compile error, a
 * {@code failed_unparsed} run, a red run only in other files, a red run of another criterion's deliverable or a test
 * changed between the two runs proves nothing: the step yields a {@code fix_red_missing} item keyed by the criterion.
 * The items go in a task of their own that runs first ({@link #TASK_ORDER}) and commits nothing
 * ({@link #COMMITS_NOTHING}); the step itself is read-only over the ledger. An unreadable ledger, a missing intent
 * record or a missing outline record is {@code indeterminate}, never clean.
 *
 * @since 0.1
 */
public final class FixProofStep implements SanityStep {

    /** The step id. */
    public static final String ID = "fix-proof";

    /** The item kind of a fix criterion without a proving red run. */
    public static final String KIND_FIX_RED_MISSING = "fix_red_missing";

    /** The order of the task the {@code fix_red_missing} items go in: it runs first. */
    public static final int TASK_ORDER = 0;

    /** The {@code fix_red_missing} task commits nothing; its revert of the production change stays uncommitted. */
    public static final boolean COMMITS_NOTHING = true;

    private static final Pattern DELIVERABLE_ID = Pattern.compile("^(?:D-?)?(\\d{1,2})$");

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SanityStepResult run(SanityRun.Input input) {
        Objects.requireNonNull(input, "input");
        if (!input.ledger().readable()) {
            return SanityStepResult.indeterminate(ID, input.ledger().unreadable());
        }
        if (input.intent() == null) {
            return SanityStepResult.indeterminate(ID, "the intent record is missing");
        }
        if (input.outline() == null) {
            return SanityStepResult.indeterminate(ID, "the outline record is missing");
        }
        var rows = input.ledger().rows();
        var lastGreen = lastGreenIndex(rows);
        var items = new LinkedHashMap<String, SanityItem>();
        for (var criterion : input.intent().criteria()) {
            if (criterion.kind() != CriterionKind.FIX || criterion.verifiedBy() != VerifiedBy.TEST) {
                continue;
            }
            if (!hasProvingRedRun(rows, lastGreen, criterion.id(), input.outline())) {
                var item = SanityItem.of(ID, "fix-red-missing:" + criterion.id(), KIND_FIX_RED_MISSING,
                        criterion.id() + " has no proving red run for a deliverable that satisfies it", false);
                items.putIfAbsent(item.key(), item);
            }
        }
        return items.isEmpty() ? SanityStepResult.clean(ID)
                : SanityStepResult.items(ID, List.copyOf(items.values()));
    }

    private static int lastGreenIndex(List<ChangeLedgerRecord> rows) {
        for (var index = rows.size() - 1; index >= 0; index--) {
            var row = rows.get(index);
            if (row.kind() == Kind.BUILD && row.outcome() == Outcome.SUCCEEDED) {
                return index;
            }
        }
        return -1;
    }

    private static boolean hasProvingRedRun(List<ChangeLedgerRecord> rows, int lastGreenIndex, String criterionId,
            OutlineRecord outline) {
        if (lastGreenIndex < 0) {
            return false;
        }
        var greenDigests = digests(rows.get(lastGreenIndex));
        for (var index = 0; index < lastGreenIndex; index++) {
            var row = rows.get(index);
            if (row.kind() != Kind.BUILD || row.outcome() != Outcome.FAILED) {
                continue;
            }
            if (!satisfiedBy(row.deliverableId(), criterionId, outline)) {
                continue;
            }
            for (var failedTest : row.failedTests()) {
                for (var testFile : row.testFiles()) {
                    if (!failedTest.startsWith(testFile.path() + ":")) {
                        continue;
                    }
                    var greenDigest = greenDigests.get(testFile.path());
                    if (greenDigest != null && greenDigest.equals(testFile.diffDigest())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean satisfiedBy(String deliverableId, String criterionId, OutlineRecord outline) {
        if (deliverableId == null) {
            return false;
        }
        var matcher = DELIVERABLE_ID.matcher(deliverableId);
        if (!matcher.matches()) {
            return false;
        }
        var number = Integer.parseInt(matcher.group(1));
        return outline.deliverable(number).map(deliverable -> deliverable.satisfies(criterionId)).orElse(false);
    }

    private static Map<String, String> digests(ChangeLedgerRecord row) {
        var digests = new HashMap<String, String>();
        for (var testFile : row.testFiles()) {
            digests.put(testFile.path(), testFile.diffDigest());
        }
        return digests;
    }
}
