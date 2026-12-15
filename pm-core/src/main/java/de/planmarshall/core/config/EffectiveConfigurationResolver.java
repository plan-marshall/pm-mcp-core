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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonNode;

/**
 * Resolves every key of {@link EffectiveConfigKeys} over its chain (Store Schemas 07 § Effective Configuration and
 * Sources):
 * <ul>
 * <li>a team key: team file, derived value, machine value, compiled default;</li>
 * <li>an operator key: {@code local-config.json}, the machine's value, compiled default;</li>
 * <li>a plan's own value of a key it may override, above both.</li>
 * </ul>
 * The levels are inputs. The resolver reads no store: the readers of {@link ConfigFileReader}, the caller's derived
 * facts, the machine's raw members and the plan's own values are handed in. Only {@code workflow.landing} has a machine
 * value among the team keys; an operator key's machine value is the machine's value of its aspect.
 * <p>
 * An entry carries its source ({@code default}, {@code derived}, {@code machine}, {@code team}, {@code project},
 * {@code plan}), the file of a machine, team or project value, the fact state of a derived value, and the origin it
 * overrides. A key with no level set and no compiled default is absent, never {@code null} or empty. A key whose
 * recorded value equals its compiled default is the advisory {@code redundant_config_key}, except
 * {@code project.review.required_bots}, whose presence is itself the answer.
 *
 * @since 0.1
 */
@UtilityClass
public class EffectiveConfigurationResolver {

    /** The file name a machine value carries. */
    public static final String MACHINE_FILE = "machine-config.json";

    /** The file name a plan value carries. */
    public static final String PLAN_FILE = "overrides.json";

    private static final String REQUIRED_BOTS = "project.review.required_bots";
    private static final String MERGE_METHOD = "project.merge_method";
    private static final String LANDING = "workflow.landing";

    /** Where an effective value came from. The set is closed and its names are the specification's. */
    public enum Source {

        /** The compiled default of the table. */
        DEFAULT("default"),

        /** A derived fact. */
        DERIVED("derived"),

        /** The machine's value. */
        MACHINE("machine"),

        /** A team file. */
        TEAM("team"),

        /** The project's operator file. */
        PROJECT("project"),

        /** The plan's own value. */
        PLAN("plan");

        private final String wireName;

        Source(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the source in the specification */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One derived fact the resolver may use.
     *
     * @param value       the fact's value
     * @param state       the fact's state ({@code current}, {@code stale} or {@code failed})
     * @param inputDigest the digest of the derivation inputs
     */
    public record DerivedLevel(JsonNode value, String state, String inputDigest) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public DerivedLevel {
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(inputDigest, "inputDigest");
        }
    }

    /**
     * The resolved entries and the resolver's own findings.
     *
     * @param entries  every effective key that has a value, in key order
     * @param findings the advisory findings the resolution raised
     */
    public record Resolution(List<EffectiveEntry> entries, List<ConfigFinding> findings) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Resolution {
            entries = List.copyOf(entries);
            findings = List.copyOf(findings);
        }
    }

    @Builder
    private record Level(Source source, JsonNode value, @Nullable String file, @Nullable String factState) {

