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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.planIds;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.shortWords;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.ProfileValidator;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.spi.ChatCorePort;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.security.JobTokens;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The composed launch vector, the tier and effort rendering, the zero-tool isolation and the worker block.
 *
 * <p>
 * The generation id, the enrolled harness version, the plan and envelope ids, the zero-tool prompt, the link and
 * parameter names, the operator-added harness id, the unmapped tier and the endpoint origin and credential key are
 * generated. The literals that stay are the contract: the composed command-line format (flags, tier models, effort
 * values and the tool list the fixture profile renders), the worker block's member names and wire values
 * ({@code job_private}, {@code lost}, {@code writer}), the MCP config's server name {@code pm-job} and its token
 * variable {@code PM_MCP_JOB_TOKEN}, the runtime layout below the root ({@code run/jobs}, {@code runtime/bin/pm-mcp}),
 * the fixture role {@code implementer}, the skill URIs and the parameter type {@code text}, and the effort ranks the
 * narrowing is tested over.
 */
@EnableGeneratorController
@DisplayName("Launch composer")
class LaunchComposerTest {

    @TempDir
    Path root;

    /** The SHA-256 of the fixture writer vector once the temporary root, the generation and the token are normalised. */
    private static final String FIXTURE_VECTOR_DIGEST = "09861683eae4b11dedd3439c1ad090006665a632b5ca8ee14cd33ed296446737";

    private final SkillSource skills = LaunchFixtures.skills();

    private String generation;
    private String harnessVersion;

    @BeforeEach
    void setUp() {
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        harnessVersion = RuntimeGenerators.versions().next();
    }

    @Test
    @DisplayName("the launch sets the cache home below the job-private directory and renders a helper to its tool")
    void cacheHomeAndHelperVariablesAreComposed() throws Exception {
        var tool = root.resolve("tools/rg");
        Files.createDirectories(tool.getParent());
        Files.writeString(tool, "#!/bin/sh\n");
        var document = LaunchFixtures.document()
                .replace("\"data_home\": null,",
                        "\"data_home\": null, \"cache_home\": {\"variable\": \"XDG_CACHE_HOME\"}, "
                                + "\"helpers\": [{\"name\": \"rg\", \"paths\": [\"~/.cache/claude/bin\"], "
                                + "\"variable\": \"CLAUDE_RIPGREP_PATH\", \"host_tool\": \"rg\"}],");
        var block = HeadlessBlock.of(LaunchFixtures.profile(document));
        var request = requestWithBlock(block, LaunchFixtures.writer(skills)).toBuilder()
                .hostTools(Map.of("rg", tool.toAbsolutePath())).build();

        var launch = new LaunchComposer().compose(request);

        assertAll(
                () -> assertEquals(launch.jobPrivateDirectory().resolve("cache").toString(),
                        launch.env().get("XDG_CACHE_HOME"), "the cache home is below the job-private directory"),
                () -> assertTrue(Files.isDirectory(launch.jobPrivateDirectory().resolve("cache")),
                        "the cache directory is created at the start"),
                () -> assertEquals(tool.toAbsolutePath().toString(), launch.env().get("CLAUDE_RIPGREP_PATH"),
                        "the helper variable names the enrolled tool path"));
    }

    @Test
    @DisplayName("the launch merges the resolved inline settings beside the server's agent and MCP parts")
    void inlineSettingsMergedIntoInlineConfiguration() {
        var block = HeadlessBlock.of(LaunchFixtures.profile(LaunchFixtures.documentWithInlineSettings("""
                {"compaction.auto": false, "providers.{{provider}}.settings.headerTimeout": 300}
                """)));
        var role = LaunchFixtures.role(RoleClass.WRITER, "acme/model-x", "high", RoleForm.FRESH, skills,
                List.of(LaunchFixtures.ROLE_SKILL));
        var request = LaunchRequest.builder()
                .role(role)
                .block(block)
                .enrolment(LaunchFixtures.enrolment(LaunchFixtures.enrolmentPath(root), LaunchFixtures
                        .executableDigest(), harnessVersion))
                .generationId(generation)
                .runtimeHome(root.resolve("runtime"))
                .jobPrivateDirectory(root.resolve("run/jobs").resolve(generation))
                .workdirKind(LaunchRequest.WorkdirKind.PROJECT_CHECKOUT)
                .workdir(root.resolve("worktree"))
                .relaySocket(root.resolve("daemon.sock"))
                .shimParagraph(LaunchFixtures.SHIM)
                .skills(skills)
                .fresh(true)
                .writesFreeText(false)
                .stateSkills(List.of())
                .domainSkills(List.of())
                .envelope(null)
                .inBandBoundChars(0)
                .zeroToolPrompt("")
                .clock(LaunchFixtures.clock())
                .build();

        var launch = new LaunchComposer().compose(request);
        var document = JsonDocument.parse(launch.argv().stream().filter(argument -> argument.startsWith("{"))
                .filter(argument -> argument.contains("\"agent\""))
                .findFirst().orElseThrow().getBytes(StandardCharsets.UTF_8), "agent");

        assertAll(
                () -> assertTrue(document.member("agent").orElseThrow().member("pm-job").isPresent(),
                        "the server's agent stays in the document"),
                () -> assertTrue(document.member("mcp").orElseThrow().member("pm-job").isPresent(),
                        "the server's MCP configuration stays in the document"),
                () -> assertEquals("false", document.member("compaction.auto").orElseThrow().booleanValue()
                        .map(String::valueOf).orElseThrow(), "the plain inline setting is merged"),
                () -> assertTrue(document.member("providers.acme.settings.headerTimeout").isPresent(),
                        "the provider placeholder resolves to the model's provider"),
                () -> assertFalse(document.member("providers.{{provider}}.settings.headerTimeout").isPresent(),
                        "the unresolved placeholder is gone"));
    }

