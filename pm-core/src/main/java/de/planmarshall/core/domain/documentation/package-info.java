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
 * The compiled documentation domain verbs of the {@code documentation} domain: the AsciiDoc link checker
 * ({@link de.planmarshall.core.domain.documentation.AsciidocLinkChecker}), the house-rule formatter
 * ({@link de.planmarshall.core.domain.documentation.AsciidocFormatter}), the enrolled {@code asciidoctor} invocation
 * ({@link de.planmarshall.core.domain.documentation.AsciidoctorInvocation}) and its diagnostics parser
 * ({@link de.planmarshall.core.domain.documentation.AsciidoctorDiagnostics}).
 * <p>
 * A verb reports findings in the closed five-member {@link de.planmarshall.core.domain.documentation.DocumentFinding}
 * and ends in the closed {@link de.planmarshall.core.domain.documentation.DocumentVerbOutcome}. A verb behind an
 * unavailable host tool reports {@code capability_missing} and never a synthetic pass.
 * <p>
 * Specification: {@code doc/specification/domain-extensions/01-four-axis-architecture.adoc#documentation-domain-verbs};
 * developer guide: {@code pm-core/doc/developer/core-domain.adoc}; ADR
 * {@code pm-core/doc/adr/core-domain/006-the-documentation-verbs-and-their-finding-shape.adoc}.
 */
@NullMarked
package de.planmarshall.core.domain.documentation;

import org.jspecify.annotations.NullMarked;
