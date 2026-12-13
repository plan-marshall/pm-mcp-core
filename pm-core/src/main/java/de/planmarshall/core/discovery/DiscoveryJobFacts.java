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

import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.DiscoveryJobOutput;
import de.planmarshall.core.domain.DiscoveryJobOutput.ExternalDependency;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.store.DerivedFact.DerivationClass;
import de.planmarshall.core.store.DerivedFactDerivation.DerivationOutcome.Derived;
import de.planmarshall.core.store.DerivedFactKey;
import de.planmarshall.core.store.DerivedFactKind;
import de.planmarshall.core.store.DerivedFactReading;
import de.planmarshall.core.store.DerivedFactStore;

/**
 * The write of a discovery job's output into the {@code module_discovery} derived fact (Domain Extensions §
 * Server-Owned Module Discovery).
 * <p>
 * A job's facts are stored per module as {@code job_facts[<template name>] = {job_id, value}} of the module; the value
 * carries the cache key of {@link DiscoveryJobKey}, the {@link DiscoveryJobOutput.Outcome} and, for a job that ran, the
 * parsed profiles, plugins, source sets and dependencies of {@link DiscoveryJobOutput}. A job that could not run (no
 * enrolled wrapper, refused, failed to start, timed out) is recorded with its outcome and no dependency, so that the
 * resolvers of PLAN-AR-06 report {@code NOT_RUN} for the module and PLAN-AR-02's widening flag is derived from it,
 * never from an empty edge set. A job that never started has no allocated job id, so it is recorded under the reserved
 * {@link #RESERVED_JOB_ID}.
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
     * The job id a job that never started is recorded under: the build-kind prefix and sixteen zeros, which no
     * allocation of {@code JobRecordStore.allocate} produces and which the {@code job_facts} schema admits. The ADR
     * {@code core-discovery/006} names it as the reserved entry.
     */
    public static final String RESERVED_JOB_ID = "b-0000000000000000";

    private static final String SHA_256 = "SHA-256";
    private static final String MAVEN = "maven";
    private static final String GRADLE = "gradle";
    private static final String ROOT_PATH = ".";

    /**
     * One job's result: the template and job it belongs to, its cache key, its outcome and, for a job that ran, the
     * output per module.
     *
     * @param template   the discovery template name, {@link DiscoveryTemplates#TEMPLATE} for the compiled one
     * @param jobId      the id of the job; {@code null} for a job that never started, which is recorded under
     *                   {@link #RESERVED_JOB_ID}
     * @param key        the job's cache key
     * @param outcome    whether the job ran
     * @param diagnostic the statement why the job did not run; {@code null} for a job that ran
     * @param modules    the parsed output per module id, as the build system's own parser keys it
     * @since 0.1
     */
    @Builder
    public record JobOutcome(String template, @Nullable String jobId, DiscoveryJobKey key,
            DiscoveryJobOutput.Outcome outcome, @Nullable String diagnostic,
            @Nullable Map<String, DiscoveryJobOutput> modules) {

        /**
         * @throws NullPointerException     if the template, the key or the outcome is {@code null}
         * @throws IllegalArgumentException if the template is blank, the job id is set and no discovery job id, the
         *                                  outcome ran and carries a diagnostic, or the job did not run and states
         *                                  module output
         */
        public JobOutcome {
            Objects.requireNonNull(template, "template");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(outcome, "outcome");
            if (template.isBlank()) {
                throw new IllegalArgumentException("A discovery template name is not blank");
            }
            if (jobId != null && !jobId.matches("[bcgp]-[0-9a-f]{16}")) {
                throw new IllegalArgumentException("Not a discovery job id (^[bcgp]-[0-9a-f]{16}$): " + jobId);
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
        var previousModules = modules(previous);
        var members = new LinkedHashMap<String, JsonValue>();
        members.put("descriptor_tree_hash", new JsonString(snapshot.descriptorTreeHash()));
        members.put("modules", new JsonList(snapshot.modules().stream()
                .map(module -> moduleValue(module, previousModules.get(module.moduleId()), job))
                .toList()));
        members.put("diagnostics", new JsonList(snapshot.diagnostics().stream()
                .map(ModuleDiscoveryFact::diagnosticValue)
                .toList()));
        return new JsonObject(members);
    }

    /**
     * Stores one job result as the {@code module_discovery} fact under the store's own lock: the entry's input digest
     * covers the crawl, the template and the job's cache key, so a second write of the same key is the store's no-op
     * and a changed key or crawl derives the value again.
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
        var previous = store.fact(factKey).map(value -> value.value()).orElse(null);
        var value = merge(snapshot, previous, job);
        return store.refresh(factKey, inputDigest(snapshot, job),
                () -> new Derived(value, ModuleDiscoveryFact.DERIVATION, DerivationClass.LOCAL), now);
    }

    private static JsonValue moduleValue(DiscoveredModuleFacts module, @Nullable JsonValue previousValue,
            JobOutcome job) {
        var members = new LinkedHashMap<>(((JsonObject) ModuleDiscoveryFact.moduleValue(module)).members());
        var jobFacts = new LinkedHashMap<>(carriedJobFacts(previousValue, job.template()));
        jobFacts.put(job.template(), jobFactsEntry(module, (JsonValue) members.get("facts"), job));
        members.put("job_facts", new JsonObject(jobFacts));
        return new JsonObject(members);
    }

    private static Map<String, JsonValue> carriedJobFacts(@Nullable JsonValue previousValue, String template) {
        var carried = new LinkedHashMap<String, JsonValue>();
        if (member(previousValue, "job_facts") instanceof JsonObject object) {
            object.members().forEach((name, value) -> {
                if (!name.equals(template)) {
                    carried.put(name, value);
                }
            });
        }
        return carried;
    }

    private static JsonValue jobFactsEntry(DiscoveredModuleFacts module, JsonValue facts, JobOutcome job) {
        var entries = new LinkedHashMap<String, JsonValue>();
        entries.put("job_id", new JsonString(job.recordedJobId()));
        entries.put("value", jobValue(module, facts, job));
        return new JsonObject(entries);
    }

    private static JsonValue jobValue(DiscoveredModuleFacts module, JsonValue facts, JobOutcome job) {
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
        members.put("active_profiles", strings(output == null ? List.of() : output.activeProfiles()));
        members.put("optional_profiles", strings(output == null ? List.of() : output.optionalProfiles()));
        members.put("plugins", strings(output == null ? List.of() : output.plugins()));
        members.put("source_sets", strings(output == null ? List.of() : output.sourceSets()));
        members.put("module_dependencies", strings(output == null ? List.of() : output.moduleDependencies()));
        members.put("external_dependencies", external(output == null ? List.of() : output.externalDependencies()));
        members.put("diagnostics", strings(output == null ? List.of() : output.diagnostics()));
        return new JsonObject(members);
    }

    private static Optional<DiscoveryJobOutput> outputOf(DiscoveredModuleFacts module, JsonValue facts,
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
     * @param module the module of the crawl
     * @param facts  the module's extracted facts of the fact's value
     * @return the keys the build system's own parser uses for the module, most specific first
     */
    private static List<String> candidates(DiscoveredModuleFacts module, JsonValue facts) {
        var candidates = new ArrayList<String>();
        candidates.add(module.moduleId());
        if (member(facts, "coordinates") instanceof JsonObject coordinates) {
            coordinates.get(MAVEN).filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value)
                    .map(coordinate -> coordinate.substring(coordinate.indexOf(':') + 1))
                    .ifPresent(candidates::add);
            coordinates.get(GRADLE).filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value)
                    .map(DiscoveryJobFacts::projectPath)
                    .ifPresent(candidates::add);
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

    private static JsonValue member(@Nullable JsonValue value, String name) {
        return value instanceof JsonObject object ? object.get(name).orElse(null) : null;
    }

    private static Map<String, JsonValue> modules(@Nullable JsonValue value) {
        var modules = new LinkedHashMap<String, JsonValue>();
        if (member(value, "modules") instanceof JsonList list) {
            for (var entry : list.elements()) {
                if (entry instanceof JsonObject object) {
                    object.get("module_id").filter(JsonString.class::isInstance).map(JsonString.class::cast)
                            .map(JsonString::value)
                            .ifPresent(moduleId -> modules.put(moduleId, object));
                }
            }
        }
        return modules;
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
            for (var part : List.of(snapshot.descriptorTreeHash(), job.template(), job.key().key())) {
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
