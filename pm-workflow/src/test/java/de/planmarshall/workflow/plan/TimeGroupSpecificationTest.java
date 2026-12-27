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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.WaitReason;

/**
 * The table of the groups in Store Schemas § Where the Time Went names the groups of {@link TimeGroup} in their order
 * and the reasons of each. The specification's text is the contract, so nothing here is generated.
 */
@DisplayName("The groups of the specification")
class TimeGroupSpecificationTest {

    private static final Path SPECIFICATION =
            Path.of("../doc/specification/store-schemas/05-metrics-and-quality-report.adoc");
    private static final Pattern NAME = Pattern.compile("`([a-z_]+)`");

    /** One row of the table: the group's name and the names of its reasons. */
    private record Row(String group, List<String> reasons) {
    }

    private static List<Row> rows() throws IOException {
        var text = Files.readString(SPECIFICATION);
        var from = text.indexOf("[#time-groups]");
        var table = text.substring(text.indexOf("|===", from) + 4);
        return table.substring(0, table.indexOf("|===")).lines()
                .filter(line -> line.startsWith("|`"))
                .map(line -> line.substring(1).split("\\|"))
                .map(cells -> new Row(names(cells[0]).getFirst(), names(cells[1])))
                .toList();
    }

    private static List<String> names(String cell) {
        return NAME.matcher(cell).results().map(match -> match.group(1)).toList();
    }

    @Test
    @DisplayName("are the groups of the code, in their order and with their reasons")
    void tableMatchesTheCode() throws IOException {
        var expected = Arrays.stream(TimeGroup.values())
                .map(group -> new Row(group.wireName(), group.reasons().stream().map(WaitReason::wireName).sorted()
                        .toList()))
                .toList();

        var actual = rows().stream().map(row -> new Row(row.group(), row.reasons().stream().sorted().toList()))
                .toList();

        assertAll("the table of the groups",
                () -> assertFalse(actual.isEmpty(), "the specification has the table"),
                () -> assertEquals(expected, actual, "the table and the code name the same groups"));
    }
}
