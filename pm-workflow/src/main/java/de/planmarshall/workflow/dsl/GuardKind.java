/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dsl;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * The closed set of guard condition kinds the parser admits (Workflow DSL § Static Verification Rules, guard
 * expressions): the built-in atoms {@code in_worktree}, {@code has_open_findings} and {@code all_tasks_completed}, and
 * the {@code predicate:<primitive_id>} atom. The parser reads its atom keywords from this enum, and the catalogue
 * generates the guard building blocks from it, so the two cannot drift apart.
 *
 * @since 0.1
 */
public enum GuardKind {

    /** The scope works in its worktree. */
    IN_WORKTREE("in_worktree", "in_worktree"),

    /** The scope has open findings. */
    HAS_OPEN_FINDINGS("has_open_findings", "has_open_findings"),

    /** Every task of the scope is completed. */
    ALL_TASKS_COMPLETED("all_tasks_completed", "all_tasks_completed"),

    /** A registered read-only primitive decides; the atom names the primitive after the colon. */
    PREDICATE("predicate", "predicate:<primitive_id>");

    private final String keyword;
    private final String template;

    GuardKind(String keyword, String template) {
        this.keyword = keyword;
        this.template = template;
    }

    /**
     * @return the keyword the guard expression writes for this condition kind
     */
    public String keyword() {
        return keyword;
    }

    /**
     * @return the template of the guard expression for this condition kind
     */
    public String template() {
        return template;
    }

    /**
     * @param keyword a token of a guard expression
     * @return the condition kind of the keyword, or empty when the token is no condition kind
     * @throws NullPointerException if the keyword is {@code null}
     */
    public static Optional<GuardKind> fromKeyword(String keyword) {
        Objects.requireNonNull(keyword, "keyword");
        return Arrays.stream(values()).filter(kind -> kind.keyword.equals(keyword)).findFirst();
    }
}
