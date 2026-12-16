/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.io.Serial;

/**
 * A review-bot token that names no record of the effective review-bot catalogue (Store Schemas § Review-Bot Registry
 * Record, Phase Workflows § Review-Bot Registry). The finding is the specification's {@code unregistered_kind}; the
 * reader fails loud instead of reading silence.
 *
 * @since 0.1
 */
public final class UnregisteredKindException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The finding code of the specification. */
    public static final String CODE = "unregistered_kind";

    private final String token;

    /**
     * @param botKind the token that names no effective review-bot record
     */
    public UnregisteredKindException(String botKind) {
        super("%s: the review-bot token '%s' names no effective record".formatted(CODE, botKind));
        this.token = botKind;
    }

    /** @return the finding code, {@link #CODE} */
    public String findingCode() {
        return CODE;
    }

    /** @return the token that names no record */
    public String botKind() {
        return token;
    }
}
