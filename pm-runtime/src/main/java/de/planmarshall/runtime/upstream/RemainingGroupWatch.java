/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import de.cuioss.tools.logging.CuiLogger;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import lombok.experimental.UtilityClass;

import de.planmarshall.runtime.job.TerminationProtocol;

/**
 * Watches a process group the pool could not end until no process of it is left, so the pool forgets the group soon
 * after it is gone: a drain does not wait for it, and no later pass signals its id, which the kernel may give to
 * another group (ADR runtime-upstream/008). The watch only probes; ending the group is the passes'.
 */
@UtilityClass
class RemainingGroupWatch {

    private static final CuiLogger LOGGER = new CuiLogger(RemainingGroupWatch.class);

    /** How often a group whose leader exited is probed. */
    static final Duration PROBE_INTERVAL = Duration.ofMillis(200);

    /**
     * Watches on a virtual thread of its own. A probe that fails says nothing about the group and is repeated.
     *
     * @param process     the leader of the group
     * @param termination the termination protocol of the group
     * @param tracked     whether the group is still tracked; the watch ends when it is not
     * @param forget      gives the group up; called when neither the leader nor a member lives, again after the next
     *                    probe while the group stays tracked
     */
    static void start(Process process, TerminationProtocol termination, BooleanSupplier tracked, Runnable forget) {
        Thread.ofVirtual().name("upstream-group-watch-" + process.pid())
                .start(() -> watch(process, termination, tracked, forget));
    }

    private static void watch(Process process, TerminationProtocol termination, BooleanSupplier tracked,
            Runnable forget) {
        try {
            process.waitFor();
            while (tracked.getAsBoolean()) {
                if (gone(process.pid(), termination)) {
                    forget.run();
                }
                Thread.sleep(PROBE_INTERVAL);
            }
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    // the signalling primitive may fail any runtime way; the fault that left the group behind often lasts a moment
    @SuppressWarnings("java:S1181")
    private static boolean gone(long group, TerminationProtocol termination) {
        try {
            return !termination.groupAlive(group);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.debug(failure, "The process group %s could not be probed, it is asked for again", group);
            return false;
        }
    }
}
