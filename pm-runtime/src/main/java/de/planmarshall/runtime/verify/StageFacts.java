/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The facts the runtime measured of one stage job, as the stage table's rows require them (PM-CLIENT-5, Harness Profiles §
 * Profile Verification; ADR runtime-worker/032).
 * <p>
 * A fact lives here only when the runtime measured it: the exit code and the terminating signal from the job's own
 * record, whether the worker exited on the {@code SIGTERM} the runtime sent in a held wait, whether a relay and its
 * descendants survived the end, the names the harness added to the child's environment compared with the environment the
 * runtime composed, the activity kinds and usage figures the runtime read from the job's own output stream, and the
 * settings timeout the runtime measured from the provider's stream. A fact the runtime did not measure stays
 * {@code null}, and the stage's verdict then fails or is {@code not_run}: a value a model printed in its report block is
 * never read as a measurement. The block can only lower a verdict, never raise it.
 *
 * @param exitCode                the exit code the runtime observed; {@code null} when it observed none
 * @param signal                  the signal that ended the job, as the runtime observed it; {@code null} when none did
 * @param sigtermExitedInHeldWait whether the worker exited on the {@code SIGTERM} the runtime sent during a held wait;
 *                                {@code null} when the runtime sent none
 * @param relayLeft               whether the worker left a relay or a descendant behind; {@code null} when the runtime
 *                                could not observe the process group's end
 * @param resultParsed            whether the runtime read a structured result out of the worker's own output
 * @param everyLineDeclaredFormat whether every output line had the draft's declared format; {@code null} when the
 *                                runtime could not read the stream
 * @param environmentNames        the names the harness added to the child's environment; {@code null} when the runtime
 *                                could not compare the two environments
 * @param eventKinds              the activity kinds the runtime read from the job's own stream; {@code null} when no
 *                                stream was read
 * @param usageFigures            the usage figures the runtime read through the draft's pointers; {@code null} when it
 *                                read none
 * @param pointerResolved         whether every declared usage pointer resolved in the stream; {@code null} when the
 *                                runtime read no usage
 * @param settingsTimeoutMillis   the timeout the runtime measured in the provider's stream; {@code null} when it
 *                                measured none
 * @since 0.1
 */
@Builder
public record StageFacts(@Nullable Long exitCode, @Nullable String signal, @Nullable Boolean sigtermExitedInHeldWait,
@Nullable Boolean relayLeft, boolean resultParsed, @Nullable Boolean everyLineDeclaredFormat,
@Nullable Set<String> environmentNames, @Nullable Set<String> eventKinds,
@Nullable Map<String, String> usageFigures, @Nullable Boolean pointerResolved,
@Nullable Long settingsTimeoutMillis) {

    /** The facts of a job the runtime measured nothing of, the matched control of every row. */
    private static final StageFacts UNMEASURED = builder().build();

    /**
     * @throws NullPointerException if a measured set or map is {@code null} while its owner claims it measured one
     */
    public StageFacts {
        environmentNames = environmentNames == null ? null : Set.copyOf(environmentNames);
        eventKinds = eventKinds == null ? null : Set.copyOf(eventKinds);
        usageFigures = usageFigures == null ? null : Map.copyOf(usageFigures);
    }

    /** @return the facts of a job the runtime measured nothing of */
    public static StageFacts unmeasured() {
        return UNMEASURED;
    }

    /** @return the harness-measured environment names; empty when the runtime compared the two environments */
    public Set<String> measuredEnvironmentNames() {
        return Objects.requireNonNullElse(environmentNames, Set.of());
    }

    /** @return the measured activity kinds; empty when the runtime read no stream */
    public Set<String> measuredEventKinds() {
        return Objects.requireNonNullElse(eventKinds, Set.of());
    }

    /** @return the measured usage figures; empty when the runtime read none */
    public Map<String, String> measuredUsageFigures() {
        return Objects.requireNonNullElse(usageFigures, Map.of());
    }

    /** @return the measured exit code, {@code -1} when the runtime observed none */
    public int measuredExitCode() {
        return exitCode == null ? -1 : exitCode.intValue();
    }

    /** @return whether the harness added an environment name and the runtime measured the comparison */
    public boolean environmentMeasured() {
        return environmentNames != null;
    }

    /** @return whether the runtime read an activity stream */
    public boolean eventsMeasured() {
        return eventKinds != null;
    }

    /** @return whether the runtime read usage figures through the declared pointers */
    public boolean usageMeasured() {
        return usageFigures != null && pointerResolved != null;
    }

    /** @return whether the runtime measured the settings timeout */
    public boolean settingsTimeoutMeasured() {
        return settingsTimeoutMillis != null;
    }
}
