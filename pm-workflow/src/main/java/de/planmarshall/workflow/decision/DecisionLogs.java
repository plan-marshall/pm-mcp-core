/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.store.DecisionRecord;

/**
 * The decision-log port of the live corrections (Model Work § Live Corrections; ADR {@code workflow-decision/010}): the
 * project's plan, epic and workspace decision logs, archived plans included, each log its records in log order so a
 * correction folds to the decision of its own scope.
 * <p>
 * The assembly supplies the port; {@link #project} reads the logs below the project's machine store, including the
 * archived plans under {@code archive/}. A log that does not exist holds no record.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface DecisionLogs {

    /**
     * @return the readable records of each non-empty decision log of the project, one entry per log in a stable order
     */
    List<Log> logs();

    /**
     * A value that differs whenever a log of the project was appended to, replaced, added or removed since the value
     * was taken, so that a reader which kept the answer of {@link #logs()} knows whether to read again. A port that
     * cannot tell answers empty, and its reader reads the logs again.
     *
     * @return the revision of the logs; empty when the port cannot tell whether a log changed
     */
    default Optional<String> revision() {
        return Optional.empty();
    }

    /**
     * How much of a decision log was read.
     *
     * @since 0.1
     */
    enum Completeness {
        /** Every line of the log was read. */
        COMPLETE,
        /** The log holds refused lines or a torn tail; the lines around them were read. */
        PARTIAL,
        /** The log could not be read at all. */
        UNREADABLE
    }

    /**
     * One scope's decision log.
     *
     * @param scope      the log's scope, for example {@code plan:<plan_id>}, {@code archive:<plan_id>},
     *                   {@code epic:<epic_id>} or {@code workspace}
     * @param completeness how much of the log was read
     * @param records      the readable records of the log, in log order
     * @since 0.1
     */
    record Log(String scope, Completeness completeness, List<DecisionRecord> records) {

        /**
         * @param scope   the log's scope
         * @param records the readable records of the log
         */
        public Log(String scope, List<DecisionRecord> records) {
            this(scope, Completeness.COMPLETE, records);
        }

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the scope is blank
         */
        public Log {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(completeness, "completeness");
            if (scope.isBlank()) {
                throw new IllegalArgumentException("'scope' must not be blank");
            }
            records = List.copyOf(Objects.requireNonNull(records, "records"));
        }

        /** @return whether the log holds refused lines or a torn tail, or could not be read */
        public boolean incomplete() {
            return completeness != Completeness.COMPLETE;
        }
    }

    /**
     * @param logs the decision logs
     * @return a fixed port over those logs
     */
    static DecisionLogs of(Log... logs) {
        var ordered = List.of(logs);
        return () -> ordered;
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose logs are read
     * @return a port over the project's plan (live and archived), epic and workspace decision logs
     */
    static DecisionLogs project(Path base, String projectId) {
        return new ProjectDecisionLogs(base, projectId);
    }
}
