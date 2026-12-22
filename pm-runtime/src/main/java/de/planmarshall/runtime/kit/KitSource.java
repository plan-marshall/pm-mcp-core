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
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.TemplateRef;

/**
 * Where an item comes from, at its pin (PM-SKILL-6). A source without a pin is refused, whatever its kind, so nothing
 * that may change under its address is ever registered.
 *
 * @param kind       the kind of the source
 * @param location   the location in the form of its kind
 * @param subpath    the directory of the item in the source, or {@code null} for its root
 * @param pin        the commit or SHA-256 the item is recorded at
 * @param releaseUrl what the operator stated about the releases of an archive or release asset; {@code null} for every
 *                   other kind
 * @since 0.1
 */
@Builder
public record KitSource(KitSourceKind kind, String location, @Nullable String subpath, String pin,
@Nullable KitReleaseUrl releaseUrl) {

    /**
     * @throws NullPointerException if the kind or the location is {@code null}
     * @throws KitRefusal           {@code pin_missing} without a pin, {@code release_url_missing} for an archive or
     *                              release asset without a statement about its releases, and {@code pin_invalid} or
     *                              {@code source_invalid} for a member outside the form of the kind
     */
    public KitSource {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(location, "location");
        if (pin == null || pin.isBlank()) {
            throw KitRefusal.of(KitRefusal.Reason.PIN_MISSING,
                    "a source of kind '%s' names no pin".formatted(kind.wire()));
        }
        if (!kind.acceptsPin(pin)) {
            throw KitRefusal.of(KitRefusal.Reason.PIN_INVALID,
                    "the pin of a source of kind '%s' is no full commit or SHA-256".formatted(kind.wire()));
        }
        if (!kind.acceptsLocation(location)) {
            throw invalid("the location has not the form of a source of kind '%s'".formatted(kind.wire()));
        }
        if (subpath != null && !(kind.hasSubpath() && KitGrammar.isContainedPath(subpath))) {
            throw invalid("the subpath names no directory of a source of kind '%s'".formatted(kind.wire()));
        }
        if (kind.statesReleaseUrl() && releaseUrl == null) {
            throw KitRefusal.of(KitRefusal.Reason.RELEASE_URL_MISSING,
                    "a source of kind '%s' states a release URL or an explicit none".formatted(kind.wire()));
        }
        if (!kind.statesReleaseUrl() && releaseUrl != null) {
            throw invalid("a source of kind '%s' has no release URL".formatted(kind.wire()));
        }
    }

    private static KitRefusal invalid(String detail) {
        return KitRefusal.of(KitRefusal.Reason.SOURCE_INVALID, detail);
    }

    static boolean isTemplateRef(String location) {
        try {
            return TemplateRef.parse(location).text().equals(location);
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    /** @return the directory of the item in the source; empty for its root */
    public Optional<String> subpathValue() {
        return Optional.ofNullable(subpath);
    }

    /** @return the address that announces the source's releases; empty where there is none */
    public Optional<URI> releaseUrlValue() {
        return Optional.ofNullable(releaseUrl).flatMap(KitReleaseUrl::value);
    }

    /** @return the source at its pin as an operator reads it: {@code <location>@<pin>}, a checkout with its prefix */
    public String text() {
        return (kind == KitSourceKind.CHECKOUT ? "checkout:" : "") + location + "@" + pin;
    }
}