    @Test
    @DisplayName("with file delivery the inline settings keep the relay and its job token out of the argument vector")
    void inlineSettingsWithFileDeliveryKeepTheTokenOutOfTheVector() throws Exception {
        // The profile members "delivery": "file" and "path" are the contract of the harness profile schema.
        var block = HeadlessBlock.of(LaunchFixtures.profile(LaunchFixtures.documentWithInlineSettings(
                "{\"compaction.auto\": false}").replace("\"delivery\": \"slot\"",
                "\"delivery\": \"file\", \"path\": \".mcp.json\"")));

        var launch = composeWithBlock(block, LaunchFixtures.writer(skills));
        var document = JsonDocument.parse(launch.argv().stream().filter(argument -> argument.startsWith("{"))
                .filter(argument -> argument.contains("\"agent\""))
                .findFirst().orElseThrow().getBytes(StandardCharsets.UTF_8), "agent");
        var file = Files.readString(launch.mcpConfigFile());

        assertAll(
                () -> assertFalse(launch.jobToken().isEmpty(), "the writer launch mints a job token"),
                () -> assertTrue(launch.argv().stream().noneMatch(argument -> argument.contains(launch.jobToken())),
                        "no argument carries the job token"),
                () -> assertTrue(launch.argv().stream().noneMatch(argument -> argument.contains("PM_MCP_JOB_TOKEN")),
                        "no argument names the token variable"),
                () -> assertFalse(document.member("mcp").isPresent(),
                        "the inline document configures no relay"),
                () -> assertTrue(document.member("agent").orElseThrow().member("pm-job").isPresent(),
                        "the server's agent stays in the document"),
                () -> assertTrue(document.member("compaction.auto").isPresent(), "the inline setting is merged"),
                () -> assertTrue(file.contains(launch.jobToken()), "the file configures the relay with the token"));
    }

    @Test
    @DisplayName("an inline setting that would overwrite the agent or MCP configuration is refused")
    void inlineSettingsCollisionRefused() {
        for (var reserved : ProfileValidator.INLINE_SETTINGS_SERVER_KEYS) {
            var block = HeadlessBlock.of(LaunchFixtures.profile(LaunchFixtures.documentWithInlineSettings(
                    "{\"" + reserved + "\": {}}")));
            var request = requestWithBlock(block, LaunchFixtures.writer(skills));

            assertThrows(LaunchComposer.CompositionException.class, () -> new LaunchComposer().compose(request),
                    "the launch refuses an inline setting collision");
        }
    }

    @Test
    @DisplayName("inline settings without the agent slot in the template are refused")
    void inlineSettingsNeedTheAgentSlot() {
        var document = LaunchFixtures.documentWithInlineSettings("{\"auto\": false}")
                .replace(", \"--agents\", \"{{agent}}\"", "");
        var block = HeadlessBlock.of(LaunchFixtures.profile(document));
        var request = requestWithBlock(block, LaunchFixtures.writer(skills));

        assertThrows(LaunchComposer.CompositionException.class, () -> new LaunchComposer().compose(request),
                "the launch refuses settings its template cannot carry");
    }

    @Test
    @DisplayName("inline settings on an argument removed with an absent slot are refused")
    void inlineSettingsOnRemovedArgumentRefused() {
        var document = LaunchFixtures.documentWithInlineSettings("{\"auto\": false}")
                .replace("\"--agents\", \"{{agent}}\"",
                        "\"--settings={{agent}}:{{model}}:{{result_schema}}\"");
        var block = HeadlessBlock.of(LaunchFixtures.profile(document));
        var request = request(block, LaunchFixtures.writer(skills), false,
                LaunchRequest.WorkdirKind.PLAN_WORKTREE, false, LaunchFixtures.enrolment(
                        LaunchFixtures.enrolmentPath(root), LaunchFixtures.executableDigest(), harnessVersion));

        assertThrows(LaunchComposer.CompositionException.class, () -> new LaunchComposer().compose(request),
                "the removed argument carries no inline settings");
    }

    @Test
    @DisplayName("inline settings with flags-mode agent rendering are refused rather than dropped")
    void inlineSettingsRequireInlineAgentMode() {
        var document = LaunchFixtures.documentWithInlineSettings("{\"auto\": false}")
                .replace("\"agent_mode\": \"inline\"", "\"agent_mode\": \"flags\"");
        var block = HeadlessBlock.of(LaunchFixtures.profile(document));
        var request = requestWithBlock(block, LaunchFixtures.writer(skills));

        assertThrows(LaunchComposer.CompositionException.class, () -> new LaunchComposer().compose(request),
                "the launch refuses inline settings on a flags harness");
    }

