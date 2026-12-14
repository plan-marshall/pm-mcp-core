/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.HarnessProfile;
import de.planmarshall.core.role.RoleArtifactValidator;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.RoleSkill;

/**
 * Shared role fixtures of the chat tests: one effective read-only role for the routing and primitive tests.
 */
// Fixture helper, not a test class: the harness and model names are fixture contract, the rest is fixed fixture data.
public final class ChatFixtures {

    /** The planning role of a plan. */
    public static final String REPLAN = "replan";

    private static final String HARNESS = "acme-cli";
    private static final String MODEL = "acme-standard";
    private static final String DIGEST = "a".repeat(64);
    private static final String PROFILE_DIGEST = "sha256:" + "b".repeat(64);

    private ChatFixtures() {
    }

    /**
     * @param name the role name
     * @return an effective read-only fresh role on the fixture harness
     */
    public static EffectiveRole effectiveRole(String name) {
        var artifact = RoleArtifactValidator.validate("""
                {"format_version":1,"name":"%s","description":"A role.","class":"read_only",
                 "tools":["pm_wait","pm_state","pm_do","pm_skill","pm_skill_file"],
                 "harness":"%s","model":"%s","effort":null,"form":"fresh","count":2,
                 "skills":["skill://pm/role/%s/SKILL.md"],"budget_floor_seconds":300}
                """.formatted(name, HARNESS, MODEL, name).getBytes(StandardCharsets.UTF_8), name);
        var classes = new LinkedHashMap<RoleClass, HarnessProfile.ToolSet>();
        classes.put(RoleClass.WRITER, HarnessProfile.ToolSet.ENFORCED);
        classes.put(RoleClass.READ_ONLY, HarnessProfile.ToolSet.ADVISORY);
        classes.put(RoleClass.ZERO_TOOL, HarnessProfile.ToolSet.ENFORCED);
        var profile = new HarnessProfile(HARNESS, true, true, Set.of("*"), classes,
                Map.of(MODEL, List.of("medium", "high")),
                Map.of("frontier", "acme-frontier", "standard", MODEL, "fast", "acme-fast"),
                400_000, 3, new HarnessProfile.Resumability(true, 600, true, 604_800), "ask_user",
                PROFILE_DIGEST);
        return EffectiveRole.of(artifact, HARNESS, MODEL, new EffortValue(null),
                List.of(new RoleSkill("skill://pm/role/" + name + "/SKILL.md", DIGEST)), "1.42", null, profile);
    }

    /**
     * @param names the defined role names
     * @return a resolver that defines those roles and refuses every other role as absent
     */
    public static RoleResolver roles(Set<String> names) {
        var roles = new LinkedHashMap<String, EffectiveRole>();
        for (var name : names) {
            roles.put(name, effectiveRole(name));
        }
        return name -> roles.containsKey(name)
                ? new RoleResolution.Defined(roles.get(name))
                : new RoleResolution.Undefined(name, null, "the role is absent from the fixture set");
    }
}
