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

import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What one catalogue contributes to the one mechanism (Domain Extensions § One Mechanism): its name, its key member,
 * the members a team file may set, the host-deciding members whose level file is sealed by an HMAC sidecar, its merge
 * mode, the levels it has, its implementation member and the closed compiled set of implementation ids, and its
 * validator.
 * <p>
 * Every member that is not in {@link #teamSettableMembers()} is operator-only, so a new member cannot default to
 * team-settable.
 *
 * @param catalogue            the catalogue's name, the file stem of its level files
 * @param keyMember            the member that carries the record key
 * @param teamSettableMembers  the selection members a team file may set; every other member is operator-only
 * @param sealedMembers        the operator-only members deciding what runs on the host or where data goes; a level
 *                             file that holds one of them carries an HMAC sidecar
 * @param mergeMode            the merge mode of the catalogue
 * @param levels               the levels the catalogue has
 * @param refuseDuplicateKeys  whether a key repeated inside one level's records is refused at its first repetition
 * @param implementationMember the member naming a compiled implementation, or {@code null} when the catalogue has none
 * @param implementations      the closed compiled set of implementation ids
 * @param validator            the validator of the effective record
 * @since 0.1
 */
@Builder
public record CatalogueDescriptor(String catalogue, String keyMember, Set<String> teamSettableMembers,
Set<String> sealedMembers, MergeMode mergeMode, Set<CatalogueLevel> levels, boolean refuseDuplicateKeys,
@Nullable String implementationMember, Set<String> implementations, CatalogueValidator validator) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public CatalogueDescriptor {
        Objects.requireNonNull(catalogue, "catalogue");
        Objects.requireNonNull(keyMember, "keyMember");
        teamSettableMembers = Set.copyOf(Objects.requireNonNull(teamSettableMembers, "teamSettableMembers"));
        sealedMembers = Set.copyOf(Objects.requireNonNull(sealedMembers, "sealedMembers"));
        Objects.requireNonNull(mergeMode, "mergeMode");
        levels = Set.copyOf(Objects.requireNonNull(levels, "levels"));
        implementations = Set.copyOf(Objects.requireNonNull(implementations, "implementations"));
        Objects.requireNonNull(validator, "validator");
        if (!catalogue.matches("[a-z0-9][a-z0-9-]{0,63}")) {
            throw new IllegalArgumentException("The catalogue name is not a file stem: " + catalogue);
        }
    }

    /** How a level entry combines with the record of the level below. */
    public enum MergeMode {

        /** Replace the top-level members the entry names; arrays and objects are replaced whole. */
        PATCH("patch"),

        /** Replace the whole record of the key. */
        REPLACE("replace");

        private final String wireName;

        MergeMode(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the merge mode in the specification */
        public String wireName() {
            return wireName;
        }
    }
}
