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
import lombok.Builder;

/**
 * A skill of the bound set (PM-SKILL-6).
 *
 * @param item       the item
 * @param uri        the URI the skill is served under, {@code skill://pm/.../SKILL.md}
 * @param digest     the digest of the skill's content
 * @param reference  whether the skill is looked up ({@code use: reference}) instead of followed; a task gets its section
 *                   index only
 * @param textBytes  the UTF-8 bytes of the rendered skill
 * @param indexBytes the UTF-8 bytes of the skill's section index
 * @since 0.1
 */
@Builder
public record BoundSkill(KitItem item, String uri, String digest, boolean reference, long textBytes,
long indexBytes) implements BoundItem {

    private static final String URI_PREFIX = "skill://pm/";

    private static final String URI_SUFFIX = "/SKILL.md";

    /**
     * @throws NullPointerException     if the item, the URI or the digest is {@code null}
     * @throws IllegalArgumentException if the URI is no skill URI or a byte count is negative
     */
    public BoundSkill {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(digest, "digest");
        if (!uri.startsWith(URI_PREFIX) || !uri.endsWith(URI_SUFFIX)) {
            throw new IllegalArgumentException("Not a skill URI: " + uri);
        }
        if (textBytes < 0 || indexBytes < 0) {
            throw new IllegalArgumentException("The skill '%s' has a negative byte count".formatted(item.id()));
        }
    }

    /** @return the bytes the skill counts against the task kit bound: its index for a reference, else its text */
    public long countedBytes() {
        return reference ? indexBytes : textBytes;
    }
}
