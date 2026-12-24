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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.TechnologyEvidence;
import de.planmarshall.core.kit.ModuleKit;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.store.DerivedFact.DerivationClass;
import de.planmarshall.core.store.DerivedFactDerivation.DerivationOutcome.Derived;
import de.planmarshall.core.store.DerivedFactKey;
import de.planmarshall.core.store.DerivedFactKind;
import de.planmarshall.core.store.DerivedFactKindSpec;
import de.planmarshall.core.store.DerivedFactKinds;
import de.planmarshall.core.store.DerivedFactReading;
import de.planmarshall.core.store.DerivedFactStore;

/**
 * The {@code module_discovery} derived fact (Store Schemas § Derived Fact Kinds; Domain Extensions § Live Crawl,
 * Snapshot as Cache): the mapping from the crawl's {@link ModuleDiscoverySnapshot} to the fact's value, the value schema
 * the kind registers in {@code DerivedFactKinds}, and the crawl's write path through {@link DerivedFactStore#refresh}.
 * <p>
 * The value carries the snapshot's three members and, per module, its kit ecosystems and detected technologies with
 * the evidence of each (PM-SKILL-6; {@link #moduleKits(JsonValue)} reads them back), the coordinate of its build system, the module id of
 * its Maven reactor parent, its outbound {@code component_refs} and the hash of the module's descriptor content (the
 * SHA-256 over its descriptor paths and descriptor hashes, not the hash of any one descriptor file). This class is the
 * crawl's write path: its entry's {@code input_digest} is the snapshot's descriptor tree hash, which stays cheap, so the
 * skip check of the store needs no crawl. {@link DiscoveryJobFacts} is the job's write path and keys its entry by the
 * tree hash, the template and the job's cache key together; both paths carry the other's per-module {@code job_facts}
 * into the value they write (ADR core-discovery/006). The facts beyond the descriptor bytes — the test directory, the
 * file sets, the plugin lists — are not covered by that digest and are never certified unchanged (ADR core-discovery/005).
 *
 * @since 0.1
 */
@UtilityClass
public final class ModuleDiscoveryFact {

    /** The derivation identifier of the fact, inside the schema grammar of {@code source.derivation}. */
    public static final String DERIVATION = "module_discovery";

    private static final String SCHEMA = "de/planmarshall/core/store/fact-module-discovery.schema.json";

    private static final String MODULES = "modules";
    private static final String ECOSYSTEMS = "ecosystems";
    private static final String TECHNOLOGIES = "technologies";
    private static final String TECHNOLOGY = "technology";
    private static final String PREDICATE = "predicate";
    private static final String MATCHED = "matched";

    /**
     * @return the registered specification of the {@code module_discovery} kind: the value schema of the store, the
     *         {@code local} source class and no qualifier
     */
    public static DerivedFactKindSpec kindSpec() {
        return DerivedFactKindSpec.builder()
                .schema(schema())
                .classes(Set.of(DerivationClass.LOCAL))
                .qualifierAllowed(false)
                .inputs("the live descriptor content of the module set, hashed as the descriptor tree hash, and — for an "
                        + "entry a discovery job wrote — the job's template and its cache key over the build system's "
                        + "descriptor set, the build environment and the user settings file")
                .build();
    }

    /**
     * @return a registry with the {@code module_discovery} kind registered, for a composition that owns a
     *         {@link DerivedFactStore}; the store refuses a write of a kind no registry holds
     */
    public static DerivedFactKinds kinds() {
        var kinds = new DerivedFactKinds();
        kinds.register(DerivedFactKind.MODULE_DISCOVERY, kindSpec());
        return kinds;
    }

    /**
     * Stores one crawl as the {@code module_discovery} fact through the store's refresh: the entry's input digest is the
     * snapshot's descriptor tree hash, so a second write of an unchanged tree is the store's no-op. The job facts of the
     * entries the store held before are carried into the new value, so a crawl write after a discovery job's write does
     * not drop the job's facts. The merge reads the previous value before the store's lock, so a crawl write that
     * overlaps a discovery job's write (or another crawl's) can lose one writer's entry; the next run repairs it, and
     * the input digest keeps the lost write retryable.
     *
     * @param store    the derived facts store of the project
     * @param snapshot the crawl to store
     * @param now      the instant of the attempt
     * @return the reading after the attempt
     */
    public static DerivedFactReading write(DerivedFactStore store, ModuleDiscoverySnapshot snapshot, Instant now) {
        var key = new DerivedFactKey(DerivedFactKind.MODULE_DISCOVERY, null);
        var previous = store.fact(key).flatMap(fact -> Optional.ofNullable(fact.value())).orElse(null);
        return store.refresh(key, snapshot.descriptorTreeHash(),
                () -> new Derived(value(snapshot, previous), DERIVATION, DerivationClass.LOCAL),
                now);
    }

