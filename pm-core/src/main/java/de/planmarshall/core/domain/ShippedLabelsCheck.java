/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The reusable build check of the shipped kit labels (Kits § Labels of the Shipped Skills; Domain Extensions § Kit
 * Labels of the Shipped Skills and Technologies).
 * <p>
 * The check takes a directory of domain descriptor files and reports every violation it finds over the whole set: a
 * descriptor outside its closed schema, an optional skill without a technology, a missing or duplicate {@code
 * provides}, an unknown {@code refines}, a technology outside its skill's ecosystem, a descriptor technology without a
 * detection rule and a {@code docs} skill with a testing activity. The assembly's build test points it at the shipped
 * records; a non-empty report fails the build. The delivery of a skill where its technology is detected on a module or
 * introduced by a deliverable is Phase 3's and the assembly's, never this check's.
 *
 * @since 0.1
 */
@UtilityClass
public class ShippedLabelsCheck {

    /** Rule id: a descriptor is unreadable or breaks its closed schema. */
    public static final String RULE_DESCRIPTOR_INVALID = "descriptor_invalid";

    /** Rule id: an optional skill carries no technology. */
    public static final String RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY = "optional_skill_without_technology";

    /** Rule id: a descriptor declares no kit labels. */
    public static final String RULE_KIT_MISSING = "kit_missing";

    /** Rule id: a listed skill declares no {@code provides}. */
    public static final String RULE_PROVIDES_MISSING = "provides_missing";

    /** Rule id: two shipped skills hold the same {@code provides}. */
    public static final String RULE_PROVIDES_DUPLICATE = "provides_duplicate";

    /** Rule id: a {@code refines} names no shipped {@code provides}. */
    public static final String RULE_REFINES_UNKNOWN = "refines_unknown";

    /** Rule id: a {@code docs} skill carries a testing activity. */
    public static final String RULE_DOCS_TESTING_ACTIVITY = "docs_testing_activity";

    /** Rule id: a skill's technology belongs to another ecosystem or is declared by none. */
    public static final String RULE_TECHNOLOGY_ECOSYSTEM = "technology_ecosystem";

    /** Rule id: a descriptor technology has no detection rule. */
    public static final String RULE_TECHNOLOGY_DETECTION_RULE = "technology_detection_rule";

    private static final Pattern SKILL_URI = Pattern.compile(
            DomainDescriptorValidator.SKILL_REF_PATTERN.replace("^", "").replace("$", ""));

    /**
     * One violation of the shipped label rules.
     *
     * @param descriptor the descriptor file name
     * @param rule       the rule id
     * @param detail     what the descriptor violates
     * @since 0.1
     */
    public record Violation(String descriptor, String rule, String detail) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Violation {
            Objects.requireNonNull(descriptor, "descriptor");
            Objects.requireNonNull(rule, "rule");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * @param directory the directory of descriptor files to check
     * @return every violation of the directory, in descriptor-name order; empty when every descriptor is clean
     * @throws UncheckedIOException if the directory or a descriptor file cannot be read
     */
    public static List<Violation> check(Path directory) {
        Objects.requireNonNull(directory, "directory");
        var trees = new LinkedHashMap<String, JsonNode>();
        var skills = new LinkedHashSet<String>();
        var languageServers = new LinkedHashSet<String>();
        var violations = new ArrayList<Violation>();
        scanFiles(directory, trees, skills, languageServers, violations);
        var descriptors = validateDescriptors(trees, skills, languageServers, violations);
        var technologies = technologies(descriptors, violations);
        var owners = owningSkills(descriptors);
        var checkedSkills = new LinkedHashSet<String>();
        var provides = new LinkedHashMap<String, String>();
        var refines = new ArrayList<Refines>();
        checkDescriptors(descriptors, technologies, owners, checkedSkills, provides, refines, violations);
        checkRefines(refines, provides, violations);
        violations.sort(Comparator.comparing(Violation::descriptor));
        return List.copyOf(violations);
    }

    private static void scanFiles(Path directory, Map<String, JsonNode> trees, Set<String> skills,
            Set<String> languageServers, List<Violation> violations) {
        for (var file : descriptorFiles(directory)) {
            var name = file.getFileName().toString();
            try {
                var content = Files.readAllBytes(file);
                var tree = JsonDocument.parse(content, name);
                trees.put(name, tree);
                collectSkillRefs(tree, skills);
                tree.member("language_servers").ifPresent(node -> {
                    for (var element : node.elements()) {
                        element.text().ifPresent(languageServers::add);
                    }
                });
            } catch (IOException e) {
                throw new UncheckedIOException("The descriptor cannot be read: " + file, e);
            } catch (ProfileRefusal refusal) {
                violations.add(new Violation(name, RULE_DESCRIPTOR_INVALID, refusal.detail()));
            }
        }
    }

