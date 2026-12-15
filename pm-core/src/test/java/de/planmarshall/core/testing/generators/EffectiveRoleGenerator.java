/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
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
import de.planmarshall.core.role.RoleSkill;

/**
 * Generates a valid read-only {@link EffectiveRole} with the requested role name and generated harness, model, effort
 * and profile values: the shape the routing and primitive tests of the chat need.
 *
 * @since 0.1
 */
public final class EffectiveRoleGenerator implements TypedGenerator<EffectiveRole> {

    private final String name;

    /**
     * @param name the role name the artifact and its skill URI carry
     */
    public EffectiveRoleGenerator(String name) {
        this.name = name;
    }

    @Override
    public EffectiveRole next() {
        var harness = "acme-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var model = "model-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var frontier = "model-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var fast = "model-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var digest = "%064x".formatted(Generators.longs().next());
        var profileDigest = "sha256:%064x".formatted(Generators.longs().next());
        var description = CoreGenerators.lowerCaseWords(3, 10).next() + " role";
        var count = Generators.integers(1, 5).next();
        var budgetFloorSeconds = Generators.integers(60, 86_400).next();
        var artifact = RoleArtifactValidator.validate("""
                {"format_version":1,"name":"%s","description":"%s","class":"read_only",
                 "tools":["pm_wait","pm_state","pm_do","pm_skill","pm_skill_file"],
                 "harness":"%s","model":"%s","effort":null,"form":"fresh","count":%d,
                 "skills":["skill://pm/role/%s/SKILL.md"],"budget_floor_seconds":%d}
                """.formatted(name, description, harness, model, count, name, budgetFloorSeconds)
                .getBytes(StandardCharsets.UTF_8), name);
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
                List.of(new RoleSkill("skill://pm/role/" + name + "/SKILL.md", digest)), harnessVersion, null,
                profile);
    }

    @Override
    public Class<EffectiveRole> getType() {
        return EffectiveRole.class;
    }
}
