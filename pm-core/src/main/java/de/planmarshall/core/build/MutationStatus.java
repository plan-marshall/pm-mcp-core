/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

/**
 * The closed outcome of one mutant in a parsed mutation report (Job Runtime § Native Mutation Report Parsers): the
 * status table of the specification decides each tool status, and a status that does not fit or carries no outcome is a
 * refusal of the whole report.
 *
 * @since 0.1
 */
public enum MutationStatus {

    /** The mutant's tests ran and failed: the mutant is detected. */
    KILLED,

    /** The mutant's tests ran and passed: a surviving mutant with reason {@code survived}. */
    SURVIVED,

    /** No test reaches the mutant: a surviving mutant with reason {@code no_coverage}. */
    NO_COVERAGE,

    /** The mutant's run timed out: never counted as killed, although the tool's own score counts it so. */
    TIMED_OUT,

    /** The tool ignored the mutant: an exclusion naming the report's reason or the status alone. */
    IGNORED,

    /** The mutant did not compile, failed at run time or hit a memory error of its run: not viable for its unit. */
    NON_VIABLE
}
