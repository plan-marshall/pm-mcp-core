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
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.DiscoveredModuleFacts;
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
 * the kind registers in {@code DerivedFactKinds}, and the one write path that stores the snapshot through
 * {@link DerivedFactStore#refresh}.
 * <p>
 * The value carries the snapshot's three members and, per module, the coordinate of its build system, the module id of
 * its Maven reactor parent, its outbound {@code component_refs} and the hash of the module's descriptor content (the
 * SHA-256 over its descriptor paths and descriptor hashes, not the hash of any one descriptor file). The
 * {@code input_digest} of the entry is the snapshot's descriptor tree hash, which stays cheap: the skip check of the
 * store needs no crawl. The facts beyond the descriptor bytes — the test directory, the file sets, the plugin lists —
 * are not covered by that digest and are never certified unchanged (ADR core-discovery/005).
 *
 * @since 0.1
 */
@UtilityClass
public final class ModuleDiscoveryFact {

    /** The derivation identifier of the fact, inside the schema grammar of {@code source.derivation}. */
    public static final String DERIVATION = "module_discovery";

    private static final String SCHEMA = "de/planmarshall/core/store/fact-module-discovery.schema.json";

    /**
     * @return the registered specification of the {@code module_discovery} kind: the value schema of the store, the
     *         {@code local} source class and no qualifier
     */
    public static DerivedFactKindSpec kindSpec() {
        return DerivedFactKindSpec.builder()
                .schema(schema())
                .classes(Set.of(DerivationClass.LOCAL))
                .qualifierAllowed(false)
                .inputs("the live descriptor content of the module set, hashed as the descriptor tree hash")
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
     * Stores one crawl as the {@code module_discovery} fact under the store's own lock: the entry's input digest is the
     * snapshot's descriptor tree hash, so a second write of an unchanged tree is the store's no-op.
     *
     * @param store    the derived facts store of the project
     * @param snapshot the crawl to store
     * @param now      the instant of the attempt
     * @return the reading after the attempt
     */
    public static DerivedFactReading write(DerivedFactStore store, ModuleDiscoverySnapshot snapshot, Instant now) {
        return store.refresh(new DerivedFactKey(DerivedFactKind.MODULE_DISCOVERY, null),
                snapshot.descriptorTreeHash(),
                () -> new Derived(ModuleDiscoveryFact.value(snapshot), DERIVATION, DerivationClass.LOCAL),
                now);
    }

    /**
     * @param snapshot the crawl
     * @return the fact's value: {@code descriptor_tree_hash}, {@code modules} and {@code diagnostics} in the shape of
     *         {@code fact-module-discovery.schema.json}
     */
    public static JsonValue value(ModuleDiscoverySnapshot snapshot) {
        var members = new LinkedHashMap<String, JsonValue>();
        members.put("descriptor_tree_hash", new JsonString(snapshot.descriptorTreeHash()));
        members.put("modules", new JsonList(snapshot.modules().stream()
                .map(ModuleDiscoveryFact::moduleValue)
                .toList()));
        members.put("diagnostics", new JsonList(snapshot.diagnostics().stream()
                .map(ModuleDiscoveryFact::diagnosticValue)
                .toList()));
        return new JsonObject(members);
    }

    /**
     * @param module the discovered module
     * @return the module record of the fact's value: its id, build systems, path, parent and facts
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
        return new JsonObject(members);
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
