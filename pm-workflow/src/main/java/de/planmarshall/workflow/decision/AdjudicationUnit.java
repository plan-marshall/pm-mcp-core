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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.model.AvailabilityGuard;
import de.planmarshall.workflow.model.QualificationLookup;

/**
 * The adjudication unit {@code adjudicate.decisions} (Model Work § The Adjudication; State Catalogue § Unit
 * {@code adjudicate.decisions}): its check, the vote tasks it creates, its end and the vote-wait bound.
 * <p>
 * <em>Check</em> reads the declaration of every question's decision kind. A kind without a declaration is {@code ask}
 * and puts the whole set to the operator ({@link #KIND_ASK}); a quorum declaration is read again at the time of the
 * check, so a role artifact that changed after composition is honoured, and the set escalates with the first reason
 * that holds in the specification's order: {@link #QUORUM_INVALID}, {@link #CALIBRATION_FAILED} (owed to the
 * calibration plan and supplied by the {@link CalibrationGate}), {@link #LIVE_CORRECTIONS} (likewise),
 * {@link #ROLE_UNAVAILABLE}, {@link #ROLE_UNQUALIFIED} or {@link #BELOW_SCORE} (the asking role is listed and its
 * confidence is below the score).
 * <p>
 * <em>Vote tasks</em> are one per listed role of the set's declarations other than the asking role, covering the
 * questions whose declaration lists it, on the entity {@code vote-<question_set>-<role>} of the set's revision. When the
 * asking role is the only listed role the plan is empty and the vote step completes at once. A new revision after
 * <em>none fits</em> gets its own plan at the new revision, so the votes of the earlier revision are not counted.
 * <p>
 * <em>Vote wait</em> is read from the unit's {@code vote_wait_seconds} declaration and the compiled bounds, never from
 * a time decided in the engine. The unit ends when every vote task has ended or the bound is reached; a task not ended
 * at the bound is a missing vote.
 *
 * @since 0.1
 */
@UtilityClass
public class AdjudicationUnit {

    /** The check state of the unit. */
    public static final String CHECK_STATE = "adjudicate.check";

    /** The vote state of the unit. */
    public static final String VOTE_STATE = "adjudicate.vote";

    /** The decide state of the unit. */
    public static final String DECIDE_STATE = "adjudicate.decide";

    /** The decided terminal state of the unit. */
    public static final String DECIDED_STATE = "adjudicate.decided";

    /** The escalated terminal state of the unit. */
    public static final String ESCALATED_STATE = "adjudicate.escalated";

    /** The reason of a set whose kind is declared {@code ask}. */
    public static final String KIND_ASK = "kind_ask";

    /** The reason of a declaration that fails its validation. */
    public static final String QUORUM_INVALID = "quorum_invalid";

    /** The reason of an uncalibrated declaration. */
    public static final String CALIBRATION_FAILED = "calibration_failed";

    /** The reason of a declaration demoted by live corrections. */
    public static final String LIVE_CORRECTIONS = "live_corrections";

    /** The reason of a listed role that is unavailable or did not vote. */
    public static final String ROLE_UNAVAILABLE = "role_unavailable";

    /** The reason of a listed role without a valid qualification record. */
    public static final String ROLE_UNQUALIFIED = "role_unqualified";

    /** The reason of a listed asking role whose confidence is below the declared score. */
    public static final String BELOW_SCORE = "below_score";

    /** The declaration that carries the vote-wait bound. */
    public static final String VOTE_WAIT_DECLARATION = "vote_wait_seconds";

    /** The shipped vote-wait bound. */
    public static final int DEFAULT_VOTE_WAIT_SECONDS = 900;

    /** The fewest seconds a vote wait may declare. */
    public static final int MIN_VOTE_WAIT_SECONDS = 60;

    /** The most seconds a vote wait may declare. */
    public static final int MAX_VOTE_WAIT_SECONDS = 1800;

    private static final String VOTE_ENTITY_PREFIX = "vote-";
    private static final String FIELD_QUESTION_SET = "questionSet";
    private static final String FIELD_DECLARATIONS = "declarations";
    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    /**
     * The unit whose declarations applied, or the compiled default unit (no unit digest).
     *
     * @param unitId    the unit identifier, {@code adjudicate.decisions}
     * @param unitDigest the digest of the unit file that declared the values; {@code null} for {@code compiled}
     * @since 0.1
     */
    public record DeclarationSource(String unitId, @Nullable String unitDigest) {

