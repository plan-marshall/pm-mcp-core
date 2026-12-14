/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * A step of the periodic sweep that lists what the next pass would remove before it removes it (doc/specification/
 * runtime-lifecycle/01-startup-recovery-drain.adoc, Periodic Sweep; Store Schemas § Evidence-Based Removal Sweeps):
 * {@code pm-operator sweep} lists what the next pass would remove, and {@code --apply} runs the pass at once. Listing
 * and applying are the same pass over the same evidence, so the listing and the removal share their selection: what the
 * list names is what the run removes, and a candidate whose evidence changed between the two reads is re-judged and
 * kept by the removal.
 *
 * @since 0.1
 */
public interface ResidueLister {

    /**
     * One candidate of the next pass.
     *
     * @param kind     the closed kind of the candidate, the same kind its removal record carries
     * @param id       the identifier of the candidate
     * @param evidence the positive evidence the selection rests on
     * @since 0.1
     */
    record Candidate(String kind, String id, String evidence) {

        /** @throws NullPointerException if a component is {@code null} */
        public Candidate {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(evidence, "evidence");
        }
    }

    /**
     * Lists what the next pass would remove, without removing anything.
     *
     * @param projectId the id of the enrolled project
     * @param at        the instant the pass would run at
     * @return the candidates, in the order the pass would remove them; empty when the pass would remove nothing
     */
    List<Candidate> list(String projectId, Instant at);
}
