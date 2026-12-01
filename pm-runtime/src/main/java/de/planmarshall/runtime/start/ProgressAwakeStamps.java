/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.ProgressAwakeClock;
import de.planmarshall.core.store.JournalScopeType;

/**
 * The in-memory awake-clock stamps of the scopes a runtime watches: the {@link ProgressAwakeClock} the workflow engine
 * writes and the stalled-scope detection reads (PM-ARCH-7, Runtime Lifecycle Specification, Clock Gap).
 * <p>
 * The stamp is process-local and never persisted; the assembly wires one instance into the engine and the detector, so
 * the detector counts awake time from the scope's progress instead of the persisted wall instant. A runtime instance
 * that is not wired keeps its own stamps empty and falls back to the wall instant.
 *
 * @since 0.1
 */
public final class ProgressAwakeStamps implements ProgressAwakeClock {

    private final Map<String, Long> stamps = new ConcurrentHashMap<>();

    @Override
    public void progressed(String projectId, JournalScopeType scopeType, @Nullable String scopeId, long awakeNanos) {
        stamps.put(key(projectId, scopeType, scopeId), awakeNanos);
    }

    @Override
    public OptionalLong lastAwake(String projectId, JournalScopeType scopeType, @Nullable String scopeId) {
        var stamp = stamps.get(key(projectId, scopeType, scopeId));
        return stamp == null ? OptionalLong.empty() : OptionalLong.of(stamp);
    }

    private static String key(String projectId, JournalScopeType scopeType, @Nullable String scopeId) {
        return projectId + "/" + scopeType.wireName() + "/" + (scopeId == null ? "" : scopeId);
    }
}
