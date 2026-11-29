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
 * The shared routing helper of the repository's {@code @ModuleDispatcher} HTTP tests (PLAN-V2-204): one
 * {@link de.planmarshall.core.testing.routing.Routing} per test instance holds the answers that carry generated data,
 * depend on the request or page, keyed by method and request target, and records the requests the client sent.
 * <p>
 * A static answer is not routed here: it goes through {@code @MockResponseConfig} on the test class (ADR 017). The
 * package lives in the test source tree and is published with the {@code tests} classifier only, so every module of the
 * product can use it, {@code pm-runtime} included.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.core.testing.routing;

import org.jspecify.annotations.NullMarked;
