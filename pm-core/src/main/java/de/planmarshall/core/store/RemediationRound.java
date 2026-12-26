/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;

import de.planmarshall.core.findings.RemediationClass;

/**
 * The remediation class and round a fix belongs to: the shape of a finding's {@code introduced_by} without its
 * {@code commit_sha}, which is the member of the record that carries the round (Store Schemas § Fix Attribution,
 * PM-WF-7).
 * <p>
 * The round is the fix charge of the class in the plan's policy counter, counted from 1 and never reset, so a class and
 * a round name one remediation round of a plan.
 *
 * @param remediationClass the remediation class of the fix
 * @param round            the round of the class, at least 1
 * @since 0.1
 */
public record RemediationRound(RemediationClass remediationClass, int round) {

    /**
     * @throws NullPointerException     if the class is {@code null}
     * @throws IllegalArgumentException if the round is below 1
     */
    public RemediationRound {
        Objects.requireNonNull(remediationClass, "remediation_class");
        if (round < 1) {
            throw new IllegalArgumentException("'remediation.round' must be at least 1: " + round);
        }
    }
}
