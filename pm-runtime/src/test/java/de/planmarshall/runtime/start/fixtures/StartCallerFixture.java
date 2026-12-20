/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start.fixtures;

import lombok.experimental.UtilityClass;

import de.planmarshall.runtime.kit.ArchiveFetcher;
import de.planmarshall.runtime.kit.ReleaseLookup;
import de.planmarshall.runtime.kit.SourceCredential;

/**
 * Control of the kit-caller guard: a start-up class that references the kit fetcher, which the guard must refuse.
 */
@UtilityClass
public class StartCallerFixture {

    /**
     * @return a fetcher from a class outside the operator-act path
     */
    public static ArchiveFetcher fetcher() {
        return new ArchiveFetcher(SourceCredential.none());
    }

    /**
     * @return a release lookup from a class outside the operator-act path
     */
    public static ReleaseLookup lookup() {
        return new ReleaseLookup(SourceCredential.none());
    }
}