    @Test
    @DisplayName("a profile whose inline settings are null launches as before")
    void nullInlineSettingsLaunchesAsBefore() {
        var launch = composeWithBlock(HeadlessBlock.of(LaunchFixtures.profile(
                LaunchFixtures.documentWithInlineSettings("null"))), LaunchFixtures.writer(skills));
        var agents = JsonDocument.parse(launch.argv().get(launch.argv().indexOf("--agents") + 1)
                .getBytes(StandardCharsets.UTF_8), "agents");

        assertAll(
                () -> assertEquals(agents.members().keySet(), Set.of("pm-job"), "null inline settings render the bare agent map"),
                () -> assertNotNull(launch.mcpConfig(), "null inline settings keep the MCP configuration"));
    }

    private WorkerLaunch composeWithBlock(HeadlessBlock block, EffectiveRole role) {
        var request = LaunchRequest.builder()
                .role(role)
                .block(block)
                .enrolment(LaunchFixtures.enrolment(LaunchFixtures.enrolmentPath(root), LaunchFixtures
                        .executableDigest(), harnessVersion))
                .generationId(generation)
                .runtimeHome(root.resolve("runtime"))
                .jobPrivateDirectory(root.resolve("run/jobs").resolve(generation))
                .workdirKind(LaunchRequest.WorkdirKind.PROJECT_CHECKOUT)
                .planId(null)
                .workdir(root.resolve("worktree"))
                .relaySocket(root.resolve("daemon.sock"))
                .shimParagraph(LaunchFixtures.SHIM)
                .skills(skills)
                .fresh(true)
                .writesFreeText(false)
                .stateSkills(List.of())
                .domainSkills(List.of())
                .envelope(null)
                .inBandBoundChars(0)
                .zeroToolPrompt("")
                .clock(LaunchFixtures.clock())
                .build();
        return new LaunchComposer().compose(request);
    }

    @Test
    @DisplayName("a writer launch names the enrolled executable and renders the tier and the narrowed effort")
    void writerVector() {
        var launch = compose(LaunchFixtures.writer(skills), true, false);
        var argv = launch.argv();
        assertEquals(LaunchFixtures.enrolmentPath(root).toString(), argv.get(0),
                "the vector starts with the enrolled executable");
        assertTrue(argv.contains("claude-opus-4-1"), "the vector carries the tier's model");
        assertTrue(argv.contains("high"), "the vector carries the narrowed effort");
        assertFalse(argv.contains("max"), "the vector never carries the role's max effort");
        assertEquals("high", launch.effort(), "the launch's effort is the narrowed value");
        assertEquals("max", launch.effortNarrowedFrom(), "the launch names the effort it narrowed");
        assertTrue(argv.contains("--mcp-config"), "the writer vector names its MCP config");
        assertTrue(argv.contains("read_file,pm_state,pm_do,resources_list,resources_read"),
                "the vector carries the role's and resource tools");
        assertTrue(launch.mcpConfig().contains("PM_MCP_JOB_TOKEN"),
                "the MCP config carries the job token variable");
    }

    @Test
    @DisplayName("the ephemeral flag is withheld for a role that may resume")
    void ephemeralWithheld() {
        var launch = compose(LaunchFixtures.writer(skills), true, false);
        assertFalse(launch.argv().stream().anyMatch(argument -> argument.contains("no-session-persistence")),
                "a resumable role keeps its session");
    }

    @Test
    @DisplayName("the ephemeral flag stays for a role that cannot resume")
    void ephemeralKept() {
        var role = roleWithoutResume(RoleClass.WRITER);
        var launch = compose(role, true, false);
        assertTrue(launch.argv().stream().anyMatch(argument -> argument.contains("no-session-persistence")),
                "a role that cannot resume runs ephemeral");
    }

    @Test
    @DisplayName("a read_only launch passes no mcp_config in its own template and no effort of the writer")
    void readOnlyVector() {
        var role = LaunchFixtures.role(RoleClass.READ_ONLY, "standard", null, RoleForm.WARM, skills, List.of(
                LaunchFixtures.ROLE_SKILL));
        var launch = compose(role, false, false);
        assertTrue(launch.argv().contains("claude-sonnet-4"), "the read-only vector renders its tier");
        assertFalse(launch.argv().contains("--effort"), "the read-only vector carries no effort");
        assertNull(launch.effort(), "the read-only launch has no effort");
        assertNotNull(launch.mcpConfig(), "the read-only launch still has an MCP config");
    }

    @Test
    @DisplayName("a zero_tool launch has no tool, no MCP entry and no mcp_config slot")
    void zeroToolVector() {
        var role = LaunchFixtures.role(RoleClass.ZERO_TOOL, "fast", null, RoleForm.FRESH, skills, List.of(
                LaunchFixtures.ROLE_SKILL));
        var launch = compose(role, true, false);
        assertNull(launch.mcpConfig(), "a zero-tool launch has no MCP config");
        assertNull(launch.mcpConfigFile(), "a zero-tool launch writes no MCP config file");
        assertFalse(launch.argv().contains("--mcp-config"), "the zero-tool vector names no MCP config");
        assertFalse(launch.argv().contains("--allowedTools"), "the zero-tool vector allows no tool");
        assertTrue(launch.argv().contains("--setting-sources"), "the zero-tool vector isolates the settings");
        assertTrue(launch.env().values().stream().noneMatch(value -> value.contains("PM_MCP_JOB_TOKEN")),
                "the zero-tool environment carries no job token");
        assertTrue(launch.workerBlock().member("job_token_sha256").orElseThrow().isNull(),
                "the zero-tool worker block has no token digest");
        assertTrue(launch.jobToken().isEmpty(), "no job token is minted for a zero-tool launch");
        assertTrue(launch.jobTokenSha256().isEmpty(), "no token digest exists for a zero-tool launch");
    }

