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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonBoolean;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;

/**
 * The drift report of the current discovered modules against the structural snapshot, the value of the derived fact
 * {@code module_discovery} (Domain Extensions § Architecture Query Resources, {@code drift}).
 * <p>
 * The comparison certifies a module as different only when the per-module {@code descriptor_hash} both sides carry
 * differs: {@code changed[]}. A module the hash surface cannot certify is an {@code indeterminate} entry with a reason,
 * never {@code changed}: a module missing on either side, a snapshot without the descriptor hash, and a module whose
 * facts beyond the digest differ (the test directory, the file sets, the declared dependencies, the build systems, the
 * coordinates, the parent, the component references or the packaging — facts the digest does not cover and which are
 * therefore never reported as changed and never certified unchanged). A byte-identical baseline has an empty
 * {@code changed} list and an empty {@code indeterminate} list.
 *
 * @param changed       the modules whose descriptor hash comparison is certified different, sorted
 * @param indeterminate the modules the hash surface cannot certify, each with its reason, sorted by module
 * @since 0.1
 */
public record DriftReport(List<String> changed, List<IndeterminateModule> indeterminate) {

    /**
     * One module the hash surface cannot certify, with the reason.
     *
     * @param module the module id
     * @param reason what the hash surface cannot certify
     * @since 0.1
     */
    public record IndeterminateModule(String module, String reason) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public IndeterminateModule {
            Objects.requireNonNull(module);
            Objects.requireNonNull(reason);
        }
    }

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public DriftReport {
        changed = List.copyOf(Objects.requireNonNull(changed));
        indeterminate = List.copyOf(Objects.requireNonNull(indeterminate));
    }

    /**
     * Compares the current discovered modules against the structural snapshot value.
     *
     * @param modules       the current discovered modules
     * @param snapshotValue the value of the {@code module_discovery} derived fact
     * @return the drift report
     */
    public static DriftReport compare(List<DiscoveredModuleFacts> modules, JsonValue snapshotValue) {
        Objects.requireNonNull(modules);
        Objects.requireNonNull(snapshotValue);
        var snapshotModules = snapshotModules(snapshotValue).orElse(null);
        var currentById = new TreeMap<String, DiscoveredModuleFacts>();
        modules.forEach(module -> currentById.put(module.moduleId(), module));
        var changed = new TreeSet<String>();
        var indeterminate = new TreeMap<String, IndeterminateModule>();
        for (var entry : currentById.entrySet()) {
            classify(entry.getKey(), entry.getValue(), snapshotModules, changed).ifPresent(
                    reason -> indeterminate.put(entry.getKey(),
                            new IndeterminateModule(entry.getKey(), reason)));
        }
        if (snapshotModules != null) {
            addSnapshotOnlyModules(snapshotModules, currentById, indeterminate);
        }
        return new DriftReport(List.copyOf(changed), List.copyOf(indeterminate.values()));
    }

    private static Optional<String> classify(String moduleId, DiscoveredModuleFacts current,
            @Nullable Map<String, SnapshotModule> snapshotModules, Set<String> changed) {
        if (snapshotModules == null) {
            return Optional.of("the snapshot carries no modules array");
        }
        var snapshot = snapshotModules.get(moduleId);
        if (snapshot == null) {
            return Optional.of("the structural snapshot holds no entry for the module");
        }
        if (snapshot.descriptorHash() == null) {
            return Optional.of("the snapshot entry carries no descriptor_hash");
        }
        if (!snapshot.descriptorHash().equals(current.descriptorHash())) {
            changed.add(moduleId);
            return Optional.empty();
        }
        return beyondDigestDifference(snapshot, current);
    }

    private static void addSnapshotOnlyModules(Map<String, SnapshotModule> snapshots,
            Map<String, DiscoveredModuleFacts> currentById, Map<String, IndeterminateModule> indeterminate) {
        for (var moduleId : snapshots.keySet()) {
            if (!currentById.containsKey(moduleId)) {
                indeterminate.put(moduleId, new IndeterminateModule(moduleId,
                        "the structural snapshot names a module the crawl did not discover"));
            }
        }
    }

    /**
     * @param value the structural snapshot value
     * @return the snapshot's module entries keyed by module id; empty when the value carries no modules array
     */
    private static Optional<Map<String, SnapshotModule>> snapshotModules(JsonValue value) {
        if (!(value instanceof JsonObject(var members)) || !(members.get("modules") instanceof JsonList(var modules))) {
            return Optional.empty();
        }
        var byId = new LinkedHashMap<String, SnapshotModule>();
        for (var entry : modules) {
            if (entry instanceof JsonObject(var moduleMembers)
                    && moduleMembers.get("module_id") instanceof JsonString(var moduleId)) {
                Map<String, JsonValue> facts = moduleMembers.get("facts") instanceof JsonObject(var factMembers)
                        ? factMembers : Map.<String, JsonValue>of();
                var descriptorHash = facts.get("descriptor_hash") instanceof JsonString(var hash) ? hash : null;
                byId.put(moduleId, new SnapshotModule(descriptorHash, moduleMembers, facts));
            }
        }
        return Optional.of(byId);
    }

    private static Optional<String> beyondDigestDifference(SnapshotModule snapshot, DiscoveredModuleFacts current) {
        if (snapshot.carriesJobFacts()) {
            return Optional.of("the snapshot carries job_facts beyond the descriptor digest");
        }
        if (!snapshot.buildSystems().equals(new TreeSet<>(current.buildSystems()))) {
            return Optional.of("the facts beyond the descriptor digest differ: build_systems");
        }
        if (!snapshot.testDirectoryPresent().equals(Optional.of(current.testDirectoryPresent()))) {
            return Optional.of("the facts beyond the descriptor digest differ: test_directory_present");
        }
        if (!snapshot.files().equals(new TreeSet<>(current.files()))) {
            return Optional.of("the facts beyond the descriptor digest differ: files");
        }
        if (!snapshot.declaredDependencies().equals(current.declaredDependencies())) {
            return Optional.of("the facts beyond the descriptor digest differ: declared_dependencies");
        }
        if (!snapshot.coordinates().equals(current.coordinates())) {
            return Optional.of("the facts beyond the descriptor digest differ: coordinates");
        }
        if (!snapshot.packaging().equals(current.packagingFact())) {
            return Optional.of("the facts beyond the descriptor digest differ: packaging");
        }
        if (!snapshot.parent().equals(current.parentModule())) {
            return Optional.of("the facts beyond the descriptor digest differ: parent");
        }
        if (!snapshot.componentRefs().equals(current.componentRefs())) {
            return Optional.of("the facts beyond the descriptor digest differ: component_refs");
        }
        return Optional.empty();
    }

    private record SnapshotModule(@Nullable String descriptorHash, Map<String, JsonValue> moduleMembers,
            Map<String, JsonValue> facts) {

        boolean carriesJobFacts() {
            return moduleMembers.get("job_facts") instanceof JsonObject(var jobFacts) && !jobFacts.isEmpty();
        }

        TreeSet<String> buildSystems() {
            var systems = new TreeSet<String>();
            if (moduleMembers.get("build_systems") instanceof JsonList(var list)) {
                list.stream().filter(JsonString.class::isInstance).map(JsonString.class::cast)
                        .forEach(entry -> systems.add(entry.value()));
            }
            return systems;
        }

        Optional<Boolean> testDirectoryPresent() {
            return facts.get("test_directory_present") instanceof JsonBoolean(var value)
                    ? Optional.of(value) : Optional.empty();
        }

        TreeSet<String> files() {
            return setStrings(facts.get("files"));
        }

        List<String> declaredDependencies() {
            return listStrings(facts.get("declared_dependencies"));
        }

        Map<String, String> coordinates() {
            var map = new TreeMap<String, String>();
            if (facts.get("coordinates") instanceof JsonObject(var entries)) {
                entries.forEach((key, value) -> {
                    if (value instanceof JsonString(var coordinate)) {
                        map.put(key, coordinate);
                    }
                });
            }
            return map;
        }

        Optional<String> packaging() {
            return facts.get("packaging") instanceof JsonString(var value)
                    ? Optional.of(value) : Optional.empty();
        }

        Optional<String> parent() {
            if (moduleMembers.get("parent") instanceof JsonString(var value)) {
                return Optional.of(value);
            }
            return Optional.empty();
        }

        List<String> componentRefs() {
            return listStrings(facts.get("component_refs"));
        }

        private static TreeSet<String> setStrings(JsonValue value) {
            return new TreeSet<>(listStrings(value));
        }

        private static List<String> listStrings(JsonValue value) {
            if (!(value instanceof JsonList(var list))) {
                return List.of();
            }
            return list.stream().filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value).toList();
        }
    }
}
