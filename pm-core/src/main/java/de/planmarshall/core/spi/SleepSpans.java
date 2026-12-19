/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.store.SleepSpan;

/**
 * The port through which the workflow engine reads the sleep spans the runtime observed (Runtime Lifecycle
 * Specification § Clock Gap; ADR {@code core-store/108}): the spans are wired by the assembly from {@code pm-runtime}'s
 * {@code SleepSpanObserver}. The port is declared in the foundation because {@code pm-workflow} may not depend on
 * {@code pm-runtime}. An absent source answers no spans.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface SleepSpans {

    /** An absent source: no sleep span was observed. */
    SleepSpans NONE = List::of;

    /**
     * @return the kept sleep spans, in time order; empty when none was observed
     */
    List<SleepSpan> spans();
}