    @Test
    @DisplayName("a zero_tool launch runs in the job-private cwd even when the request names a worktree")
    void zeroToolForcesJobPrivate() {
        var role = LaunchFixtures.role(RoleClass.ZERO_TOOL, "fast", null, RoleForm.FRESH, skills, List.of(
                LaunchFixtures.ROLE_SKILL));
        var launch = new LaunchComposer().compose(request(role, true, LaunchRequest.WorkdirKind.PLAN_WORKTREE, false));
        assertEquals(root.resolve("run/jobs").resolve(generation).resolve("cwd").toAbsolutePath().normalize(),
                launch.workingDirectory(), "the zero-tool launch runs in the private cwd");
        assertEquals("job_private", launch.workerBlock().member("workdir").orElseThrow().member("kind").orElseThrow()
                .text().orElseThrow(), "the worker block names the private workdir");
    }

    @Test
    @DisplayName("a warm launch drops the flag of an absent result schema instead of leaving it dangling")
    void absentSlotDropsItsFlag() {
        var launch = compose(LaunchFixtures.writer(skills), false, false);
        assertFalse(launch.argv().contains("--json-schema"), "an absent result schema drops its flag");
    }

    @Test
    @DisplayName("the job token is minted, only its digest enters the record and the block names the build")
    void tokenAndRecord() {
        var launch = compose(LaunchFixtures.writer(skills), true, false);
        assertEquals(JobTokens.sha256Hex(launch.jobToken()), launch.jobTokenSha256(),
                "the recorded digest is the token's SHA-256");
        assertNotEquals(launch.jobToken(), launch.jobTokenSha256(), "the token itself is never recorded");
        assertEquals(launch.jobTokenSha256(), launch.workerBlock().member("job_token_sha256").orElseThrow().text()
                .orElseThrow(), "the worker block carries the token digest");
        assertEquals(harnessVersion, launch.workerBlock().member("harness_version").orElseThrow().text()
                .orElseThrow(), "the worker block names the harness version");
        assertEquals(generation, launch.workerBlock().member("generation_id").orElseThrow().text().orElseThrow(),
                "the worker block names the generation");
        assertEquals("claude-opus-4-1", launch.workerBlock().member("model").orElseThrow().text().orElseThrow(),
                "the worker block names the rendered model");
    }

    @Test
    @DisplayName("the worker block carries the effective idle wake-up bound of the role")
    void idleWakeupBoundIsTheRolesOwn() {
        long bound = Generators.integers(1, 999).next();
        var role = LaunchFixtures.roleWithIdleWakeups(RoleClass.WRITER, "frontier", "max", RoleForm.FRESH, skills,
                List.of(LaunchFixtures.ROLE_SKILL), (int) bound);

        var launch = compose(role, true, false);

        long recorded = launch.workerBlock().member("idle_wakeups").orElseThrow().integerValue().orElseThrow();
        assertEquals(bound, recorded, "the worker block carries the role's idle wake-up bound");
    }

    @Test
    @DisplayName("a null idle-wakeup bound writes the member defaulted to zero")
    void nullIdleWakeupsWritesZero() {
        var role = LaunchFixtures.roleWithoutIdleWakeups(RoleClass.WRITER, "frontier", "max", RoleForm.FRESH, skills,
                List.of(LaunchFixtures.ROLE_SKILL));

        var launch = compose(role, true, false);

        assertAll(
                () -> assertNull(role.idleWakeups(), "the role carries no idle wake-up bound"),
                () -> assertEquals(0, launch.workerBlock().member("idle_wakeups").orElseThrow().integerValue()
                        .orElseThrow(), "a null idle wake-up bound is written as zero"));
    }

    @Test
    @DisplayName("the prompt file is written with the prompt's digest")
    void promptFile() throws Exception {
        var launch = compose(LaunchFixtures.writer(skills), true, false);
        assertEquals(launch.prompt().text(), Files.readString(launch.promptFile(), StandardCharsets.UTF_8),
                "the prompt file holds the composed prompt");
        assertEquals(launch.prompt().digest(), launch.workerBlock().member("prompt_digest").orElseThrow().text()
                .orElseThrow(), "the worker block carries the prompt digest");
        assertTrue(launch.workerBlock().member("delivered_skills").orElseThrow().elements().size() >= 3,
                "the worker block lists the delivered skills");
    }

    @Test
    @DisplayName("the zero_tool launch runs in the job-private cwd")
    void zeroToolWorkingDirectory() {
        var role = LaunchFixtures.role(RoleClass.ZERO_TOOL, "fast", null, RoleForm.FRESH, skills, List.of(
                LaunchFixtures.ROLE_SKILL));
        var request = request(role, true, LaunchRequest.WorkdirKind.JOB_PRIVATE, false);
        var launch = new LaunchComposer().compose(request);
        assertEquals(root.resolve("run/jobs").resolve(generation).resolve("cwd").toAbsolutePath().normalize(),
                launch.workingDirectory(), "the zero-tool launch runs in the private cwd");
    }

