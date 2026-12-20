/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit.fixtures;

import lombok.experimental.UtilityClass;

import de.planmarshall.runtime.kit.ArchiveFetcher;
import de.planmarshall.runtime.kit.ReleaseLookup;
import de.planmarshall.runtime.kit.SourceCredential;

/**
 * Matched control of the kit-caller guard: the intake's own caller, in the kit package, is allowed to reference the kit
 * fetcher.
 */
@UtilityClass
public class IntakeCallerFixture {

    /**
     * @return a fetcher as the intake's operator-act path would construct it
     */
    public static ArchiveFetcher fetcher() {
        return new ArchiveFetcher(SourceCredential.none());
    }

    /**
     * @return a release lookup as the intake's operator-act path would construct it
     */
    public static ReleaseLookup lookup() {
        return new ReleaseLookup(SourceCredential.none());
    }
}
