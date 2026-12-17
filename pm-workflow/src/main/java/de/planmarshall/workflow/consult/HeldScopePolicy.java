/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.consult;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The classification metadata of every public call of {@link ConsultationService} for a scope under an integrity hold
 * (PLAN-CL-17 D7): the method's held-scope behaviour travels on the authoritative method itself, so a new public call
 * without this metadata fails the consultation inventory test until its held behaviour is decided.
 *
 * @since 0.1
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface HeldScopePolicy {

    /** @return the held-scope behaviour of the annotated method */
    Policy value();

    /** The held-scope behaviours of the consultation calls. */
    enum Policy {
        /** The call refuses {@code integrity_held}. */
        REFUSE,
        /** The call offers nothing. */
        EMPTY,
        /** The server-side settlement or read continues under the hold. */
        CONTINUE
    }
}
