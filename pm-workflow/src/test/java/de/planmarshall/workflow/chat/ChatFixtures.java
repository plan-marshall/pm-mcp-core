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

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.HarnessProfile;
import de.planmarshall.core.role.RoleArtifactValidator;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.testing.generators.CoreGenerators;
import lombok.experimental.UtilityClass;

/**
 * Shared role fixtures of the chat tests: one effective read-only role for the routing and primitive tests.
 */
@UtilityClass
public class ChatFixtures {

    /** The planning role of a plan. */
    public static final String REPLAN = "replan";

    /**
     * @param name the role name
     * @return an effective read-only fresh role on a generated harness profile
     */
    public static EffectiveRole effectiveRole(String name) {
        var harness = "acme-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var model = "model-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var frontier = "model-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var fast = "model-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var digest = "%064x".formatted(Generators.longs().next());
        var profileDigest = "sha256:%064x".formatted(Generators.longs().next());
        var artifact = RoleArtifactValidator.validate("""
                {"format_version":1,"name":"%s","description":"A role.","class":"read_only",
                 "tools":["pm_wait","pm_state","pm_do","pm_skill","pm_skill_file"],
                 "harness":"%s","model":"%s","effort":null,"form":"fresh","count":2,
                 "skills":["skill://pm/role/%s/SKILL.md"],"budget_floor_seconds":300}
                """.formatted(name, harness, model, name).getBytes(StandardCharsets.UTF_8), name);
        var classes = new LinkedHashMap<RoleClass, HarnessProfile.ToolSet>();
        classes.put(RoleClass.WRITER, HarnessProfile.ToolSet.ENFORCED);
        classes.put(RoleClass.READ_ONLY, HarnessProfile.ToolSet.ADVISORY);
        classes.put(RoleClass.ZERO_TOOL, HarnessProfile.ToolSet.ENFORCED);
        var profile = new HarnessProfile(harness, true, true, Set.of("*"), classes,
                Map.of(model, List.of("medium", "high")),
                Map.of("frontier", frontier, "standard", model, "fast", fast),
                Generators.integers(1, 1_000_000).next(),
                Generators.integers(1, 10).next(),
                new HarnessProfile.Resumability(true, Generators.integers(1, 600).next(), true,
                        Generators.integers(1, 604_800).next()),
                "ask_user", profileDigest);
        var harnessVersion = Generators.integers(1, 9).next() + "." + Generators.integers(0, 9).next();
        return EffectiveRole.of(artifact, harness, model, new EffortValue(null),
                List.of(new RoleSkill("skill://pm/role/" + name + "/SKILL.md", digest)), harnessVersion, null, profile);
    }
}
