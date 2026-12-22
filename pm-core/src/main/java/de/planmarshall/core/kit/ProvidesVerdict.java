/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The verdict of switching an item on over an enabled set: allowed, or refused with {@code provides_conflict} naming
 * the other holder.
 *
 * @param allowed  whether the switch-on is allowed
 * @param conflict the refusal when the switch-on is refused, or {@code null} when it is allowed
 * @since 0.1
 */
public record ProvidesVerdict(boolean allowed, @Nullable ProvidesConflict conflict) {

    /**
     * @throws IllegalArgumentException if an allowed verdict carries a conflict or a refused verdict carries none
     */
    public ProvidesVerdict {
        if (allowed && conflict != null) {
            throw new IllegalArgumentException("An allowed provides verdict carries no conflict");
        }
        if (!allowed && conflict == null) {
            throw new IllegalArgumentException("A refused provides verdict names its conflict");
        }
    }

    /** @return the allowed verdict */
    public static ProvidesVerdict allow() {
        return new ProvidesVerdict(true, null);
    }

    /**
     * @param conflict the conflict naming the other holder
     * @return the refused verdict
     */
    public static ProvidesVerdict refuse(ProvidesConflict conflict) {
        return new ProvidesVerdict(false, Objects.requireNonNull(conflict, "conflict"));
    }

    /** @return the refusal reason, {@code provides_conflict}, or {@code ok} when allowed */
    public String reason() {
        return allowed ? "ok" : ProvidesCheck.PROVIDES_CONFLICT;
    }

    /** @return the conflict when refused */
    public Optional<ProvidesConflict> conflictValue() {
        return Optional.ofNullable(conflict);
    }
}