    @Test
    @DisplayName("a writer launch carries only the profile's environment and the job relay as an MCP server")
    void extensionIsolation() {
        var launch = compose(LaunchFixtures.writer(skills), true, false);
        var config = JsonDocument.parse(launch.mcpConfig().getBytes(
                StandardCharsets.UTF_8), "mcp");
        var servers = config.member("mcpServers").orElseThrow();
        var relay = servers.member("pm-job").orElseThrow();
        assertAll(
                () -> assertEquals(Map.of("DISABLE_TOOL_SEARCH", "1"), launch.env(),
                        "only the profile's environment is passed"),
                () -> assertEquals(Set.of("pm-job"), servers.members().keySet(),
                        "the job relay is the only MCP server"),
                () -> assertEquals(root.resolve("runtime/bin/pm-mcp").toAbsolutePath().normalize().toString(),
                        relay.member("command").orElseThrow().text().orElseThrow(),
                        "the relay runs the runtime's pm-mcp binary"),
                () -> assertTrue(relay.member("env").orElseThrow().members().keySet().contains("PM_MCP_JOB_TOKEN"),
                        "the relay's environment carries the token"),
                () -> assertFalse(launch.argv().contains("--setting-sources"),
                        "the writer vector does not isolate settings"));
    }

    @Test
    @DisplayName("a refusal block names the role's class and is marked a start failure")
    void refusalBlock() {
        var block = LaunchComposer.refusalBlock(LaunchFixtures.writer(skills), generation, LaunchFixtures.now(),
                "release", List.of());
        var machineBlock = LaunchComposer.refusalBlock(LaunchFixtures.writer(skills), generation,
                LaunchFixtures.now(), "machine", List.of("api.example:443"));
        assertAll(
                () -> assertEquals("implementer", block.member("role").orElseThrow().text().orElseThrow(),
                        "the refusal block names the role"),
                () -> assertEquals("writer", block.member("class").orElseThrow().text().orElseThrow(),
                        "the refusal block names the role's class"),
                () -> assertEquals("lost", block.member("state").orElseThrow().text().orElseThrow(),
                        "the refused worker's state is lost"),
                () -> assertTrue(block.member("start_failure").orElseThrow().booleanValue().orElseThrow(),
                        "the refusal block marks a start failure"),
                () -> assertTrue(block.member("job_token_sha256").orElseThrow().isNull(),
                        "a refused worker has no token digest"),
                () -> assertEquals("release", block.member("profile_source").orElseThrow().text().orElseThrow(),
                        "the default refusal block states the release source"),
                () -> assertEquals("machine", machineBlock.member("profile_source").orElseThrow().text().orElseThrow(),
                        "the refusal block states the effective profile source"),
                () -> assertEquals("api.example:443", machineBlock.member("endpoints").orElseThrow()
                                .elements().getFirst().text().orElseThrow(),
                        "the refusal block states the effective endpoints"),
                () -> assertTrue(machineBlock.member("profile_digest").orElseThrow().isString(),
                        "the refusal block carries the profile digest"));
    }

    @Test
    @DisplayName("an unmapped tier is passed through as the model identifier")
    void unmappedTier() {
        var model = "model-" + shortWords().next();
        assertEquals(model, LaunchComposer.renderModel(model, LaunchFixtures.block()),
                "an unmapped tier is passed through as model");
    }

    @Test
    @DisplayName("an effort narrows by its rank, never to a higher value")
    void effortNarrowsByRank() {
        assertAll(
                () -> assertEquals("low", LaunchComposer.narrow(List.of("low", "high"), "medium").value(),
                        "medium narrows down to low, never up"),
                () -> assertEquals("high", LaunchComposer.narrow(List.of("low", "high"), "max").value(),
                        "max narrows to the highest accepted value"),
                () -> assertEquals("high", LaunchComposer.narrow(List.of("medium", "high"), "xhigh").value(),
                        "xhigh narrows to the level below it, not to no effort"),
                () -> assertEquals("xhigh", LaunchComposer.narrow(List.of("high", "xhigh"), "max").value(),
                        "max narrows to xhigh where the harness accepts it"),
                () -> assertEquals("medium", LaunchComposer.narrow(List.of("low", "medium"), "medium").value(),
                        "an accepted effort is kept as it is"),
                () -> assertNull(LaunchComposer.narrow(List.of(), "high").value(),
                        "no accepted effort narrows to no value"),
                () -> assertEquals("high", LaunchComposer.narrow(List.of(), "high").narrowedFrom(),
                        "the narrowing names the effort it dropped"),
                () -> assertNull(LaunchComposer.narrow(List.of("low"), null).value(),
                        "no requested effort narrows to no value"));
    }

    @Test
    @DisplayName("a harness the operator added from a verified profile is launched like a shipped one")
    void operatorAddedHarness() {
        var client = "c" + shortWords().next() + "-cli";
        var profile = LaunchFixtures.profileForHarness(client);
        var block = HeadlessBlock.of(profile);
        var role = LaunchFixtures.roleWithHarness(client, skills);
        var jobPrivate = root.resolve("run/jobs").resolve(generation);
        var request = new LaunchRequest(role, block, "release", LaunchFixtures.enrolment(LaunchFixtures.enrolmentPath(root),
                        LaunchFixtures.executableDigest(), harnessVersion), generation, root.resolve("runtime"),
                jobPrivate, LaunchRequest.WorkdirKind.PROJECT_CHECKOUT, null, root.resolve("worktree"),
                root.resolve("daemon.sock"), LaunchFixtures.SHIM, skills, true, false, List.of(), List.of(), null, 0,
                "", null, LaunchFixtures.clock(), null);
        var launch = new LaunchComposer().compose(request);
        assertEquals(client, launch.workerBlock().member("harness").orElseThrow().text().orElseThrow(),
                "the worker block names the operator's harness");
        assertEquals(client, launch.harness(), "the launch names the operator's harness");
    }

