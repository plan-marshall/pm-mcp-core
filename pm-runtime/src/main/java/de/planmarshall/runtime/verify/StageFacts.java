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

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The facts the runtime measured of one stage job, as the stage table's rows require them (PM-CLIENT-5, Harness Profiles §
 * Profile Verification; ADR runtime-worker/032).
 * <p>
 * A fact lives here only when the runtime measured it: the exit code from the job's own record, whether the worker
 * exited on the {@code SIGTERM} the runtime sent in a held wait, whether a relay and its descendants survived the end,
 * the names the harness added to the child's environment compared with the environment the runtime composed, the
 * activity kinds and usage figures the runtime read from the job's own output stream, and the settings timeout the
 * runtime measured per {@code inline_settings} key from the provider's stream. A fact the runtime did not measure stays
 * {@code null}, and the stage's verdict then fails or is {@code not_run}: a value a model printed in its report block is
 * never read as a measurement.
 * <p>
 * The two free-form members — the environment names and the activity kinds — are validated here, so a producer can never
 * hand an evaluator a value the stage model would refuse: a name that is blank, longer than
 * {@value #MAX_NAME} characters or carries a control character is dropped, and a kind outside
 * {@link de.planmarshall.core.profile.VerificationStages#EVENT_KINDS} is dropped. A dropped value is not a measurement;
 * the stage reads it as absent.
 *
 * @param exitCode                the exit code the runtime observed; {@code null} when it observed none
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
 * @param settingsTimeoutsMillis  the timeout the runtime measured per {@code inline_settings} key in the provider's
 *                                stream; {@code null} when it measured none
 * @param settingsBudgetMillis    the budget of the job the settings timeouts were measured in; {@code null} when the
 *                                runtime could not state it
 * @param deadlineReached         whether the adapter's own settle deadline ended the wait, so the job's end is no
 *                                evidence the harness refused anything
 * @param sessionId               the session id the job's structured result carried at {@code session_id}; {@code null}
 *                                when the runtime read no result or the result named none
 * @since 0.1
 */
@Builder
public record StageFacts(@Nullable Long exitCode, @Nullable Boolean sigtermExitedInHeldWait,
@Nullable Boolean relayLeft, boolean resultParsed, @Nullable Boolean everyLineDeclaredFormat,
@Nullable Set<String> environmentNames, @Nullable Set<String> eventKinds,
@Nullable Map<String, String> usageFigures, @Nullable Boolean pointerResolved,
@Nullable Map<String, Long> settingsTimeoutsMillis, @Nullable Long settingsBudgetMillis,
boolean deadlineReached, @Nullable String sessionId, @Nullable Set<String> servedModels) {

    /** The longest environment name an evaluator keeps (the stage model's bound). */
    static final int MAX_NAME = 64;

    /** The longest usage figure value an evaluator keeps (the block parser's bound). */
    static final int MAX_FIGURE_VALUE = 64;

    /** The most {@code inline_settings} keys one measurement keeps (the settings row's own bound). */
    static final int MAX_SETTINGS_KEYS = 64;

    /** The longest session id a structured result may carry, the bound of the resume argument's own check. */
    static final int MAX_SESSION_ID = 128;

    /** The longest served model identifier an evaluator keeps. */
    static final int MAX_SERVED_MODEL = 128;

    /** The facts of a job the runtime measured nothing of, the matched control of every row. */
    private static final StageFacts UNMEASURED = builder().build();

    /**
     * @throws NullPointerException if a measured set or map is {@code null} while its owner claims it measured one
     */
    public StageFacts {
        environmentNames = validatedNames(environmentNames);
        eventKinds = validatedKinds(eventKinds);
        var figures = validatedFigures(usageFigures);
        usageFigures = figures == null ? null : Map.copyOf(figures);
        if (environmentNames != null) {
            environmentNames = Set.copyOf(environmentNames);
        }
        if (eventKinds != null) {
            eventKinds = Set.copyOf(eventKinds);
        }
        if (servedModels != null) {
            var models = new LinkedHashSet<String>();
            for (var model : servedModels) {
                if (model != null && !model.isBlank() && model.length() <= MAX_SERVED_MODEL
                        && model.chars().noneMatch(character -> Character.isISOControl((char) character))) {
                    models.add(model);
                }
            }
            servedModels = Set.copyOf(models);
        }
        settingsTimeoutsMillis = validatedTimeouts(settingsTimeoutsMillis);
        if (sessionId != null && (sessionId.isBlank() || sessionId.length() > MAX_SESSION_ID
                || sessionId.chars().anyMatch(character -> Character.isISOControl((char) character)))) {
            throw new IllegalArgumentException("Not a bounded session id: " + sessionId);
        }
    }

    /**
     * @param names the names a producer measured, or {@code null}
     * @return the names a name-token reader accepts, or {@code null}
     */
    @SuppressWarnings("java:S1168") // null is the "not measured" absence the record models; an empty set would claim a measurement
    private static @Nullable Set<String> validatedNames(@Nullable Set<String> names) {
        if (names == null) {
            return null;
        }
        var valid = new LinkedHashSet<String>();
        for (var name : Set.copyOf(names)) {
            if (!name.isBlank() && name.length() <= MAX_NAME
                    && name.chars().noneMatch(character -> Character.isISOControl((char) character))) {
                valid.add(name);
            }
        }
        // A comparison that produced no admissible name is not a measurement: otherwise a variable with a bad name
        // reads as compared and the detection stage passes on an empty observation.
        return valid.isEmpty() && !names.isEmpty() ? null : valid;
    }

    /**
     * @param kinds the kinds a producer measured, or {@code null}
     * @return the kinds of the stage model's closed vocabulary, or {@code null}
     */
    @SuppressWarnings("java:S1168") // null is the "not measured" absence the record models; an empty set would claim a measurement
    private static @Nullable Set<String> validatedKinds(@Nullable Set<String> kinds) {
        if (kinds == null) {
            return null;
        }
        var valid = new LinkedHashSet<String>();
        for (var kind : Set.copyOf(kinds)) {
            if (VerificationStages.EVENT_KINDS.contains(kind)) {
                valid.add(kind);
            }
        }
        return valid;
    }

    /**
     * @param figures the figures a producer measured, or {@code null}
     * @return the figures of the closed report set with a bounded value, or {@code null} when none is admissible
     */
    @SuppressWarnings("java:S1168") // null is the "not measured" absence the record models; an empty map would claim a measurement
    private static @Nullable Map<String, String> validatedFigures(@Nullable Map<String, String> figures) {
        if (figures == null) {
            return null;
        }
        var valid = new LinkedHashMap<String, String>();
        for (var entry : Map.copyOf(figures).entrySet()) {
            var value = entry.getValue();
            if (ProfileStages.REPORT_FIGURES.contains(entry.getKey()) && value != null && !value.isBlank()
                    && value.length() <= MAX_FIGURE_VALUE) {
                valid.put(entry.getKey(), value);
            }
        }
        return valid.isEmpty() && !figures.isEmpty() ? null : valid;
    }

    /**
     * @param timeouts the per-key timeouts a producer measured, or {@code null}
     * @return the timeouts whose key is a bounded name, at most {@value #MAX_SETTINGS_KEYS} keys, or {@code null} when
     *         none is admissible
     * @throws NullPointerException if a key or a value is {@code null}, refused before the record exists
     */
    @SuppressWarnings("java:S1168") // null is the "not measured" absence the record models; an empty map would claim a measurement
    private static @Nullable Map<String, Long> validatedTimeouts(@Nullable Map<String, Long> timeouts) {
        if (timeouts == null) {
            return null;
        }
        var measured = new LinkedHashMap<String, Long>();
        for (var entry : timeouts.entrySet()) {
            var key = Objects.requireNonNull(entry.getKey(), "a settings key");
            var millis = Objects.requireNonNull(entry.getValue(), "a settings timeout");
            measured.put(key, millis);
        }
        var valid = new LinkedHashMap<String, Long>();
        for (var entry : measured.entrySet()) {
            var key = entry.getKey();
            if (!key.isBlank() && key.length() <= MAX_NAME
                    && key.chars().noneMatch(character -> Character.isISOControl((char) character))
                    && valid.size() < MAX_SETTINGS_KEYS) {
                valid.put(key, entry.getValue());
            }
        }
        return valid.isEmpty() && !timeouts.isEmpty() ? null : Map.copyOf(valid);
    }

    /**
     * @return the session id the job's structured result carried; empty when the runtime read none
     */
    public Optional<String> measuredSessionId() {
        return Optional.ofNullable(sessionId);
    }

    /** @return the facts of a job the runtime measured nothing of */
    public static StageFacts unmeasured() {
        return UNMEASURED;
    }

    /** @return the harness-measured environment names; empty when the runtime compared the two environments */
    public Set<String> measuredEnvironmentNames() {
        var names = environmentNames;
        return names == null ? Set.of() : names;
    }

    /** @return the measured activity kinds; empty when the runtime read no stream */
    public Set<String> measuredEventKinds() {
        var kinds = eventKinds;
        return kinds == null ? Set.of() : kinds;
    }

    /** @return the measured usage figures; empty when the runtime read none */
    public Map<String, String> measuredUsageFigures() {
        var figures = usageFigures;
        return figures == null ? Map.of() : figures;
    }

    /** @return the measured exit code, {@code -1} when the runtime observed none */
    public int measuredExitCode() {
        return exitCode == null ? -1 : exitCode.intValue();
    }

    /** @return whether the harness added an environment name and the runtime measured the comparison */
    public boolean environmentMeasured() {
        return environmentNames != null;
    }

    /** @return whether the runtime read usage figures through the declared pointers */
    public boolean usageMeasured() {
        return usageFigures != null && pointerResolved != null;
    }

    /**
     * The timeout the runtime measured for one {@code inline_settings} key. A value that is zero, negative or above
     * the job's budget is not a measure: the runtime cannot have observed a request of that length inside the job it
     * started, so the key reads as unmeasured rather than as accepted.
     *
     * @param key an {@code inline_settings} key
     * @return the measured timeout in milliseconds; {@code null} when the runtime measured none for the key
     */
    public @Nullable Long settingsTimeoutMillis(String key) {
        var timeouts = settingsTimeoutsMillis;
        if (timeouts == null) {
            return null;
        }
        var millis = timeouts.get(key);
        if (millis == null || millis <= 0) {
            return null;
        }
        var budget = settingsBudgetMillis;
        if (budget != null && millis > budget) {
            return null;
        }
        return millis;
    }

    /**
     * @param budgetMillis the budget of the job the settings timeouts were measured in
     * @return these facts with that budget, so a timeout above it reads as no measure
     */
    public StageFacts withSettingsBudget(long budgetMillis) {
        return new StageFacts(exitCode, sigtermExitedInHeldWait, relayLeft, resultParsed, everyLineDeclaredFormat,
                environmentNames, eventKinds, usageFigures, pointerResolved, settingsTimeoutsMillis, budgetMillis,
                deadlineReached, sessionId, servedModels);
    }

    /**
     * @param reached whether the adapter's own settle deadline ended the job's wait
     * @return these facts with that answer, so a stage does not read a deadline cancellation as the harness's evidence
     */
    public StageFacts withDeadlineReached(boolean reached) {
        return new StageFacts(exitCode, sigtermExitedInHeldWait, relayLeft, resultParsed, everyLineDeclaredFormat,
                environmentNames, eventKinds, usageFigures, pointerResolved, settingsTimeoutsMillis,
                settingsBudgetMillis, reached, sessionId, servedModels);
    }
}