    /**
     * @param snapshot the crawl
     * @return the fact's value without any job facts
     */
    public static JsonValue value(ModuleDiscoverySnapshot snapshot) {
        return value(snapshot, null);
    }

    /**
     * @param snapshot the crawl
     * @param previous the value the store held before; {@code null} when it held none
     * @return the fact's value: {@code descriptor_tree_hash}, {@code modules} and {@code diagnostics} in the shape of
     *         {@code fact-module-discovery.schema.json}, each module carrying the job facts the previous value holds for
     *         it
     */
    public static JsonValue value(ModuleDiscoverySnapshot snapshot, @Nullable JsonValue previous) {
        var jobFacts = jobFactsByPath(previous);
        var members = new LinkedHashMap<String, JsonValue>();
        members.put("descriptor_tree_hash", new JsonString(snapshot.descriptorTreeHash()));
        members.put(MODULES, new JsonList(snapshot.modules().stream()
                .map(module -> moduleValue(module, jobFacts.get(module.path())))
                .toList()));
        members.put("diagnostics", new JsonList(snapshot.diagnostics().stream()
                .map(ModuleDiscoveryFact::diagnosticValue)
                .toList()));
        return new JsonObject(members);
    }

    /**
     * @param module the discovered module
     * @return the module record of the fact's value: its id, build systems, path, parent, facts, kit ecosystems and
     *         detected technologies with their evidence
     */
    static JsonValue moduleValue(DiscoveredModuleFacts module) {
        var members = new LinkedHashMap<String, JsonValue>();
        members.put("module_id", new JsonString(module.moduleId()));
        members.put("build_systems", new JsonList(module.buildSystems().stream()
                .sorted()
                .map(name -> (JsonValue) new JsonString(name))
                .toList()));
        members.put("path", new JsonString(module.path()));
        members.put("parent", module.parent() == null ? new JsonValue.JsonNull() : new JsonString(module.parent()));
        members.put("facts", facts(module));
        members.put(ECOSYSTEMS, stringList(module.ecosystems().stream().sorted().toList()));
        members.put(TECHNOLOGIES, new JsonList(new TreeMap<>(module.technologies()).entrySet().stream()
                .map(entry -> technologyValue(entry.getKey(), entry.getValue()))
                .toList()));
        return new JsonObject(members);
    }

    private static JsonValue technologyValue(String technology, TechnologyEvidence evidence) {
        var members = new LinkedHashMap<String, JsonValue>();
        members.put(TECHNOLOGY, new JsonString(technology));
        members.put(PREDICATE, new JsonString(evidence.predicate().wire()));
        members.put(MATCHED, new JsonString(evidence.matched()));
        return new JsonObject(members);
    }

    /**
     * Reads the kit facts of every module record of a stored value (PM-SKILL-6). A record written before the members
     * {@code ecosystems} and {@code technologies} existed reads as a module with neither, and an entry of
     * {@code technologies} that does not name a technology, a known predicate and its match is left out.
     *
     * @param value the value of the {@code module_discovery} fact
     * @return the kit facts per module record, in the order of the value; empty where the value carries no modules
     */
    public static List<ModuleKit> moduleKits(JsonValue value) {
        if (!(value instanceof JsonObject(var members)) || !(members.get(MODULES) instanceof JsonList(var modules))) {
            return List.of();
        }
        var kits = new ArrayList<ModuleKit>();
        for (var entry : modules) {
            if (entry instanceof JsonObject(var module) && module.get("module_id") instanceof JsonString(var moduleId)) {
                kits.add(new ModuleKit(moduleId, ecosystems(module.get(ECOSYSTEMS)),
                        technologies(module.get(TECHNOLOGIES))));
            }
        }
        return List.copyOf(kits);
    }

