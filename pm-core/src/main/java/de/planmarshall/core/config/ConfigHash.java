/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonNode;

/**
 * Computes {@code config_hash} (Store Schemas 07 § Snapshot of In-Flight Plans): the SHA-256 over the canonical
 * serialization of the effective configuration.
 * <p>
 * The serialization carries every effective value with its source, the digests of the process units the project loads
 * at every level, the derived facts the values rest on (value and {@code input_digest}), the team files and the operator
 * file, and the digest of the compiled default table. It is never computed over raw file bytes alone, so a binary
 * upgrade that changes a default, a changed derived fact, an edited unit digest and a changed team value change it.
 * Maps and files are serialized in canonical (sorted) order, so a reordered input does not.
 *
 * @since 0.1
 */
@UtilityClass
public class ConfigHash {

    /**
     * @param resolution the resolved entries and advisory findings
     * @param units      the process units the project loads
     * @param derived    the derived facts the values rest on
     * @param files      the two team files and the operator file
     * @return the hash, sixty-four lower-case hexadecimal digits
     */
    public static String compute(EffectiveConfigurationResolver.Resolution resolution, List<ConfigUnit> units,
            Map<String, EffectiveConfigurationResolver.DerivedLevel> derived, List<ConfigFileReader.Reading> files) {
        return compute(resolution, units, derived, files, CompiledDefaults.digest(), Map.of());
    }

    /**
     * @param resolution       the resolved entries and advisory findings
     * @param units            the process units the project loads
     * @param derived          the derived facts the values rest on
     * @param files            the two team files and the operator file
     * @param catalogueDigests the canonical digest of every effective catalogue by catalogue name; the worker-launch
     *                         catalogues (profiles, role sets, model catalogue) stay outside it
     * @return the hash, sixty-four lower-case hexadecimal digits
     */
    public static String compute(EffectiveConfigurationResolver.Resolution resolution, List<ConfigUnit> units,
            Map<String, EffectiveConfigurationResolver.DerivedLevel> derived, List<ConfigFileReader.Reading> files,
            Map<String, String> catalogueDigests) {
        return compute(resolution, units, derived, files, CompiledDefaults.digest(), catalogueDigests);
    }

    static String compute(EffectiveConfigurationResolver.Resolution resolution, List<ConfigUnit> units,
            Map<String, EffectiveConfigurationResolver.DerivedLevel> derived, List<ConfigFileReader.Reading> files,
            String compiledDefaultsDigest) {
        return compute(resolution, units, derived, files, compiledDefaultsDigest, Map.of());
    }

    static String compute(EffectiveConfigurationResolver.Resolution resolution, List<ConfigUnit> units,
            Map<String, EffectiveConfigurationResolver.DerivedLevel> derived, List<ConfigFileReader.Reading> files,
            String compiledDefaultsDigest, Map<String, String> catalogueDigests) {
        Objects.requireNonNull(resolution, "resolution");
        Objects.requireNonNull(units, "units");
        Objects.requireNonNull(derived, "derived");
        Objects.requireNonNull(files, "files");
        Objects.requireNonNull(compiledDefaultsDigest, "compiledDefaultsDigest");
        Objects.requireNonNull(catalogueDigests, "catalogueDigests");
        var root = new LinkedHashMap<String, JsonNode>();
        root.put("entries", entries(resolution.entries()));
        root.put("units", units(units));
        root.put("derived", derived(derived));
        root.put("files", files(files));
        root.put("compiled_defaults", JsonNode.string(compiledDefaultsDigest));
        var catalogues = new TreeMap<String, JsonNode>();
        catalogueDigests.forEach((name, digest) -> catalogues.put(name, JsonNode.string(digest)));
        root.put("catalogues", JsonNode.object(catalogues));
        var digest = CanonicalJson.digest(JsonNode.object(root));
        return digest.substring(digest.indexOf(':') + 1);
    }

    private static JsonNode entries(List<EffectiveEntry> entries) {
        var values = new ArrayList<JsonNode>();
        for (var entry : entries) {
            var node = new LinkedHashMap<String, JsonNode>();
            node.put("key", JsonNode.string(entry.key()));
            node.put("value", entry.value());
            node.put("source", JsonNode.string(entry.source().wireName()));
            if (entry.file() != null) {
                node.put("file", JsonNode.string(entry.file()));
            }
            if (entry.factState() != null) {
                node.put("fact_state", JsonNode.string(entry.factState()));
            }
            if (entry.overrides() != null) {
                node.put("overrides", JsonNode.string(entry.overrides()));
            }
            values.add(JsonNode.object(node));
        }
        return JsonNode.array(values);
    }

    private static JsonNode units(List<ConfigUnit> units) {
        var values = new ArrayList<JsonNode>();
        for (var unit : units) {
            var node = new LinkedHashMap<String, JsonNode>();
            node.put("unit", JsonNode.string(unit.unit()));
            node.put("file", JsonNode.string(unit.file()));
            node.put("digest", JsonNode.string(unit.digest()));
            node.put("origin", JsonNode.string(unit.origin()));
            if (unit.defaultRevision() != null) {
                node.put("default_revision", JsonNode.string(unit.defaultRevision()));
            }
            node.put("verification", JsonNode.string(unit.verification()));
            values.add(JsonNode.object(node));
        }
        return JsonNode.array(values);
    }

    private static JsonNode derived(Map<String, EffectiveConfigurationResolver.DerivedLevel> derived) {
        var values = new ArrayList<JsonNode>();
        for (var entry : new TreeMap<>(derived).entrySet()) {
            var node = new LinkedHashMap<String, JsonNode>();
            node.put("key", JsonNode.string(entry.getKey()));
            node.put("value", entry.getValue().value());
            node.put("state", JsonNode.string(entry.getValue().state()));
            node.put("input_digest", JsonNode.string(entry.getValue().inputDigest()));
            values.add(JsonNode.object(node));
        }
        return JsonNode.array(values);
    }

    private static JsonNode files(List<ConfigFileReader.Reading> files) {
        var values = new ArrayList<JsonNode>();
        var sorted = new ArrayList<>(files);
        sorted.sort((first, second) -> first.file().compareTo(second.file()));
        for (var reading : sorted) {
            var node = new LinkedHashMap<String, JsonNode>();
            node.put("file", JsonNode.string(reading.file()));
            node.put("kind", JsonNode.string(reading.kind().stem()));
            node.put("status", JsonNode.string(reading.status().name().toLowerCase(Locale.ROOT)));
            var content = new TreeMap<String, JsonNode>(reading.values());
            node.put("values", JsonNode.object(content));
            values.add(JsonNode.object(node));
        }
        return JsonNode.array(values);
    }
}
