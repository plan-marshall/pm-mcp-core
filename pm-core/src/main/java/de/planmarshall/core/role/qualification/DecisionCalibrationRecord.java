/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.HarnessId;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.DecisionPart.DecisionKind;

/**
 * The calibration of one quorum declaration (Store Schemas § Decision Calibration Record; Model Work § Quorum
 * Calibration): how many corpus items the declaration would decide on its own, how many of those were wrong, and the
 * constant baseline it must beat.
 * <p>
 * The record is named by its declaration digest, which covers the decision kind, the listed roles in their declared
 * order with their qualification digests and forms, and the score ({@link DeclarationDigest}). It stores measurements,
 * never a pass flag: the validity of a calibration is decided at every read ({@code PLAN-CL-38}), and a record speaks
 * for the declaration only while the digest, the roles and the score stay unchanged.
 * <p>
 * The token split of an item reuses {@link TokenTotal}: the measured pair {@code tokens_in}/{@code tokens_out} that sums
 * to {@code total_tokens}, or {@code unmeasured} at each part.
 *
 * @since 0.1
 */
@Builder
public record DecisionCalibrationRecord(DecisionKind decisionKind, String declarationDigest, Declaration declaration,
List<RoleConfig> roles, String corpusRevision, int itemsGraded, BigDecimal autoShare, BigDecimal falseAutoShare,
BigDecimal constantBaseline, Instant gradedAt, List<Item> items) {

    /** The format version of a decision calibration record. */
    public static final int FORMAT_VERSION = 1;

    /** The largest number of roles a declaration lists (the schema's {@code maxItems}). */
    public static final int MAX_ROLES = 3;

    /** The smallest score a declaration carries (the schema's {@code minimum}). */
    public static final int MIN_SCORE = 50;

    /** The largest score a declaration carries (the schema's {@code maximum}). */
    public static final int MAX_SCORE = 100;

    static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /**
     * @throws IllegalArgumentException if a value is outside the record's format
     */
    public DecisionCalibrationRecord {
        Objects.requireNonNull(decisionKind, "decisionKind");
        require(declarationDigest, DIGEST, "declaration_digest");
        Objects.requireNonNull(declaration, "declaration");
        roles = List.copyOf(Objects.requireNonNull(roles, "roles"));
        if (roles.isEmpty() || roles.size() > MAX_ROLES) {
            throw new IllegalArgumentException(
                    "'roles' lists one to %d role configurations: %d".formatted(MAX_ROLES, roles.size()));
        }
        requireText(corpusRevision, "corpus_revision");
        if (itemsGraded < 0) {
            throw new IllegalArgumentException("'items_graded' must not be negative: " + itemsGraded);
        }
        autoShare = share(autoShare, "auto_share");
        falseAutoShare = share(falseAutoShare, "false_auto_share");
        constantBaseline = share(constantBaseline, "constant_baseline");
        Objects.requireNonNull(gradedAt, "gradedAt");
        items = List.copyOf(Objects.requireNonNull(items, "items"));
    }

    /**
     * The declaration a record calibrates: the automated decision {@code decide <kind> -> quorum(<roles>, <score>)}.
     *
     * @param roles the listed roles, in their declared order; one to three unique names
     * @param score the quorum score, {@value #MIN_SCORE} to {@value #MAX_SCORE}
     * @since 0.1
     */
    public record Declaration(List<String> roles, int score) {

        /**
         * @throws IllegalArgumentException if the roles are not one to three unique role names, or the score is outside
         *                                  its bounds
         */
        public Declaration {
            roles = List.copyOf(Objects.requireNonNull(roles, "roles"));
            if (roles.isEmpty() || roles.size() > MAX_ROLES) {
                throw new IllegalArgumentException(
                        "'declaration.roles' lists one to %d roles: %d".formatted(MAX_ROLES, roles.size()));
            }
            if (new HashSet<>(roles).size() != roles.size()) {
                throw new IllegalArgumentException("'declaration.roles' lists a role twice: " + roles);
            }
            for (var role : roles) {
                require(role, RoleName.PATTERN, "declaration.roles");
            }
            if (score < MIN_SCORE || score > MAX_SCORE) {
                throw new IllegalArgumentException(
                        "'score' lies outside %d to %d: %d".formatted(MIN_SCORE, MAX_SCORE, score));
            }
        }
    }

    /**
     * The configuration of one listed role at the calibration.
     *
     * @param role                the role's name
     * @param form                the form its vote tasks ran in
     * @param qualificationDigest the role's qualification digest at the calibration
     * @param harness             the harness of the qualification record the digest names
     * @param model               the model of that qualification record
     * @since 0.1
     */
    @Builder
    public record RoleConfig(String role, RoleForm form, String qualificationDigest, String harness, String model) {

        /**
         * @throws IllegalArgumentException if a value is outside the record's format
         */
        public RoleConfig {
            require(role, RoleName.PATTERN, "roles.role");
            Objects.requireNonNull(form, "form");
            require(qualificationDigest, DIGEST, "roles.qualification_digest");
            require(harness, HarnessId.PATTERN, "roles.harness");
            Objects.requireNonNull(model, "model");
        }
    }

    /**
     * One graded item: the votes it collected, the option the declaration agreed on, whether that was a false automatic
     * decision, and the tokens and time it used.
     *
     * @param itemId       the item
     * @param votes        the vote of every listed role, in declared order
     * @param decided      whether the declaration decided the item automatically
     * @param agreedOption the option it agreed on; {@code null} when it decided none
     * @param falseAuto    whether the automatic decision disagrees with the item's target or accepted alternative
     * @param totalTokens  the tokens the item used, with the split where the harness measured it
     * @param durationMs   how long the item took; {@code null} when unknown
     * @since 0.1
     */
    @Builder
    public record Item(String itemId, List<Vote> votes, boolean decided, @Nullable String agreedOption,
    boolean falseAuto, TokenTotal totalTokens, @Nullable Long durationMs) {

        /**
         * @throws IllegalArgumentException if the item carries no id, a negative duration, or no token total
         */
        public Item {
            requireText(itemId, "item_id");
            votes = List.copyOf(Objects.requireNonNull(votes, "votes"));
            Objects.requireNonNull(totalTokens, "totalTokens");
            if (durationMs != null && durationMs < 0) {
                throw new IllegalArgumentException("'duration_ms' must not be negative: " + durationMs);
            }
        }
    }

    /**
     * The vote one listed role cast on an item.
     *
     * @param role       the voting role
     * @param branchKey  the branch it named; {@code null} when it named none
     * @param confidence its confidence, {@code 0} to {@code 100}; {@code null} when it stated none
     * @since 0.1
     */
    public record Vote(String role, @Nullable String branchKey, @Nullable Integer confidence) {

        /**
         * @throws NullPointerException     if the role is {@code null}
         * @throws IllegalArgumentException if the confidence is outside {@code 0} to {@code 100}
         */
        public Vote {
            Objects.requireNonNull(role, "role");
            if (confidence != null && (confidence < 0 || confidence > 100)) {
                throw new IllegalArgumentException("'confidence' lies outside 0 to 100: " + confidence);
            }
        }
    }

    private static void requireShare(BigDecimal value, String field) {
        Objects.requireNonNull(value, field);
        if (value.signum() < 0 || value.compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("'%s' lies outside 0 to 100: %s".formatted(field, value));
        }
    }

    /**
     * The share in the one form the codec reads back: no trailing zeros, so a share built with another scale survives
     * the round trip under {@link Object#equals}.
     */
    private static BigDecimal share(BigDecimal value, String field) {
        requireShare(value, field);
        var canonical = value.stripTrailingZeros();
        return canonical.scale() < 0 ? canonical.setScale(0) : canonical;
    }

    private static void requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("'%s' must not be empty".formatted(field));
        }
    }

    private static void require(String value, Pattern pattern, String field) {
        Objects.requireNonNull(value, field);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' is outside its format: %s".formatted(field, value));
        }
    }
}
