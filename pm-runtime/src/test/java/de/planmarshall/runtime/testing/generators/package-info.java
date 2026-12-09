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
 * The typed generators of the {@code pm-runtime} test artifact (PLAN-V2-107), beside the {@code TestBases} the
 * assembly already reuses: the twelve factory methods of
 * {@link de.planmarshall.runtime.testing.generators.RuntimeGenerators}, each returning one
 * {@link de.cuioss.test.generator.TypedGenerator TypedGenerator} — resolved skills, words and short words, versions,
 * plan, project, job, queue-task and question ids, SHA-256 digests, HMAC keys and the exit codes of a failed process.
 * <p>
 * The package lives in the test source tree, so it is published with the {@code tests} classifier only. The artifact's
 * hand-written doubles ({@code FakeBus}, {@code FakeSecretService}, {@code FakePmExec}) are the closed list of ADR
 * 026: PLAN-V2-106 and PLAN-V2-136 replaced every other fake of these tests by an EasyMock double and kept these three
 * by decision.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.runtime.testing.generators;

import org.jspecify.annotations.NullMarked;