    private static void collectSkillRefs(JsonNode node, Set<String> skills) {
        if (node.isString()) {
            var matcher = SKILL_URI.matcher(node.text().orElseThrow());
            while (matcher.find()) {
                skills.add(matcher.group());
            }
        } else if (node.isObject()) {
            node.members().values().forEach(member -> collectSkillRefs(member, skills));
        } else if (node.isArray()) {
            node.elements().forEach(element -> collectSkillRefs(element, skills));
        }
    }

    private static Map<String, DomainDescriptor> validateDescriptors(Map<String, JsonNode> trees,
            Set<String> skills, Set<String> languageServers, List<Violation> violations) {
        var registries = DomainDescriptorRegistries.compiled(skills, languageServers);
        var descriptors = new LinkedHashMap<String, DomainDescriptor>();
        for (var entry : trees.entrySet()) {
            try {
                descriptors.put(entry.getKey(), DomainDescriptorValidator.validate(entry.getValue(), entry.getKey(),
                        registries));
            } catch (DomainDescriptorRefusal refusal) {
                var rule = refusal.detail().contains("the optional skill")
                        ? RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY : RULE_DESCRIPTOR_INVALID;
                violations.add(new Violation(entry.getKey(), rule, refusal.detail()));
            }
        }
        return descriptors;
    }

    private static Map<String, String> technologies(Map<String, DomainDescriptor> descriptors,
            List<Violation> violations) {
        var technologies = new LinkedHashMap<String, String>();
        for (var entry : descriptors.entrySet()) {
            var kit = entry.getValue().kit();
            if (kit != null && kit.technology() != null) {
                var name = kit.technology().name();
                var previous = technologies.putIfAbsent(name, kit.ecosystem());
                if (previous != null && !previous.equals(kit.ecosystem())) {
                    violations.add(new Violation(entry.getKey(), RULE_TECHNOLOGY_ECOSYSTEM,
                            "the technology '%s' belongs to ecosystem '%s', not '%s'".formatted(name, previous,
                                    kit.ecosystem())));
                }
            }
        }
        return technologies;
    }

    private static Map<String, SkillOwner> owningSkills(Map<String, DomainDescriptor> descriptors) {
        var skills = new LinkedHashMap<String, SkillOwner>();
        for (var entry : descriptors.entrySet()) {
            var kit = entry.getValue().kit();
            if (kit == null) {
                continue;
            }
            var prefix = "skill://pm/domain/" + entry.getValue().domainId() + "/";
            kit.skills().forEach((shortName, declaration) -> skills.putIfAbsent(prefix + shortName,
                    new SkillOwner(entry.getKey(), shortName, declaration)));
        }
        return skills;
    }

    private record SkillOwner(String descriptor, String shortName, KitDeclaration.KitSkill declaration) {
    }

    private static void checkDescriptors(Map<String, DomainDescriptor> descriptors, Map<String, String> technologies,
            Map<String, SkillOwner> owners, Set<String> checkedSkills, Map<String, String> provides,
            List<Refines> refines, List<Violation> violations) {
        for (var entry : descriptors.entrySet()) {
            var name = entry.getKey();
            var descriptor = entry.getValue();
            var kit = descriptor.kit();
            if (kit == null) {
                violations.add(new Violation(name, RULE_KIT_MISSING, "the descriptor declares no kit labels"));
                continue;
            }
            checkProvides(name, descriptor, owners, checkedSkills, provides, violations);
            checkTechnologies(name, kit, technologies, violations);
            checkTechnologyParent(name, kit, technologies, violations);
            checkDocsActivity(name, descriptor, kit, violations);
            if (kit.technology() != null && descriptor.applicabilityRules().isEmpty()) {
                violations.add(new Violation(name, RULE_TECHNOLOGY_DETECTION_RULE,
                        "the technology '%s' has no applicability rule".formatted(kit.technology().name())));
            }
            kit.skills().forEach((skill, declaration) -> {
                if (declaration.refines() != null) {
                    refines.add(new Refines(name, skill, declaration.refines()));
                }
            });
        }
    }

