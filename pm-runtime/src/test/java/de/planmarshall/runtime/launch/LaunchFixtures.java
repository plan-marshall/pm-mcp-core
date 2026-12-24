/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.launch;

import de.cuioss.test.generator.Generators;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.InstantSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.LoadedProfile;
import de.planmarshall.core.profile.ProfileSetKind;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The fixture profile, role and enrolment of the launch tests. The instants of the enrolment and the clock and the
 * executable digest are drawn per call from the generator artifacts; the profile document, the harness id
 * {@code claude}, the tier, effort and skill URIs and the shim text are the fixture profile's contract, which the
 * composer renders and the tests read back.
 */
@UtilityClass
final class LaunchFixtures {

    static final String SHIM = "Skills of plan-marshall arrive in-band or are named by a skill://pm/ URI.";

    /** @return a generated instant, for the enrolment and the clock of one launch */
    static Instant now() {
        return Instant.ofEpochSecond(Generators.longs(EARLIEST_EPOCH_SECOND, LATEST_EPOCH_SECOND).next());
    }

    /** @return a generated digest of the enrolled executable, which the composer records and never computes */
    static String executableDigest() {
        return RuntimeGenerators.sha256Digests().next();
    }

    /** The first epoch second drawn, 2000-01-01T00:00:00Z. */
    private static final long EARLIEST_EPOCH_SECOND = 946_684_800L;

    /** The last epoch second drawn, 2100-01-01T00:00:00Z. */
    private static final long LATEST_EPOCH_SECOND = 4_102_444_800L;

    static LoadedProfile profile() {
        return profile(document());
    }

    static LoadedProfile profileForHarness(String harnessId) {
        return profile(document().replace("\"harness_id\": \"claude\"", "\"harness_id\": \"" + harnessId + "\""));
    }

    static LoadedProfile profile(String document) {
        var bytes = document.getBytes(StandardCharsets.UTF_8);
        return new LoadedProfile("claude", ProfileSetKind.SHIPPED, JsonDocument.parse(bytes, "profile"), bytes,
                LoadedProfile.State.VERIFIED, null);
    }

    static String document() {
        return """
                {
                  "schema_version": 1,
                  "harness_id": "claude",
                  "identity": { "version_probe": ["--version"], "version_pattern": "(\\\\d+\\\\.\\\\d+\\\\.\\\\d+)" },
                  "headless": {
                    "executable": "claude",
                    "argv": ["-p", "--no-session-persistence", "--model", "{{model}}",
                             "--effort", "{{effort}}", "--prompt-file", "{{prompt_file}}",
                             "--mcp-config", "{{mcp_config}}", "--json-schema", "{{result_schema}}",
                             "--allowedTools", "{{tools}}", "--agents", "{{agent}}"],
                    "classes": {
                      "writer": { "args": [], "tool_set": "enforced" },
                      "read_only": { "args": [], "tool_set": "enforced" },
                      "zero_tool": { "args": ["--setting-sources", "", "--max-turns", "1"] }
                    },
                    "agent_mode": "inline",
                    "mcp_config": { "delivery": "slot", "exclusive": true },
                    "env": { "DISABLE_TOOL_SEARCH": "1" },
                    "output": { "format": "stream_json", "result_pointer": "/result" },
                    "model_tiers": { "frontier": "claude-opus-4-1", "standard": "claude-sonnet-4",
                                     "fast": "claude-haiku-3" },
                    "model_efforts": { "*": ["low", "medium", "high"] },
                    "resource_tools": ["resources_list", "resources_read"],
                    "writable_paths": ["~/.claude.json", "~/.claude/sessions"],
                    "data_home": null,
                    "session_residue": "ephemeral",
                    "resumability": { "hold": false,
                                      "resume": { "argv": ["--resume", "{{session_id}}", "-p",
                                                           "--prompt-file", "{{prompt_file}}"],
                                                  "max_age_seconds": 3600 } },
                    "capabilities": ["result_schema", "ephemeral", "project_settings_control",
                                     "extension_isolation"],
                    "update_evidence": { "method": "code_signature", "signer": "Example Inc" },
                    "supported_versions": ">=1.0.0 <2.0.0"
                  }
                }
                """;
    }

    static HeadlessBlock block() {
        return HeadlessBlock.of(profile());
    }

    /**
     * @return the fixture document with a shell metacharacter in the template element that carries {@code {{tools}}}
     */
    static String documentWithInlineSettings(String inlineSettings) {
        return document().replace("\"agent_mode\": \"inline\",",
                "\"agent_mode\": \"inline\",\n                    \"inline_settings\": " + inlineSettings + ",");
    }