        /**
         * @throws NullPointerException     if the unit id is {@code null}
         * @throws IllegalArgumentException if the unit id is blank or the digest is no SHA-256
         */
        public DeclarationSource {
            Objects.requireNonNull(unitId, "unitId");
            if (unitId.isBlank()) {
                throw new IllegalArgumentException("The unit id must not be blank");
            }
            if (unitDigest != null && !DIGEST.matcher(unitDigest).matches()) {
                throw new IllegalArgumentException("Not a unit digest: " + unitDigest);
            }
        }

        /**
         * @param unitId the unit identifier
         * @return the source of the compiled default unit
         */
        public static DeclarationSource compiled(String unitId) {
            return new DeclarationSource(unitId, null);
        }

        /** @return whether the compiled default declarations applied */
        public boolean compiled() {
            return unitDigest == null;
        }
    }

    /**
     * The calibration state of one quorum declaration, read by the check. The calibration itself, its records and the
     * live corrections are owed to {@code PLAN-CL-38}; this type is the seam through which the check applies their
     * refusals in the specification's order.
     *
     * @since 0.1
     */
    public enum Calibration {

        /** The declaration is calibrated and not demoted. */
        CALIBRATED,
        /** The declaration has no valid calibration record. */
        CALIBRATION_FAILED,
        /** The declaration is demoted by the corrections of its automatic decisions. */
        LIVE_CORRECTIONS
    }

    /**
     * Reads the calibration state of a quorum declaration at the time of the check.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface CalibrationGate {

        /** A gate that treats every declaration as calibrated; the seam of a test or a deployment without calibration. */
        CalibrationGate NONE = (decisionKind, declaration) -> Calibration.CALIBRATED;

        /**
         * @param decisionKind the decision kind
         * @param declaration  the quorum declaration
         * @return the calibration state
         */
        Calibration calibration(String decisionKind, DecisionDeclaration.Quorum declaration);

