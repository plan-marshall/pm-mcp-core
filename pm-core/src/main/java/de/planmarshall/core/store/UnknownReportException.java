/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.Serial;
import java.util.Objects;

/**
 * The refusal of a read act on a report the journal does not hold (PM-WF-21, Store Schemas § Report Journal): an
 * unchecked exception of its own that carries the unknown report id, distinct from the {@link IllegalArgumentException}
 * a malformed argument raises, so a caller can tell "no such report" from "bad argument".
 *
 * @since 0.1
 */
public final class UnknownReportException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient ReportId reportId;

    /**
     * @param reportId the report id the journal does not hold
     * @throws NullPointerException if the report id is {@code null}
     */
    public UnknownReportException(ReportId reportId) {
        super("The report is not in the journal: " + Objects.requireNonNull(reportId, "reportId").value());
        this.reportId = reportId;
    }

    /** @return the report id the journal does not hold */
    public ReportId reportId() {
        return reportId;
    }
}
