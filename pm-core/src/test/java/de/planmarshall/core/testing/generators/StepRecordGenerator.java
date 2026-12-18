/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.StepRecord.Outcome;

/**
 * Generates a valid {@link StepRecord} with every optional member set and at least one firing. A waived record carries
 * its waiver reference, every other outcome carries none; a test that needs an absent optional member builds it from
 * the builder.
 *
 * @since 0.1
 */
public final class StepRecordGenerator implements TypedGenerator<StepRecord> {

    private static final List<String> VERDICTS = List.of("CURRENT_SAME_HEAD", "PRESERVED_INPUTS_UNAFFECTED",
            "STALE_MISSING_ANCHOR", "STALE_REBASE_ADVANCED", "STALE_UNSCOPED_HEAD_CHANGE", "STALE_INPUTS_MODIFIED");
    private static final List<String> LANDING_DELIVERIES = List.of("verified", "incomplete", "failed", "pending");
    private static final List<String> ASSURANCE_VERDICTS = List.of("checked", "degraded", "not_reached",
            "never_performed", "attempted_over_empty_scope");

    @Override
    public StepRecord next() {
        var outcome = Generators.enumValues(Outcome.class).next();
        var firings = new ArrayList<Firing>();
        var count = Generators.integers(1, 2).next();
        for (var index = 0; index < count; index++) {
            firings.add(firing());
        }
        return StepRecord.builder()
                .outcome(outcome)
                .headAtCompletion(hex(40))
                .workPerformed(Generators.booleans().next())
                .landingDelivery(pick(LANDING_DELIVERIES))
                .skipReason(Generators.letterStrings(3, 12).next())
                .waiverRef(outcome == Outcome.WAIVED ? "W-" + Generators.integers(1, 999).next() : null)
                .skipBasis(skipBasis())
                .assuranceVerdict(pick(ASSURANCE_VERDICTS))
                .firings(List.copyOf(firings))
                .build();
    }

    private static Firing firing() {
        List<String> tasks = new ArrayList<>();
        var taskCount = Generators.integers(0, 2).next();
        for (var index = 0; index < taskCount; index++) {
            tasks.add("qt-" + hex(16));
        }
        return Firing.builder()
                .firedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .cause(Generators.enumValues(Firing.Cause.class).next())
                .loopBackIteration(Generators.longs(0, 20).next())
                .jobId(Generators.booleans().next() ? "b-" + hex(16) : null)
                .queueTaskIds(List.copyOf(tasks))
                .outcome(Generators.enumValues(Firing.Outcome.class).next())
                .headAtCompletion(hex(40))
                .productive(Generators.booleans().next())
                .refused(Generators.booleans().next() ? Generators.letterStrings(3, 12).next() : null)
                .proposals(List.of(proposal()))
                .build();
    }

    private static Firing.Proposal proposal() {
        return Firing.Proposal.builder()
                .proposalId("SP-" + Generators.integers(1, 999).next())
                .file(Generators.letterStrings(3, 12).next())
                .change(Generators.letterStrings(3, 20).next())
                .rationale(Generators.letterStrings(3, 20).next())
                .disposition(Generators.enumValues(Firing.Proposal.Disposition.class).next())
                .build();
    }

    private static StepRecord.SkipBasis skipBasis() {
        return StepRecord.SkipBasis.builder()
                .verdict(pick(VERDICTS))
                .hRec(hex(40))
                .hCur(hex(40))
                .changedPathsCount(Generators.integers(0, 50).next())
                .inputsTouched(List.of(Generators.letterStrings(3, 12).next()))
                .build();
    }

    private static String hex(int length) {
        return Generators.strings("0123456789abcdef", length, length).next();
    }

    private static String pick(List<String> values) {
        return values.get(Generators.integers(0, values.size() - 1).next());
    }

    @Override
    public Class<StepRecord> getType() {
        return StepRecord.class;
    }
}
