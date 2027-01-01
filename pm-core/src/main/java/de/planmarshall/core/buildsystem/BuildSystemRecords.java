/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.core.build.CoverageParsers;
import de.planmarshall.core.build.MutationReportParsers;
import de.planmarshall.core.buildsystem.BuildSystemRecordValidator.Registries;
import de.planmarshall.core.discovery.DiscoveryParsers;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The build-system records of a runtime, each found by its {@code build_system_id} (Domain Extensions § Catalogues as
 * Data, Build Systems).
 * <p>
 * The shipped catalogue is {@code classpath:/catalogues/build-systems.json} of this module: a document of
 * {@code {format_version, records[], retired[]}}, whose records are validated against the ids handed in through
 * {@link Registries}. The registry is immutable after construction; an id it does not hold is answered as empty.
 *
 * @since 0.1
 */
public final class BuildSystemRecords {

    /** The resource path of the shipped build-system catalogue. */
    public static final String SHIPPED_RESOURCE = "/catalogues/build-systems.json";

    private static final String MEMBER_FORMAT_VERSION = "format_version";
    private static final String MEMBER_RECORDS = "records";
    private static final String MEMBER_RETIRED = "retired";
    private static final String SHIPPED_FILE = "catalogues/build-systems.json";

    /** The compiled build-log parser ids of the shipped records. */
    public static final Set<String> COMPILED_LOG_PARSERS = Set.of("maven", "gradle", "npm", "pyproject");

    /** The compiled mutation report parser ids of the shipped registry (Job Runtime § Native Mutation Report Parsers). */
    public static final Set<String> COMPILED_MUTATION_PARSERS =
            Collections.unmodifiableSet(new LinkedHashSet<>(MutationReportParsers.compiled().ids()));

    private final Map<String, BuildSystemRecord> records;

    private BuildSystemRecords(Map<String, BuildSystemRecord> records) {
        this.records = Collections.unmodifiableMap(new LinkedHashMap<>(records));
    }

    /** @return the shipped build-system catalogue validated against the compiled registries */
    public static BuildSystemRecords compiled() {
        return shipped(compiledRegistries());
    }

    /** @return the ids the shipped records resolve against, taken from the compiled registries of this module */
    public static Registries compiledRegistries() {
        return new Registries(DiscoveryParsers.compiled().ids(), COMPILED_LOG_PARSERS,
                CoverageParsers.compiled().ids(), COMPILED_MUTATION_PARSERS);
    }

    /**
     * @param registries the ids the shipped records resolve against
     * @return the shipped build-system catalogue
     * @throws BuildSystemRecordRefusal if the resource is absent or a record breaks its schema or names an unknown
     *                                  implementation id
     */
    public static BuildSystemRecords shipped(Registries registries) {
        return parse(shippedDocument(), SHIPPED_FILE, registries);
    }

    /**
     * @param document   the catalogue document, UTF-8 encoded
     * @param fileName   the document file, as a refusal names it
     * @param registries the ids the records resolve against
     * @return the catalogue
     * @throws BuildSystemRecordRefusal if the document is unreadable or a record breaks its schema
     */
    public static BuildSystemRecords parse(byte[] document, String fileName, Registries registries) {
        Objects.requireNonNull(registries, "registries");
        JsonNode root;
        try {
            root = JsonDocument.parse(document, fileName);
        } catch (ProfileRefusal refusal) {
            throw BuildSystemRecordRefusal.unreadable(fileName, refusal.pointer(), refusal.detail());
        }
        if (!root.isObject()) {
            throw BuildSystemRecordRefusal.invalid(fileName, "", "the catalogue is a JSON object");
        }
        checkMembers(root, fileName);
        var version = root.member(MEMBER_FORMAT_VERSION).orElseThrow(() -> BuildSystemRecordRefusal.invalid(fileName,
                "/format_version", "the catalogue requires 'format_version'"));
        var versionValue = version.integerValue().orElse(-1);
        if (versionValue != BuildSystemRecordValidator.FORMAT_VERSION) {
            throw BuildSystemRecordRefusal.invalid(fileName, "/format_version",
                    "'format_version' is %d, not %d".formatted(versionValue,
                            BuildSystemRecordValidator.FORMAT_VERSION));
        }
        var recordsNode = root.member(MEMBER_RECORDS).orElseThrow(() -> BuildSystemRecordRefusal.invalid(fileName,
                "/records", "the catalogue requires 'records'"));
        if (!recordsNode.isArray()) {
            throw BuildSystemRecordRefusal.invalid(fileName, "/records", "'records' is a JSON array");
        }
        var byId = new LinkedHashMap<String, BuildSystemRecord>();
        var globOwners = new LinkedHashMap<String, String>();
        for (var index = 0; index < recordsNode.elements().size(); index++) {
            var buildSystem = BuildSystemRecordValidator.validate(recordsNode.elements().get(index),
                    fileName + "[records/" + index + "]", registries);
            if (byId.putIfAbsent(buildSystem.buildSystemId(), buildSystem) != null) {
                throw BuildSystemRecordRefusal.invalid(fileName, "/records/" + index,
                        "the build system id '%s' occurs twice".formatted(buildSystem.buildSystemId()));
            }
            for (var classifyGlob : buildSystem.classifyGlobs()) {
                var owner = globOwners.putIfAbsent(classifyGlob.glob(), buildSystem.buildSystemId());
                if (owner != null) {
                    throw BuildSystemRecordRefusal.invalid(fileName, "/records/" + index,
                            "the glob '%s' is already claimed by the build system '%s'"
                                    .formatted(classifyGlob.glob(), owner));
                }
            }
        }
        return new BuildSystemRecords(byId);
    }

