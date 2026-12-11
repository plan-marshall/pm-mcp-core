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
 * The outcome of one Axis-C resolver invocation (Domain Extensions § Edge Derivation Merge, rule 8; § Sealed Java
 * Interfaces for Axes A–D).
 * <p>
 * {@link #RAN} is the only status whose result may carry edges, and zero edges from it is a measured scan.
 * {@link #NOT_RUN}, {@link #NOT_DISPATCHED} and {@link #ERROR} each carry zero edges with their reason or diagnostic,
 * so "the scan found nothing" is never confused with "the resolver did not run" (PM-WATCH-EXT-5, PM-WATCH-EXT-42).
 *
 * @since 0.1
 */
public enum ResolverStatus {

    /** The resolver ran; its result carries the edges it derived, and zero edges is a measured result. */
    RAN,

    /** The resolver was dispatched and could not execute; its {@link NonRunReason} states why. */
    NOT_RUN,

    /** The resolver was disabled by the machine-local binding and was never invoked. */
    NOT_DISPATCHED,

    /** The resolver was dispatched and threw {@link ResolverException}; the merge reports the sanitised failure. */
    ERROR
}
