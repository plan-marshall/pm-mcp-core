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

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.role.corpus.ImportedItem;

/**
 * The corpus port of the quorum calibration (Model Work § Quorum Calibration; ADR {@code core-role/013}): the run
 * takes the corpus items tagged {@code decision-kind:<kind>} with {@code review.status} {@code draft} or
 * {@code confirmed} and a closed answer from the snapshot this port answers, never from a reader of this repository.
 * <p>
 * One read answers the revision and the items together, so the record's {@code corpus_revision} names the corpus the
 * items were read from. The assembly supplies the port; the corpus export that tags the items is outside this
 * repository.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface CalibrationCorpus {

    /**
     * @return the corpus snapshot: its revision and every item, in corpus order
     */
    Corpus read();

    /**
     * One corpus snapshot.
     *
     * @param revision the revision of the corpus
     * @param items    every item of the corpus, in corpus order
     * @since 0.1
     */
    record Corpus(String revision, List<ImportedItem> items) {

        /**
         * @throws NullPointerException     if the revision or the items are {@code null}
         * @throws IllegalArgumentException if the revision is empty
         */
        public Corpus {
            Objects.requireNonNull(revision, "revision");
            if (revision.isEmpty()) {
                throw new IllegalArgumentException("'revision' must not be empty");
            }
            items = List.copyOf(Objects.requireNonNull(items, "items"));
        }
    }
}
