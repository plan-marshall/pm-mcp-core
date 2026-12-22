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

import java.net.URI;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What the operator stated about the releases of an archive or release asset when the item was added (PM-SKILL-6): the
 * HTTPS address that announces them, or explicitly none. Nothing derives the address later.
 *
 * @param url the address, or {@code null} for the explicit none
 * @since 0.1
 */
public record KitReleaseUrl(@Nullable URI url) {

    /**
     * @throws KitRefusal if the address is not HTTPS or carries a user
     */
    public KitReleaseUrl {
        if (url != null && !KitGrammar.isHttpsUrl(url)) {
            throw KitRefusal.of(KitRefusal.Reason.SOURCE_INVALID,
                    "the release URL must be an HTTPS address without a user or a fragment");
        }
    }

    /**
     * @param url the address that announces the releases
     * @return the statement
     * @throws KitRefusal if the address is not HTTPS or carries a user
     */
    public static KitReleaseUrl of(URI url) {
        return new KitReleaseUrl(Objects.requireNonNull(url, "url"));
    }

    /** @return the explicit statement that no address announces releases */
    public static KitReleaseUrl none() {
        return new KitReleaseUrl(null);
    }

    /** @return the address; empty for the explicit none */
    public Optional<URI> value() {
        return Optional.ofNullable(url);
    }
}
