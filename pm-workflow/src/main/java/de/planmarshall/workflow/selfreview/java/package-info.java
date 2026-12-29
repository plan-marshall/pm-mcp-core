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
 * The self-review surfacer of the Java domain (PM-EXT-5).
 *
 * <p>
 * {@link de.planmarshall.workflow.selfreview.java.JavaTokens} is the one reader of Java text in this module: the clone
 * detection of the finalize step and the detectors here work on its tokens, so a comment or a string is never taken for
 * code. {@code JavaSource} finds the types and members in the tokens, {@code GuardConstructs} the
 * guards, and {@code CodePlace} the branches they lie in.
 *
 * <p>
 * {@link de.planmarshall.workflow.selfreview.java.JavaSurfacer} holds the detectors: the removed guard, the pair of
 * guards that differ in strength, the literal set that restates a declared one, the public parameter nothing checks,
 * and the Javadoc that stayed while its method changed.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.workflow.selfreview.java;

import org.jspecify.annotations.NullMarked;
