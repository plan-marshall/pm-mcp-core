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

import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;

import de.planmarshall.core.store.JobId;

/**
 * The start of a worker failed because the ignored secret files of its projects cannot be listed: the worker would read
 * files nobody named, so it is not started (Job Runtime Specification § Worker Read Set, _Ignored secret files are
 * withheld_). A type of its own lets the supervisor count this failure as a start failure of the role, with its cause.
 *
 * @since 0.1
 */
public final class WithheldFilesUnlistedException extends UncheckedIOException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param jobId the worker's job
     * @param cause why the files cannot be listed
     * @throws NullPointerException if the cause is {@code null}
     */
    public WithheldFilesUnlistedException(JobId jobId, IOException cause) {
        super("The ignored secret files of worker job %s cannot be listed: %s".formatted(jobId, cause.getMessage()),
                cause);
    }
}
