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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The closed class of a provider's refusal and its status-and-text table per forge.
 * <p>
 * Contract literals, kept by design: the twelve member names of {@code finalize.merge-refused}'s {@code facts.reason},
 * the forge ids {@code github}, {@code gitlab} and {@code forgejo}, and the status codes of the recorded rows. No datum
 * here is generated: the table is data the adapters walk.
 */
@DisplayName("The closed refusal class and its table")
class MergeRefusalTest {

    @Test
    @DisplayName("names every member of the closed class as the state catalogue spells it")
    void wireNames() {
        var names = Arrays.stream(MergeRefusal.values()).map(MergeRefusal::wireName).collect(Collectors.toSet());

        assertEquals(Set.of("conflict", "behind", "queue_required", "checks_pending", "checks_failed",
                        "review_required", "blocked", "draft", "method_not_allowed", "closed", "merged", "unknown"), names,
                "the twelve members name the catalogue's closed class");
    }

    @Test
    @DisplayName("maps the classifiable members to a row and leaves the state members to the follow-up read")
    void everyMemberHasARow() {
        var mapped = MergeRefusal.rows().stream().map(MergeRefusal.Row::refusal).collect(Collectors.toSet());

        assertAll("the table's coverage",
                () -> assertEquals(Set.of(MergeRefusal.CONFLICT, MergeRefusal.BEHIND, MergeRefusal.QUEUE_REQUIRED,
                                MergeRefusal.CHECKS_PENDING, MergeRefusal.CHECKS_FAILED, MergeRefusal.REVIEW_REQUIRED,
                                MergeRefusal.BLOCKED, MergeRefusal.DRAFT, MergeRefusal.METHOD_NOT_ALLOWED), mapped,
                        "the text-classifiable members have a row"),
                () -> assertFalse(mapped.contains(MergeRefusal.UNKNOWN),
                        "unknown is the fallback, never a row"));
    }

    @Test
    @DisplayName("names only a known forge, a refusal status and a non-blank lower-case fragment")
    void rowsAreWellFormed() {
        for (MergeRefusal.Row row : MergeRefusal.rows()) {
            assertAll("the row of " + row.forge(),
                    () -> assertTrue(Set.of(MergeRefusal.GITHUB, MergeRefusal.GITLAB, MergeRefusal.FORGEJO)
                                    .contains(row.forge()),
                            "a row names a provider's forge"),
                    () -> assertTrue(row.status() >= 400,
                            "a row's status is a refusal status"),
                    () -> assertFalse(row.fragment().isBlank(), "a row's fragment is never blank"),
                    () -> assertEquals(row.fragment().toLowerCase(), row.fragment(),
                            "a row's fragment is lower case"));
        }
    }

    @Test
    @DisplayName("places the failing-check row before the pending one")
    void failingCheckRowPrecedesThePendingRow() {
        assertEquals(Optional.of(MergeRefusal.CHECKS_FAILED),
                MergeRefusal.bySignature(MergeRefusal.GITHUB, 405,
                        "Required status check \"build\" is failing."),
                "a failing required check is no pending one");
    }

    @Test
    @DisplayName("keeps a check named 'is failing' out of the failing row")
    void checkNamedIsFailingStaysPending() {
        assertEquals(Optional.of(MergeRefusal.CHECKS_PENDING),
                MergeRefusal.bySignature(MergeRefusal.GITHUB, 405,
                        "Required status check \"is failing\" is expected."),
                "the row's quote is outside the quoted check name");
    }

    @Test
    @DisplayName("names the table statuses of each forge and walks every row of its table")
    void walksTheTable() {
        assertAll("the table's statuses",
                () -> assertEquals(Set.of(405, 422), MergeRefusal.statuses(MergeRefusal.GITHUB),
                        "GitHub's table names its refusal statuses"),
                () -> assertEquals(Set.of(400, 405, 406), MergeRefusal.statuses(MergeRefusal.GITLAB),
                        "GitLab's table statuses omit the follow-up-only 422"),
                () -> assertEquals(Set.of(405, 409, 422), MergeRefusal.statuses(MergeRefusal.FORGEJO),
                        "Forgejo's table names its refusal statuses"));
        for (MergeRefusal.Row row : MergeRefusal.rows()) {
            assertEquals(Optional.of(row.refusal()),
                    MergeRefusal.bySignature(row.forge(), row.status(), "prefix " + row.fragment() + " suffix"),
                    "every row maps its own refusal text to its member");
        }
    }

    @Test
    @DisplayName("matches the refusal text without regard to its case")
    void caseInsensitive() {
        MergeRefusal.Row row = MergeRefusal.rows().stream().filter(entry -> entry.status() != 0).findFirst()
                .orElseThrow();

        assertEquals(Optional.of(row.refusal()),
                MergeRefusal.bySignature(row.forge(), row.status(), row.fragment().toUpperCase()),
                "an upper-case refusal text matches its row");
    }

    @Test
    @DisplayName("answers no row for a case the table does not recognise")
    void unknownCases() {
        assertAll("the cases without a row",
                () -> assertEquals(Optional.empty(),
                        MergeRefusal.bySignature(MergeRefusal.GITHUB, 418, "a teapot"),
                        "an unknown status reads no row"),
                () -> assertEquals(Optional.empty(),
                        MergeRefusal.bySignature(MergeRefusal.GITHUB, 405, "a text no row shows"),
                        "a text no row shows reads no row"));
    }
}
