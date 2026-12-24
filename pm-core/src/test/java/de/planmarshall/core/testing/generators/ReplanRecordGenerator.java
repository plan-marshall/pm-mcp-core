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
import java.util.HexFormat;
import java.util.List;

import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.Chat;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.ReplanRecord.DeliverableChange;
import de.planmarshall.core.store.ReplanRecord.FallbackReason;
import de.planmarshall.core.store.ReplanRecord.Outcome;
import de.planmarshall.core.store.ReplanRecord.Prerequisite;
import de.planmarshall.core.store.ReplanRecord.Reentry;

/**
 * Generates a valid {@link ReplanRecord} in the form its decider fixes: a record of the task with its trigger, task,
 * rationale and a revision; a record of the fallback with its trigger and reason and no task; a record of the operator
 * with the chat whose proposal was accepted and no trigger. The re-planning id is generated, so a test that needs a
 * list of records gives each its own id through the builder.
 *
 * @since 0.1
 */
public final class ReplanRecordGenerator implements TypedGenerator<ReplanRecord> {

    private final ReplanTriggerGenerator triggers = new ReplanTriggerGenerator();

    @Override
    public ReplanRecord next() {
        return next(Generators.enumValues(DecidedBy.class).next());
    }

    /**
     * @param decidedBy who decided the re-planning
     * @return a valid record in the form of that decider
     */
    public ReplanRecord next(DecidedBy decidedBy) {
        var recordedAt = Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next());
        var replan = ReplanRecord.builder().replanId("RP-" + Generators.integers(1, 9999).next())
                .decidedBy(decidedBy).recordedAt(recordedAt);
        return switch (decidedBy) {
            case TASK -> replan.trigger(triggers.next()).queueTaskId(queueTaskId())
                    .action(Action.REINTEGRATE_IN_PLAN).reentry(Reentry.EXECUTE)
                    .rationale(Generators.letterStrings(10, 80).next())
                    .deliverables(List.of(new DeliverableChange("D1", Change.KEPT),
                            new DeliverableChange("D2", Generators.enumValues(Change.class).next())))
                    .newTaskIds(List.of("TASK-%03d".formatted(Generators.integers(1, 998).next())))
                    .instanceVersion(Generators.integers(2, 20).next()).outcome(Outcome.REENTERED).build();
            case FALLBACK -> replan.trigger(triggers.next())
                    .fallbackReason(Generators.enumValues(FallbackReason.class).next()).action(Action.HAND_BACK)
                    .outcome(Outcome.HAND_BACK).build();
            case OPERATOR -> replan
                    .chat(chat())
                    .action(Action.WAIT_FOR_PREREQUISITE).rationale(Generators.letterStrings(10, 80).next())
                    .prerequisite(Prerequisite.builder().kind(Prerequisite.Kind.PULL_REQUEST)
                            .ref(String.valueOf(Generators.integers(1, 9999).next())).waitStartedAt(recordedAt)
                            .deadlineAt(recordedAt.plusSeconds(Generators.integers(3600, 604800).next())).build())
                    .build();
        };
    }

    private static Chat chat() {
        var origin = new ChatOriginGenerator().next();
        return Chat.builder().queueTaskId(queueTaskId()).channel(Chat.Channel.WEB)
                .deviceId("dev-" + HexFormat.of().toHexDigits(Generators.longs().next()).substring(0, 12))
                .chatId(origin.chatId()).turnId(origin.turnId()).build();
    }

    private static String queueTaskId() {
        return "qt-" + HexFormat.of().toHexDigits(Generators.longs().next());
    }

    @Override
    public Class<ReplanRecord> getType() {
        return ReplanRecord.class;
    }
}
