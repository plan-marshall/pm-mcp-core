/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

/**
 * Why an Axis-C resolver did not run (Domain Extensions § Edge Derivation Merge, rules 1, 4 and 8).
 * <p>
 * The reasons are the specification's closed set: an explicit non-run report names one of them, so a resolver that
 * could not execute never returns an empty edge list that reads like a clean scan.
 *
 * @since 0.1
 */
public enum NonRunReason {

    /** The resolver ran, or the status carries no non-run reason. */
    NONE,

    /** The resolver's prerequisite is absent, for example the language server of {@code lsp} or the project script. */
    ABSENT,

    /** The resolver's prerequisite exists and could not start. */
    FAILED_TO_START,

    /** The resolver's prerequisite started and ran out of time. */
    TIMEOUT,

    /** The resolver cannot serve this workspace, for example a build system whose discovery job cannot supply edges. */
    UNSUPPORTED,

    /** The machine-local binding disabled the resolver, so it was never invoked. */
    DISABLED
}
