/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import de.planmarshall.core.queue.ActivityEntry;

/**
 * Turns the refused destinations of one worker generation's egress proxy into bounded activity entries (Job Runtime §
 * Worker Egress Proxy): one entry per distinct destination per generation. A destination passed by the proxy may be a
 * request-line token of up to 8 KiB with a line break, while {@link ActivityEntry.Egress} admits 3 to 259 characters
 * and no line break; the shaping happens before the entry is built.
 *
 * @since 0.1
 */
public final class WorkerEgressActivity implements Consumer<String> {

    /** The shortest destination {@link ActivityEntry.Egress} admits. */
    static final int MIN_DESTINATION = 3;

    /** The longest destination {@link ActivityEntry.Egress} admits. */
    static final int MAX_DESTINATION = 259;

    private final String generationId;
    private final Consumer<ActivityEntry.Egress> sink;
    private final Set<String> recorded = ConcurrentHashMap.newKeySet();

    /**
     * @param generationId the worker generation
     * @param sink         where each distinct refused destination becomes an activity entry
     */
    public WorkerEgressActivity(String generationId, Consumer<ActivityEntry.Egress> sink) {
        this.generationId = Objects.requireNonNull(generationId, "generationId");
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    /**
     * Shapes a destination for the activity journal: control characters including line breaks become {@code ?}, the
     * value is cut to at most 259 characters and padded to at least 3.
     *
     * @param destination the requested destination
     * @return one bounded, single-line destination
     */
    public static String shape(String destination) {
        Objects.requireNonNull(destination, "destination");
        var shaped = new StringBuilder(destination.length());
        for (var index = 0; index < destination.length(); index++) {
            var character = destination.charAt(index);
            shaped.append(Character.isISOControl(character) ? '?' : character);
        }
        var value = shaped.length() > MAX_DESTINATION ? shaped.substring(0, MAX_DESTINATION) : shaped.toString();
        var padded = new StringBuilder(value);
        while (padded.length() < MIN_DESTINATION) {
            padded.append('?');
        }
        return padded.toString();
    }

    /**
     * Records one refused destination of the generation, once per distinct shaped destination.
     *
     * @param destination the requested destination
     */
    @Override
    public void accept(String destination) {
        var key = shape(destination);
        if (recorded.add(key)) {
            try {
                sink.accept(new ActivityEntry.Egress(key));
            }
            /*TODO: Catch specific not RuntimeException. Suppress: // cui-rewrite:disable InvalidExceptionUsageRecipe*/
            catch (RuntimeException | Error failure) {
                recorded.remove(key);
                throw failure;
            }
        }
    }

    /** @return the generation the producer records for */
    public String generationId() {
        return generationId;
    }
}
