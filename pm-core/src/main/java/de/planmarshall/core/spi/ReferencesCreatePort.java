/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The port through which {@code start.create-scope} calls the {@code references.json} factory of
 * {@code PLAN-CL-87} deliverable 4 as a create target of the new scope. The factory takes the plan's
 * {@code captured_changes} and, for a {@code local_changes} plan, derives {@code declared_files} from it. The
 * assembly wires the factory; this plan declares only the call.
 *
 * @since 0.1
 */
public interface ReferencesCreatePort {

    /**
     * Creates the plan's initial {@code references.json}.
     *
     * @param request the request
     */
    void createInitial(InitialReferences request);

    /**
     * The inputs of the initial {@code references.json} factory.
     *
     * @param planId          the plan id
     * @param source          the plan's source ({@code local_changes}, {@code pr}, ...)
     * @param capturedChanges the captured changes, or {@code null} when the plan has none
     * @since 0.1
     */
    @Builder
    record InitialReferences(String planId, String source, @Nullable CapturedChanges capturedChanges) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public InitialReferences {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(source, "source");
        }
    }

    /**
     * The captured changes of a {@code local_changes} plan.
     *
     * @param snapshotSha the snapshot commit id
     * @param files       the captured repository-relative paths
     * @since 0.1
     */
    @Builder
    record CapturedChanges(String snapshotSha, List<String> files) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public CapturedChanges {
            Objects.requireNonNull(snapshotSha, "snapshotSha");
            files = List.copyOf(Objects.requireNonNull(files, "files"));
        }
    }
}