    private static void checkRefines(List<Refines> refines, Map<String, String> provides,
            List<Violation> violations) {
        for (var refinesEntry : refines) {
            if (!provides.containsKey(refinesEntry.target())) {
                violations.add(new Violation(refinesEntry.descriptor(), RULE_REFINES_UNKNOWN,
                        "the skill '%s' refines '%s', which no shipped skill provides"
                                .formatted(refinesEntry.skill(), refinesEntry.target())));
            }
        }
    }

    private static List<Path> descriptorFiles(Path directory) {
        try (var stream = Files.list(directory)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The descriptor directory cannot be listed: " + directory, e);
        }
    }

    private static void checkProvides(String descriptor, DomainDescriptor model, Map<String, SkillOwner> owners,
            Set<String> checkedSkills, Map<String, String> provides, List<Violation> violations) {
        for (var skill : listedSkills(model)) {
            if (checkedSkills.add(skill)) {
                checkProvidesForSkill(descriptor, skill, owners, provides, violations);
            }
        }
    }

    private static void checkProvidesForSkill(String descriptor, String skill, Map<String, SkillOwner> owners,
            Map<String, String> provides, List<Violation> violations) {
        var owner = owners.get(skill);
        var value = owner == null ? null : owner.declaration().provides();
        if (value == null || value.isBlank()) {
            violations.add(new Violation(descriptor, RULE_PROVIDES_MISSING,
                    "the skill '%s' declares no provides".formatted(skill)));
            return;
        }
        var ownerName = owner.descriptor() + "/" + owner.shortName();
        var previous = provides.putIfAbsent(value, ownerName);
        if (previous != null) {
            violations.add(new Violation(owner.descriptor(), RULE_PROVIDES_DUPLICATE,
                    "the provides '%s' of skill '%s' is already held by %s".formatted(value, owner.shortName(),
                            previous)));
        }
    }

    private static Set<String> listedSkills(DomainDescriptor descriptor) {
        var skills = new LinkedHashSet<String>();
        descriptor.skillsByProfile().values().forEach(profile -> {
            skills.addAll(profile.defaults());
            skills.addAll(profile.optionals());
        });
        descriptor.applicabilityRules().forEach(rule -> skills.addAll(rule.promoteOptionalSkillsToDefault()));
        descriptor.techniquePreconditions().forEach(precondition -> skills.add(precondition.skill()));
        return skills;
    }

    private static void checkTechnologies(String descriptor, KitDeclaration kit, Map<String, String> technologies,
            List<Violation> violations) {
        kit.skills().forEach((skill, declaration) -> {
            if (declaration.technology() == null) {
                return;
            }
            var ecosystem = technologies.get(declaration.technology());
            if (ecosystem == null || !ecosystem.equals(kit.ecosystem())) {
                violations.add(new Violation(descriptor, RULE_TECHNOLOGY_ECOSYSTEM,
                        "the technology '%s' of skill '%s' belongs to ecosystem '%s', not '%s'"
                                .formatted(declaration.technology(), skill, ecosystem,
                                        kit.ecosystem())));
            }
        });
    }

    private static void checkTechnologyParent(String descriptor, KitDeclaration kit, Map<String, String> technologies,
            List<Violation> violations) {
        if (kit.technology() == null) {
            return;
        }
        var parent = kit.technology().parent();
        if (parent.equals(kit.ecosystem())) {
            return;
        }
        var parentEcosystem = technologies.get(parent);
        if (!kit.ecosystem().equals(parentEcosystem)) {
            violations.add(new Violation(descriptor, RULE_TECHNOLOGY_ECOSYSTEM,
                    "the technology '%s' names parent '%s' outside ecosystem '%s'"
                            .formatted(kit.technology().name(), parent, kit.ecosystem())));
        }
    }

    private static void checkDocsActivity(String descriptor, DomainDescriptor model, KitDeclaration kit,
            List<Violation> violations) {
        if (!"docs".equals(kit.ecosystem())) {
            return;
        }
        for (var profile : List.of(ActivatableProfile.MODULE_TESTING, ActivatableProfile.INTEGRATION_TESTING)) {
            model.profileSkills(profile).ifPresent(skills -> {
                var testing = new ArrayList<String>();
                testing.addAll(skills.defaults());
                testing.addAll(skills.optionals());
                if (!testing.isEmpty()) {
                    violations.add(new Violation(descriptor, RULE_DOCS_TESTING_ACTIVITY,
                            "the docs skills %s carry the testing activity '%s'"
                                    .formatted(testing, profile.wire())));
                }
            });
        }
    }

    private record Refines(String descriptor, String skill, String target) {
    }
}