        /**
         * Reads the calibration state with the listed roles the check resolved for the same declaration, so the gate and
         * the check attest to one resolution.
         *
         * @param decisionKind the decision kind
         * @param declaration  the quorum declaration
         * @param listedRoles  the listed effective roles in declaration order
         * @return the calibration state
         */
        default Calibration calibration(String decisionKind, DecisionDeclaration.Quorum declaration,
                List<QuorumAvailability.ListedRole> listedRoles) {
            return calibration(decisionKind, declaration);
        }
    }

    /**
     * One question of a set with the declaration that applied to it and its resolved listed roles.
     *
     * @param questionId    the question id
     * @param part          the part of the decision
     * @param declaration   the declaration of its kind; {@code null} when the unit declares no line for the kind (which
     *                      is {@code ask})
     * @param source        the source of the unit's declarations
     * @param listedRoles   the listed effective roles in declaration order; empty for {@code ask}
     * @since 0.1
     */
    @Builder
    public record AppliedDeclaration(String questionId, DecisionPart part,
    @Nullable DecisionDeclaration declaration, DeclarationSource source,
    List<QuorumAvailability.ListedRole> listedRoles) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public AppliedDeclaration {
            Objects.requireNonNull(questionId, "questionId");
            Objects.requireNonNull(part, "part");
            Objects.requireNonNull(source, "source");
            listedRoles = List.copyOf(listedRoles);
        }

        /**
         * @return whether the declaration is {@code ask} (or absent, which is {@code ask})
         */
        public boolean ask() {
            return declaration == null || declaration instanceof DecisionDeclaration.Ask;
        }

        /**
         * @return the quorum declaration when this question's declaration is a quorum
         */
        public Optional<DecisionDeclaration.Quorum> quorum() {
            return declaration instanceof DecisionDeclaration.Quorum quorum ? Optional.of(quorum) : Optional.empty();
        }
    }

    /**
     * The check plan of one vote task.
     *
     * @param entityKey   {@code vote-<question_set>-<role>}
     * @param role        the listed role that votes
     * @param questionSet the first question of the set
     * @param revision    the revision the votes are taken on
     * @param questionIds the questions whose declaration lists the role
     * @since 0.1
     */
    @Builder
    public record VoteTaskPlan(String entityKey, String role, String questionSet, int revision,
    List<String> questionIds) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the question set, revision or a question id breaks its form
         */
        public VoteTaskPlan {
            Objects.requireNonNull(entityKey, "entityKey");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(questionSet, FIELD_QUESTION_SET);
            questionIds = List.copyOf(questionIds);
            if (!QUESTION_ID.matcher(questionSet).matches()) {
                throw new IllegalArgumentException("Not a question set: " + questionSet);
            }
            if (revision < 1) {
                throw new IllegalArgumentException("A revision counts from 1: " + revision);
            }
            if (questionIds.isEmpty()) {
                throw new IllegalArgumentException("A vote task covers at least one question");
            }
            questionIds.forEach(id -> {
                if (!QUESTION_ID.matcher(id).matches()) {
                    throw new IllegalArgumentException("Not a question id: " + id);
                }
            });
        }
    }

    /**
     * The input of the unit's check.
     *
     * @param questionSet    the first question of the set, {@code Q-} and 3 to 6 digits
     * @param askingRole     the role of the asking task; {@code null} for a server-raised set
     * @param revision       the revision the set is checked at, from 1
     * @param parts          the parts of the set, in the order of the log
     * @param declarations   the unit's decision declarations by decision kind
     * @param source         the source of the unit's declarations
     * @param roles          the resolver of the effective role set
     * @param qualifications the qualification lookup
     * @param guard          the start-failure guard
     * @param calibration    the calibration gate
     * @param site           the unit or state the declarations belong to, named by a refusal
     * @since 0.1
     */
    @Builder
    public record CheckInput(String questionSet, @Nullable String askingRole, int revision,
    List<DecisionPart> parts,
    Map<String, DecisionDeclaration> declarations, DeclarationSource source, RoleResolver roles,
    QualificationLookup qualifications, AvailabilityGuard guard, CalibrationGate calibration, String site) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the question set, revision or a role breaks its form, or the parts are
         *                                  empty or repeat a question
         */
        public CheckInput {
            Objects.requireNonNull(questionSet, FIELD_QUESTION_SET);
            if (!QUESTION_ID.matcher(questionSet).matches()) {
                throw new IllegalArgumentException("Not a question set: " + questionSet);
            }
            if (askingRole != null && !RoleName.matches(askingRole)) {
                throw new IllegalArgumentException("Not a role name: " + askingRole);
            }
            if (revision < 1) {
                throw new IllegalArgumentException("A revision counts from 1: " + revision);
            }
            parts = List.copyOf(Objects.requireNonNull(parts, "parts"));
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("A question set has at least one part");
            }
            var seen = new LinkedHashSet<String>();
            for (var part : parts) {
                Objects.requireNonNull(part, "part");
                if (part.questionId() == null || !QUESTION_ID.matcher(part.questionId()).matches()) {
                    throw new IllegalArgumentException("A checked part carries its question id: " + part.partKey());
                }
                if (!seen.add(part.questionId())) {
                    throw new IllegalArgumentException("The part " + part.questionId() + " occurs twice");
                }
            }
            declarations = Map.copyOf(Objects.requireNonNull(declarations, FIELD_DECLARATIONS));
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(roles, "roles");
            Objects.requireNonNull(qualifications, "qualifications");
            Objects.requireNonNull(guard, "guard");
            Objects.requireNonNull(calibration, "calibration");
            Objects.requireNonNull(site, "site");
        }
    }

    /**
     * The result of the check: the set is eligible for a vote or escalated with its first reason.
     *
     * @since 0.1
     */
    public sealed interface CheckResult permits Eligible, Ineligible {

        /** @return the questions of the set with their applied declarations */
        List<AppliedDeclaration> declarations();
    }

    /**
     * The set is eligible for the vote step.
     *
     * @param questionSet  the first question of the set
     * @param revision     the revision the votes are taken on
     * @param declarations the questions with their applied declarations
     * @param tasks        the vote tasks to create, one per listed role other than the asking role
     * @since 0.1
     */
    @Builder
    public record Eligible(String questionSet, int revision, List<AppliedDeclaration> declarations,
    List<VoteTaskPlan> tasks) implements CheckResult {

        /** @throws NullPointerException if a component is {@code null} */
        public Eligible {
            Objects.requireNonNull(questionSet, FIELD_QUESTION_SET);
            declarations = List.copyOf(Objects.requireNonNull(declarations, FIELD_DECLARATIONS));
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
        }
    }

    /**
     * The set escalates without a vote task, with the first reason that holds.
     *
     * @param questionSet  the first question of the set
     * @param revision     the revision checked
     * @param reason       the first reason that holds
     * @param questionId   the question whose check failed
     * @param detail       what failed, naming the declaration and the value
     * @param declarations the questions of the set with their applied declarations
     * @since 0.1
     */
    @Builder
    public record Ineligible(String questionSet, int revision, String reason, String questionId, String detail,
    List<AppliedDeclaration> declarations) implements CheckResult {

        /** @throws NullPointerException if a component is {@code null} */
        public Ineligible {
            Objects.requireNonNull(questionSet, FIELD_QUESTION_SET);
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(questionId, "questionId");
            Objects.requireNonNull(detail, "detail");
            declarations = List.copyOf(Objects.requireNonNull(declarations, FIELD_DECLARATIONS));
        }
    }

    /**
     * Runs the unit's check over a question set.
     *
     * @param input the check input
     * @return the eligible vote plan or the escalation of the first question whose check fails
     * @throws NullPointerException if the input is {@code null}
     */
    public static CheckResult check(CheckInput input) {
        Objects.requireNonNull(input, "input");
        var prepared = prepare(input);
        for (var entry : prepared.applied()) {
            var refusal = refusalOf(input, entry, prepared);
            if (refusal != null) {
                return refusal;
            }
        }
        return new Eligible(input.questionSet(), input.revision(), prepared.applied(),
                voteTaskPlans(input, prepared.applied()));
    }

    private static Prepared prepare(CheckInput input) {
        var applied = new ArrayList<AppliedDeclaration>(input.parts().size());
        var inspections = new LinkedHashMap<String, QuorumAvailability.Inspection>();
        var quorums = new LinkedHashMap<String, DecisionDeclaration.Quorum>();
        for (var part : input.parts()) {
            var kind = part.decisionKind().wireName();
            var declaration = input.declarations().get(kind);
            if (declaration instanceof DecisionDeclaration.Quorum quorum) {
                var inspection = QuorumAvailability.inspect(kind, quorum, input.roles(), input.qualifications(),
                        input.guard(), input.site());
                inspections.put(part.questionId(), inspection);
                quorums.put(part.questionId(), quorum);
                applied.add(new AppliedDeclaration(part.questionId(), part, quorum, input.source(),
                        inspection.roles()));
            } else {
                applied.add(new AppliedDeclaration(part.questionId(), part, declaration, input.source(), List.of()));
            }
        }
        return new Prepared(List.copyOf(applied), inspections, quorums);
    }

    private static @Nullable Ineligible refusalOf(CheckInput input, AppliedDeclaration entry, Prepared prepared) {
        var questionId = entry.questionId();
        var part = entry.part();
        if (entry.ask()) {
            return new Ineligible(input.questionSet(), input.revision(), KIND_ASK, questionId,
                    "decide %s -> ask puts the question to the operator".formatted(
                            part.decisionKind().wireName()),
                    prepared.applied());
        }
        var quorum = prepared.quorums().get(questionId);
        var kind = part.decisionKind().wireName();
        var inspection = prepared.inspections().get(questionId);
        var declaration = QuorumAvailability.label(kind, quorum);
        var validation = validationRefusal(input, questionId, inspection, prepared.applied());
        if (validation != null) {
            return validation;
        }
        var calibration = input.calibration().calibration(kind, quorum, inspection.roles());
        if (calibration == Calibration.CALIBRATION_FAILED) {
            return new Ineligible(input.questionSet(), input.revision(), CALIBRATION_FAILED, questionId,
                    declaration + ": the quorum declaration is not calibrated", prepared.applied());
        }
        if (calibration == Calibration.LIVE_CORRECTIONS) {
            return new Ineligible(input.questionSet(), input.revision(), LIVE_CORRECTIONS, questionId,
                    declaration + ": the quorum declaration is demoted by live corrections", prepared.applied());
        }
        if (inspection.availability().isPresent()) {
            var refusal = inspection.availability().get();
            return new Ineligible(input.questionSet(), input.revision(), ROLE_UNAVAILABLE, questionId,
                    refusal.detail(), prepared.applied());
        }
        if (inspection.qualification().isPresent()) {
            var refusal = inspection.qualification().get();
            return new Ineligible(input.questionSet(), input.revision(), ROLE_UNQUALIFIED, questionId,
                    refusal.detail(), prepared.applied());
        }
        return belowScore(input, part, quorum, declaration, prepared.applied());
    }

    private static @Nullable Ineligible validationRefusal(CheckInput input, String questionId,
            QuorumAvailability.Inspection inspection, List<AppliedDeclaration> applied) {
        var validation = inspection.validation();
        if (validation.isEmpty()) {
            return null;
        }
        var refusal = validation.get();
        var diverse = QuorumAvailability.QUORUM_NOT_DIVERSE.equals(refusal.reason());
        var reason = diverse ? QUORUM_INVALID : refusal.reason();
        var detail = diverse ? refusal.detail().replace(QuorumAvailability.QUORUM_NOT_DIVERSE, QUORUM_INVALID)
                : refusal.detail();
        return new Ineligible(input.questionSet(), input.revision(), reason, questionId, detail, applied);
    }

    private static @Nullable Ineligible belowScore(CheckInput input, DecisionPart part,
            DecisionDeclaration.Quorum quorum, String declaration, List<AppliedDeclaration> applied) {
        if (input.askingRole() == null || !quorum.roles().contains(input.askingRole())) {
            return null;
        }
        var confidence = part.recommendation() == null ? 0 : part.recommendation().confidence();
        if (confidence >= quorum.score()) {
            return null;
        }
        return new Ineligible(input.questionSet(), input.revision(), BELOW_SCORE, part.questionId(),
                "%s: the asking role '%s' has confidence %d below the declared score %d".formatted(
                        declaration, input.askingRole(), confidence, quorum.score()), applied);
    }

    private record Prepared(List<AppliedDeclaration> applied,
    Map<String, QuorumAvailability.Inspection> inspections, Map<String, DecisionDeclaration.Quorum> quorums) {
    }

    private static List<VoteTaskPlan> voteTaskPlans(CheckInput input, List<AppliedDeclaration> applied) {
        var roleQuestions = new LinkedHashMap<String, LinkedHashSet<String>>();
        for (var entry : applied) {
            for (var listed : entry.listedRoles()) {
                if (listed.name().equals(input.askingRole())) {
                    continue;
                }
                roleQuestions.computeIfAbsent(listed.name(), _ -> new LinkedHashSet<>()).add(entry.questionId());
            }
        }
        var tasks = new ArrayList<VoteTaskPlan>(roleQuestions.size());
        roleQuestions.forEach((role, questions) -> tasks.add(new VoteTaskPlan(entityKey(input.questionSet(), role),
                role, input.questionSet(), input.revision(), List.copyOf(questions))));
        return List.copyOf(tasks);
    }

    /**
     * @param questionSet the first question of the set
     * @param role        a listed role
     * @return the entity key {@code vote-<question_set>-<role>}
     * @throws IllegalArgumentException if the question set or the role breaks its form
     */
    public static String entityKey(String questionSet, String role) {
        Objects.requireNonNull(questionSet, FIELD_QUESTION_SET);
        Objects.requireNonNull(role, "role");
        if (!QUESTION_ID.matcher(questionSet).matches()) {
            throw new IllegalArgumentException("Not a question set: " + questionSet);
        }
        if (!RoleName.matches(role)) {
            throw new IllegalArgumentException("Not a role name: " + role);
        }
        return VOTE_ENTITY_PREFIX + questionSet + "-" + role;
    }

    /**
     * Reads the vote-wait bound from a unit's declaration and the compiled bounds.
     *
     * @param unit the adjudication unit
     * @return the declared vote-wait bound in seconds
     * @throws IllegalArgumentException if the unit declares no vote-wait bound, declares a non-integer, or the value
     *                                  lies outside the compiled bounds
     */
    public static int voteWaitSeconds(WorkflowDefinition unit) {
        Objects.requireNonNull(unit, "unit");
        var declared = unit.declarations().get(VOTE_WAIT_DECLARATION);
        if (declared == null) {
            throw new IllegalArgumentException(
                    "The unit '%s' declares no '%s'".formatted(unit.id(), VOTE_WAIT_DECLARATION));
        }
        if (!(declared.value() instanceof CallValue.IntValue(var seconds))) {
            throw new IllegalArgumentException(
                    "The declaration '%s' is no integer".formatted(VOTE_WAIT_DECLARATION));
        }
        return requireVoteWaitSeconds(seconds);
    }

    /**
     * @param seconds a declared vote-wait bound
     * @return the bound when it lies inside the compiled bounds
     * @throws IllegalArgumentException if the value lies outside {@value #MIN_VOTE_WAIT_SECONDS} to
     *                                  {@value #MAX_VOTE_WAIT_SECONDS}
     */
    public static int requireVoteWaitSeconds(int seconds) {
        if (seconds < MIN_VOTE_WAIT_SECONDS || seconds > MAX_VOTE_WAIT_SECONDS) {
            throw new IllegalArgumentException("The vote wait lies between %d and %d seconds: %d".formatted(
                    MIN_VOTE_WAIT_SECONDS, MAX_VOTE_WAIT_SECONDS, seconds));
        }
        return seconds;
    }

    /**
     * The vote-wait bound of one question set, counted from its creation.
     *
     * @param declaredSeconds the unit's declared {@code vote_wait_seconds}
     * @param createdAt       when the set was created
     * @since 0.1
     */
    public record VoteWait(int seconds, Instant createdAt, Instant deadline) {

        /**
         * @throws NullPointerException     if the creation instant is {@code null}
         * @throws IllegalArgumentException if the seconds lie outside the compiled bounds
         */
        public VoteWait {
            requireVoteWaitSeconds(seconds);
            Objects.requireNonNull(createdAt, "createdAt");
            Objects.requireNonNull(deadline, "deadline");
        }
    }

    /**
     * @param declaredSeconds the unit's declared {@code vote_wait_seconds}
     * @param createdAt       when the set was created
     * @return the vote-wait bound, its deadline counted from the creation
     * @throws IllegalArgumentException if the seconds lie outside the compiled bounds
     */
    public static VoteWait voteWait(int declaredSeconds, Instant createdAt) {
        requireVoteWaitSeconds(declaredSeconds);
        Objects.requireNonNull(createdAt, "createdAt");
        return new VoteWait(declaredSeconds, createdAt, createdAt.plusSeconds(declaredSeconds));
    }

    /**
     * One vote task as the end check sees it.
     *
     * @param entityKey {@code vote-<question_set>-<role>}
     * @param role      the listed role
     * @param ended     whether the vote task has ended
     * @since 0.1
     */
    public record VoteTaskState(String entityKey, String role, boolean ended) {

        /** @throws NullPointerException if a component is {@code null} */
        public VoteTaskState {
            Objects.requireNonNull(entityKey, "entityKey");
            Objects.requireNonNull(role, "role");
        }
    }

    /**
     * How the vote step ends.
     *
     * @since 0.1
     */
    public enum VoteEndState {
        /** Vote tasks are still open and the vote wait has not expired. */
        WAITING,
        /** Every vote task has ended; the votes are collected. */
        COLLECTED,
        /** The vote wait expired with at least one vote task still open; the open tasks are missing votes. */
        EXPIRED
    }

    /**
     * The end of the vote step.
     *
     * @param state    waiting, collected or expired
     * @param deadline the deadline of the vote wait
     * @param missing  the tasks still open at the deadline; empty unless the state is {@link VoteEndState#EXPIRED}
     * @since 0.1
     */
    public record VoteEnd(VoteEndState state, Instant deadline, List<VoteTaskState> missing) {

        /** @throws NullPointerException if a component is {@code null} */
        public VoteEnd {
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(deadline, "deadline");
            missing = List.copyOf(Objects.requireNonNull(missing, "missing"));
        }

        /** @return whether the unit ends at this check */
        public boolean ended() {
            return state != VoteEndState.WAITING;
        }
    }

    /**
     * Decides whether the vote step of a question set ends: it ends when every vote task has ended
     * ({@link VoteEndState#COLLECTED}) or when the vote wait is reached with a task still open
     * ({@link VoteEndState#EXPIRED}); the open tasks are the missing votes.
     *
     * @param wait  the vote wait, counted from the set's creation
     * @param tasks the vote tasks of the set
     * @param now   the instant of the check
     * @return the end of the vote step
     * @throws NullPointerException if a component is {@code null}
     */
    public static VoteEnd end(VoteWait wait, List<VoteTaskState> tasks, Instant now) {
        Objects.requireNonNull(wait, "wait");
        Objects.requireNonNull(tasks, "tasks");
        Objects.requireNonNull(now, "now");
        var open = tasks.stream().filter(task -> !Objects.requireNonNull(task, "task").ended()).toList();
        if (open.isEmpty()) {
            return new VoteEnd(VoteEndState.COLLECTED, wait.deadline(), List.of());
        }
        if (!now.isBefore(wait.deadline())) {
            return new VoteEnd(VoteEndState.EXPIRED, wait.deadline(), open);
        }
        return new VoteEnd(VoteEndState.WAITING, wait.deadline(), List.of());
    }

    /**
     * @param unit the adjudication unit
     * @return the unit's vote-wait bound in seconds, checked against the compiled bounds
     */
    public static int declaredVoteWait(WorkflowDefinition unit) {
        return voteWaitSeconds(unit);
    }
}
