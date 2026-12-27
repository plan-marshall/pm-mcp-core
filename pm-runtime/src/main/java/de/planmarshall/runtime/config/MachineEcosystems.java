/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What a read of the machine's {@code ecosystems} found (Store Schemas § Machine Configuration Store): the set, or the
 * defect of the member, and in both cases the revision a write of the member names.
 *
 * @param ecosystems the machine's ecosystems, always holding {@code general}; {@code general} alone while the member is
 *                   invalid, so that nothing is offered by a value nobody can read
 * @param defect     what is wrong with the member; {@code null} where it is valid or absent
 * @param revision   the {@code revision} of the document; {@code 0} when it does not exist
 * @since 0.1
 */
public record MachineEcosystems(Set<String> ecosystems, @Nullable String defect, long revision) {

    /** @throws NullPointerException if the ecosystems are {@code null} */
    public MachineEcosystems {
        ecosystems = Set.copyOf(Objects.requireNonNull(ecosystems, "ecosystems"));
    }

    /** @return what is wrong with the member; empty where it is valid or absent */
    public Optional<String> defectValue() {
        return Optional.ofNullable(defect);
    }
}