    private static void checkMembers(JsonNode root, String fileName) {
        for (var member : root.members().keySet()) {
            if (!Set.of(MEMBER_FORMAT_VERSION, MEMBER_RECORDS, MEMBER_RETIRED).contains(member)) {
                throw BuildSystemRecordRefusal.invalid(fileName, BuildSystemRecordRefusal.pointer("", member),
                        "the catalogue declares no member '%s'".formatted(member));
            }
        }
        if (root.member(MEMBER_RETIRED).isPresent() && !root.member(MEMBER_RETIRED).get().isArray()) {
            throw BuildSystemRecordRefusal.invalid(fileName, "/retired", "'retired' is a JSON array");
        }
    }

    private static byte[] shippedDocument() {
        try (InputStream stream = BuildSystemRecords.class.getResourceAsStream(SHIPPED_RESOURCE)) {
            if (stream == null) {
                throw BuildSystemRecordRefusal.unreadable(SHIPPED_FILE, "",
                        "the shipped build-system catalogue is absent: " + SHIPPED_RESOURCE);
            }
            return stream.readAllBytes();
        } catch (IOException e) {
            throw BuildSystemRecordRefusal.unreadable(SHIPPED_FILE, "",
                    "the shipped build-system catalogue is unreadable: " + e.getMessage());
        }
    }

    /**
     * @param id the build system id
     * @return the record of that id; empty when the catalogue holds none
     */
    public Optional<BuildSystemRecord> find(String id) {
        return Optional.ofNullable(records.get(id)).filter(BuildSystemRecord::enabled);
    }

    /**
     * @param id the build system id
     * @return the enabled record of that id
     * @throws IllegalArgumentException if the catalogue holds no enabled record of the id
     */
    public BuildSystemRecord require(String id) {
        return find(id).orElseThrow(
                () -> new IllegalArgumentException("The build-system catalogue holds no record '%s'".formatted(id)));
    }

    /** @return the enabled records, in the catalogue's order */
    public List<BuildSystemRecord> records() {
        return records.values().stream().filter(BuildSystemRecord::enabled).toList();
    }

    /** @return the enabled build system ids, in the catalogue's order */
    public Set<String> ids() {
        var ids = new LinkedHashSet<String>();
        for (var buildSystem : records.values()) {
            if (buildSystem.enabled()) {
                ids.add(buildSystem.buildSystemId());
            }
        }
        return Collections.unmodifiableSet(ids);
    }

    /**
     * Derives the repository-relative module directories from the discovered modules through the build-system records:
     * a discovered module counts when one of its build systems is an enabled record of this catalogue.
     *
     * @param modules the discovered modules
     * @return the module directories, sorted and distinct
     */
    public List<String> moduleDirectories(Collection<DiscoveredModuleFacts> modules) {
        Objects.requireNonNull(modules, "modules");
        var known = ids();
        var directories = new TreeSet<String>();
        for (var module : modules) {
            if (module.buildSystems().stream().anyMatch(known::contains)) {
                directories.add(module.path());
            }
        }
        return List.copyOf(directories);
    }
}