    private static Set<String> ecosystems(@Nullable JsonValue value) {
        var ecosystems = new LinkedHashMap<String, Boolean>();
        if (value instanceof JsonList(var elements)) {
            for (var element : elements) {
                if (element instanceof JsonString(var ecosystem)) {
                    ecosystems.put(ecosystem, Boolean.TRUE);
                }
            }
        }
        return Set.copyOf(ecosystems.keySet());
    }

    private static Map<String, TechnologyEvidence> technologies(@Nullable JsonValue value) {
        var technologies = new LinkedHashMap<String, TechnologyEvidence>();
        if (value instanceof JsonList(var elements)) {
            for (var element : elements) {
                if (element instanceof JsonObject(var members)
                        && members.get(TECHNOLOGY) instanceof JsonString(var technology)
                        && members.get(PREDICATE) instanceof JsonString(var predicate)
                        && members.get(MATCHED) instanceof JsonString(var matched)) {
                    TechnologyEvidence.Kind.ofWire(predicate)
                            .ifPresent(kind -> technologies.put(technology, new TechnologyEvidence(kind, matched)));
                }
            }
        }
        return Map.copyOf(technologies);
    }

    /**
     * @param module   the discovered module
     * @param jobFacts the module's job facts the store held before; {@code null} when it held none
     * @return the module record of the fact's value, with the job facts when the store held some
     */
    static JsonValue moduleValue(DiscoveredModuleFacts module, @Nullable JsonValue jobFacts) {
        if (jobFacts == null) {
            return moduleValue(module);
        }
        var members = new LinkedHashMap<>(((JsonObject) moduleValue(module)).members());
        members.put("job_facts", jobFacts);
        return new JsonObject(members);
    }

    /**
     * @param value the value the store held before
     * @return the {@code job_facts} object of every module of that value, keyed by the module's path, which stays the
     *         module's identity when the crawl reassigns module ids as the module set changes
     */
    private static Map<String, JsonValue> jobFactsByPath(@Nullable JsonValue value) {
        var jobFacts = new LinkedHashMap<String, JsonValue>();
        if (!(value instanceof JsonObject(var members)) || !(members.get(MODULES) instanceof JsonList(var modules))) {
            return jobFacts;
        }
        for (var entry : modules) {
            if (entry instanceof JsonObject(var module)
                    && module.get("path") instanceof JsonString(var path)
                    && module.get("job_facts") instanceof JsonObject jobFactsOfModule) {
                jobFacts.put(path, jobFactsOfModule);
            }
        }
        return jobFacts;
    }

    private static JsonValue facts(DiscoveredModuleFacts module) {
        var facts = new LinkedHashMap<String, JsonValue>();
        module.packagingFact().ifPresent(packaging -> facts.put("packaging", new JsonString(packaging)));
        facts.put("declared_dependencies", stringList(module.declaredDependencies()));
        facts.put("test_directory_present", new JsonValue.JsonBoolean(module.testDirectoryPresent()));
        facts.put("files", stringList(module.files().stream().sorted().toList()));
        var coordinates = new LinkedHashMap<String, JsonValue>();
        module.coordinates().forEach((buildSystem, coordinate) -> coordinates.put(buildSystem,
                new JsonString(coordinate)));
        facts.put("coordinates", new JsonObject(coordinates));
        facts.put("component_refs", stringList(module.componentRefs()));
        facts.put("descriptor_hash", new JsonString(module.descriptorHash()));
        return new JsonObject(facts);
    }

    /**
     * @param diagnostic the per-descriptor parse failure
     * @return the diagnostic record of the fact's value
     */
    static JsonValue diagnosticValue(DiscoveryDiagnostic diagnostic) {
        var members = new LinkedHashMap<String, JsonValue>();
        members.put("path", new JsonString(diagnostic.path()));
        members.put("message", new JsonString(diagnostic.message()));
        return new JsonObject(members);
    }

    private static JsonList stringList(List<String> values) {
        var elements = new ArrayList<JsonValue>(values.size());
        for (var value : values) {
            elements.add(new JsonString(value));
        }
        return new JsonList(elements);
    }

    private static JsonValue schema() {
        try (var stream = ModuleDiscoveryFact.class.getClassLoader().getResourceAsStream(SCHEMA)) {
            if (stream == null) {
                throw new IllegalStateException("the schema resource %s is not on the class path".formatted(SCHEMA));
            }
            return JsonValue.parse(stream.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("the schema resource %s cannot be read".formatted(SCHEMA), e);
        }
    }
}
