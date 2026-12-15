/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

import java.util.List;
import java.util.Objects;

/**
 * The closed outcome of a documentation domain verb (Domain Extensions § Documentation Domain Verbs): a completed
 * check with its findings, a non-zero tool exit without a parsable diagnostic line, or an unavailable host tool.
 * <p>
 * A verb behind an unavailable host tool reports {@link CapabilityMissing} and never a synthetic pass.
 *
 * @since 0.1
 */
public sealed interface DocumentVerbOutcome
        permits DocumentVerbOutcome.Findings, DocumentVerbOutcome.FailedUnparsed, DocumentVerbOutcome.CapabilityMissing {

    /**
     * A verb that completed with the findings it measured; an empty list is a measured clean result.
     *
     * @param findings the findings, in the order the verb measured them
     * @since 0.1
     */
    record Findings(List<DocumentFinding> findings) implements DocumentVerbOutcome {

        /** @throws NullPointerException if the list is {@code null} */
        public Findings {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }
    }

    /**
     * A tool that exited non-zero without a parsable diagnostic line; never a pass.
     *
     * @param detail what the verb could not parse
     * @since 0.1
     */
    record FailedUnparsed(String detail) implements DocumentVerbOutcome {

        /** @throws NullPointerException if the detail is {@code null} */
        public FailedUnparsed {
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * An enrolled host tool or its interpreter is unavailable, with the detail naming the operator enrolment act.
     *
     * @param detail what is missing and how to enrol it
     * @since 0.1
     */
    record CapabilityMissing(String detail) implements DocumentVerbOutcome {

        /** @throws NullPointerException if the detail is {@code null} */
        public CapabilityMissing {
            Objects.requireNonNull(detail, "detail");
        }
    }
}
