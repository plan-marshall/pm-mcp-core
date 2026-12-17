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

import de.planmarshall.core.profile.JsonNode;

/**
 * One effective record of a catalogue (Domain Extensions § Merge, Switch-Off and Provenance): its key, whether it is
 * switched on, its effective top-level members, the level every member comes from and the levels that changed it.
 *
 * @param key           the record's key
 * @param enabled       whether the record is switched on
 * @param members       the effective top-level members
 * @param memberLevels  the level every effective member comes from
 * @param changedLevels the levels that changed the record
 * @since 0.1
 */
@Builder
public record EffectiveRecord(String key, boolean enabled, Map<String, JsonNode> members,
Map<String, CatalogueLevel> memberLevels, Set<CatalogueLevel> changedLevels) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public EffectiveRecord {
        Objects.requireNonNull(key, "key");
        members = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(members, "members")));
        memberLevels = Map.copyOf(Objects.requireNonNull(memberLevels, "memberLevels"));
        changedLevels = Set.copyOf(Objects.requireNonNull(changedLevels, "changedLevels"));
    }

    /**
     * @param member a member name
     * @return the level the member comes from, or empty when the record has no such member
     */
    public Optional<CatalogueLevel> levelOf(String member) {
        return Optional.ofNullable(memberLevels.get(member));
    }
}
