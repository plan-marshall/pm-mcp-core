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
 * The task protocol unit {@code worker-task}: offers, acknowledgement, leases and fencing, task outcomes and re-offers.
 * The operator's pause and start of a plan's activity live here too.
 * <p>
 * Specification: {@code doc/specification/model-work/02-task-protocol.adoc}, and
 * {@code doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc} for the pause and start.
 */
@NullMarked
package de.planmarshall.workflow.task;

import org.jspecify.annotations.NullMarked;