    static String documentWithMetacharacterInArgv() {
        return document().replace("\"--allowedTools\", \"{{tools}}\"", "\"--allowedTools\", \"{{tools}} ;\"");
    }

    /** The literal tail of the {@code {{model}}} element of {@link #documentWithTrailingLiteralsAfterKnownSlots()}. */
    static final String MODEL_TAIL = "-1";

    /** The literal tail of the {@code {{cwd}}} element of {@link #documentWithTrailingLiteralsAfterKnownSlots()}. */
    static final String CWD_TAIL = "/pm";

    /** The literal prefix of the {@code {{prompt_file}}} element of {@link #documentWithBoundedSingleSlots()}. */
    static final String PROMPT_PREFIX = "file:";

    /** The literal suffix of the {@code {{prompt_file}}} element of {@link #documentWithBoundedSingleSlots()}. */
    static final String PROMPT_SUFFIX = ".md";

    /** The literal prefix of the {@code {{session_id}}} element of {@link #documentWithBoundedSingleSlots()}. */
    static final String SESSION_PREFIX = "id=";

    /** The literal suffix of the {@code {{session_id}}} element of {@link #documentWithBoundedSingleSlots()}. */
    static final String SESSION_SUFFIX = "-end";

    /** The literal between the two slots of the resume element of {@link #documentWithTwoSlotsInOneElement()}. */
    static final String SLOT_SEPARATOR = "-";

    /**
     * @return the fixture document whose {@code {{model}}} element ends in {@link #MODEL_TAIL} and which carries a
     *         {@code --cwd} pair whose {@code {{cwd}}} element ends in {@link #CWD_TAIL}, right after the model pair
     */
    static String documentWithTrailingLiteralsAfterKnownSlots() {
        return document().replace("\"--model\", \"{{model}}\"", "\"--model\", \"{{model}}" + MODEL_TAIL
                + "\", \"--cwd\", \"{{cwd}}" + CWD_TAIL + "\"");
    }

    /**
     * @param slot   the JSON slot whose element gains the literals, {@code mcp_config} or {@code agent}
     * @param prefix the literal before the slot
     * @param suffix the literal after the slot
     * @return the fixture document whose element of the JSON slot carries a literal prefix and suffix
     */
    static String documentWithLiteralsAroundJsonSlot(String slot, String prefix, String suffix) {
        return document().replace("\"{{" + slot + "}}\"", "\"" + prefix + "{{" + slot + "}}" + suffix + "\"");
    }

    /**
     * @return the fixture document whose {@code {{prompt_file}}} and {@code {{session_id}}} elements are each the only
     *         slot of their element, bounded by a literal prefix and suffix
     */
    static String documentWithBoundedSingleSlots() {
        return document()
                .replace("\"{{prompt_file}}\"", "\"" + PROMPT_PREFIX + "{{prompt_file}}" + PROMPT_SUFFIX + "\"")
                .replace("\"{{session_id}}\"", "\"" + SESSION_PREFIX + "{{session_id}}" + SESSION_SUFFIX + "\"");
    }

    /**
     * @return the fixture document whose {@code {{model}}} element carries {@code {{model}}}, the literal
     *         {@link #SLOT_SEPARATOR} and {@code {{effort}}}: two slots in one element, the known one first
     */
    static String documentWithKnownSlotBeforeLiteralInATwoSlotElement() {
        return document().replace("\"--model\", \"{{model}}\"", "\"--model\", \"{{model}}" + SLOT_SEPARATOR
                + "{{effort}}\"");
    }

    /**
     * @return the fixture document whose {@code {{model}}} element carries {@code {{model}}{{effort}}}: two slots
     *         that touch, which the profile validation refuses and the check must refuse itself
     */
    static String documentWithAdjacentSlotsInArgv() {
        return document().replace("\"--model\", \"{{model}}\"", "\"--model\", \"{{model}}{{effort}}\"");
    }

    /**
     * @return the fixture document whose {@code {{session_id}}} element carries {@code {{session_id}}}, the literal
     *         {@link #SLOT_SEPARATOR} and {@code {{model}}}: two slots in one element, the unknown one first
     */
    static String documentWithTwoSlotsInOneElement() {
        return document().replace("\"{{session_id}}\"", "\"{{session_id}}" + SLOT_SEPARATOR + "{{model}}\"");
    }

    static RoleArtifact artifact(RoleClass roleClass, String model, String effort, RoleForm form,
            List<String> skills) {
        var tools = roleClass == RoleClass.ZERO_TOOL
                ? List.<String>of()
                : List.of("read_file", "pm_state", "pm_do");
        return new RoleArtifact(1, "implementer", "the implementer", roleClass, tools, "claude", model,
                new EffortValue(effort), form, 1, skills, null, 60, null, new RoleArtifact.Questions(0, 0),
                Map.of());
    }

