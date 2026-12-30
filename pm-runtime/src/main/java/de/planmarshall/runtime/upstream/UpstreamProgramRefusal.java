/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import de.planmarshall.core.catalogue.TemplateRef;

/**
 * The port through which a {@code program_unverified} refusal of a local upstream server reaches the kit registry (Job
 * Runtime § Local Upstream MCP Servers): {@code runtime.upstream} knows no kit item and does not depend on
 * {@code runtime.kit}; the kit implements this port and refuses every registered item of the template and pin.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface UpstreamProgramRefusal {

    /** A port for a caller without a kit registry. */
    UpstreamProgramRefusal NONE = (reference, recordedPin) -> {
    };

    /**
     * @param reference    the template reference of the refused server
     * @param recordedPin  the pin the kit item recorded at its intake
     */
    void programUnverified(TemplateRef reference, String recordedPin);
}
