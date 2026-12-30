/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.WaitReason;

/**
 * The groups of {@link TimeGroup} in their order, which is the order of precedence, each with the wire names of its
 * reasons. The names are the contract, so nothing here is generated.
 */
@DisplayName("The groups of a plan's time")
class TimeGroupTest {

    /**
     * The contract: the rows of the table of the groups (anchor {@code time-groups}) of
     * {@code doc/specification/store-schemas/05-metrics-and-quality-report.adoc} § Where the Time Went, in its order.
     */
    private static final List<Row> TABLE = List.of(
            new Row("asleep", List.of("asleep")),
            new Row("operator", List.of("operator_wait", "integrity_hold", "condition_hold", "stalled")),
            new Row("paused", List.of("paused")),
            new Row("external", List.of("ci", "merge_queue", "review_bot_window", "provider_rate_limit")),
            new Row("build", List.of("build")),
            new Row("other_work", List.of("merge_mutex", "prerequisite")),
            new Row("models", List.of("model_job")),
            new Row("runtime", List.of("git", "server_retry")));

    /** One row of the table: the group's name and the names of its reasons. */
    private record Row(String group, List<String> reasons) {

        private Row sorted() {
            return new Row(group, reasons.stream().sorted().toList());
        }
    }

    @Test
    @DisplayName("are the groups of the table, in their order and with their reasons; the names are the contract")
    void groupsAreTheRowsOfTheTable() {
        var expected = TABLE.stream().map(Row::sorted).toList();

        var actual = Arrays.stream(TimeGroup.values())
                .map(group -> new Row(group.wireName(), group.reasons().stream().map(WaitReason::wireName).toList())
                        .sorted())
                .toList();

        assertEquals(expected, actual, "the code names the groups of the table");
    }
}
