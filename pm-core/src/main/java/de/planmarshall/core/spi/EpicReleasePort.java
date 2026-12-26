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
 * The engine port through which the release of a project ends one epic (PM-MIG-5; Credentials &amp; Enrolment §
 * Releasing Ends Work as the Operator Ends It). The engine implements it ({@code pm-workflow}); the runtime calls it,
 * since it may not depend on the engine, and the assembly binds the two.
 * <p>
 * It is a port of its own and no terminal reason of {@link ScopeEnd#endEpic}, because the end is another transition:
 * the epic turns terminal in the machine store alone. Its ledger, its queue rows and the repository stay as they are.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface EpicReleasePort {

    /**
     * Ends the epic with the terminal reason {@code released}. Asked again for an epic that ended so, it makes up what a
     * stop behind that end cut off and answers {@link ScopeEnd.Ended}.
     *
     * @param request the epic and the operator's act
     * @return {@link ScopeEnd.Ended}, or the refusal {@link ScopeEnd.Cause#UNKNOWN_SCOPE} or
     *         {@link ScopeEnd.Cause#ALREADY_ENDED}
     */
    ScopeEnd.Result release(ReleaseRequest request);

    /**
     * The end of one epic by the release of its project.
     *
     * @param epicId   the epic
     * @param reason   the operator's reason of the release
     * @param channel  the client of the act
     * @param deviceId the paired device of the web app; {@code null} where there is none
     * @since 0.1
     */
    @Builder
    record ReleaseRequest(String epicId, String reason, ScopeEnd.Channel channel, @Nullable String deviceId) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the epic id or the reason is blank
         */
        public ReleaseRequest {
            Objects.requireNonNull(epicId, "epicId");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(channel, "channel");
            if (epicId.isBlank() || reason.isBlank()) {
                throw new IllegalArgumentException("The release of an epic names the epic and the operator's reason");
            }
        }
    }
}
