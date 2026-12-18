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
 * The landing outcome shared by the epic landing and the short landings: a landing is stamped from the provider's
 * observed pull-request state, never from a merge command's return value or exit code.
 * <p>
 * Specification: {@code doc/specification/model-work/08-epic-coordination.adoc} (Epic Landing, item 6).
 */
@NullMarked
package de.planmarshall.workflow.land;

import org.jspecify.annotations.NullMarked;
