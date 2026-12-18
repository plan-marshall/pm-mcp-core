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

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The grant-check port of a start's cross-repository read (Credentials &amp; Enrolment § Cross-Repository Reads;
 * State Catalogue § Issues by Number or URL). Reading another repository is allowed only under the operator's grant;
 * the refusal is {@code grant_missing}. The port's input carries the target, the needed access, and the plan id or,
 * for a start's source, the entry id (G-24).
 * <p>
 * {@code PLAN-CL-69}'s {@code AccessGrantCheck} implements this port; whichever of the two plans lands second adds the
 * {@code implements}. Until an implementation is wired, a port that refuses every read keeps the start fail-closed.
 *
 * @since 0.1
 */
public interface GrantCheckPort {

    /**
     * @param request the grant question
     * @return whether the operator's grant records cover the read
     */
    boolean isGranted(Request request);

    /**
     * The question one cross-repository read asks.
     *
     * @param target  the repository target, for example {@code https://github.com/owner/repo}
     * @param access  the needed access, for example {@code read}
     * @param planId  the plan that reads; {@code null} when the read is a start's source
     * @param entryId the pending entry of the start's source; {@code null} when the read is a plan's
     * @since 0.1
     */
    @Builder
    public record Request(String target, String access, @Nullable String planId, @Nullable String entryId) {

        /**
         * @throws NullPointerException     if the target or the access is {@code null}
         * @throws IllegalArgumentException if neither or both of the plan id and the entry id are set
         */
        public Request {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(access, "access");
            if ((planId == null) == (entryId == null)) {
                throw new IllegalArgumentException("A grant question names either a plan id or an entry id");
            }
        }
    }

    /**
     * @return the port that grants nothing: the fail-closed default until an adapter is wired
     */
    static GrantCheckPort none() {
        return request -> false;
    }
}