    @Test
    @DisplayName("a profile whose template renders a metacharacter into a slot is refused argument_rejected")
    void metacharacterInASlotIsRefused() {
        var block = HeadlessBlock.of(LaunchFixtures.profile(LaunchFixtures.documentWithMetacharacterInArgv()));
        var request = requestWithBlock(block, LaunchFixtures.writer(skills));

        var failure = assertThrows(LaunchComposer.CompositionException.class,
                () -> new LaunchComposer().compose(request),
                "a metacharacter in a slot refuses the composition");

        assertAll(
                () -> assertEquals(LaunchRefusal.ARGUMENT_REJECTED, failure.refusal(),
                        "the refusal names the rejected argument"),
                () -> assertTrue(failure.getMessage().contains("(d)"), "the detail names the rule"),
                () -> assertTrue(failure.getMessage().contains("element"), "the detail names the position"),
                () -> assertFalse(failure.getMessage().contains(";"), "the detail never carries the value"));
    }

    @Test
    @DisplayName("a refused composition leaves only the files it wrote before the check")
    void refusalLeavesOnlyTheWrittenFiles() throws Exception {
        var block = HeadlessBlock.of(LaunchFixtures.profile(LaunchFixtures.documentWithMetacharacterInArgv()));
        var request = requestWithBlock(block, LaunchFixtures.writer(skills));

        assertThrows(LaunchComposer.CompositionException.class, () -> new LaunchComposer().compose(request),
                "the refusal ends the composition before the launch");

        try (var files = Files.list(request.jobPrivateDirectory())) {
            assertEquals(List.of("prompt.md", "result-schema.json"), files.map(file -> file.getFileName().toString())
                    .sorted().toList(), "only the files written before the check exist");
        }
    }

    @Test
    @DisplayName("a conforming launch keeps the fixture vector byte for byte")
    void conformingVectorDoesNotMove() {
        var launch = compose(LaunchFixtures.writer(skills), true, false);

        assertEquals(FIXTURE_VECTOR_DIGEST, vectorDigest(launch), "the conforming vector does not move");
    }

    @Test
    @DisplayName("a resumed session id that names the ephemeral flag is kept")
    void ephemeralTextInAValueIsKept() {
        var sessionId = "no-session-persistence";

        var launch = new LaunchComposer().compose(resumedRequest(sessionId));

        assertAll(
                () -> assertTrue(launch.argv().contains(sessionId), "the session id is kept"),
                () -> assertEquals(sessionId, launch.argv().get(launch.argv().indexOf("--resume") + 1),
                        "the resume flag keeps its value"));
    }

    /** @return a warm plan-worktree request that resumes the stored session */
    private LaunchRequest resumedRequest(String sessionId) {
        return LaunchRequest.builder()
                .role(LaunchFixtures.writer(skills))
                .block(LaunchFixtures.block())
                .profileSource("release")
                .enrolment(LaunchFixtures.enrolment(LaunchFixtures.enrolmentPath(root), LaunchFixtures
                        .executableDigest(), harnessVersion))
                .generationId(generation)
                .runtimeHome(root.resolve("runtime"))
                .jobPrivateDirectory(root.resolve("run/jobs").resolve(generation))
                .workdirKind(LaunchRequest.WorkdirKind.PLAN_WORKTREE)
                .planId(planIds().next())
                .workdir(root.resolve("worktree"))
                .relaySocket(root.resolve("daemon.sock"))
                .shimParagraph(LaunchFixtures.SHIM)
                .skills(skills)
                .fresh(false)
                .writesFreeText(false)
                .stateSkills(List.of())
                .domainSkills(List.of())
                .envelope(null)
                .inBandBoundChars(0)
                .zeroToolPrompt("")
                .resumeSessionId(sessionId)
                .clock(LaunchFixtures.clock())
                .build();
    }

    private String vectorDigest(WorkerLaunch launch) {
        var normalized = launch.argv().stream()
                .map(argument -> argument.replace(root.toString(), "$ROOT"))
                .map(argument -> argument.replace(generation, "$GENERATION"))
                .map(argument -> launch.jobToken().isEmpty() ? argument : argument.replace(launch.jobToken(), "$TOKEN"))
                .toList();
        return JobTokens.sha256Hex(String.join("\u0000", normalized));
    }

    @Nested
    @DisplayName("the launch of a chat's worker")
    class ChatWorker {

        // The tool names are the contract of the tool sets: pm_build is a writer's PM-MCP tool, the others every
        // read_only role names; read_file is a reading tool of a harness and write_file is none, so a chat's worker
        // keeps the first and loses the second.
        private EffectiveRole writerWithBuild() {
            return roleWith(RoleClass.WRITER, List.of("read_file", "write_file", "pm_wait", "pm_state", "pm_do",
                    "pm_skill", "pm_skill_file", "pm_build", "pm_lsp"));
        }

