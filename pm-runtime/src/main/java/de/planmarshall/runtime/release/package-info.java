/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The release of a project (PM-MIG-5): the operator's act that ends every plan, epic, pending entry and onboarding of a
 * project, records itself in the enrolment and leaves the lifecycle closed until the project is enrolled again.
 * <p>
 * {@link de.planmarshall.runtime.release.ProjectRelease} holds the order of the act and its resume,
 * {@link de.planmarshall.runtime.release.ReleaseEnds} ends the plans and epics, and
 * {@link de.planmarshall.runtime.release.ReleaseEntries} ends the pending entries and the onboarding and setup runs.
 * What belongs to the engine is reached through ports of {@code de.planmarshall.core.spi} alone.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.runtime.release;

import org.jspecify.annotations.NullMarked;