    static EffectiveRole role(RoleClass roleClass, String model, String effort, RoleForm form, SkillSource skills,
            List<String> skillUris) {
        return roleWithIdleWakeups(roleClass, model, effort, form, skills, skillUris, 3);
    }

    /** A role whose idle wake-up bound is the caller's, so a test drives the bound instead of the fixture's default. */
    static EffectiveRole roleWithIdleWakeups(RoleClass roleClass, String model, String effort, RoleForm form,
            SkillSource skills, List<String> skillUris, int idleWakeups) {
        var resolved = skillUris.stream().map(uri -> new RoleSkill(uri, skills.resolve(uri).orElseThrow().digest()))
                .toList();
        return new EffectiveRole(artifact(roleClass, model, effort, form, skillUris), "claude", model, new EffortValue(
                        effort), resolved, "1.5", null, new RoleArtifact.Questions(0, 3600), Map.of(), 400_000,
                idleWakeups, PROFILE_DIGEST);
    }

    static EffectiveRole writer(SkillSource skills) {
        return role(RoleClass.WRITER, "frontier", "max", RoleForm.FRESH, skills, List.of(ROLE_SKILL));
    }

    static EffectiveRole roleWithoutIdleWakeups(RoleClass roleClass, String model, String effort, RoleForm form,
            SkillSource skills, List<String> skillUris) {
        var resolved = skillUris.stream().map(uri -> new RoleSkill(uri, skills.resolve(uri).orElseThrow().digest()))
                .toList();
        return new EffectiveRole(artifact(roleClass, model, effort, form, skillUris), "claude", model,
                new EffortValue(effort), resolved, "1.5", null, new RoleArtifact.Questions(0, 3600), Map.of(), 400_000,
                null, PROFILE_DIGEST);
    }

    static EffectiveRole roleWithHarness(String harness, SkillSource skills) {
        var artifact = new RoleArtifact(1, "implementer", "the implementer", RoleClass.WRITER, List.of("read_file"),
                harness, "frontier", new EffortValue("high"), RoleForm.FRESH, 1, List.of(ROLE_SKILL), null, 60, null,
                new RoleArtifact.Questions(0, 0), Map.of());
        var resolved = List.of(new RoleSkill(ROLE_SKILL, skills.resolve(ROLE_SKILL).orElseThrow().digest()));
        return new EffectiveRole(artifact, harness, "frontier", new EffortValue("high"), resolved, "1.5", null,
                new RoleArtifact.Questions(0, 0), Map.of(), 400_000, 3, PROFILE_DIGEST);
    }

    static final String ROLE_SKILL = "skill://pm/role/implementer/SKILL.md";

    /** The digest of the fixture harness profile, in the {@code sha256:} form a verification record binds. */
    static final String PROFILE_DIGEST = "sha256:" + "d".repeat(64);

    static SkillSource skills() {
        var skills = new LinkedHashMap<String, String>();
        skills.put(PromptComposer.CORE, "Core conduct: act deliberately.");
        skills.put(PromptComposer.TASK_PROTOCOL, "Task protocol: pm_wait, pm_state, pm_do.");
        skills.put(PromptComposer.WRITING, "Writing: use the project's model language.");
        skills.put(PromptComposer.CHAT, "Chat: answer the operator; name an act, never perform one.");
        skills.put(ROLE_SKILL, "Role implementer: implement production code.");
        skills.put("skill://pm/state/outline/SKILL.md", "Outline state.");
        skills.put("skill://pm/ext/domain-java/SKILL.md", "Java domain.");
        var resolved = new LinkedHashMap<String, ResolvedSkill>();
        skills.forEach((uri, text) -> resolved.put(uri, ResolvedSkill.of(uri, text)));
        return uri -> Optional.ofNullable(resolved.get(uri));
    }

    static HarnessEnrolment enrolment(Path executable, String sha256, String version) {
        var enrolledAt = now();
        return new HarnessEnrolment("claude", executable, sha256, version, enrolledAt, enrolledAt,
                new HarnessEnrolment.UsageReport(HarnessEnrolment.UsageSource.DECLARED,
                        Map.of("input", "reported", "output", "reported")),
                Map.of("text", "reported", "turn", "reported"), Map.of());
    }

    static InstantSource clock() {
        return InstantSource.fixed(now());
    }

    /**
     * @param root a temporary root
     * @return the path of the fixture executable, which the composer never reads
     */
    static Path enrolmentPath(Path root) {
        return root.resolve("bin").resolve("claude");
    }
}