        private EffectiveRole roleWith(RoleClass roleClass, List<String> tools) {
            var roleSkills = List.of(new RoleSkill(LaunchFixtures.ROLE_SKILL, skills.resolve(LaunchFixtures.ROLE_SKILL)
                    .orElseThrow().digest()));
            var artifact = new RoleArtifact(1, "replan", "the planning role", roleClass, tools,
                    "claude", "standard", new EffortValue(null), RoleForm.FRESH, 1, List.of(LaunchFixtures.ROLE_SKILL),
                    null, 60, null, new RoleArtifact.Questions(0, 0), Map.of());
            return new EffectiveRole(artifact, "claude", "standard", new EffortValue(null), roleSkills, "1.5", null,
                    new RoleArtifact.Questions(0, 0), Map.of(), 400_000, 3, LaunchFixtures.PROFILE_DIGEST);
        }

        private ChatCorePort.Chat chat() {
            var planId = planIds().next();
            return new ChatCorePort.Chat(CoreGenerators.chatIds().next(),
                    new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId),
                    new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId));
        }

        private ChatCorePort.Core core() {
            var text = "Plan " + shortWords().next() + ": " + shortWords().next() + " tasks.";
            return new ChatCorePort.Core(text, text.length() / 4, LaunchFixtures.now());
        }

        private LaunchRequest warm(EffectiveRole role, ChatLaunch chat) {
            return request(role, false, LaunchRequest.WorkdirKind.PLAN_WORKTREE, false).toBuilder().envelope(null)
                    .chat(chat).build();
        }

        @Test
        @DisplayName("a writer role runs a chat with the class read_only and without its writer PM-MCP tool")
        void writerRoleRunsReadOnly() {
            var role = writerWithBuild();
            ChatCorePort port = createMock(ChatCorePort.class);
            replay(port);

            var launch = new LaunchComposer().compose(warm(role, new ChatLaunch(chat(), port, core())));
            var control = new LaunchComposer().compose(warm(role, null));

            var tools = String.join(" ", launch.argv());
            assertAll("the narrowed launch",
                    () -> assertEquals(RoleClass.READ_ONLY, launch.roleClass(), "the chat's worker is read_only"),
                    () -> assertFalse(tools.contains("pm_build"), "the writer tool pm_build is dropped"),
                    () -> assertTrue(tools.contains("pm_state") && tools.contains("pm_lsp"),
                            "the read_only PM-MCP tools stay"),
                    () -> assertEquals("read_only", launch.workerBlock().member("class").orElseThrow().text()
                            .orElseThrow(), "the job's worker block records read_only"),
                    () -> assertEquals(RoleClass.WRITER, control.roleClass(),
                            "the same role outside a chat stays a writer"),
                    () -> assertTrue(String.join(" ", control.argv()).contains("pm_build"),
                            "outside a chat the writer keeps pm_build"));
            verify(port);
        }

        /** The tools a launch enforces: the comma-separated argument that names the PM-MCP tool pm_state. */
        private static List<String> toolsOf(WorkerLaunch launch) {
            return launch.argv().stream().filter(argument -> argument.contains("pm_state")).findFirst()
                    .map(argument -> List.of(argument.split(","))).orElseThrow();
        }

        // The tool names are the contract: the reading and writing tools of the claude harness, and one tool no
        // supported harness names.
        private static final List<String> HARNESS_TOOLS = List.of("Read", "Grep", "Write", "Edit", "Bash",
                "NotebookRewrite", "pm_state");

        @Test
        @DisplayName("a writer with Read, Grep, Write, Edit and Bash runs a chat with Read and Grep alone")
        void writerRunsAChatWithItsReadingToolsAlone() {
            var role = roleWith(RoleClass.WRITER, HARNESS_TOOLS);
            ChatCorePort port = createMock(ChatCorePort.class);
            replay(port);

            var launch = new LaunchComposer().compose(warm(role, new ChatLaunch(chat(), port, core())));

            var tools = toolsOf(launch);
            assertAll("the chat's tools",
                    () -> assertTrue(tools.containsAll(List.of("Read", "Grep", "pm_state")),
                            "the reading tools stay"),
                    () -> assertFalse(tools.contains("Write") || tools.contains("Edit") || tools.contains("Bash"),
                            "no writing harness tool reaches the chat"),
                    () -> assertFalse(tools.contains("NotebookRewrite"),
                            "a tool that is not on the list is dropped"));
            verify(port);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = RoleClass.class, names = {"WRITER", "READ_ONLY"})
        @DisplayName("the control: the role's own launch outside a chat keeps every tool it names")
        void ownLaunchKeepsItsTools(RoleClass roleClass) {
            var launch = new LaunchComposer().compose(warm(roleWith(roleClass, HARNESS_TOOLS), null));

            var tools = toolsOf(launch);
            assertAll("the role's own tools",
                    () -> assertEquals(roleClass, launch.roleClass(), "the role runs with its own class"),
                    () -> assertTrue(tools.containsAll(HARNESS_TOOLS), "the role's own launch is unchanged"));
        }

        @Test
        @DisplayName("a generation its binding primed carries the handed core and the chat skill, the port unasked")
        void primedCoreIsCarried() {
            var core = core();
            ChatCorePort port = createStrictMock(ChatCorePort.class);
            replay(port);

            var launch = new LaunchComposer().compose(warm(writerWithBuild(), new ChatLaunch(chat(), port, core)));

            var prompt = launch.prompt();
            assertAll("the primed prompt",
                    () -> assertTrue(prompt.text().endsWith(PromptComposer.CHAT_CORE_HEADING + "\n\n" + core.text()
                            + "\n"), "the prompt ends with the pushed core"),
                    () -> assertTrue(prompt.text().contains("## " + PromptComposer.CHAT),
                            "the chat skill is delivered in the prompt"),
                    () -> assertTrue(prompt.delivered().stream().anyMatch(skill -> PromptComposer.CHAT.equals(
                            skill.uri())), "the delivery record starts with the chat skill"),
                    () -> assertTrue(prompt.text().indexOf(PromptComposer.CHAT_CORE_HEADING) >= prompt.prefixLength(),
                            "the core stands after the shared prefix"));
            verify(port);
        }

        @Test
        @DisplayName("a turn's fresh worker has the composer take the core through the port, once, for its chat")
        void composerAsksThePort() {
            var chat = chat();
            var core = core();
            ChatCorePort port = createStrictMock(ChatCorePort.class);
            expect(port.render(chat)).andReturn(core).once();
            replay(port);
            var request = request(writerWithBuild(), true, LaunchRequest.WorkdirKind.PLAN_WORKTREE, false).toBuilder()
                    .chat(new ChatLaunch(chat, port, null)).build();

            var launch = new LaunchComposer().compose(request);

            verify(port);
            assertTrue(launch.prompt().text().contains(core.text()), "the fresh worker is primed with the core");
        }

        @Test
        @DisplayName("a launch that is no chat's carries no chat skill and no core")
        void otherLaunchCarriesNoCore() {
            var launch = compose(writerWithBuild(), true, false);

            assertAll("the launch outside a chat",
                    () -> assertFalse(launch.prompt().text().contains(PromptComposer.CHAT_CORE_HEADING),
                            "no core without a chat"),
                    () -> assertFalse(launch.prompt().text().contains("## " + PromptComposer.CHAT),
                            "no chat skill without a chat"));
        }
    }

    private WorkerLaunch compose(EffectiveRole role, boolean fresh, boolean freeText) {
        return new LaunchComposer().compose(request(role, fresh, LaunchRequest.WorkdirKind.PLAN_WORKTREE, freeText));
    }

    private LaunchRequest request(EffectiveRole role, boolean fresh, LaunchRequest.WorkdirKind kind,
            boolean freeText) {
        return request(role, fresh, kind, freeText, LaunchFixtures.enrolment(LaunchFixtures
                .enrolmentPath(root), LaunchFixtures.executableDigest(), harnessVersion));
    }

    private LaunchRequest request(EffectiveRole role, boolean fresh, LaunchRequest.WorkdirKind kind,
            boolean freeText, HarnessEnrolment enrolment) {
        return request(LaunchFixtures.block(), role, fresh, kind, freeText, enrolment);
    }

    /** @return a fresh plan-worktree request over the given launch contract, with the fixture enrolment */
    private LaunchRequest requestWithBlock(HeadlessBlock block, EffectiveRole role) {
        return request(block, role, true, LaunchRequest.WorkdirKind.PLAN_WORKTREE, false, LaunchFixtures.enrolment(
                LaunchFixtures.enrolmentPath(root), LaunchFixtures.executableDigest(), harnessVersion));
    }

    private LaunchRequest request(HeadlessBlock block, EffectiveRole role, boolean fresh, LaunchRequest.WorkdirKind kind,
            boolean freeText, HarnessEnrolment enrolment) {
        var jobPrivate = root.resolve("run/jobs").resolve(generation);
        var workdir = kind == LaunchRequest.WorkdirKind.JOB_PRIVATE ? null : root.resolve("worktree");
        var planId = planIds().next();
        var zeroToolPrompt = Generators.letterStrings(2, 10).next() + " " + Generators.letterStrings(2, 10).next()
                + ".";
        return new LaunchRequest(role, block, "release", enrolment, generation,
                root.resolve("runtime"), jobPrivate, kind, kind == LaunchRequest.WorkdirKind.PLAN_WORKTREE
                        ? planId : null, workdir, root.resolve("daemon.sock"), LaunchFixtures.SHIM, skills,
                fresh, freeText, List.of("skill://pm/state/outline/SKILL.md"), List.of(
                        "skill://pm/ext/domain-java/SKILL.md"), envelope(planId), 0, zeroToolPrompt,
                null, LaunchFixtures.clock(), null);
    }

    private EffectiveRole roleWithoutResume(RoleClass roleClass) {
        var roleSkills = List.of(new RoleSkill(LaunchFixtures.ROLE_SKILL, skills.resolve(LaunchFixtures.ROLE_SKILL)
                .orElseThrow().digest()));
        return new EffectiveRole(LaunchFixtures.artifact(roleClass, "frontier", "max", RoleForm.FRESH, List.of(
                        LaunchFixtures.ROLE_SKILL)), "claude", "frontier", new EffortValue("max"), roleSkills, "1.5", null,
                new RoleArtifact.Questions(0, 0), Map.of(), 400_000, 3, LaunchFixtures.PROFILE_DIGEST);
    }

    private static ContractEnvelope envelope(String planId) {
        return ContractEnvelope.of("plan", planId, "envelope-" + Generators.integers(1, 99).next(), List.of(
                        new LinkSchema(shortWords().next() + ":" + shortWords().next(),
                                List.of(new LinkParameter(shortWords().next(), "text", null)))),
                JsonDocument.parse("{\"type\":\"object\"}".getBytes(StandardCharsets.UTF_8), "schema"));
    }
}
