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
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What the operator's {@code kit add} or {@code kit update} states about an item (PM-SKILL-6): its name, where it comes
 * from and at which pin. The members are taken as the operator gave them, so the intake refuses a missing pin or a
 * missing statement about the releases as an outcome instead of failing while the request is made.
 *
 * @param itemId     the item's id; for a server its {@code server_id}
 * @param kind       what the item is
 * @param origin     who brings the item: the machine or a project
 * @param sourceKind the kind of the source
 * @param location   the source's location in the form of its kind
 * @param subpath    the directory of the item in the source, or {@code null} for its root
 * @param pin        the commit or SHA-256 the operator names, or {@code null}; a directory and a remote server are
 *                   pinned by the digest of what the intake reads
 * @param releaseUrl what the operator states about the releases of an archive or release asset: an address or the
 *                   explicit none; {@code null} where nothing was stated
 * @param licence    the licence the source was found under, or {@code null}
 * @param credential the secret a server is called with, or {@code null}; it is stored only with the confirmed entry
 * @since 0.1
 */
@Builder(toBuilder = true)
public record KitIntakeRequest(String itemId, KitItemKind kind, KitOrigin origin, KitSourceKind sourceKind,
String location, @Nullable String subpath, @Nullable String pin, @Nullable KitReleaseUrl releaseUrl,
@Nullable KitLicence licence, @Nullable String credential) {

    /**
     * @throws NullPointerException if the id, a kind, the origin or the location is {@code null}
     */
    public KitIntakeRequest {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(sourceKind, "sourceKind");
        Objects.requireNonNull(location, "location");
    }

    /** @return the secret a server is called with; empty where none was given */
    public Optional<String> credentialValue() {
        return Optional.ofNullable(credential);
    }

    /** @return the request without its location, which may carry a credential, and without the secret */
    @Override
    public String toString() {
        return "KitIntakeRequest[itemId=%s, kind=%s, sourceKind=%s]".formatted(itemId, kind, sourceKind);
    }
}
