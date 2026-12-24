/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.DiscoveryJobOutput;
import de.planmarshall.core.domain.DiscoveryJobOutput.ExternalDependency;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.store.DerivedFact;
import de.planmarshall.core.store.DerivedFact.DerivationClass;
import de.planmarshall.core.store.DerivedFactDerivation.DerivationOutcome.Derived;
import de.planmarshall.core.store.DerivedFactKey;
import de.planmarshall.core.store.DerivedFactKind;
import de.planmarshall.core.store.DerivedFactReading;
import de.planmarshall.core.store.DerivedFactStore;
import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The write of a discovery job's output into the {@code module_discovery} derived fact (Domain Extensions §
 * Server-Owned Module Discovery).
 * <p>
 * A job's facts are stored per module as {@code job_facts[<build system>.<template>] = {job_id, value}} of the module, so
 * a Maven job and a Gradle job never overwrite a module's entry of the other; a module that discovery attributes another
 * build system keeps its entry untouched by this job. The value carries the cache key of {@link DiscoveryJobKey}, the
 * {@link DiscoveryJobOutput.Outcome} and, for a job that ran, the parsed profiles, plugins, source sets and dependencies
 * of {@link DiscoveryJobOutput} beside the {@code reported} flag: a module of the job's build system that the output does
 * not report is recorded as {@code ran} with {@code reported: false} and no dependency, so that a resolver reads the
 * module's edges as unknown and never as an empty set. A job that could not run (no enrolled wrapper, refused, failed to
 * start, timed out) is recorded with its outcome and no dependency, so that the Axis-C resolvers report
 * {@code NOT_RUN} for the module and the widening flag is derived from it. A job that never started has no
 * allocated job id, so it is recorded under the reserved {@link #RESERVED_JOB_ID}.
 * <p>
 * The merge is pure: the module records come from the crawl's {@link ModuleDiscoverySnapshot}, and the job facts of the
 * other templates come from the value the store held before, so a module the crawl no longer finds drops its job facts
 * on the next write while a second template keeps the first one's. The one write path stores the merged value through
 * {@link DerivedFactStore#refresh} under the store's lock, keyed by the crawl, the template and the job's cache key: an
 * unchanged key is the store's no-op.
 *
 * @since 0.1
 */
@UtilityClass
public final class DiscoveryJobFacts {

    /**
     * The job id a job that never started is recorded under: the build-kind prefix and sixteen zeros, which the
     * {@code job_facts} schema admits and which an allocation of {@code JobRecordStore.allocate} can draw only with a
     * 2^-64 probability. The ADR {@code core-discovery/006} names it as the reserved entry.
     */
    public static final String RESERVED_JOB_ID = "b-0000000000000000";

    private static final String SHA_256 = "SHA-256";
    private static final String MAVEN = "maven";
    private static final String GRADLE = "gradle";
    private static final String ROOT_PATH = ".";

    /**
     * One job's result: the build system and template it belongs to, its cache key, its outcome and, for a job that ran,
     * the output per module.
     *
     * @param buildSystem the build system whose job this is; the job's facts are recorded for the modules that
     *                    discovery attributes it, and under the key {@code <build system>.<template>}, so a Maven job and
     *                    a Gradle job never overwrite each other's entry
     * @param template    the discovery template name, {@link DiscoveryTemplates#TEMPLATE} for the compiled one
     * @param jobId       the id of the job; {@code null} for a job that never started, which is recorded under
     *                    {@link #RESERVED_JOB_ID}
     * @param key         the job's cache key
     * @param outcome     whether the job ran
     * @param diagnostic  the statement why the job did not run; {@code null} for a job that ran
     * @param modules     the parsed output per module id, as the build system's own parser keys it
     * @since 0.1
     */
    @Builder
    public record JobOutcome(ProjectEnrolment.BuildSystem buildSystem, String template, @Nullable String jobId,
    DiscoveryJobKey key, DiscoveryJobOutput.Outcome outcome, @Nullable String diagnostic,
    @Nullable Map<String, DiscoveryJobOutput> modules) {

        /**
         * @throws NullPointerException     if the build system, the template, the key or the outcome is {@code null}
         * @throws IllegalArgumentException if the template is blank, the job id is set and no discovery job id, the
         *                                  outcome ran without a job id, the outcome ran and carries a diagnostic, or the
         *                                  job did not run and states module output
         */
        public JobOutcome {
            Objects.requireNonNull(buildSystem, "buildSystem");
            Objects.requireNonNull(template, "template");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(outcome, "outcome");
            if (template.isBlank()) {
                throw new IllegalArgumentException("A discovery template name is not blank");
            }
            if (jobId != null && !jobId.matches("[bcgp]-[0-9a-f]{16}")) {
                throw new IllegalArgumentException("Not a discovery job id (^[bcgp]-[0-9a-f]{16}$): " + jobId);
            }
            if (outcome == DiscoveryJobOutput.Outcome.RAN && jobId == null) {
                throw new IllegalArgumentException("A job that ran carries its allocated job id");
            }
            if (outcome == DiscoveryJobOutput.Outcome.RAN && diagnostic != null) {
                throw new IllegalArgumentException("A job that ran states no reason why it did not");
            }
            modules = modules == null ? Map.of() : Map.copyOf(modules);
            if (outcome != DiscoveryJobOutput.Outcome.RAN && !modules.isEmpty()) {
                throw new IllegalArgumentException("A job that did not run states no module output");
            }
        }

        /** @return the id the job is recorded under: its own, or the reserved one for a job that never started */
        public String recordedJobId() {
            return jobId == null ? RESERVED_JOB_ID : jobId;
        }

        /** @return the key of this job's entry in a module's {@code job_facts}: {@code maven.modules} */
        public String recordingKey() {
            return buildSystem.wireName() + "." + template;
        }

        /** @return the name of the build system, as a module record's {@code build_systems} states it */
        public String buildSystemName() {
            return buildSystem.wireName();
        }
    }

    /**
     * Merges one job result into the fact's value: every module of the crawl carries this template's job facts, and the
     * job facts of every other template are carried over from the value the store held before.
     *
     * @param snapshot the crawl whose modules the value states
     * @param previous the value the store held before; {@code null} when it held none
     * @param job      the job result
     * @return the merged value in the shape of {@code fact-module-discovery.schema.json}
     */
    public static JsonValue merge(ModuleDiscoverySnapshot snapshot, @Nullable JsonValue previous, JobOutcome job) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(job, "job");
        var carried = (JsonObject) ModuleDiscoveryFact.value(snapshot, previous);
        var members = new LinkedHashMap<>(carried.members());
        members.put("modules", new JsonList(carried.get("modules")
                .map(JsonValue.JsonList.class::cast)
                .orElseThrow(() -> new IllegalStateException("A module discovery value carries its modules"))
                .elements().stream()
                .map(module -> withJobFact((JsonObject) module, job))
                .toList()));
        return new JsonObject(members);
    }

    /**
     * Stores one job result as the {@code module_discovery} fact through the store's refresh: the entry's input digest
     * covers the crawl, the build system, the template, the job's cache key and its outcome, so a second write of the
     * same key with the same outcome is the store's no-op while a later attempt with the same key replaces a recorded
     * timeout, and a changed key or crawl derives the value again. The merge reads the previous value before the
     * store's lock, so a write that overlaps the crawl's write (or another job's) can lose one writer's entry; the next
     * run repairs it, and the input digest keeps the lost write retryable. Serially written jobs never drop each other's
     * entries.
     *
     * @param store    the derived facts store of the project
     * @param snapshot the crawl to store
     * @param job      the job result
     * @param now      the instant of the attempt
     * @return the reading after the attempt
     */
    public static DerivedFactReading write(DerivedFactStore store, ModuleDiscoverySnapshot snapshot, JobOutcome job,
            Instant now) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(job, "job");
        Objects.requireNonNull(now, "now");
        var factKey = new DerivedFactKey(DerivedFactKind.MODULE_DISCOVERY, null);
        var previous = store.fact(factKey).map(DerivedFact::value).orElse(null);
        var value = merge(snapshot, previous, job);
        return store.refresh(factKey, inputDigest(snapshot, job),
                () -> new Derived(value, ModuleDiscoveryFact.DERIVATION, DerivationClass.LOCAL), now);
    }

    private static JsonValue withJobFact(JsonObject module, JobOutcome job) {
        var members = new LinkedHashMap<>(module.members());
        if (!attributes(members, job.buildSystemName())) {
            return module;
        }
        var jobFacts = new LinkedHashMap<String, JsonValue>();
        if (members.get("job_facts") instanceof JsonObject(var carried)) {
            jobFacts.putAll(carried);
        }
        jobFacts.put(job.recordingKey(), jobFactsEntry(module, members.get("facts"), job));
        members.put("job_facts", new JsonObject(jobFacts));
        return new JsonObject(members);
    }

    /** @return whether the module record's {@code build_systems} states the build system */
    private static boolean attributes(Map<String, JsonValue> members, String buildSystem) {
        return members.get("build_systems") instanceof JsonList(var buildSystems)
                && buildSystems.stream().anyMatch(entry -> entry instanceof JsonString(var name) && name.equals(buildSystem));
    }

    private static JsonValue jobFactsEntry(JsonObject module, JsonValue facts, JobOutcome job) {
        var entries = new LinkedHashMap<String, JsonValue>();
        entries.put("job_id", new JsonString(job.recordedJobId()));
        entries.put("value", jobValue(module, facts, job));
        return new JsonObject(entries);
    }

    /**
     * @param module the module record of the value
     * @param facts  the module's extracted facts
     * @param job    the job result
     * @return the job's value: its cache key, its outcome and, for a job that ran, whether the output reported the
     *         module with the parsed facts — a module the output does not report, or whose dependencies the parser did
     *         not read, carries {@code reported: false}, the diagnostics that say why where there are any, and no
     *         dependency, so that a resolver reads `unknown` and never an empty edge set
     */
    private static JsonValue jobValue(JsonObject module, JsonValue facts, JobOutcome job) {
        var members = new LinkedHashMap<String, JsonValue>();
        members.put("cache_key", new JsonString(job.key().key()));
        members.put("outcome", new JsonString(job.outcome().wireName()));
        if (job.outcome() != DiscoveryJobOutput.Outcome.RAN) {
            if (job.diagnostic() != null) {
                members.put("diagnostic", new JsonString(job.diagnostic()));
            }
            return new JsonObject(members);
        }
        var output = outputOf(module, facts, job.modules()).orElse(null);
        boolean reported = output != null && output.reported();
        members.put("reported", new JsonValue.JsonBoolean(reported));
        if (output == null) {
            return new JsonObject(members);
        }
        if (!reported) {
            if (!output.diagnostics().isEmpty()) {
                members.put("diagnostics", strings(output.diagnostics()));
            }
            return new JsonObject(members);
        }
        members.put("active_profiles", strings(output.activeProfiles()));
        members.put("optional_profiles", strings(output.optionalProfiles()));
        members.put("plugins", strings(output.plugins()));
        members.put("source_sets", strings(output.sourceSets()));
        members.put("module_dependencies", strings(output.moduleDependencies()));
        members.put("external_dependencies", external(output.externalDependencies()));
        members.put("diagnostics", strings(output.diagnostics()));
        return new JsonObject(members);
    }

    private static Optional<DiscoveryJobOutput> outputOf(JsonObject module, JsonValue facts,
            Map<String, DiscoveryJobOutput> outputs) {
        for (var candidate : candidates(module, facts)) {
            var output = outputs.get(candidate);
            if (output != null) {
                return Optional.of(output);
            }
        }
        return Optional.empty();
    }

    /**
     * @param module the module record of the value
     * @param facts  the module's extracted facts of the fact's value
     * @return the keys the build system's own parser uses for the module, most specific first
     */
    private static List<String> candidates(JsonObject module, JsonValue facts) {
        var candidates = new ArrayList<String>();
        if (facts instanceof JsonObject(var members) && members.get("coordinates") instanceof JsonObject coordinates) {
            coordinates.get(MAVEN).filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value)
                    .ifPresent(candidates::add);
            coordinates.get(MAVEN).filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value)
                    .map(coordinate -> coordinate.substring(coordinate.indexOf(':') + 1))
                    .ifPresent(candidates::add);
            coordinates.get(GRADLE).filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value)
                    .map(DiscoveryJobFacts::projectPath)
                    .ifPresent(candidates::add);
            candidates.add(module.get("module_id").filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value).orElse(""));
        }
        return candidates;
    }

    /**
     * @param path a repository-relative module path of a Gradle project
     * @return the Gradle project path of that module: {@code :} for the root project, {@code :app} for a subproject
     */
    private static String projectPath(String path) {
        return ROOT_PATH.equals(path) ? ":" : ":" + path.replace('/', ':');
    }

    private static JsonList strings(List<String> values) {
        return new JsonList(values.stream().map(value -> (JsonValue) new JsonString(value)).toList());
    }

    private static JsonList external(List<ExternalDependency> dependencies) {
        var elements = new ArrayList<JsonValue>(dependencies.size());
        for (var dependency : dependencies) {
            var members = new LinkedHashMap<String, JsonValue>();
            members.put("coordinate", new JsonString(dependency.coordinate()));
            members.put("scope", new JsonString(dependency.scope()));
            elements.add(new JsonObject(members));
        }
        return new JsonList(elements);
    }

    private static String inputDigest(ModuleDiscoverySnapshot snapshot, JobOutcome job) {
        try {
            var digest = MessageDigest.getInstance(SHA_256);
            for (var part : List.of(snapshot.descriptorTreeHash(), job.buildSystemName(), job.template(),
                    job.key().key(), job.outcome().wireName(), job.diagnostic() == null ? "" : job.diagnostic())) {
                var bytes = part.getBytes(StandardCharsets.UTF_8);
                digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(SHA_256 + " is available on every JVM", e);
        }
    }
}