        private Level {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * Resolves every effective key over its chain.
     *
     * @param teamFiles  the two team files' readings
     * @param operator    the operator file's reading
     * @param derived     the derived values by the effective key whose default they back
     * @param machine     the machine's raw values by effective key
     * @param plan        the plan's own values by effective key
     * @return the entries and the advisory findings
     */
    public static Resolution resolve(List<ConfigFileReader.Reading> teamFiles,
            ConfigFileReader.Reading operator, Map<String, DerivedLevel> derived, Map<String, JsonNode> machine,
            Map<String, JsonNode> plan) {
        Objects.requireNonNull(teamFiles, "teamFiles");
        Objects.requireNonNull(operator, "operator");
        Objects.requireNonNull(derived, "derived");
        Objects.requireNonNull(machine, "machine");
        Objects.requireNonNull(plan, "plan");
        var team = usableTeam(teamFiles);
        var entries = new ArrayList<EffectiveEntry>();
        var findings = new ArrayList<ConfigFinding>();
        for (var key : keys(team, operator, machine, plan)) {
            addEntry(key, levels(key, team, operator.usable() ? operator : null, derived, machine, plan), entries,
                    findings);
        }
        entries.sort((first, second) -> first.key().compareTo(second.key()));
        return new Resolution(entries, findings);
    }

    private static Map<String, ConfigFileReader.Reading> usableTeam(List<ConfigFileReader.Reading> teamFiles) {
        var team = new LinkedHashMap<String, ConfigFileReader.Reading>();
        for (var reading : teamFiles) {
            if (reading.usable()) {
                team.put(reading.kind().stem(), reading);
            }
        }
        return team;
    }

    private static void addEntry(String key, List<Level> levels, List<EffectiveEntry> entries,
            List<ConfigFinding> findings) {
        if (levels.isEmpty()) {
            return;
        }
        var chosen = levels.getFirst();
        var next = levels.size() > 1 ? levels.get(1) : null;
        var overrides = next == null ? null : next.source().wireName();
        entries.add(EffectiveEntry.builder().key(key).value(chosen.value()).source(chosen.source())
                .file(chosen.file()).factState(chosen.factState()).overrides(overrides).build());
        if (next != null && (chosen.source() == Source.TEAM || chosen.source() == Source.PROJECT)
                && !REQUIRED_BOTS.equals(key) && chosen.value().equals(next.value())) {
            findings.add(redundant(key, chosen.file()));
        }
    }

    private static Set<String> keys(Map<String, ConfigFileReader.Reading> team,
            ConfigFileReader.Reading operator, Map<String, JsonNode> machine, Map<String, JsonNode> plan) {
        var keys = new TreeSet<String>();
        for (var key : EffectiveConfigKeys.all()) {
            if (!key.key().contains("*")) {
                keys.add(key.key());
            }
        }
        for (var reading : team.values()) {
            keys.addAll(reading.values().keySet());
        }
        keys.addAll(operator.values().keySet());
        keys.addAll(machine.keySet());
        keys.addAll(plan.keySet());
        var expanded = new TreeSet<>(keys);
        keys.forEach(key -> addWildcardDefaults(key, expanded));
        var filtered = new LinkedHashSet<String>();
        for (var key : expanded) {
            if (EffectiveConfigKeys.find(key).isPresent()) {
                filtered.add(key);
            }
        }
        return filtered;
    }

    private static void addWildcardDefaults(String concrete, Set<String> keys) {
        var actual = concrete.split("\\.", -1);
        for (var row : CompiledDefaults.rows()) {
            var pattern = row.key().key().split("\\.", -1);
            var wildcard = indexOfWildcard(pattern);
            if (wildcard < 0 || actual.length <= wildcard || !prefixMatches(pattern, actual, wildcard)) {
                continue;
            }
            var expanded = new ArrayList<>(List.of(pattern));
            expanded.set(wildcard, actual[wildcard]);
            keys.add(String.join(".", expanded));
        }
    }

    private static int indexOfWildcard(String[] pattern) {
        for (var index = 0; index < pattern.length; index++) {
            if ("*".equals(pattern[index])) {
                return index;
            }
        }
        return -1;
    }

    private static boolean prefixMatches(String[] pattern, String[] actual, int wildcard) {
        for (var index = 0; index < wildcard; index++) {
            if (!pattern[index].equals(actual[index])) {
                return false;
            }
        }
        return true;
    }

    private static List<Level> levels(String key, Map<String, ConfigFileReader.Reading> team,
            ConfigFileReader.@Nullable Reading operator, Map<String, DerivedLevel> derived,
            Map<String, JsonNode> machine, Map<String, JsonNode> plan) {
        var levels = new ArrayList<Level>();
        if (plan.containsKey(key)) {
            levels.add(new Level(Source.PLAN, plan.get(key), PLAN_FILE, null));
        }
        if ("local-config".equals(key.substring(0, key.indexOf('.')))) {
            addOperatorLevels(key, operator, machine, levels);
        } else {
            addTeamLevels(key, team, derived, machine, levels);
        }
        CompiledDefaults.valueOf(key)
                .ifPresent(value -> levels.add(new Level(Source.DEFAULT, value, null, null)));
        return levels;
    }

    private static void addOperatorLevels(String key, ConfigFileReader.@Nullable Reading operator,
            Map<String, JsonNode> machine, List<Level> levels) {
        if (operator != null && operator.values().containsKey(key)) {
            levels.add(new Level(Source.PROJECT, operator.values().get(key), operator.file(), null));
        }
        if (machine.containsKey(key)) {
            levels.add(new Level(Source.MACHINE, machine.get(key), MACHINE_FILE, null));
        }
    }

    private static void addTeamLevels(String key, Map<String, ConfigFileReader.Reading> team,
            Map<String, DerivedLevel> derived, Map<String, JsonNode> machine, List<Level> levels) {
        var reading = team.get(key.substring(0, key.indexOf('.')));
        if (reading != null && reading.values().containsKey(key)) {
            levels.add(new Level(Source.TEAM, reading.values().get(key), reading.file(), null));
        }
        var fact = derived.get(key);
        if (fact != null) {
            derivedValue(key, fact).ifPresent(value -> levels.add(new Level(Source.DERIVED, value, null,
                    fact.state())));
        }
        if (LANDING.equals(key) && machine.containsKey(key)) {
            levels.add(new Level(Source.MACHINE, machine.get(key), MACHINE_FILE, null));
        }
    }

    private static Optional<JsonNode> derivedValue(String key, DerivedLevel fact) {
        if (!MERGE_METHOD.equals(key)) {
            return Optional.of(fact.value());
        }
        if (!fact.value().isArray()) {
            return Optional.empty();
        }
        var methods = fact.value().elements().stream().filter(JsonNode::isString).map(node -> node.text().orElseThrow())
                .toList();
        if (methods.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(JsonNode.string(methods.size() == 1 ? methods.getFirst() : "squash"));
    }

    private static ConfigFinding redundant(String key, @Nullable String file) {
        var pointer = new StringBuilder();
        for (var segment : key.substring(key.indexOf('.') + 1).split("\\.", -1)) {
            pointer.append('/').append(segment.replace("~", "~0").replace("/", "~1"));
        }
        return ConfigFinding.builder().file(file == null ? "local-config.json" : file)
                .pointer(pointer.toString())
                .code(ConfigFinding.Code.REDUNDANT_CONFIG_KEY)
                .reason("%s: '%s' equals the next applicable level and can be removed"
                        .formatted(ConfigFinding.Code.REDUNDANT_CONFIG_KEY.wireName(), key))
                .consequenceClass(ConfigConsequenceClass.ADVISORY).build();
    }

    /**
     * @param entries resolved entries
     * @return the entries by key, in key order
     */
    static Map<String, EffectiveEntry> byKey(List<EffectiveEntry> entries) {
        var byKey = new TreeMap<String, EffectiveEntry>();
        entries.forEach(entry -> byKey.put(entry.key(), entry));
        return byKey;
    }
}
