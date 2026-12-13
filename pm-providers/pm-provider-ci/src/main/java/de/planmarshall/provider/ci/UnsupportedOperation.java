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

import lombok.experimental.UtilityClass;

import de.planmarshall.provider.http.Result;

/**
 * The closed {@code unsupported} answer of the contract: the one answer a provider gives for an operation of the
 * closed list it cannot perform.
 * <p>
 * A provider that does not support an operation of the list answers {@link Result.Outcome#UNSUPPORTED} through
 * {@link #of(String)}, never a silent default, a {@link Result.Outcome#FAILED} or an empty success. The guide's
 * operation table records per row which adapters answer it, and a row that does not say so must be implemented, so a
 * caller can tell "this forge cannot do it" from "this call went wrong" (module ADR {@code provider-ci/022}).
 *
 * @since 0.1
 */
@UtilityClass
public class UnsupportedOperation {

    /**
     * @param operation the operation's name as the closed list spells it, {@code ci.} included
     * @return the closed unsupported answer of the operation
     */
    public static <V> Result<V> of(String operation) {
        if (operation == null || operation.isBlank()) {
            throw new IllegalArgumentException("an unsupported answer names its operation");
        }
        return Result.of(Result.Outcome.UNSUPPORTED, operation + " is unsupported by this provider");
    }

    /**
     * @param result a result of any operation
     * @return whether the result is the closed unsupported answer
     */
    public static boolean isUnsupported(Result<?> result) {
        return result != null && result.outcome() == Result.Outcome.UNSUPPORTED;
    }
}
