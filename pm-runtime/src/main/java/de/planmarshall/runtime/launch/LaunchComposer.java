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

import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileValidator;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleValidation;
import de.planmarshall.runtime.security.JobTokens;

/**
 * Composes one worker launch from server-owned inputs (PM-WORK-1, Launch Contract; PM-CLIENT-2): the role's effective
 * harness, model and effort, the harness profile's template and per-class arguments, the working-directory rule, the
 * tool set, the launch prompt, the per-call MCP configuration and the minted job token.
 * <p>
 * A tier of the default assignment is rendered into the model the harness maps it to, and an effort the harness does
 * not accept is narrowed to the nearest accepted lower value. The ephemeral flag is withheld for a role that may resume
 * after a question, and a resumed generation is launched with the profile's {@code resume.argv}. The job record's
 * {@code worker} block is composed here, from the same values, so no contract field is validated by the model.
 *
 * @since 0.1
 */
public final class LaunchComposer {

    private static final Set<PosixFilePermission> OWNER_ONLY = PosixFilePermissions.fromString("rw-------");
    private static final Set<PosixFilePermission> OWNER_ONLY_DIRECTORY = PosixFilePermissions.fromString("rwx------");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([a-z_]+)}}");
    private static final String PROMPT_FILE = "prompt.md";
    private static final String MEMBER_MODEL = "model";
    private static final String MEMBER_EFFORT = "effort";
    private static final String MEMBER_TOOLS = "tools";
    private static final String RESULT_SCHEMA_FILE = "result-schema.json";
    private static final String CWD = "cwd";
    private static final String MEMBER_AGENT = ProfileValidator.INLINE_SETTINGS_AGENT_KEY;
    private static final String MEMBER_MCP = ProfileValidator.INLINE_SETTINGS_MCP_KEY;
    private static final String EPHEMERAL_FLAG = "no-session-persistence";
    private static final String RELAY = "pm-job";

    /**
     * @param request what to compose
     * @return the composed launch
     * @throws CompositionException if the harness cannot run the role's class, the prompt cannot be composed or a file
     *                              of the job-private directory cannot be written
     */
    public WorkerLaunch compose(LaunchRequest request) {
        Objects.requireNonNull(request, "request");
        var role = request.role();
        var block = request.block();
        var roleClass = classOf(request);
        requireClass(block, roleClass);
        if (block.agentMode() != HeadlessBlock.AgentMode.INLINE && block.inlineSettings() != null) {
            throw new CompositionException("inline_settings requires agent_mode 'inline'");
        }
        var now = request.clock().instant();
        var jobPrivate = request.jobPrivateDirectory().toAbsolutePath().normalize();
        createDirectories(jobPrivate);
        var workdirKind = roleClass == RoleClass.ZERO_TOOL ? LaunchRequest.WorkdirKind.JOB_PRIVATE
                : request.workdirKind();
        var workingDirectory = workingDirectory(request, jobPrivate, workdirKind);
        var model = renderModel(role.model(), block);
        var effort = narrowEffort(role, model, block);
        var prompt = composePrompt(request, role, roleClass);
        var promptFile = writeFile(jobPrivate.resolve(PROMPT_FILE), prompt.text());
        var resultSchema = resultSchemaFile(request, roleClass, jobPrivate).orElse(null);
        var token = roleClass == RoleClass.ZERO_TOOL ? "" : JobTokens.mint();
        var tokenSha256 = token.isEmpty() ? "" : JobTokens.sha256Hex(token);
        var mcp = composeMcp(request, roleClass, workingDirectory, token);
        var tools = roleClass == RoleClass.ZERO_TOOL ? List.<String>of() : toolSet(request, block);
        var argv = composeArgv(request, block, roleClass, workingDirectory, jobPrivate, model, effort.value(),
                promptFile, resultSchema, tools, mcp);
        var env = composeEnvironment(request, jobPrivate);
        var workerBlock = workerBlock(request, role, roleClass, workdirKind, model, effort, prompt, now, tokenSha256);
        return WorkerLaunch.builder()
                .generationId(request.generationId())
                .role(role.artifact().name())
                .roleClass(roleClass)
                .form(request.fresh() ? RoleForm.FRESH : RoleForm.WARM)
                .argv(argv)
                .env(env)
                .workingDirectory(workingDirectory)
                .jobPrivateDirectory(jobPrivate)
                .promptFile(promptFile)
                .prompt(prompt)
                .mcpConfigFile(mcp.file())
                .mcpConfig(mcp.content())
                .jobToken(token)
                .jobTokenSha256(tokenSha256)
                .harness(role.harness())
                .harnessVersion(request.enrolment().version())
                .model(model)
                .effort(effort.value())
                .effortNarrowedFrom(effort.narrowedFrom())
                .workerBlock(workerBlock)
                .build();
    }

    /**
     * The {@code worker} block a refused launch is recorded with: the values the runtime knows before the refusal, an
     * empty prompt digest and no connection, naming the profile source and endpoints of the effective profile. The job
     * record requires the block for the kind {@code llm} on every fate.
     *
     * @param role          the effective role of the refused launch
     * @param generationId  the generation the launch would have had
     * @param now           the instant of the refusal
     * @param profileSource the catalogue level the effective harness profile came from
     * @param endpoints     the admitted endpoints of the effective harness profile
     * @return the worker block
     */
    public static JsonNode refusalBlock(EffectiveRole role, String generationId, Instant now, String profileSource,
            List<String> endpoints) {
        var members = new LinkedHashMap<String, JsonNode>();
        members.put("role", JsonNode.string(role.artifact().name()));
        members.put("configuration_digest", JsonNode.string(role.configurationDigest()));
        members.put("class", JsonNode.string(role.roleClass().wireName()));
        members.put("form", JsonNode.string(role.form().wireName()));
        members.put("harness", JsonNode.string(role.harness()));
        members.put("harness_version", JsonNode.string("-"));
        members.put("endpoints", JsonNode.array(endpoints.stream().map(JsonNode::string).toList()));
        members.put("profile_source", JsonNode.string(profileSource));
        members.put("profile_digest", JsonNode.string(role.profileDigest()));
        members.put(MEMBER_MODEL, JsonNode.string(role.model()));
        members.put(MEMBER_EFFORT, JsonNode.nullValue());
        members.put("effort_narrowed_from", JsonNode.nullValue());
        members.put("generation_id", JsonNode.string(generationId));
        members.put("workdir", JsonNode.object(Map.of("kind", JsonNode.string("project_checkout"), "plan_id",
                JsonNode.nullValue())));
        members.put("prompt_digest", JsonNode.string("0".repeat(64)));
        members.put("job_token_sha256", JsonNode.nullValue());
        members.put("connected_at", JsonNode.nullValue());
        members.put("state", JsonNode.string("lost"));
        members.put("state_at", JsonNode.string(now.toString()));
        members.put("task", JsonNode.nullValue());
        members.put("served_tasks", JsonNode.array(List.of()));
        members.put("worktree_mark", JsonNode.nullValue());
        members.put("idle_wakeups", JsonNode.integer(0));
        members.put("context_tokens", JsonNode.string("unmeasured"));
        members.put("delivered_skills", JsonNode.array(List.of()));
        members.put("end_reason", JsonNode.nullValue());
        members.put("start_failure", JsonNode.bool(true));
        members.put("harness_error", JsonNode.nullValue());
        return JsonNode.object(members);
    }

    private static void requireClass(HeadlessBlock block, RoleClass roleClass) {
        if (!block.runs(roleClass)) {
            throw new CompositionException("the harness '%s' runs no %s worker".formatted(block.executable(),
                    roleClass.wireName()));
        }
        if (roleClass == RoleClass.ZERO_TOOL && !block.projectSettingsControl()) {
            throw new CompositionException("the harness cannot turn the project settings off for a zero_tool worker");
        }
        if (roleClass != RoleClass.ZERO_TOOL && !block.extensionIsolation()) {
            throw new CompositionException("the harness does not declare extension isolation for a %s worker".formatted(
                    roleClass.wireName()));
        }
    }

    private static Path workingDirectory(LaunchRequest request, Path jobPrivate, LaunchRequest.WorkdirKind workdirKind) {
        if (workdirKind == LaunchRequest.WorkdirKind.JOB_PRIVATE) {
            var cwd = jobPrivate.resolve(CWD);
            createDirectories(cwd);
            return cwd;
        }
        return request.workdir().toAbsolutePath().normalize();
    }

    /**
     * @param model the role's effective model, which may be a tier of the default assignment
     * @param block the harness's launch contract
     * @return the model the harness takes
     */
    public static String renderModel(String model, HeadlessBlock block) {
        return block.tierModel(model).orElse(model);
    }

    /**
     * @param request the launch request
     * @return the class the worker runs with: the role's, and {@code read_only} for a chat's worker whose routed role
     *         is a {@code writer} (Model Work § The Chat Worker)
     */
    private static RoleClass classOf(LaunchRequest request) {
        return effectiveRoleClass(request.role(), request.chat() != null);
    }

    /**
     * @param role the role whose worker is launched
     * @param chat whether the worker is a chat's worker
     * @return the class the worker runs with: the role's, and {@code read_only} for a chat's worker whose routed role is
     *         a {@code writer} (Model Work § The Chat Worker)
     */
    public static RoleClass effectiveRoleClass(EffectiveRole role, boolean chat) {
        var roleClass = role.roleClass();
        return chat && roleClass == RoleClass.WRITER ? RoleClass.READ_ONLY : roleClass;
    }

    /**
     * @param request the launch request
     * @param block   the harness's launch contract
     * @return the role's tools and the harness's MCP resource-reading tools, without duplicates; for a chat's worker
     *         of the role's tools those the {@code read_only} class allows
     */
    private static List<String> toolSet(LaunchRequest request, HeadlessBlock block) {
        var named = request.role().artifact().tools();
        var tools = new LinkedHashSet<>(request.chat() == null ? named : RoleValidation.readOnlyTools(named));
        tools.addAll(block.resourceTools());
        return List.copyOf(tools);
    }

    /**
     * @param accepted the effort values the harness accepts for the model
     * @param declared the role's effective effort
     * @return the nearest accepted lower value, never a higher one
     */
    public static NarrowedEffort narrow(List<String> accepted, @Nullable String declared) {
        if (declared == null) {
            return new NarrowedEffort(null, null);
        }
        if (accepted.isEmpty()) {
            return new NarrowedEffort(null, declared);
        }
        if (accepted.contains(declared)) {
            return new NarrowedEffort(declared, null);
        }
        return new NarrowedEffort(EffortValue.highestBelow(accepted, declared).orElse(null), declared);
    }

    /**
     * @param role  the effective role
     * @param model the model the harness takes
     * @param block the harness's launch contract
     * @return the effort to pass, narrowed to the nearest accepted lower value
     */
    public static NarrowedEffort narrowEffort(EffectiveRole role, String model, HeadlessBlock block) {
        return narrow(block.efforts(model), role.effort().value());
    }

    private static LaunchPrompt composePrompt(LaunchRequest request, EffectiveRole role, RoleClass roleClass) {
        try {
            return new PromptComposer().compose(PromptComposer.PromptRequest.builder()
                    .shimParagraph(request.shimParagraph())
                    .zeroTool(roleClass == RoleClass.ZERO_TOOL)
                    .zeroToolPrompt(request.zeroToolPrompt())
                    .skills(request.skills())
                    .roleSkills(role.skills())
                    .fresh(request.fresh())
                    .writesFreeText(request.writesFreeText())
                    .stateSkills(request.stateSkills())
                    .domainSkills(request.domainSkills())
                    .envelope(request.envelope())
                    .inBandBoundChars(request.inBandBoundChars())
                    .chatCore(request.chat() == null ? null : request.chat().prime().text())
                    .build());
        } catch (PromptComposer.CompositionException failure) {
            throw new CompositionException(failure.getMessage(), failure);
        }
    }

    private static Optional<Path> resultSchemaFile(LaunchRequest request, RoleClass roleClass, Path jobPrivate) {
        if (roleClass == RoleClass.ZERO_TOOL || !request.fresh() || request.envelope() == null) {
            return Optional.empty();
        }
        return Optional.of(writeFile(jobPrivate.resolve(RESULT_SCHEMA_FILE),
                CanonicalJson.write(request.envelope().resultSchema()) + "\n"));
    }

    private static McpComposition composeMcp(LaunchRequest request, RoleClass roleClass, Path workingDirectory,
            String token) {
        if (roleClass == RoleClass.ZERO_TOOL) {
            return new McpComposition(null, null, null);
        }
        var relayNode = relayNode(request, token);
        var config = JsonNode.object(Map.of("mcpServers", JsonNode.object(Map.of(RELAY, relayNode))));
        var json = CanonicalJson.write(config);
        if (request.block().mcpConfig().delivery() == HeadlessBlock.McpDelivery.FILE) {
            var path = workingDirectory.resolve(request.block().mcpConfig().path()).normalize();
            if (!path.startsWith(workingDirectory)) {
                throw new CompositionException("the MCP configuration path escapes the working directory: "
                        + request.block().mcpConfig().path());
            }
            writeFile(path, json + "\n");
            // The file configures the relay once; the inline document of a FILE delivery names no relay, so the job
            // token never reaches the argument vector (ADR runtime-launch/017).
            return new McpComposition(path, null, null);
        }
        return new McpComposition(null, json, relayNode);
    }

    private static JsonNode relayNode(LaunchRequest request, String token) {
        var binary = request.runtimeHome().toAbsolutePath().normalize().resolve("bin").resolve("pm-mcp");
        var relay = new LinkedHashMap<String, JsonNode>();
        relay.put("command", JsonNode.string(binary.toString()));
        relay.put("args", JsonNode.array(List.of(JsonNode.string("serve"), JsonNode.string("--job"),
                JsonNode.string("--socket"), JsonNode.string(request.relaySocket().toString()))));
        relay.put("env", JsonNode.object(Map.of("PM_MCP_JOB_TOKEN", JsonNode.string(token), "PM_MCP_JOB_ID",
                JsonNode.string(request.generationId()))));
        return JsonNode.object(relay);
    }

    // java:S107 does not apply: the parameters are the slots a launch fills, one per input of the composition; a
    // holder would hide which slot a caller sets and where its value comes from.
    @SuppressWarnings("java:S107")
    private static List<String> composeArgv(LaunchRequest request, HeadlessBlock block, RoleClass roleClass,
            Path workingDirectory, Path jobPrivate, String model, String effort, Path promptFile,
            @Nullable Path resultSchema, List<String> tools, McpComposition mcp) {
        var template = request.resumeSessionId() != null && !block.resumeArgv().isEmpty()
                ? block.resumeArgv()
                : block.argumentsFor(roleClass);
        var rendered = mayResume(request) ? withoutEphemeralFlag(template) : template;
        var slots = new LinkedHashMap<String, String>();
        slots.put(MEMBER_MODEL, model);
        slots.put(MEMBER_EFFORT, effort);
        slots.put("prompt_file", promptFile.toString());
        slots.put("result_schema", resultSchema == null ? null : resultSchema.toString());
        slots.put(MEMBER_TOOLS, tools.isEmpty() ? null : String.join(",", tools));
        slots.put("cwd", workingDirectory.toString());
        slots.put("mcp_config", mcp.slot());
        var agent = block.agentMode() == HeadlessBlock.AgentMode.INLINE ? inlineAgent(request, block, model, effort,
                tools, mcp.relay()) : null;
        slots.put(MEMBER_AGENT, agent);
        slots.put("session_id", request.resumeSessionId());
        var filled = fill(rendered, slots);
        if (block.inlineSettings() != null
                && (agent == null || filled.stream().noneMatch(argument -> argument.contains(agent)))) {
            throw new CompositionException(
                    "inline_settings need {{agent}} in a surviving argument of the template of '%s'"
                            .formatted(roleClass.wireName()));
        }
        if (filled.isEmpty()) {
            throw new CompositionException("the argument template of '%s' rendered empty".formatted(roleClass
                    .wireName()));
        }
        filled.add(0, request.enrolment().executablePath().toString());
        var violation = WorkerVectorCheck.check(WorkerVectorCheck.Input.builder()
                .template(rendered)
                .vector(filled)
                .executablePath(request.enrolment().executablePath())
                .model(model)
                .acceptedEfforts(block.efforts(model))
                .jobPrivateDirectory(jobPrivate)
                .workingDirectory(workingDirectory)
                .tools(tools)
                .absentSlots(absentSlots(slots))
                .inlineConfiguration(block.inlineSettings() != null)
                .build());
        if (violation.isPresent()) {
            throw CompositionException.argumentRejected(violation.get());
        }
        return List.copyOf(filled);
    }

    /**
     * @param template the argument template of the class
     * @return the template without the ephemeral flag, which a role that may resume must not receive
     */
    private static List<String> withoutEphemeralFlag(List<String> template) {
        return template.stream().filter(element -> !element.contains(EPHEMERAL_FLAG)).toList();
    }

    /** @return the names of the slots the composition left empty, whose element and flag the template removes */
    private static Set<String> absentSlots(Map<String, String> slots) {
        var absent = new LinkedHashSet<String>();
        slots.forEach((name, value) -> {
            if (value == null) {
                absent.add(name);
            }
        });
        return absent;
    }

    private static boolean mayResume(LaunchRequest request) {
        return request.role().questions().resumeWithinSeconds() > 0 && !request.block().resumeArgv().isEmpty();
    }

    private static String inlineAgent(LaunchRequest request, HeadlessBlock block, String model, @Nullable String effort,
            List<String> tools, @Nullable JsonNode relay) {
        var agent = new LinkedHashMap<String, JsonNode>();
        agent.put("description", JsonNode.string("PM-MCP worker '%s'".formatted(request.role().artifact().name())));
        agent.put(MEMBER_TOOLS, JsonNode.array(tools.stream().map(JsonNode::string).toList()));
        agent.put(MEMBER_MODEL, JsonNode.string(model));
        if (effort != null) {
            agent.put(MEMBER_EFFORT, JsonNode.string(effort));
        }
        var agents = JsonNode.object(Map.of(RELAY, JsonNode.object(agent)));
        var settings = block.inlineSettings();
        if (settings == null) {
            return CanonicalJson.write(agents);
        }
        var provider = model.contains("/") ? model.substring(0, model.indexOf('/')) : model;
        var document = new LinkedHashMap<String, JsonNode>();
        document.put(MEMBER_AGENT, agents);
        if (relay != null) {
            document.put(MEMBER_MCP, JsonNode.object(Map.of(RELAY, relay)));
        }
        mergeSettings(document, settings, provider);
        return CanonicalJson.write(JsonNode.object(document));
    }

    private static void mergeSettings(Map<String, JsonNode> document, JsonNode settings, String provider) {
        for (var entry : settings.members().entrySet()) {
            var key = entry.getKey().replace("{{provider}}", provider);
            if (ProfileValidator.INLINE_SETTINGS_SERVER_KEYS.contains(key)) {
                throw new CompositionException("inline_settings may not overwrite the server-rendered '%s'".formatted(key));
            }
            if (document.put(key, resolveProvider(entry.getValue(), provider)) != null) {
                throw new CompositionException("inline_settings names the member '%s' twice after resolving".formatted(key));
            }
        }
    }

    private static JsonNode resolveProvider(JsonNode value, String provider) {
        if (value.isObject()) {
            var members = new LinkedHashMap<String, JsonNode>();
            for (var entry : value.members().entrySet()) {
                var key = entry.getKey().replace("{{provider}}", provider);
                if (members.put(key, resolveProvider(entry.getValue(), provider)) != null) {
                    throw new CompositionException("inline_settings names the member '%s' twice after resolving".formatted(key));
                }
            }
            return JsonNode.object(members);
        }
        if (value.isArray()) {
            return JsonNode.array(value.elements().stream().map(element -> resolveProvider(element, provider)).toList());
        }
        return value;
    }

    private static Map<String, String> composeEnvironment(LaunchRequest request, Path jobPrivate) {
        var env = new LinkedHashMap<>(request.block().env());
        var dataHome = request.block().dataHome();
        if (dataHome != null) {
            var data = jobPrivate.resolve("data");
            createDirectories(data);
            env.put(dataHome.variable(), data.toString());
        }
        var cacheHome = request.block().cacheHome();
        if (cacheHome != null) {
            var cache = jobPrivate.resolve("cache");
            createDirectories(cache);
            env.put(cacheHome.variable(), cache.toString());
        }
        for (var helper : request.block().helpers()) {
            if (helper.variable() != null && helper.hostTool() != null) {
                var tool = request.hostTools().get(helper.hostTool());
                if (tool == null) {
                    throw new CompositionException("the helper host tool '%s' is not enrolled"
                            .formatted(helper.hostTool()), LaunchRefusal.HELPER_TOOL_MISSING);
                }
                env.put(helper.variable(), tool.toAbsolutePath().normalize().toString());
            }
        }
        return env;
    }

    // java:S107 does not apply: the parameters are the members of the worker block, one per value the record carries.
    @SuppressWarnings("java:S107")
    private static JsonNode workerBlock(LaunchRequest request, EffectiveRole role, RoleClass roleClass,
            LaunchRequest.WorkdirKind workdirKind, String model, NarrowedEffort effort, LaunchPrompt prompt,
            Instant now, String tokenSha256) {
        var members = new LinkedHashMap<String, JsonNode>();
        members.put("role", JsonNode.string(role.artifact().name()));
        members.put("configuration_digest", JsonNode.string(role.configurationDigest()));
        members.put("class", JsonNode.string(roleClass.wireName()));
        members.put("form", JsonNode.string(request.fresh() ? "fresh" : "warm"));
        members.put("harness", JsonNode.string(role.harness()));
        members.put("harness_version", JsonNode.string(request.enrolment().version()));
        members.put("endpoints", JsonNode.array(request.block().endpoints().stream().map(JsonNode::string).toList()));
        members.put("profile_source", JsonNode.string(request.profileSource()));
        members.put("profile_digest", JsonNode.string(role.profileDigest()));
        members.put(MEMBER_MODEL, JsonNode.string(model));
        members.put(MEMBER_EFFORT, effort.value() == null ? JsonNode.nullValue() : JsonNode.string(effort.value()));
        members.put("effort_narrowed_from", effort.narrowedFrom() == null ? JsonNode.nullValue()
                : JsonNode.string(effort.narrowedFrom()));
        members.put("generation_id", JsonNode.string(request.generationId()));
        members.put("workdir", JsonNode.object(Map.of("kind", JsonNode.string(workdirKind.wireName()),
                "plan_id", request.planId() == null ? JsonNode.nullValue() : JsonNode.string(request.planId()))));
        members.put("prompt_digest", JsonNode.string(prompt.digest()));
        members.put("job_token_sha256", roleClass == RoleClass.ZERO_TOOL || tokenSha256.isEmpty() ? JsonNode.nullValue()
                : JsonNode.string(tokenSha256));
        members.put("connected_at", JsonNode.nullValue());
        members.put("state", JsonNode.string("waiting"));
        members.put("state_at", JsonNode.string(now.toString()));
        members.put("task", JsonNode.nullValue());
        members.put("served_tasks", JsonNode.array(List.of()));
        members.put("worktree_mark", JsonNode.nullValue());
        members.put("idle_wakeups", JsonNode.integer(Objects.requireNonNullElse(role.idleWakeups(), 0)));
        members.put("context_tokens", JsonNode.string("unmeasured"));
        members.put("delivered_skills", JsonNode.array(prompt.delivered().stream().map(skill -> JsonNode.object(Map.of(
                "uri", JsonNode.string(skill.uri()), "digest", JsonNode.string(skill.digest()), "delivered_at",
                JsonNode.string(now.toString())))).toList()));
        members.put("end_reason", JsonNode.nullValue());
        members.put("start_failure", JsonNode.bool(false));
        members.put("harness_error", JsonNode.nullValue());
        return JsonNode.object(members);
    }

    /**
     * Fills the template's slots and drops the element of a slot the composition left empty, together with the flag
     * element that introduces it.
     *
     * @param template the argument template of the class
     * @param slots    the value of every slot the template names; a {@code null} marks the slot absent
     * @return the rendered arguments
     */
    static List<String> fill(List<String> template, Map<String, String> slots) {
        var filled = new ArrayList<String>();
        var emitted = new ArrayList<Integer>();
        for (var index = 0; index < template.size(); index++) {
            var element = template.get(index);
            var matcher = PLACEHOLDER.matcher(element);
            var skipped = false;
            var rendered = new StringBuilder();
            while (matcher.find()) {
                var name = matcher.group(1);
                if (!slots.containsKey(name)) {
                    throw new CompositionException("the template names an unknown slot '{{%s}}'".formatted(name));
                }
                var value = slots.get(name);
                if (value == null) {
                    skipped = true;
                    break;
                }
                matcher.appendReplacement(rendered, Matcher.quoteReplacement(value));
            }
            if (!skipped) {
                matcher.appendTail(rendered);
                filled.add(rendered.toString());
                emitted.add(index);
            } else if (!emitted.isEmpty() && isFlag(template.get(emitted.getLast()))) {
                filled.removeLast();
                emitted.removeLast();
            }
        }
        return filled;
    }

    /** @return whether an argument is a flag whose value is the next element, for example {@code --model} */
    private static boolean isFlag(String argument) {
        return argument.startsWith("--") && argument.length() > 2 && !argument.contains("=");
    }

    private static Path writeFile(Path file, String content) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8);
            restrict(file, OWNER_ONLY);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException("The launch file cannot be written: " + file, e);
        }
    }

    private static void createDirectories(Path directory) {
        try {
            Files.createDirectories(directory);
            restrict(directory, OWNER_ONLY_DIRECTORY);
        } catch (IOException e) {
            throw new UncheckedIOException("The job-private directory cannot be created: " + directory, e);
        }
    }

    private static void restrict(Path path, Set<PosixFilePermission> permissions) throws IOException {
        if (path.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(path, permissions);
        }
    }

    /**
     * The effort a launch passes.
     *
     * @param value          the effort passed; {@code null} when none is passed
     * @param narrowedFrom   the role's effective effort when it was narrowed; {@code null} otherwise
     * @since 0.1
     */
    public record NarrowedEffort(@Nullable String value, @Nullable String narrowedFrom) {
    }

    private record McpComposition(@Nullable Path file, @Nullable String content, @Nullable JsonNode relay) {

        private String slot() {
            return content;
        }
    }

    /** A launch that cannot be composed. */
    public static final class CompositionException extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        private final LaunchRefusal refusal;

        CompositionException(String detail) {
            this(detail, LaunchRefusal.PROMPT_COMPOSITION_FAILED);
        }

        CompositionException(String detail, Throwable cause) {
            super(detail, cause);
            this.refusal = LaunchRefusal.PROMPT_COMPOSITION_FAILED;
        }

        private CompositionException(String detail, LaunchRefusal refusal) {
            super(detail);
            this.refusal = refusal;
        }

        /** @return the refusal of a vector that violates the check, naming the rule and the position only */
        static CompositionException argumentRejected(WorkerVectorCheck.Violation violation) {
            return new CompositionException(violation.detail(), LaunchRefusal.ARGUMENT_REJECTED);
        }

        /** @return the launch refusal reason of the failure */
        public LaunchRefusal refusal() {
            return refusal;
        }
    }
}
