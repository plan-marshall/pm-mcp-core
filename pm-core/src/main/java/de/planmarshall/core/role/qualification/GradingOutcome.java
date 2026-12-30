/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import java.util.Objects;

/**
 * What a grading run measured: the record the grading wrote, the operator's decline, or the reason a grading was
 * refused before any item was offered (Model Work § Grading; § Judge Instrument Check).
 *
 * @since 0.1
 */
public sealed interface GradingOutcome {

    /**
     * A grading that ran and wrote its record.
     *
     * @param entry the measurements it wrote
     * @since 0.1
     */
    record Graded(QualificationRecord entry) implements GradingOutcome {

        /** @throws NullPointerException if the record is {@code null} */
        public Graded {
            Objects.requireNonNull(entry, "entry");
        }
    }

    /**
     * A grading the operator declined; it stays owed.
     *
     * @param owed always {@code true}: a declined grading is recorded as owed
     * @since 0.1
     */
    record Declined(boolean owed) implements GradingOutcome {

        /** @throws IllegalArgumentException if the decline is not owed, which it always is */
        public Declined {
            if (!owed) {
                throw new IllegalArgumentException("A declined grading is recorded as owed");
            }
        }
    }

    /**
     * A grading refused before any item was offered.
     *
     * @param reason the closed reason code
     * @param detail what was found
     * @since 0.1
     */
    record Refused(String reason, String detail) implements GradingOutcome {

        /** The judge's model is the graded model or its sibling at the default configuration. */
        public static final String SCORER_NOT_INDEPENDENT = "scorer_not_independent";

        /** The role has no corpus topic, so it cannot qualify. */
        public static final String NO_TOPICS = "no_topics";

        /** No counted item of the role's topics could be graded. */
        public static final String NO_GRADED_ITEMS = "no_graded_items";

        /** The judge's instrument check failed, so the judge cannot grade. */
        public static final String JUDGE_UNFIT = "judge_unfit";

        /** The judge's instrument check has no verdict (an answer is unscored), so the judge cannot grade. */
        public static final String JUDGE_NO_VERDICT = "judge_no_verdict";

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
