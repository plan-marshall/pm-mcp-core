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
 * The runtime's metrics as code: the closed catalogue of the figures the operator reads, the recording of each figure
 * where its owner records it, the models' hourly windows, the snapshot of the figures at one instant and the feed of the
 * figures that changed.
 * <p>
 * The seam the recorder records into is {@link de.planmarshall.core.config.MetricsRegistry} of {@code pm-core}: a
 * plain-Java port that names no metrics library. The Micrometer registry behind it is the assembly's
 * ({@code pm-mcp-server} of {@code plan-marshall-mcp}), so this package records into an
 * {@link de.planmarshall.core.config.InMemoryMetricsRegistry} and never names a library type (ADR
 * {@code core-config/011}, ADR {@code runtime-metrics/001}).
 * <p>
 * The figures are those of the Runtime Lifecycle Specification § The Runtime's Metrics, their labels from the closed set
 * {@code project}, {@code role}, {@code harness}, {@code model}, {@code kind} and {@code state}. A figure whose owner has
 * not landed yet reads {@code unavailable}, never {@code 0}.
 * <p>
 * Specification: {@code doc/specification/runtime-lifecycle/03-runtime-metrics.adoc}.
 */
@NullMarked
package de.planmarshall.runtime.metrics;

import org.jspecify.annotations.NullMarked;
