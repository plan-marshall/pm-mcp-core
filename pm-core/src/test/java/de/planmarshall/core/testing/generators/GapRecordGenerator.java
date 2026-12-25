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
import java.util.Locale;

import de.planmarshall.core.store.GapRecord;
import de.planmarshall.core.store.GapRecord.Cause;
import de.planmarshall.core.store.GapRecord.TaskReason;

/**
 * Generates a valid {@link GapRecord} with every member its cause admits.
 *
 * @since 0.1
 */
public final class GapRecordGenerator implements TypedGenerator<GapRecord> {

    @Override
    public GapRecord next() {
        return next(Generators.enumValues(Cause.class).next());
    }

    /**
     * @param cause the cause of the gap
     * @return a gap of that cause with every member the cause admits
     */
    public GapRecord next(Cause cause) {
        return GapRecord.builder().cause(cause).gate(text()).policy(text())
                .budget(cause == Cause.EXHAUSTED ? text() : null).replanId("RP-" + number())
                .followUpId(cause == Cause.DELIVERABLE_REMOVED ? "FU-" + number() : null)
                .queueTaskId(String.format(Locale.ROOT, "qt-%016x", number())).taskReason(Generators.enumValues(TaskReason.class).next())
                .condition(text()).stepOutCause(cause == Cause.STEPPED_OUT ? text() : null)
                .questionId(String.format(Locale.ROOT, "Q-%03d", number())).deliverableId("D" + number()).requestId("WR-" + number())
                .evidenceUri("evidence://" + text()).phase("phase-6-finalize").stateId("finalize." + text())
                .recordedAt(Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next())).build();
    }

    private static String text() {
        return CoreGenerators.lowerCaseWords(3, 20).next();
    }

    private static int number() {
        return Generators.integers(1, 9999).next();
    }

    @Override
    public Class<GapRecord> getType() {
        return GapRecord.class;
    }
}
