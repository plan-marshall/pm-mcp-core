/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

/**
 * The activatable execution profiles of a domain (Domain Extensions § Declarative Domain Descriptor Schema,
 * {@code activate_profiles}).
 * <p>
 * The set is closed and is the schema's {@code activatableProfile} enum. {@code core} is deliberately absent: it is
 * merged into every profile and is never activated on its own, so no rule and no {@code minimal_profiles} entry can
 * name it. The {@code verification} task profile is absent for the same reason: a verification task resolves the
 * universal core skill alone ({@link SkillLoadingAxis#verificationSkills()}).
 *
 * @since 0.1
 */
public enum ActivatableProfile {

    /** The implementation profile. */
    IMPLEMENTATION("implementation"),
    /** The module-testing profile. */
    MODULE_TESTING("module_testing"),
    /** The integration-testing profile. */
    INTEGRATION_TESTING("integration_testing"),
    /** The quality profile. */
    QUALITY("quality"),
    /** The focused security profile. */
    SECURITY("security"),
    /** The documentation profile. */
    DOCUMENTATION("documentation");

    private final String wire;

    ActivatableProfile(String wire) {
        this.wire = wire;
    }

    /** @return the profile as the descriptor and the schema spell it */
    public String wire() {
        return wire;
    }
}
