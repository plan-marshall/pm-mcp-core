/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonNode;

/**
 * One effective record of a catalogue (Domain Extensions § Merge, Switch-Off and Provenance): its key, whether it is
 * switched on, its effective top-level members, the level every member comes from, the levels that changed it and,
 * for a member a level set above another level, the value of the level below.
 * <p>
 * In a catalogue of the merge mode {@code replace} a level's record takes the place of the whole record below it, so
 * {@link #overridden()} holds every member of the replaced record: one that is also among {@link #members()} was set
 * again, and one that is not was dropped by the replacement.
 *
 * @param key           the record's key
 * @param enabled       whether the record is switched on
 * @param members       the effective top-level members
 * @param memberLevels  the level every effective member comes from
 * @param changedLevels the levels that changed the record
 * @param overridden    by member name, the value the level below gave a member that a level set above it;
 *                      {@code null} is read as none
 * @since 0.1
 */
@Builder
public record EffectiveRecord(String key, boolean enabled, Map<String, JsonNode> members,
Map<String, CatalogueLevel> memberLevels, Set<CatalogueLevel> changedLevels,
@Nullable Map<String, JsonNode> overridden) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public EffectiveRecord {
        Objects.requireNonNull(key, "key");
        members = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(members, "members")));
        memberLevels = Map.copyOf(Objects.requireNonNull(memberLevels, "memberLevels"));
        changedLevels = Set.copyOf(Objects.requireNonNull(changedLevels, "changedLevels"));
        overridden = overridden == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(overridden));
    }

    /**
     * @param member a member name
     * @return the value the level below gave the member, or empty when no level set it above another
     */
    public Optional<JsonNode> overrides(String member) {
        return Optional.ofNullable(Objects.requireNonNull(overridden, "overridden").get(member));
    }

    /**
     * @param member a member name
     * @return the level the member comes from, or empty when the record has no such member
     */
    public Optional<CatalogueLevel> levelOf(String member) {
        return Optional.ofNullable(memberLevels.get(member));
    }
}
