/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A re-planning trigger a server checkpoint raised (PM-WF-17): the value of {@code replan_pending} in a plan's status
 * document while the re-planning unit has not judged it, and the {@code trigger} of the re-planning record once it
 * has.
 * <p>
 * The kind and the evidence key together identify the judged situation: a checkpoint raises no trigger whose kind and
 * key a re-planning record of the plan already carries. The measurement is the free object of the schema, kept as the
 * JSON text it was written with, because each kind compares its own figures.
 *
 * @param kind        what the checkpoint observed
 * @param evidenceKey the kind's key of the observed situation: the infeasible task ids, the base commit and the head,
 *                    or the policy class and the renewal it was spent in; never blank
 * @param checkpoint  the state that raised the trigger; never blank
 * @param phase       the phase value of the phase sub-workflow on the call stack of the checkpoint; never blank
 * @param baseSha     the base commit of a trial merge, 40 hex digits; {@code null} for the other kinds
 * @param headSha     the head of the plan branch, 40 hex digits; {@code null} where the kind observed none
 * @param measurement the figures the condition compared, as the text of one JSON object; {@code null} when the kind
 *                    measured none
 * @param evidenceUri the resource of the facts the re-planning task received; {@code null} when there is none
 * @param raisedAt    when the checkpoint raised the trigger
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReplanTrigger(Kind kind, String evidenceKey, String checkpoint, String phase,
@Nullable String baseSha, @Nullable String headSha, @Nullable String measurement, @Nullable String evidenceUri,
Instant raisedAt) {

    private static final Pattern SHA = Pattern.compile("[0-9a-f]{40}");

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the evidence key, the checkpoint or the phase is blank, a commit is not 40
     *                                  hex digits, or the measurement is not the text of a JSON object
     */
    public ReplanTrigger {
        Objects.requireNonNull(kind, "kind");
        requireNonBlank(evidenceKey, "evidence_key");
        requireNonBlank(checkpoint, "checkpoint");
        requireNonBlank(phase, "phase");
        requireSha(baseSha, "base_sha");
        requireSha(headSha, "head_sha");
        requireJsonObject(measurement);
        Objects.requireNonNull(raisedAt, "raisedAt");
    }

    /**
     * @param kind        a trigger kind
     * @param evidenceKey an evidence key of that kind
     * @return whether this trigger is of that kind and carries that key, so it names the same judged situation
     * @throws NullPointerException if an argument is {@code null}
     */
    public boolean names(Kind kind, String evidenceKey) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(evidenceKey, "evidenceKey");
        return this.kind == kind && this.evidenceKey.equals(evidenceKey);
    }

    private static void requireNonBlank(String value, String member) {
        Objects.requireNonNull(value, member);
        if (value.isBlank()) {
            throw new IllegalArgumentException("'%s' must not be blank".formatted(member));
        }
    }

    /**
     * The measurement is written back verbatim, so it must parse as exactly one JSON object: a text that merely starts
     * and ends like one would be written into the status and refuse the whole document when it is read.
     */
    private static void requireJsonObject(@Nullable String measurement) {
        if (measurement == null) {
            return;
        }
        try (var parser = StrictJson.factory().createParser(measurement)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("'measurement' is not a JSON object");
            }
            parser.skipChildren();
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("'measurement' is not exactly one JSON object");
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("'measurement' is not a JSON object", e);
        }
    }

    private static void requireSha(@Nullable String value, String member) {
        if (value != null && !SHA.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' is not a commit of 40 hex digits: %s".formatted(member, value));
        }
    }

    /**
     * The closed trigger kinds (PM-WF-17).
     *
     * @since 0.1
     */
    public enum Kind implements WireNamed {

        /** No runnable plan task remains and a deliverable has an infeasible plan task. */
        INFEASIBLE("infeasible"),

        /** A trial merge of the plan branch with the base conflicts in at least the declared number of files. */
        MERGE_CONFLICT("merge_conflict"),

        /** A remediation policy spent its loop budget. */
        CEILING("ceiling");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a kind in a record
         * @return the kind of that name; empty if no kind has it
         */
        public static Optional<Kind> fromWireName(String wireName) {
            return WireNamed.of(values(), wireName);
        }
    }
}
