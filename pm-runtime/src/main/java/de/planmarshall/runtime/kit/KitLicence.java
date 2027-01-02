/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.LicenceReadFrom;

/**
 * The licence an item was found under (PM-SKILL-6, Kits § The Licence Is the Pinned Artefact's). A stated licence
 * always names what it was read from; a licence read from the source repository alone is not established for the
 * artefact and the confirmation says so.
 *
 * @param name         the licence's name, or {@code null} where the source names none
 * @param notice       the notice to keep, or {@code null}
 * @param reservedName a name the licence forbids to use, or {@code null}
 * @param readFrom     what the licence was read from
 * @since 0.1
 */
@Builder
public record KitLicence(@Nullable String name, @Nullable String notice, @Nullable String reservedName,
LicenceReadFrom readFrom) {

    /**
     * @throws NullPointerException if {@code readFrom} is {@code null}
     */
    public KitLicence {
        Objects.requireNonNull(readFrom, "readFrom");
    }

    /**
     * @return whether the licence was read from the artefact the pin names, not from its source repository alone
     */
    public boolean establishedForArtefact() {
        return readFrom == LicenceReadFrom.ARTEFACT;
    }

    /**
     * @return the sentence the confirmation shows of the licence's source
     */
    public String confirmationText() {
        return establishedForArtefact()
                ? "read from the artefact"
                : "read from the source repository only, not established for the artefact";
    }
}
