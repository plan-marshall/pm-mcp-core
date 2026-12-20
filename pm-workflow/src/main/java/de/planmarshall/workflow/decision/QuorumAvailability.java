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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.RoleValidationReason;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.model.AvailabilityGuard;
import de.planmarshall.workflow.model.ModelIdentity;
import de.planmarshall.workflow.model.QualificationLookup;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The per-declaration availability and validation check of a quorum (Model Work § Decision Declarations,
 * <em>Available and qualified</em> and <em>Validation</em>; § The Adjudication, step <em>Check</em>): a listed role
 * exists and is a valid {@code read_only} role, no two listed roles name one model by their model identity, its
 * start-failure guard does not hold, and a valid qualification record exists for its qualification digest.
 * <p>
 * The check is read fresh at every call: a role artifact may change after the composition, so the adjudication checks
 * the declarations of its set's kinds again. A listed role whose artifact is undefined only because of
 * {@link RoleValidationReason#HARNESS_NOT_ELIGIBLE} or {@link RoleValidationReason#HARNESS_UNKNOWN} is
 * {@link #ROLE_UNAVAILABLE}, not {@link #QUORUM_INVALID}: a role on a harness that is not yet eligible for workers
 * stays unavailable until it is. The check reports the refusals in the order of the specification's validation table
 * and adjudication check: {@link #QUORUM_INVALID} and {@link #QUORUM_NOT_DIVERSE} first,
 * {@link #ROLE_UNAVAILABLE} second and {@link #ROLE_UNQUALIFIED} last; {@link #inspect} exposes the three stages apart
 * so the caller that applies the unit's check order can place calibration between them.
 *
 * @since 0.1
 */
@UtilityClass
public class QuorumAvailability {

    /** A listed role is absent, invalid for a reason other than harness eligibility, or not {@code read_only}. */
    public static final String QUORUM_INVALID = "quorum_invalid";

    /** Two listed roles of one declaration name one model by their model identity. */
    public static final String QUORUM_NOT_DIVERSE = "quorum_not_diverse";

    /** A listed role is unavailable: a harness that is not eligible or enrolled, or a holding start-failure guard. */
    public static final String ROLE_UNAVAILABLE = "role_unavailable";

    /** A listed role has no valid qualification record for its qualification digest. */
    public static final String ROLE_UNQUALIFIED = "role_unqualified";

    /**
     * A listed role with its ready name, in declaration order.
     *
     * @param name the role name as the declaration lists it
     * @param role the effective role
     * @since 0.1
     */
    public record ListedRole(String name, EffectiveRole role) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ListedRole {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(role, "role");
        }
    }

    /**
     * One refusal of a declaration check, naming the declaration and what failed.
     *
     * @param reason      one of {@link #QUORUM_INVALID}, {@link #QUORUM_NOT_DIVERSE}, {@link #ROLE_UNAVAILABLE} or
     *                    {@link #ROLE_UNQUALIFIED}
     * @param declaration the declaration as the unit writes it, for example
     *                    {@code decide approach -> quorum(quorum-a, quorum-b, 90)}
     * @param detail      what is wrong, naming the role and the value where one exists
     * @since 0.1
     */
    public record Refusal(String reason, String declaration, String detail) {

        /** @throws NullPointerException if a component is {@code null} */
        public Refusal {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(declaration, "declaration");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * The three stages of the declaration check, computed independently so the caller applies them in the order of
     * the specification's adjudication check ({@code quorum_invalid}, calibration, {@code role_unavailable},
     * {@code role_unqualified}).
     *
     * @param validation    the first refusal of {@link #QUORUM_INVALID} or {@link #QUORUM_NOT_DIVERSE}; empty when the
     *                      declaration is valid
     * @param availability  the first {@link #ROLE_UNAVAILABLE}; empty when every listed role is available
     * @param qualification the first {@link #ROLE_UNQUALIFIED}; empty when every listed role is qualified
     * @param roles         the listed effective roles in declaration order, empty when the declaration cannot resolve
     *                      them
     * @since 0.1
     */
    @Builder
    public record Inspection(Optional<Refusal> validation, Optional<Refusal> availability,
    Optional<Refusal> qualification, List<ListedRole> roles) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Inspection {
            Objects.requireNonNull(validation, "validation");
            Objects.requireNonNull(availability, "availability");
            Objects.requireNonNull(qualification, "qualification");
            roles = List.copyOf(roles);
        }

        /** @return the first refusal in the specification's order of the two-stage check, empty when available */
        public Optional<Refusal> firstRefusal() {
            if (validation.isPresent()) {
                return validation;
            }
            if (availability.isPresent()) {
                return availability;
            }
            return qualification;
        }
    }

    /**
     * The check result of one decision declaration.
     *
     * @since 0.1
     */
    public sealed interface Result permits Ask, Available, Refused {

        /** @return the listed roles when the declaration is a passing quorum; empty for {@link Ask} */
        Optional<List<ListedRole>> listedRoles();
    }

    /**
     * The declaration is {@code ask}: the question goes to the operator and lists no quorum role.
     *
     * @since 0.1
     */
    public record Ask() implements Result {

        @Override
        public Optional<List<ListedRole>> listedRoles() {
            return Optional.empty();
        }
    }

    /**
     * The declaration is a quorum whose listed roles are available and qualified for their forms and distinct by model
     * identity.
     *
     * @param roles the listed effective roles in declaration order
     * @since 0.1
     */
    public record Available(List<ListedRole> roles) implements Result {

        /**
         * @throws NullPointerException if the list is {@code null}
         */
        public Available {
            roles = List.copyOf(roles);
        }

        @Override
        public Optional<List<ListedRole>> listedRoles() {
            return Optional.of(roles);
        }
    }

    /**
     * The declaration was refused.
     *
     * @param refusal the refusal, naming the declaration
     * @since 0.1
     */
    public record Refused(Refusal refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }

        @Override
        public Optional<List<ListedRole>> listedRoles() {
            return Optional.empty();
        }
    }

    /**
     * Checks one decision declaration of one decision kind, reading availability and qualification at the time of the
     * call.
     *
     * @param decisionKind   the decision kind the declaration is for
     * @param declaration    the declaration
     * @param roles          the resolver of the effective role set
     * @param qualifications the qualification lookup
     * @param guard          the start-failure guard
     * @param site           the unit or state the declaration belongs to, named by a refusal
     * @return the check result
     * @throws NullPointerException if a component other than the declaration is {@code null}
     */
    public static Result check(String decisionKind, DecisionDeclaration declaration, RoleResolver roles,
            QualificationLookup qualifications, AvailabilityGuard guard, String site) {
        Objects.requireNonNull(decisionKind, "decisionKind");
        Objects.requireNonNull(declaration, "declaration");
        Objects.requireNonNull(roles, "roles");
        Objects.requireNonNull(qualifications, "qualifications");
        Objects.requireNonNull(guard, "guard");
        Objects.requireNonNull(site, "site");
        if (declaration instanceof DecisionDeclaration.Ask) {
            return new Ask();
        }
        var quorum = (DecisionDeclaration.Quorum) declaration;
        var inspection = inspect(decisionKind, quorum, roles, qualifications, guard, site);
        var refusal = inspection.firstRefusal();
        return refusal.isPresent() ? new Refused(refusal.get()) : new Available(inspection.roles());
    }

    /**
     * Computes the validation, availability and qualification stages of one quorum declaration.
     *
     * @param decisionKind   the decision kind the declaration is for
     * @param quorum         the quorum declaration
     * @param roles          the resolver of the effective role set
     * @param qualifications the qualification lookup
     * @param guard          the start-failure guard
     * @param site           the unit or state the declaration belongs to, named by a refusal
     * @return the stages and the resolved listed roles
     * @throws NullPointerException if a component is {@code null}
     */
    public static Inspection inspect(String decisionKind, DecisionDeclaration.Quorum quorum, RoleResolver roles,
            QualificationLookup qualifications, AvailabilityGuard guard, String site) {
        Objects.requireNonNull(decisionKind, "decisionKind");
        Objects.requireNonNull(quorum, "quorum");
        Objects.requireNonNull(roles, "roles");
        Objects.requireNonNull(qualifications, "qualifications");
        Objects.requireNonNull(guard, "guard");
        Objects.requireNonNull(site, "site");
        var declaration = label(decisionKind, quorum);
        var listed = new ArrayList<ListedRole>(quorum.roles().size());
        Optional<Refusal> validation = Optional.empty();
        for (var name : quorum.roles()) {
            var resolution = roles.resolve(name);
            if (resolution instanceof RoleResolution.Undefined undefined) {
                if (isHarnessAvailability(undefined.reason())) {
                    // the role exists on a harness that is not yet eligible for workers: unavailable, not invalid
                    continue;
                }
                if (validation.isEmpty()) {
                    validation = Optional.of(new Refusal(QUORUM_INVALID, declaration,
                            describe(declaration, "the role '%s' is not defined: %s".formatted(name,
                                    undefined.detail()))));
                }
                continue;
            }
            var role = ((RoleResolution.Defined) resolution).role();
            if (role.roleClass() != RoleClass.READ_ONLY) {
                if (validation.isEmpty()) {
                    validation = Optional.of(new Refusal(QUORUM_INVALID, declaration,
                            describe(declaration, "the role '%s' is %s, a quorum lists only read_only roles"
                                    .formatted(name, role.roleClass().wireName()))));
                }
                continue;
            }
            listed.add(new ListedRole(name, role));
        }
        if (validation.isEmpty()) {
            validation = diversity(declaration, listed, site);
        }
        var availability = Optional.<Refusal>empty();
        var qualification = Optional.<Refusal>empty();
        for (var name : quorum.roles()) {
            var resolution = roles.resolve(name);
            if (resolution instanceof RoleResolution.Undefined undefined) {
                if (availability.isEmpty()) {
                    availability = Optional.of(new Refusal(ROLE_UNAVAILABLE, declaration,
                            describe(declaration, "the role '%s' is unavailable: %s".formatted(name,
                                    undefined.detail()))));
                }
                continue;
            }
            var role = ((RoleResolution.Defined) resolution).role();
            if (availability.isEmpty() && guard.holds(name, role.harness())) {
                availability = Optional.of(new Refusal(ROLE_UNAVAILABLE, declaration,
                        describe(declaration, "the start-failure guard of the role '%s' on '%s' holds"
                                .formatted(name, role.harness()))));
            }
            if (qualification.isEmpty()
                    && qualifications.qualifiedForm(name, role.qualificationDigest(), role.form()).isEmpty()) {
                qualification = Optional.of(new Refusal(ROLE_UNQUALIFIED, declaration,
                        describe(declaration, "no valid qualification record covers the role '%s'"
                                .formatted(name))));
            }
        }
        return new Inspection(validation, availability, qualification, List.copyOf(listed));
    }

    private static boolean isHarnessAvailability(@Nullable RoleValidationReason reason) {
        return reason == RoleValidationReason.HARNESS_NOT_ELIGIBLE || reason == RoleValidationReason.HARNESS_UNKNOWN;
    }

    private static Optional<Refusal> diversity(String declaration, List<ListedRole> listed, String site) {
        for (var first = 0; first < listed.size(); first++) {
            for (var second = first + 1; second < listed.size(); second++) {
                var firstRole = listed.get(first);
                var secondRole = listed.get(second);
                var identity = ModelIdentity.shared(firstRole.role(), secondRole.role());
                if (identity.isPresent()) {
                    return Optional.of(new Refusal(QUORUM_NOT_DIVERSE, declaration,
                            describe(declaration, "the roles '%s' (%s) and '%s' (%s) name the same model by the identity '%s'"
                                    .formatted(firstRole.name(), firstRole.role().model(), secondRole.name(),
                                            secondRole.role().model(), identity.get()))));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * @param decisionKind the decision kind
     * @param quorum       the declaration
     * @return the declaration in the unit grammar
     */
    public static String label(String decisionKind, DecisionDeclaration.Quorum quorum) {
        return "decide %s -> quorum(%s, %d)".formatted(decisionKind,
                String.join(", ", quorum.roles()), quorum.score());
    }

    private static String describe(String declaration, String detail) {
        return "%s: %s".formatted(declaration, detail);
    }
}
