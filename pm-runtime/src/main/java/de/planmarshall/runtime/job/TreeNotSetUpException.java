/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.io.Serial;
import java.nio.file.Path;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord.Fate;

/**
 * A worker is not started because its new working tree could not be set up (Job Runtime Specification § What else a new
 * tree needs). A type of its own lets the supervisor count this as a start failure of the role, with the end of the log
 * of the failed job as its cause; it is never a task of the model.
 *
 * @since 0.1
 */
public final class TreeNotSetUpException extends IllegalStateException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** How much of the output the message repeats; the log of the job has all of it. */
    private static final int OUTPUT_END = 2000;

    /**
     * @param tree   the working tree
     * @param job    the job that failed there
     * @param fate   its fate
     * @param output its output, of which the message has the end
     */
    public TreeNotSetUpException(Path tree, JobId job, Fate fate, String output) {
        super("The working tree %s could not be set up, %s ended %s:%n%s".formatted(tree, job,
                fate.wireName(), output.substring(Math.max(0, output.length() - OUTPUT_END))));
    }
}
