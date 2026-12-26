/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.testing;

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;

import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.EpicQueueRowPort;
import de.planmarshall.core.spi.PlanLocationPort;

/**
 * The EasyMock doubles of the ports the start's re-check asks (ADR 026: a factory that returns an EasyMock mock is not
 * a hand-written double). The ports have no default in the production code, because one that finds nothing would admit
 * every start.
 *
 * @since 0.1
 */
@UtilityClass
public final class StartPortDoubles {

    /**
     * @return a location port of a project without plans: every id is free
     */
    public static PlanLocationPort everyIdFree() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate(anyString())).andStubReturn(PlanLocationPort.Location.FREE);
        replay(location);
        return location;
    }

    /**
     * @return a queue-row port of a project whose epics have no unfinished row
     */
    public static EpicQueueRowPort noRows() {
        EpicQueueRowPort rows = createMock(EpicQueueRowPort.class);
        expect(rows.nonTerminalPlanIds()).andStubReturn(Set.of());
        replay(rows);
        return rows;
    }
}
