/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.List;
import java.util.Optional;

import lombok.experimental.UtilityClass;

/**
 * The names of the shared operator settings: the members {@code $defs/settings} of {@code local-config.schema.json}
 * declares, which {@code local-config.json} holds at its root and {@code machine-config.json} holds as the members of
 * {@code project_defaults} (Store Schemas § Operator Local Configuration, _Shared keys_).
 * <p>
 * This is the one list of the names: every reader of {@code project_defaults} that refuses an undeclared member takes
 * them from here, and {@code SharedSettingsSchemaParityTest} holds the list against the schema. The object is closed
 * in {@code machine-config.schema.json} ({@code unevaluatedProperties: false}), so a member that is not in the list,
 * a misspelled one above all, makes the file invalid.
 *
 * @since 0.1
 */
@UtilityClass
public class SharedSettings {

    /** The member of {@code machine-config.json} that holds the machine's value of the shared settings. */
    public static final String PROJECT_DEFAULTS = "project_defaults";

    private static final List<String> MEMBERS = List.of("commit_identity", "epic", "qualification", "commit_trailer",
            "envelope_budget_tokens", "derivation_resolvers", "retention");

    /** @return the names of the shared settings, in the order the schema declares them */
    public static List<String> members() {
        return MEMBERS;
    }

    /**
     * Says why a member of {@code project_defaults} is refused, in the words every reader of the object uses.
     *
     * @param member the name of a member of {@code project_defaults}
     * @return the refusal that names the member and the declared ones; empty for a declared member
     * @throws NullPointerException if the member is {@code null}
     */
    public static Optional<String> refusalOf(String member) {
        return MEMBERS.contains(member) ? Optional.empty()
                : Optional.of("'%s' declares the undeclared member '%s'; its members are %s"
                        .formatted(PROJECT_DEFAULTS, member, String.join(", ", MEMBERS)));
    }
}
