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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The intent of an epic (Store Schemas § Epic Header; {@code epic-intent}): what the epic is for, the checks that say
 * it is done, what it deliberately does not do, what is not yet specified, and where each load-bearing claim of the
 * epic's sources landed.
 * <p>
 * The bounds of every member are the schema file's
 * {@code de/planmarshall/core/store/epic-intent-v1.schema.json} (ADR
 * {@code doc/adr/core-store/096-the-epic-intent-follows-the-schema-file.adoc}), and
 * {@code EpicHeaderSchemaParityTest} holds them together.
 * <p>
 * A plan the epic started seeds the required claims of its intent record from this: the row's own {@code done_when} and
 * each of the epic's non-goals must appear among the record's {@code source_claims} by their exact text, and the
 * task's facts carry them as {@code facts.required_claims} (Phase Workflows § The Intent Record, server check 6).
 *
 * @param destination     what the epic is for
 * @param doneWhen        the three to six checks that say the epic is done
 * @param nonGoals        what the epic deliberately does not do
 * @param notYetSpecified questions that can be stated but are not yet answered
 * @param sourceClaims    each load-bearing claim of the epic's sources and where it landed: a plan id, a non-goal, or
 *                        {@code dropped} with a reason
 * @since 0.1
 */
@Builder
public record EpicIntent(String destination, List<String> doneWhen, List<String> nonGoals,
List<String> notYetSpecified, List<SourceClaim> sourceClaims) {

    /**
     * @throws IllegalArgumentException if a member is out of its bounds
     * @throws NullPointerException     if a value is {@code null}
     */
    public EpicIntent {
        Objects.requireNonNull(destination, "destination");
        var destinationLength = destination.codePointCount(0, destination.length());
        if (destinationLength < 10 || destinationLength > 300) {
            throw new IllegalArgumentException("a destination is 10 to 300 characters: " + destinationLength);
        }
        doneWhen = bounded(doneWhen, "done_when", 3, 6, 10, 300);
        nonGoals = bounded(nonGoals, "non_goals", 1, 20, 5, 500);
        notYetSpecified = bounded(notYetSpecified, "not_yet_specified", 0, 30, 10, 500);
        sourceClaims = boundedClaims(sourceClaims);
    }

    /**
     * @param rowDoneWhen the {@code done_when} of the epic's plan row
     * @return the claims a plan the epic started must land: the row's check and each of the epic's non-goals
     */
    public List<String> requiredClaims(String rowDoneWhen) {
        Objects.requireNonNull(rowDoneWhen, "rowDoneWhen");
        var claims = new ArrayList<String>();
        claims.add(rowDoneWhen);
        claims.addAll(nonGoals);
        return List.copyOf(claims);
    }

    /**
     * @param rowDoneWhen the {@code done_when} of the epic's plan row
     * @return the required claims, as the task's {@code facts.required_claims} carries them
     */
    public List<String> factsRequiredClaims(String rowDoneWhen) {
        return requiredClaims(rowDoneWhen);
    }

    private static List<String> bounded(List<String> values, String member, int minItems, int maxItems, int min,
            int max) {
        Objects.requireNonNull(values, member);
        if (values.size() < minItems || values.size() > maxItems) {
            throw new IllegalArgumentException(
                    "%s must hold %d to %d items: %d".formatted(member, minItems, maxItems, values.size()));
        }
        for (var value : values) {
            Objects.requireNonNull(value, member + "[]");
            var length = value.codePointCount(0, value.length());
            if (length < min || length > max) {
                throw new IllegalArgumentException(
                        "an item of %s is %d to %d characters: %d".formatted(member, min, max, length));
            }
        }
        return List.copyOf(values);
    }

    private static List<SourceClaim> boundedClaims(List<SourceClaim> claims) {
        Objects.requireNonNull(claims, "source_claims");
        if (claims.size() > 60) {
            throw new IllegalArgumentException("source_claims must hold at most 60 items: " + claims.size());
        }
        return List.copyOf(claims);
    }

    /**
     * One load-bearing claim of the epic's sources and where it landed (Model Work § Epic Intent,
     * {@code epic-source-claims}).
     *
     * @param claim    the claim, 5 to 500 characters
     * @param landedIn the plan id of a row, one of the epic's non-goals, or {@code dropped}, 1 to 500 characters
     * @param reason   for {@code dropped}, the reason, at most 500 characters; {@code null} otherwise
     * @since 0.1
     */
    public record SourceClaim(String claim, String landedIn, @Nullable String reason) {

        /**
         * @throws IllegalArgumentException if a member is out of its bounds
         * @throws NullPointerException     if a required value is {@code null}
         */
        public SourceClaim {
            Objects.requireNonNull(claim, "claim");
            var claimLength = claim.codePointCount(0, claim.length());
            if (claimLength < 5 || claimLength > 500) {
                throw new IllegalArgumentException(
                        "source_claims[].claim is 5 to 500 characters: " + claimLength);
            }
            Objects.requireNonNull(landedIn, "landedIn");
            var landedLength = landedIn.codePointCount(0, landedIn.length());
            if (landedLength < 1 || landedLength > 500) {
                throw new IllegalArgumentException(
                        "source_claims[].landed_in is 1 to 500 characters: " + landedLength);
            }
            if (reason != null && reason.codePointCount(0, reason.length()) > 500) {
                throw new IllegalArgumentException("source_claims[].reason is at most 500 characters");
            }
        }
    }
}
