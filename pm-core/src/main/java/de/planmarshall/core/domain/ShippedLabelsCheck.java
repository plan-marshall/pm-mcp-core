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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The reusable build check of the shipped kit labels (Kits § Labels of the Shipped Skills; Domain Extensions § Kit
 * Labels of the Shipped Skills and Technologies).
 * <p>
 * The check takes a directory of domain descriptor files and reports every violation it finds over the whole set: a
 * descriptor outside its closed schema (including a technology descriptor without a detection rule, an orphan
 * {@code kit.skills} record and an optional skill without a technology), a missing or duplicate {@code
 * provides}, an unknown {@code refines}, a technology outside its skill's ecosystem or not narrower than its
 * descriptor's technology, and a {@code docs} skill with a testing activity. It also enforces the plain-name rules: a
 * shipped skill's short name is its kit item id and matches the item id grammar, and one short name cannot be the id of
 * two skills, whether two descriptors list them or one. The assembly's build test in {@code plan-marshall-mcp} turns a
 * non-empty report into a failed build. The delivery of a skill where its technology is detected on a module or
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

    /** Rule id: a shipped skill's plain name is outside the kit item id grammar. */
    public static final String RULE_SHIPPED_NAME_NOT_AN_ID = "shipped_name_not_an_id";

    /** Rule id: two shipped skills share one plain name. */
    public static final String RULE_SHIPPED_NAME_DUPLICATE = "shipped_name_duplicate";

    /** The kit item id grammar ({@code id-kit-item}), shared with {@link ProjectKit#ITEM_ID_PATTERN}. */
    private static final Pattern SHIPPED_NAME = Pattern.compile(ProjectKit.ITEM_ID_PATTERN);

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
     * @param directory       the directory of descriptor files to check
     * @param skills          the skill ids of the shipped skill registry
     * @param languageServers the language-server ids of the language-server catalogue
     * @return every violation of the directory, in descriptor-name order; empty when every descriptor is clean
     * @throws UncheckedIOException if the directory or a descriptor file cannot be read
     */
    public static List<Violation> check(Path directory, Set<String> skills, Set<String> languageServers) {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(skills, "skills");
        Objects.requireNonNull(languageServers, "languageServers");
        var trees = new LinkedHashMap<String, JsonNode>();
        var violations = new ArrayList<Violation>();
        scanFiles(directory, trees, violations);
        var registries = DomainDescriptorRegistries.compiled(skills, languageServers);
        var descriptors = validateDescriptors(trees, registries, violations);
        var technologies = technologies(descriptors, violations);
        var technologyParents = technologyParents(descriptors);
        var owners = owningSkills(descriptors);
        var checkedSkills = new LinkedHashSet<String>();
        var provides = new LinkedHashMap<String, String>();
        var refines = new ArrayList<Refines>();
        checkDescriptors(descriptors, technologies, technologyParents, owners, checkedSkills, provides, refines,
                violations);
        checkRefines(refines, provides, violations);
        checkShippedNames(descriptors, violations);
        violations.sort(Comparator.comparing(Violation::descriptor));
        return List.copyOf(violations);
    }

    /** The typed rule of a validation refusal, independent of the wording of its detail. */
    static String ruleOf(DomainDescriptorRefusal refusal) {
        return switch (refusal.reason()) {
            case OPTIONAL_SKILL_WITHOUT_TECHNOLOGY -> RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY;
            case TECHNOLOGY_DETECTION_RULE -> RULE_TECHNOLOGY_DETECTION_RULE;
            default -> RULE_DESCRIPTOR_INVALID;
        };
    }

    private static void scanFiles(Path directory, Map<String, JsonNode> trees, List<Violation> violations) {
        for (var file : descriptorFiles(directory)) {
            var name = file.getFileName().toString();
            try {
                var content = Files.readAllBytes(file);
                trees.put(name, JsonDocument.parse(content, name));
            } catch (IOException e) {
                throw new UncheckedIOException("The descriptor cannot be read: " + file, e);
            } catch (ProfileRefusal refusal) {
                violations.add(new Violation(name, RULE_DESCRIPTOR_INVALID, refusal.detail()));
            }
        }
    }

    private static Map<String, DomainDescriptor> validateDescriptors(Map<String, JsonNode> trees,
            DomainDescriptorRegistries registries, List<Violation> violations) {
        var descriptors = new LinkedHashMap<String, DomainDescriptor>();
        for (var entry : trees.entrySet()) {
            try {
                var descriptor = DomainDescriptorValidator.validateKeepingDetectionRuleGap(entry.getValue(),
                        entry.getKey(), registries);
                descriptors.put(entry.getKey(), descriptor);
                var kit = descriptor.kit();
                if (kit != null && kit.technology() != null && descriptor.applicabilityRules().isEmpty()) {
                    violations.add(new Violation(entry.getKey(), RULE_TECHNOLOGY_DETECTION_RULE,
                            "the technology '%s' has no applicability rule".formatted(kit.technology().name())));
                }
            } catch (DomainDescriptorRefusal refusal) {
                violations.add(new Violation(entry.getKey(), ruleOf(refusal), refusal.detail()));
            }
        }
        return descriptors;
    }

    private static Map<String, String> technologyParents(Map<String, DomainDescriptor> descriptors) {
        var parents = new LinkedHashMap<String, String>();
        for (var descriptor : descriptors.values()) {
            var kit = descriptor.kit();
            if (kit != null && kit.technology() != null) {
                parents.putIfAbsent(kit.technology().name(), kit.technology().parent());
            }
        }
        return parents;
    }

    private static boolean descendsFrom(String technology, String ancestor, Map<String, String> parents) {
        var visited = new LinkedHashSet<String>();
        for (var current = technology; current != null && visited.add(current); current = parents.get(current)) {
            if (current.equals(ancestor)) {
                return true;
            }
        }
        return false;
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

    @SuppressWarnings("java:S107") // the per-descriptor checks share the resolved indexes and the violation list
    private static void checkDescriptors(Map<String, DomainDescriptor> descriptors, Map<String, String> technologies,
            Map<String, String> technologyParents, Map<String, SkillOwner> owners, Set<String> checkedSkills,
            Map<String, String> provides, List<Refines> refines, List<Violation> violations) {
        for (var entry : descriptors.entrySet()) {
            var name = entry.getKey();
            var descriptor = entry.getValue();
            var kit = descriptor.kit();
            if (kit == null) {
                violations.add(new Violation(name, RULE_KIT_MISSING, "the descriptor declares no kit labels"));
                continue;
            }
            checkProvides(name, descriptor, owners, checkedSkills, provides, violations);
            checkTechnologies(name, kit, technologies, technologyParents, violations);
            checkTechnologyParent(name, kit, technologies, violations);
            checkDocsActivity(name, descriptor, kit, violations);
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
            Map<String, String> technologyParents, List<Violation> violations) {
        var descriptorTechnology = kit.technology() == null ? null : kit.technology().name();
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
                return;
            }
            if (descriptorTechnology != null && !descendsFrom(declaration.technology(), descriptorTechnology,
                    technologyParents)) {
                violations.add(new Violation(descriptor, RULE_TECHNOLOGY_ECOSYSTEM,
                        "the technology '%s' of skill '%s' is not narrower than the descriptor's '%s'"
                                .formatted(declaration.technology(), skill, descriptorTechnology)));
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

    private record ShippedNameOwner(String descriptor, String skill) {
    }

    /**
     * A short name is the id of one skill, so two skills of one short name collide whoever lists them, two descriptors
     * or one. A skill listed again, by another descriptor too, is the same skill: it is judged where it is listed first.
     */
    private static void checkShippedNames(Map<String, DomainDescriptor> descriptors, List<Violation> violations) {
        var owners = new LinkedHashMap<String, ShippedNameOwner>();
        var judged = new HashSet<String>();
        for (var entry : descriptors.entrySet()) {
            var descriptor = entry.getKey();
            for (var skill : listedSkills(entry.getValue())) {
                if (!judged.add(skill)) {
                    continue;
                }
                var shortName = skill.substring(skill.lastIndexOf('/') + 1);
                if (!SHIPPED_NAME.matcher(shortName).matches()) {
                    violations.add(new Violation(descriptor, RULE_SHIPPED_NAME_NOT_AN_ID,
                            "the skill '%s' has the short name '%s', outside the kit item id grammar".formatted(skill,
                                    shortName)));
                }
                var previous = owners.putIfAbsent(shortName, new ShippedNameOwner(descriptor, skill));
                if (previous != null) {
                    violations.add(new Violation(descriptor, RULE_SHIPPED_NAME_DUPLICATE,
                            "the skill '%s' of '%s' has the short name '%s' already shipped by '%s' of '%s'"
                                    .formatted(skill, descriptor, shortName, previous.skill(),
                                            previous.descriptor())));
                }
            }
        }
    }
}
