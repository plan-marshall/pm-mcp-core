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
 * The plan-domain primitive logic of the starts and chat states: pure fact functions and store helpers over the ports
 * of {@code pm-core}, which the assembly wraps and registers as primitives.
 * <p>
 * Specification: {@code doc/specification/workflow-dsl/05-primitives.adoc}.
 */
@NullMarked
package de.planmarshall.workflow.primitive;

import org.jspecify.annotations.NullMarked;
