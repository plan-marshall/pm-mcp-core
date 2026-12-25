/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Resolves a named role to its effective configuration at one read (PM-WORK-1, Role Assignment and Validation). The
 * catalog holds the three role sets and the port through which everything outside an artifact is read; every call loads
 * the sets afresh and reads the assignments, the catalogues and the skills again, so an edited artifact, a changed
 * assignment or a new plan override applies to the next composition, task creation and offer.
 * <p>
 * The harness, model and effort are taken in the specification's order: the artifact of the set that defines the role
 * supplies its three members at its level, the machine assignment follows the machine artifact, the project assignment
 * follows the project artifact, and the plan's override comes last. Each level changes only the members it names.
 * <p>
 * A role whose artifact is absent or invalid, or whose effective values fail validation, resolves to
 * {@link RoleResolution.Undefined} with the reason of the table where one exists. The steward is resolved from the
 * machine configuration and the default assignment instead of its artifact, whichever method a caller uses.
 *
 * @since 0.1
 */
public final class RoleCatalog {

    /** The shipped role of the machine's advisor. */
    public static final String STEWARD = "steward";

    /** The shipped role that scores a rubric item of the role grading. */
    public static final String JUDGE = "judge";

    /** The role that proposes the labels of a kit item at its intake, exempt from qualification. */
    public static final String KIT_LABELLER = "kit-labeller";

    /** The shipped role that screens untrusted text and, with the prompt {@code kit-item}, the items of a kit. */
    public static final String SCREENER = "screener";

    /** The shipped roles of the class {@code zero_tool} (Model Work § Default Roles). */
    public static final Set<String> SHIPPED_ZERO_TOOL_ROLES = Set.of(SCREENER, JUDGE, KIT_LABELLER);

    private static final Pattern VERSION = Pattern.compile("^(\\d+)\\.(\\d+)(?:\\..*)?$");

    private final RoleSets sets;
    private final RoleEnvironment environment;

    /**
     * @param sets        the three role sets
     * @param environment the port through which everything outside an artifact is read
     */
    public RoleCatalog(RoleSets sets, RoleEnvironment environment) {
        this.sets = sets;
        this.environment = environment;
    }

    /**
     * @param planOverrides the plan's own values of the roles, from its {@code overrides.json}
     * @return the resolver a composition of that plan uses
     */
    public RoleResolver forPlan(RoleAssignments planOverrides) {
        return role -> resolve(role, planOverrides.forRole(role).orElse(RoleAssignment.none()));
    }

    /**
     * @param roleName     a role name
     * @param planOverride the plan's override of the role, which wins over every store
     * @return the effective configuration, or why the role is undefined
     */
    public RoleResolution resolve(String roleName, RoleAssignment planOverride) {
        if (STEWARD.equals(roleName)) {
            return resolveSteward();
        }
        var set = RoleSetLoader.load(sets);
        var artifact = set.effective(roleName);
        if (artifact.isEmpty()) {
            return absent(roleName, set);
        }
        var kind = set.kind(roleName).orElseThrow();
        var values = base(artifact.get());
        if (kind != RoleSetKind.PROJECT) {
            values = assignment(environment.machineAssignments().orElse(null), roleName).over(values);
        }
        values = assignment(environment.projectAssignments().orElse(null), roleName).over(values);
        var effective = planOverride.over(values);
        return effective(artifact.get(), Objects.requireNonNull(effective.harness(), "harness"),
                Objects.requireNonNull(effective.model(), "model"),
                Objects.requireNonNull(effective.effort(), "effort"), false);
    }

    /**
     * Resolves the machine's advisor (PM-WORK-1, Steward Role): its harness from {@code harnesses.default} of
     * {@code machine-config.json}, its model from the tier {@code standard} of that harness's profile, and the effort of
     * its default assignment; its artifact's {@code harness} and {@code model} are not read, no assignment or override
     * names it, and {@code model_not_allowed} never applies.
     *
     * @return the steward's effective configuration, or why it is undefined
     */
    public RoleResolution resolveSteward() {
        var set = RoleSetLoader.load(sets);
        var artifact = set.effective(STEWARD);
        if (artifact.isEmpty()) {
            return absent(STEWARD, set);
        }
        var configuration = StewardConfiguration.resolve(environment);
        if (configuration.isEmpty()) {
            return new RoleResolution.Undefined(STEWARD, RoleValidationReason.HARNESS_UNKNOWN,
                    "the machine's default harness or its tier 'standard' is not configured");
        }
        var steward = configuration.get();
        return effective(artifact.get(), steward.harness(), steward.model(), steward.effort(), true);
    }

    private RoleResolution effective(RoleArtifact artifact, String harness, String model, EffortValue effort,
            boolean steward) {
        var profile = environment.profile(harness).orElse(null);
        var enrolled = environment.enrolledHarness(harness).orElse(null);
        var catalogue = environment.projectCatalogue().or(environment::machineCatalogue).orElse(null);
        try {
            var skills = RoleValidation.check(artifact, new RoleValidation.Values(harness, model, effort), profile,
                    enrolled, catalogue, environment, steward);
            var version = majorMinor(Objects.requireNonNull(enrolled, "enrolled").version());
            var weights = environment.weightsIdentity(harness, model).orElse(null);
            return new RoleResolution.Defined(EffectiveRole.of(artifact, harness, model, effort, skills, version,
                    weights, Objects.requireNonNull(profile, "profile")));
        } catch (RoleRefusal refusal) {
            return new RoleResolution.Undefined(artifact.name(), refusal.reason(), refusal.detail());
        } catch (IllegalArgumentException invalidVersion) {
            return new RoleResolution.Undefined(artifact.name(), RoleValidationReason.HARNESS_UNKNOWN,
                    invalidVersion.getMessage());
        }
    }

    private static RoleAssignment assignment(@Nullable RoleAssignments assignments, String roleName) {
        return assignments == null ? RoleAssignment.none()
                : assignments.forRole(roleName).orElse(RoleAssignment.none());
    }

    private static RoleAssignment base(RoleArtifact artifact) {
        return new RoleAssignment(artifact.harness(), artifact.model(), artifact.effort());
    }

    private static RoleResolution absent(String roleName, RoleSet set) {
        return set.refusal(roleName)
                .<RoleResolution>map(refusal -> new RoleResolution.Undefined(roleName,
                        refusal.refusal().reason(), refusal.refusal().detail()))
                .orElseGet(() -> new RoleResolution.Undefined(roleName, null,
                        "no role set defines the role"));
    }

    /**
     * @param version the exact version an enrolled harness reported
     * @return its major.minor, which binds a qualification record and both role digests
     * @throws IllegalArgumentException if the version does not begin with {@code <major>.<minor>}
     */
    public static String majorMinor(String version) {
        var matcher = VERSION.matcher(version);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("the enrolled version '%s' has no major.minor".formatted(version));
        }
        return matcher.group(1) + "." + matcher.group(2);
    }
}
