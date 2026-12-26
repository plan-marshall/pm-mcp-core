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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.profile.JsonNode;

/**
 * Validates one domain descriptor against its closed schema (Domain Extensions § Declarative Domain Descriptor Schema;
 * Core Architectural Invariants; Core Domain Developer Guide, The Descriptor and Its Validation).
 * <p>
 * The validator is hand-written over the streaming reader {@link DescriptorReader}, like {@code ProfileValidator}: every
 * object is closed, every enumeration is closed, every array is bounded and carries its declared uniqueness, every
 * string is bounded and non-empty where the schema asks, and the cross-member rules the schema states in prose — a
 * listed profile names at least one skill, a profile is never both listed and minimal, {@code implementation} and
 * {@code module_testing} are each listed or minimal, one technique never carries diverging preconditions, and a rule id
 * occurs once — are checked before any value of the descriptor is used. A value that breaks a rule refuses the
 * descriptor as a whole with a {@link DomainDescriptorRefusal} naming the file and the JSON Pointer of the failing
 * member; nothing is applied partially.
 * <p>
 * The document's {@code domain_id} must be its file's name without the {@code .json} suffix. An {@code additive_to}
 * that names no held descriptor or forms a cycle is refused by {@link DomainDescriptors#validateAll(Map)}, which holds
 * the whole descriptor set; both are the {@link DomainDescriptorRefusal.Outcome#DESCRIPTOR_UNRESOLVED} outcome.
 *
 * @since 0.1
 */
@UtilityClass
public class DomainDescriptorValidator {

    /** The one descriptor format version. */
    public static final int FORMAT_VERSION = 1;

    /** The member names of the descriptor schema. */
    public static final String NAME_FORMAT_VERSION = "format_version";
    public static final String NAME_DOMAIN_ID = "domain_id";
    public static final String NAME_DISPLAY_NAME = "display_name";
    public static final String NAME_ADDITIVE_TO = "additive_to";
    public static final String NAME_ALWAYS_ON = "always_on";
    public static final String NAME_PROVIDES_FILE_GLOBS = "provides_file_globs";
    public static final String NAME_SKILLS_BY_PROFILE = "skills_by_profile";
    public static final String NAME_MINIMAL_PROFILES = "minimal_profiles";
    public static final String NAME_TRIAGE_SKILL = "triage_skill";
    public static final String NAME_ARCH_GATE = "arch_gate";
    public static final String NAME_APPLICABILITY_RULES = "applicability_rules";
    public static final String NAME_TECHNIQUE_PRECONDITIONS = "technique_preconditions";
    public static final String NAME_EDGE_RESOLVERS = "edge_resolvers";
    public static final String NAME_CLAIM_PATHS = "claim_paths";
    public static final String NAME_DOMAIN_VERBS = "domain_verbs";
    public static final String NAME_ENABLED = "enabled";
    public static final String NAME_LANGUAGE_SERVERS = "language_servers";
    public static final String NAME_KIT = "kit";

    /** The members a descriptor may carry. */
    static final Set<String> MEMBERS = Set.of(NAME_FORMAT_VERSION, NAME_DOMAIN_ID, NAME_DISPLAY_NAME, NAME_ADDITIVE_TO,
            NAME_ALWAYS_ON, NAME_PROVIDES_FILE_GLOBS, NAME_SKILLS_BY_PROFILE, NAME_MINIMAL_PROFILES, NAME_TRIAGE_SKILL,
            NAME_ARCH_GATE, NAME_APPLICABILITY_RULES, NAME_TECHNIQUE_PRECONDITIONS, NAME_EDGE_RESOLVERS,
            NAME_CLAIM_PATHS, NAME_DOMAIN_VERBS, NAME_ENABLED, NAME_LANGUAGE_SERVERS, NAME_KIT);

    /** The members a descriptor must carry. */
    static final Set<String> REQUIRED = Set.of(NAME_FORMAT_VERSION, NAME_DOMAIN_ID, NAME_DISPLAY_NAME,
            NAME_PROVIDES_FILE_GLOBS, NAME_SKILLS_BY_PROFILE, NAME_APPLICABILITY_RULES);

    private static final String DOCUMENTATION = "documentation";
    private static final String NAME_DEFAULTS = "defaults";
    private static final String NAME_OPTIONALS = "optionals";
    private static final String NAME_RULE_ID = "rule_id";
    private static final String NAME_ACTIVATE_PROFILES = "activate_profiles";
    private static final String NAME_PROMOTE_OPTIONAL_SKILLS = "promote_optional_skills_to_default";
    private static final String NAME_SKILL = "skill";
    private static final String NAME_SECTION = "section";
    private static final String NAME_TECHNIQUE = "technique";
    private static final String NAME_ENGINE = "engine";
    private static final String NAME_CANONICAL_VERB = "canonical_verb";
    private static final String NAME_FINDING_CATEGORY = "finding_category";
    private static final String NAME_BUILD_SYSTEM = "build_system";
    private static final String NAME_ECOSYSTEM = "ecosystem";
    private static final String NAME_TECHNOLOGY = "technology";
    private static final String NAME_SKILLS = "skills";
    private static final String NAME_NAME = "name";
    private static final String NAME_PARENT = "parent";
    private static final String NAME_CONCERNS = "concerns";
    private static final String NAME_USE = "use";
    private static final String NAME_REFINES = "refines";
    private static final String NAME_PROVIDES = "provides";
    private static final String NAME_PATH_PREFIX = "path_prefix";
    private static final String NAME_TARGET_MODULE = "target_module";

    private static final String MSG_UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The profile keys {@code skills_by_profile} admits, derived from the activatable profiles. */
    static final Set<String> PROFILE_KEYS = profileKeys();

    /** The {@code when.build_system} values. */
    static final Set<String> BUILD_SYSTEMS = Set.of("maven", "gradle", "npm", "pyproject", DOCUMENTATION,
            "marshall-plugin", "none");

    /** The {@code edge_resolvers} values. */
    static final Set<String> EDGE_RESOLVERS = Set.of("maven", "gradle", "npm", "pyproject", "markdown", DOCUMENTATION,
            "lsp", "project-script");

    /** The {@code domain_verbs} values. */
    static final Set<String> DOMAIN_VERBS = Set.of("marker-detect", "rewrite-log-parse", "asciidoc.validate",
            "asciidoc.verify-links", "asciidoc.format");

    /** The compiled arch-gate engine ids, derived from the engine enum. */
    static final Set<String> ARCH_GATE_ENGINES = Set.copyOf(
            Arrays.stream(ArchGateEngine.values()).map(ArchGateEngine::wire).toList());

    /** The id grammar the schema's implementation members carry; the closed set is the handed registry's. */
    static final String IMPLEMENTATION_ID_PATTERN = "^[a-z][a-z0-9.-]{0,63}$";

    /** The kit label grammar of the identifier registry, the one role-name grammar. */
    static final String KIT_LABEL_PATTERN = RoleName.PATTERN.pattern();

    /** The {@code provides} grammar of the identifier registry: {@code <kind>:<subject>}. */
    static final String PROVIDES_PATTERN = "^[a-z][a-z0-9-]{1,23}:[a-z0-9][a-z0-9-]{1,47}$";

    private static final Pattern IMPLEMENTATION_ID = Pattern.compile(IMPLEMENTATION_ID_PATTERN);
    private static final Pattern KIT_LABEL = Pattern.compile(KIT_LABEL_PATTERN);
    private static final Pattern PROVIDES = Pattern.compile(PROVIDES_PATTERN);

    static final Set<String> WHEN_MEMBERS = Set.of(NAME_BUILD_SYSTEM, "packaging_equals", "packaging_not_equals",
            "dependency_contains", "path_matches", "file_exists");

    private static final Set<String> PROFILE_MEMBERS = Set.of(NAME_DEFAULTS, NAME_OPTIONALS);

    private static final Set<String> RULE_MEMBERS = Set.of(NAME_RULE_ID, "when", NAME_ACTIVATE_PROFILES,
            NAME_PROMOTE_OPTIONAL_SKILLS);

    private static final Set<String> RULE_REQUIRED = Set.of(NAME_RULE_ID, "when", NAME_ACTIVATE_PROFILES);

    private static final Set<String> TECHNIQUE_MEMBERS = Set.of(NAME_SKILL, NAME_SECTION, NAME_TECHNIQUE, "when");

    private static final Set<String> ARCH_GATE_MEMBERS = Set.of(NAME_ENGINE, NAME_CANONICAL_VERB,
            NAME_FINDING_CATEGORY);

    private static final Set<String> CLAIM_MEMBERS = Set.of(NAME_PATH_PREFIX, NAME_TARGET_MODULE);

    private static final String FILE_SUFFIX = ".json";

    private static final Set<String> KIT_MEMBERS = Set.of(NAME_ECOSYSTEM, NAME_TECHNOLOGY, NAME_SKILLS);
    private static final Set<String> KIT_TECHNOLOGY_MEMBERS = Set.of(NAME_NAME, NAME_PARENT, NAME_CONCERNS);
    private static final Set<String> KIT_SKILL_MEMBERS = Set.of(NAME_CONCERNS, NAME_TECHNOLOGY, NAME_USE,
            NAME_REFINES, NAME_PROVIDES);

    private static final String CORE = DomainDescriptor.CORE_PROFILE;

    /** The longest display name, the schema's {@code display_name.maxLength}. */
    static final int DISPLAY_NAME_MAX_LENGTH = 80;

    /** The two-to-32 name grammar of the module, the one definition of {@code core.id}. */
    private static final String NAME_GRAMMAR = RoleName.PATTERN.pattern();

    /** The domain-id grammar, the schema's {@code domain_id.pattern}: the module's name grammar. */
    static final String DOMAIN_ID_PATTERN = NAME_GRAMMAR;

    /** The rule-id grammar, the schema's {@code applicability_rules.items.rule_id.pattern}. */
    static final String RULE_ID_PATTERN = "^[a-z][a-z0-9-]{0,63}$";

    /** The technique-id grammar, the schema's {@code technique_preconditions.items.technique.pattern}. */
    static final String TECHNIQUE_PATTERN = "^[a-z][a-z0-9-]{0,63}$";

    /**
     * The skill short-name grammar shared by a domain skill URI's last segment and a {@code kit.skills} key: it starts
     * with a letter or a digit and continues with lower-case letters, digits and hyphens.
     */
    static final String SKILL_SHORT_NAME_PATTERN = "[a-z0-9][a-z0-9-]{0,63}";

    /** The domain skill grammar, the schema's {@code $defs.skillRef.pattern}; its domain segment is the name grammar. */
    static final String SKILL_REF_PATTERN = "^skill://pm/domain/" + unanchoredNameGrammar() + "/"
            + SKILL_SHORT_NAME_PATTERN + "$";

    /** The triage skill grammar, the schema's {@code triage_skill.pattern}. */
    static final String TRIAGE_SKILL_PATTERN = "^skill://pm/triage/[a-z0-9][a-z0-9-]*$";

    private static final Pattern DOMAIN_ID = Pattern.compile(DOMAIN_ID_PATTERN);
    private static final Pattern RULE_ID = Pattern.compile(RULE_ID_PATTERN);
    private static final Pattern TECHNIQUE = Pattern.compile(TECHNIQUE_PATTERN);
    private static final Pattern SKILL_REF = Pattern.compile(SKILL_REF_PATTERN);
    private static final Pattern SKILL_SHORT_NAME = Pattern.compile("^" + SKILL_SHORT_NAME_PATTERN + "$");
    private static final Pattern TRIAGE_SKILL = Pattern.compile(TRIAGE_SKILL_PATTERN);

    private static final Map<String, ArchGateEngine> ARCH_GATE_ENGINE_BY_WIRE = archGateEngines();

    private static Set<String> profileKeys() {
        var keys = new LinkedHashSet<String>();
        keys.add(DomainDescriptor.CORE_PROFILE);
        for (var profile : ActivatableProfile.values()) {
            keys.add(profile.wire());
        }
        return Set.copyOf(keys);
    }

    private static Map<String, ArchGateEngine> archGateEngines() {
        var engines = new LinkedHashMap<String, ArchGateEngine>();
        for (var engine : ArchGateEngine.values()) {
            engines.put(engine.wire(), engine);
        }
        return Map.copyOf(engines);
    }

    private static String unanchoredNameGrammar() {
        var start = NAME_GRAMMAR.startsWith("^") ? 1 : 0;
        var end = NAME_GRAMMAR.endsWith("$") ? NAME_GRAMMAR.length() - 1 : NAME_GRAMMAR.length();
        return NAME_GRAMMAR.substring(start, end);
    }

    /**
     * @param document    the descriptor document, UTF-8 encoded
     * @param fileName    the descriptor file, as a refusal names it; its name is the descriptor's domain id
     * @param registries  the id sets the descriptor resolves against
     * @return the validated descriptor
     * @throws DomainDescriptorRefusal if the document is unreadable or breaks a rule of the schema
     */
    public static DomainDescriptor validate(byte[] document, String fileName,
            DomainDescriptorRegistries registries) {
        return validate(DescriptorReader.parse(document, fileName), fileName, registries);
    }

    /**
     * @param document   the descriptor tree
     * @param fileName   the descriptor file, as a refusal names it; its name is the descriptor's domain id
     * @param registries the id sets the descriptor resolves against
     * @return the validated descriptor
     * @throws DomainDescriptorRefusal if the document breaks a rule of the schema
     */
    public static DomainDescriptor validate(JsonNode document, String fileName,
            DomainDescriptorRegistries registries) {
        return new Checker(fileName, registries, true).check(document);
    }

    /**
     * Validates a descriptor for the shipped-labels check, keeping a descriptor whose applicability rules are empty
     * while it is a technology descriptor: the caller reports the technology's missing detection rule itself and keeps
     * the descriptor in its later checks.
     *
     * @param document   the descriptor tree
     * @param fileName   the descriptor file, as a refusal names it
     * @param registries the id sets the descriptor resolves against
     * @return the validated descriptor
     * @throws DomainDescriptorRefusal if the document breaks another rule of the schema
     */
    static DomainDescriptor validateKeepingDetectionRuleGap(JsonNode document, String fileName,
            DomainDescriptorRegistries registries) {
        return new Checker(fileName, registries, false).check(document);
    }

    /** The checks of one descriptor document; it carries the file name a refusal names and the registries. */
    static final class Checker {

        private final String document;
        private final DomainDescriptorRegistries registries;
        private final boolean enforceDetectionRule;

        private Checker(String document, DomainDescriptorRegistries registries, boolean enforceDetectionRule) {
            this.document = document;
            this.registries = Objects.requireNonNull(registries, "registries");
            this.enforceDetectionRule = enforceDetectionRule;
        }

        private DomainDescriptor check(JsonNode root) {
            object(root, "", "descriptor", Set.of(), MEMBERS);
            requireMembers(root, "", REQUIRED);
            integer(required(root, "", NAME_FORMAT_VERSION), pointer("", NAME_FORMAT_VERSION), NAME_FORMAT_VERSION,
                    FORMAT_VERSION, FORMAT_VERSION);
            var domainId = domainId(root);
            var displayName = displayName(root);
            var additiveTo = additiveTo(root);
            var alwaysOn = optional(root, NAME_ALWAYS_ON)
                    .map(value -> bool(value, pointer("", NAME_ALWAYS_ON), NAME_ALWAYS_ON))
                    .orElse(false);
            var providesFileGlobs = stringArray(required(root, "", NAME_PROVIDES_FILE_GLOBS),
                    pointer("", NAME_PROVIDES_FILE_GLOBS), NAME_PROVIDES_FILE_GLOBS, false);
            var minimalProfiles = minimalProfiles(root);
            var skillsByProfile = skillsByProfile(required(root, "", NAME_SKILLS_BY_PROFILE));
            checkProfiles(minimalProfiles, skillsByProfile);
            var triageSkill = triageSkill(root);
            var archGate = archGate(root);
            var applicabilityRules = applicabilityRules(required(root, "", NAME_APPLICABILITY_RULES));
            var techniquePreconditions = techniquePreconditions(root);
            var edgeResolvers = implementationArray(root, NAME_EDGE_RESOLVERS, registries.edgeResolvers());
            var claimPaths = claimPaths(root);
            var domainVerbs = implementationArray(root, NAME_DOMAIN_VERBS, registries.domainVerbs());
            var enabled = optional(root, NAME_ENABLED)
                    .map(value -> bool(value, pointer("", NAME_ENABLED), NAME_ENABLED))
                    .orElse(true);
            var languageServers = implementationArray(root, NAME_LANGUAGE_SERVERS, registries.languageServers());
            var kit = kit(root);
            checkOptionalSkillTechnologies(skillsByProfile, applicabilityRules, kit);
            checkTechnologyDetectionRule(kit, applicabilityRules);
            checkKitSkillsListed(domainId, skillsByProfile, applicabilityRules, techniquePreconditions, kit);
            return DomainDescriptor.builder()
                    .formatVersion(FORMAT_VERSION)
                    .domainId(domainId)
                    .displayName(displayName)
                    .additiveTo(additiveTo)
                    .alwaysOn(alwaysOn)
                    .providesFileGlobs(providesFileGlobs)
                    .skillsByProfile(skillsByProfile)
                    .minimalProfiles(minimalProfiles)
                    .triageSkill(triageSkill)
                    .archGate(archGate)
                    .applicabilityRules(applicabilityRules)
                    .techniquePreconditions(techniquePreconditions)
                    .edgeResolvers(edgeResolvers)
                    .claimPaths(claimPaths)
                    .domainVerbs(domainVerbs)
                    .enabled(enabled)
                    .languageServers(languageServers)
                    .kit(kit)
                    .build();
        }

        private String domainId(JsonNode root) {
            var pointer = pointer("", NAME_DOMAIN_ID);
            var value = text(required(root, "", NAME_DOMAIN_ID), pointer, NAME_DOMAIN_ID, 32);
            if (!DOMAIN_ID.matcher(value).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "not a domain id: '%s'".formatted(value));
            }
            var fileNameId = fileDomainId();
            if (!fileNameId.equals(value)) {
                throw DomainDescriptorRefusal.unresolved(document, pointer,
                        "the domain id '%s' is not the file's name '%s'".formatted(value, fileNameId));
            }
            return value;
        }

        private String fileDomainId() {
            var name = document.substring(document.lastIndexOf('/') + 1);
            if (!name.endsWith(FILE_SUFFIX) || name.length() == FILE_SUFFIX.length()) {
                throw DomainDescriptorRefusal.unresolved(document, pointer("", NAME_DOMAIN_ID),
                        "a descriptor file is named <domain_id>.json: '%s'".formatted(name));
            }
            return name.substring(0, name.length() - FILE_SUFFIX.length());
        }

        private String displayName(JsonNode root) {
            var pointer = pointer("", NAME_DISPLAY_NAME);
            var value = text(required(root, "", NAME_DISPLAY_NAME), pointer, NAME_DISPLAY_NAME,
                    DISPLAY_NAME_MAX_LENGTH);
            if (value.isBlank()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "a display name is not blank");
            }
            return value;
        }

        private @Nullable String additiveTo(JsonNode root) {
            var node = optional(root, NAME_ADDITIVE_TO).orElse(null);
            if (node == null || node.isNull()) {
                return null;
            }
            var pointer = pointer("", NAME_ADDITIVE_TO);
            var value = text(node, pointer, NAME_ADDITIVE_TO, 32);
            if (!DOMAIN_ID.matcher(value).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "not a domain id: '%s'".formatted(value));
            }
            return value;
        }

        private Set<ActivatableProfile> minimalProfiles(JsonNode root) {
            var node = optional(root, NAME_MINIMAL_PROFILES).orElse(null);
            if (node == null) {
                return Set.of();
            }
            var pointer = pointer("", NAME_MINIMAL_PROFILES);
            var elements = array(node, pointer, NAME_MINIMAL_PROFILES, 0, 64);
            var profiles = new LinkedHashSet<ActivatableProfile>();
            for (var index = 0; index < elements.size(); index++) {
                var profile = activatableProfile(elements.get(index), pointer + "/" + index,
                        NAME_MINIMAL_PROFILES + "[" + index + "]");
                if (!profiles.add(profile)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            "the profile '%s' occurs twice".formatted(profile.wire()));
                }
            }
            return profiles;
        }

        private Map<String, ProfileSkills> skillsByProfile(JsonNode node) {
            var pointer = pointer("", NAME_SKILLS_BY_PROFILE);
            object(node, pointer, NAME_SKILLS_BY_PROFILE, Set.of(), PROFILE_KEYS);
            var skills = new LinkedHashMap<String, ProfileSkills>();
            for (var member : node.members().entrySet()) {
                var name = member.getKey();
                skills.put(name, profileSkills(member.getValue(), pointer + "/" + name, name));
            }
            return skills;
        }

        private ProfileSkills profileSkills(JsonNode node, String pointer, String profile) {
            object(node, pointer, "profileSkills", PROFILE_MEMBERS, PROFILE_MEMBERS);
            var defaults = skillArray(required(node, pointer, NAME_DEFAULTS), pointer + "/" + NAME_DEFAULTS,
                    NAME_DEFAULTS);
            var optionals = skillArray(required(node, pointer, NAME_OPTIONALS), pointer + "/" + NAME_OPTIONALS,
                    NAME_OPTIONALS);
            if (defaults.isEmpty() && optionals.isEmpty() && !CORE.equals(profile)) {
                throw DomainDescriptorRefusal.invalid(document, pointer,
                        "the profile '%s' lists no skill; declare it in minimal_profiles".formatted(profile));
            }
            return new ProfileSkills(defaults, optionals);
        }

        private List<String> skillArray(JsonNode node, String pointer, String name) {
            var elements = array(node, pointer, name, 0, 256);
            var skills = new ArrayList<String>();
            var seen = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var skill = text(elements.get(index), pointer + "/" + index, name + "[" + index + "]", 128);
                if (!SKILL_REF.matcher(skill).matches()) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            "a '%s' entry is a domain skill URI: '%s'".formatted(name, skill));
                }
                requireImplementation("skills_by_profile." + name, pointer + "/" + index, skill,
                        registries.skills());
                if (!seen.add(skill)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            "the skill '%s' occurs twice".formatted(skill));
                }
                skills.add(skill);
            }
            return skills;
        }

        private void checkProfiles(Set<ActivatableProfile> minimal, Map<String, ProfileSkills> skills) {
            for (var profile : minimal) {
                if (skills.containsKey(profile.wire())) {
                    throw DomainDescriptorRefusal.invalid(document, pointer("", NAME_MINIMAL_PROFILES),
                            "the profile '%s' is both listed and minimal".formatted(profile.wire()));
                }
            }
            for (var required : List.of(ActivatableProfile.IMPLEMENTATION, ActivatableProfile.MODULE_TESTING)) {
                if (!skills.containsKey(required.wire()) && !minimal.contains(required)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer("", NAME_SKILLS_BY_PROFILE),
                            "the profile '%s' is neither listed nor minimal".formatted(required.wire()));
                }
            }
        }

        /**
         * Every optional skill of the descriptor carries a technology (Kits § Labels of the Shipped Skills): the
         * technology the descriptor's applicability rules detect when the descriptor is a technology, or a narrower
         * technology its {@code kit.skills.<name>} record declares.
         */
        private void checkOptionalSkillTechnologies(Map<String, ProfileSkills> skillsByProfile,
                List<ApplicabilityRule> rules, @Nullable KitDeclaration kit) {
            var optionals = new LinkedHashMap<String, String>();
            for (var profile : skillsByProfile.entrySet()) {
                var skills = profile.getValue().optionals();
                for (var index = 0; index < skills.size(); index++) {
                    var pointer = pointer(pointer(pointer("", NAME_SKILLS_BY_PROFILE), profile.getKey()),
                            NAME_OPTIONALS) + "/" + index;
                    optionals.putIfAbsent(skills.get(index), pointer);
                }
            }
            for (var index = 0; index < rules.size(); index++) {
                for (var skill : rules.get(index).promoteOptionalSkillsToDefault()) {
                    optionals.putIfAbsent(skill, pointer("", NAME_APPLICABILITY_RULES) + "/" + index + "/"
                            + NAME_PROMOTE_OPTIONAL_SKILLS);
                }
            }
            var descriptorTechnology = kit == null ? null : kit.technology();
            for (var optional : optionals.entrySet()) {
                var skill = optional.getKey();
                var name = skill.substring(skill.lastIndexOf('/') + 1);
                var declared = kit == null ? null : kit.skills().get(name);
                var declaredTechnology = declared == null ? null : declared.technology();
                if (descriptorTechnology == null && declaredTechnology == null) {
                    throw DomainDescriptorRefusal.invalid(document, optional.getValue(),
                            DomainDescriptorRefusal.Reason.OPTIONAL_SKILL_WITHOUT_TECHNOLOGY,
                            ("skill '%s' of '%s' is optional and carries no technology: the descriptor's rules"
                                    + " detect none and kit.skills.%s declares none").formatted(skill, document, name));
                }
            }
        }

        /** A descriptor that is a technology carries its detection rule in its applicability rules. */
        private void checkTechnologyDetectionRule(@Nullable KitDeclaration kit, List<ApplicabilityRule> rules) {
            if (!enforceDetectionRule || kit == null || kit.technology() == null || !rules.isEmpty()) {
                return;
            }
            throw DomainDescriptorRefusal.invalid(document, pointer("", NAME_APPLICABILITY_RULES),
                    DomainDescriptorRefusal.Reason.TECHNOLOGY_DETECTION_RULE,
                    "the technology '%s' has no applicability rule (its detection rule)"
                            .formatted(kit.technology().name()));
        }

        /** Every {@code kit.skills} record names a skill the descriptor lists in its own domain. */
        private void checkKitSkillsListed(String domainId, Map<String, ProfileSkills> skillsByProfile,
                List<ApplicabilityRule> rules, List<TechniquePrecondition> preconditions,
                @Nullable KitDeclaration kit) {
            if (kit == null || kit.skills().isEmpty()) {
                return;
            }
            var listed = new LinkedHashSet<String>();
            for (var profileSkills : skillsByProfile.values()) {
                listed.addAll(profileSkills.defaults());
                listed.addAll(profileSkills.optionals());
            }
            for (var rule : rules) {
                listed.addAll(rule.promoteOptionalSkillsToDefault());
            }
            for (var precondition : preconditions) {
                listed.add(precondition.skill());
            }
            var prefix = "skill://pm/domain/" + domainId + "/";
            for (var name : kit.skills().keySet()) {
                if (!listed.contains(prefix + name)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer(pointer("", NAME_KIT), NAME_SKILLS)
                            + "/" + name, DomainDescriptorRefusal.Reason.ORPHAN_KIT_SKILL,
                            "the kit.skills record '%s' names no skill the descriptor lists".formatted(name));
                }
            }
        }

        private @Nullable String triageSkill(JsonNode root) {
            var node = optional(root, NAME_TRIAGE_SKILL).orElse(null);
            if (node == null || node.isNull()) {
                return null;
            }
            var pointer = pointer("", NAME_TRIAGE_SKILL);
            var value = text(node, pointer, NAME_TRIAGE_SKILL, 128);
            if (!TRIAGE_SKILL.matcher(value).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "not a triage skill: '%s'".formatted(value));
            }
            return value;
        }

        private @Nullable ArchGateDeclaration archGate(JsonNode root) {
            var node = optional(root, NAME_ARCH_GATE).orElse(null);
            if (node == null || node.isNull()) {
                return null;
            }
            var pointer = pointer("", NAME_ARCH_GATE);
            object(node, pointer, NAME_ARCH_GATE, ARCH_GATE_MEMBERS, ARCH_GATE_MEMBERS);
            var engine = archGateEngine(required(node, pointer, NAME_ENGINE), pointer + "/" + NAME_ENGINE);
            var canonicalVerb = text(required(node, pointer, NAME_CANONICAL_VERB), pointer + "/" + NAME_CANONICAL_VERB,
                    NAME_CANONICAL_VERB, 32);
            var findingCategory = text(required(node, pointer, NAME_FINDING_CATEGORY),
                    pointer + "/" + NAME_FINDING_CATEGORY, NAME_FINDING_CATEGORY, 32);
            if (!ArchGateDeclaration.CANONICAL_VERB.equals(canonicalVerb)) {
                throw DomainDescriptorRefusal.invalid(document, pointer + "/" + NAME_CANONICAL_VERB,
                        "an architectural gate runs as '%s'".formatted(ArchGateDeclaration.CANONICAL_VERB));
            }
            if (!ArchGateDeclaration.FINDING_CATEGORY.equals(findingCategory)) {
                throw DomainDescriptorRefusal.invalid(document, pointer + "/" + NAME_FINDING_CATEGORY,
                        "an architectural gate reports '%s'".formatted(ArchGateDeclaration.FINDING_CATEGORY));
            }
            return new ArchGateDeclaration(engine, canonicalVerb, findingCategory);
        }

        private List<ApplicabilityRule> applicabilityRules(JsonNode node) {
            var pointer = pointer("", NAME_APPLICABILITY_RULES);
            var elements = array(node, pointer, NAME_APPLICABILITY_RULES, 0, 1024);
            var rules = new ArrayList<ApplicabilityRule>();
            var ids = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var rule = applicabilityRule(elements.get(index), pointer + "/" + index);
                if (!ids.add(rule.ruleId())) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index + "/" + NAME_RULE_ID,
                            "the rule id '%s' occurs twice".formatted(rule.ruleId()));
                }
                rules.add(rule);
            }
            return rules;
        }

        private ApplicabilityRule applicabilityRule(JsonNode node, String pointer) {
            object(node, pointer, "applicabilityRule", Set.of(), RULE_MEMBERS);
            requireMembers(node, pointer, RULE_REQUIRED);
            var ruleId = text(required(node, pointer, NAME_RULE_ID), pointer + "/" + NAME_RULE_ID, NAME_RULE_ID, 64);
            if (!RULE_ID.matcher(ruleId).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer + "/" + NAME_RULE_ID, "not a rule id: '%s'"
                        .formatted(ruleId));
            }
            var when = when(required(node, pointer, "when"), pointer + "/when");
            var profiles = activatableProfiles(required(node, pointer, NAME_ACTIVATE_PROFILES),
                    pointer + "/" + NAME_ACTIVATE_PROFILES);
            var promotions = promotionSkills(node, pointer);
            return new ApplicabilityRule(ruleId, when, profiles, promotions);
        }

        private Set<String> promotionSkills(JsonNode node, String pointer) {
            var promotionNode = optional(node, NAME_PROMOTE_OPTIONAL_SKILLS).orElse(null);
            if (promotionNode == null) {
                return Set.of();
            }
            var promotionPointer = pointer + "/" + NAME_PROMOTE_OPTIONAL_SKILLS;
            var elements = array(promotionNode, promotionPointer, NAME_PROMOTE_OPTIONAL_SKILLS, 0, 256);
            var promotions = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var skill = text(elements.get(index), promotionPointer + "/" + index,
                        NAME_PROMOTE_OPTIONAL_SKILLS + "[" + index + "]", 128);
                if (!SKILL_REF.matcher(skill).matches()) {
                    throw DomainDescriptorRefusal.invalid(document, promotionPointer + "/" + index,
                            "a promotion entry is a domain skill URI: '%s'".formatted(skill));
                }
                requireImplementation(NAME_PROMOTE_OPTIONAL_SKILLS, promotionPointer + "/" + index, skill,
                        registries.skills());
                if (!promotions.add(skill)) {
                    throw DomainDescriptorRefusal.invalid(document, promotionPointer + "/" + index,
                            "the skill '%s' occurs twice".formatted(skill));
                }
            }
            return promotions;
        }

        private WhenPredicate when(JsonNode node, String pointer) {
            object(node, pointer, "when", Set.of(), WHEN_MEMBERS);
            return WhenPredicate.builder()
                    .buildSystem(buildSystemPredicate(node, pointer))
                    .packagingEquals(predicateText(node, "packaging_equals", pointer))
                    .packagingNotEquals(predicateText(node, "packaging_not_equals", pointer))
                    .dependencyContains(predicateText(node, "dependency_contains", pointer))
                    .pathMatches(predicateText(node, "path_matches", pointer))
                    .fileExists(predicateText(node, "file_exists", pointer))
                    .build();
        }

        private @Nullable String buildSystemPredicate(JsonNode node, String pointer) {
            var value = predicateText(node, NAME_BUILD_SYSTEM, pointer);
            if (value != null && !"none".equals(value)) {
                requireImplementation(NAME_BUILD_SYSTEM, pointer + "/" + NAME_BUILD_SYSTEM, value,
                        registries.buildSystems());
            }
            return value;
        }

        private @Nullable String predicateText(JsonNode node, String name, String pointer) {
            var value = optional(node, name).orElse(null);
            if (value == null) {
                return null;
            }
            var predicatePointer = pointer + "/" + name;
            var text = text(value, predicatePointer, name, DescriptorReader.MAX_STRING);
            if (text.isEmpty()) {
                throw DomainDescriptorRefusal.invalid(document, predicatePointer, "'%s' is not empty".formatted(name));
            }
            return text;
        }

        private ArchGateEngine archGateEngine(JsonNode node, String pointer) {
            var value = text(node, pointer, NAME_ENGINE, DescriptorReader.MAX_STRING);
            if (!IMPLEMENTATION_ID.matcher(value).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, MSG_UNDECLARED_VALUE
                        .formatted(NAME_ENGINE, value));
            }
            var engine = ARCH_GATE_ENGINE_BY_WIRE.get(value);
            if (engine == null || !registries.archGateEngines().contains(value)) {
                throw DomainDescriptorRefusal.unknownImplementation(document, pointer,
                        "'%s' names the unknown implementation id '%s'".formatted(NAME_ENGINE, value));
            }
            return engine;
        }

        private void requireImplementation(String member, String pointer, String value, Set<String> allowed) {
            if (!allowed.contains(value)) {
                throw DomainDescriptorRefusal.unknownImplementation(document, pointer,
                        "'%s' names the unknown implementation id '%s'".formatted(member, value));
            }
        }

        private List<TechniquePrecondition> techniquePreconditions(JsonNode root) {
            var node = optional(root, NAME_TECHNIQUE_PRECONDITIONS).orElse(null);
            if (node == null) {
                return List.of();
            }
            var pointer = pointer("", NAME_TECHNIQUE_PRECONDITIONS);
            var elements = array(node, pointer, NAME_TECHNIQUE_PRECONDITIONS, 0, 1024);
            var preconditions = new ArrayList<TechniquePrecondition>();
            var byTechnique = new LinkedHashMap<String, WhenPredicate>();
            for (var index = 0; index < elements.size(); index++) {
                var precondition = techniquePrecondition(elements.get(index), pointer + "/" + index);
                var earlier = byTechnique.putIfAbsent(precondition.technique(), precondition.when());
                if (earlier != null && !earlier.equals(precondition.when())) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            "the technique '%s' declares a diverging precondition".formatted(precondition.technique()));
                }
                preconditions.add(precondition);
            }
            return preconditions;
        }

        private TechniquePrecondition techniquePrecondition(JsonNode node, String pointer) {
            object(node, pointer, "techniquePrecondition", TECHNIQUE_MEMBERS, TECHNIQUE_MEMBERS);
            var skill = text(required(node, pointer, NAME_SKILL), pointer + "/" + NAME_SKILL, NAME_SKILL, 128);
            if (!SKILL_REF.matcher(skill).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer + "/" + NAME_SKILL,
                        "a technique names a domain skill URI: '%s'".formatted(skill));
            }
            requireImplementation(NAME_SKILL, pointer + "/" + NAME_SKILL, skill, registries.skills());
            var section = text(required(node, pointer, NAME_SECTION), pointer + "/" + NAME_SECTION, NAME_SECTION,
                    DescriptorReader.MAX_STRING);
            var technique = text(required(node, pointer, NAME_TECHNIQUE), pointer + "/" + NAME_TECHNIQUE, NAME_TECHNIQUE,
                    64);
            if (!TECHNIQUE.matcher(technique).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer + "/technique",
                        "not a technique id: '%s'".formatted(technique));
            }
            return new TechniquePrecondition(skill, section, technique,
                    when(required(node, pointer, "when"), pointer + "/when"));
        }

        private List<PathClaim> claimPaths(JsonNode root) {
            var node = optional(root, NAME_CLAIM_PATHS).orElse(null);
            if (node == null) {
                return List.of();
            }
            var pointer = pointer("", NAME_CLAIM_PATHS);
            var elements = array(node, pointer, NAME_CLAIM_PATHS, 0, 1024);
            var claims = new ArrayList<PathClaim>();
            for (var index = 0; index < elements.size(); index++) {
                var element = elements.get(index);
                var elementPointer = pointer + "/" + index;
                object(element, elementPointer, "pathClaim", CLAIM_MEMBERS, CLAIM_MEMBERS);
                var pathPrefix = text(required(element, elementPointer, NAME_PATH_PREFIX),
                        pointer(elementPointer, NAME_PATH_PREFIX), NAME_PATH_PREFIX, DescriptorReader.MAX_STRING);
                var targetModule = text(required(element, elementPointer, NAME_TARGET_MODULE),
                        pointer(elementPointer, NAME_TARGET_MODULE), NAME_TARGET_MODULE, 64);
                if (pathPrefix.isBlank()) {
                    throw DomainDescriptorRefusal.invalid(document, pointer(elementPointer, NAME_PATH_PREFIX),
                            "a claim prefix is not blank");
                }
                if (targetModule.isBlank()) {
                    throw DomainDescriptorRefusal.invalid(document, pointer(elementPointer, NAME_TARGET_MODULE),
                            "a claim target is not blank");
                }
                claims.add(new PathClaim(pathPrefix, targetModule));
            }
            return claims;
        }

        private Set<String> implementationArray(JsonNode root, String name, Set<String> allowed) {
            var node = optional(root, name).orElse(null);
            if (node == null) {
                return Set.of();
            }
            var pointer = pointer("", name);
            var elements = array(node, pointer, name, 0, 64);
            var values = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var value = text(elements.get(index), pointer + "/" + index, name + "[" + index + "]",
                        DescriptorReader.MAX_STRING);
                if (!IMPLEMENTATION_ID.matcher(value).matches()) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            MSG_UNDECLARED_VALUE.formatted(name, value));
                }
                requireImplementation(name, pointer + "/" + index, value, allowed);
                if (!values.add(value)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            "the value '%s' occurs twice".formatted(value));
                }
            }
            return values;
        }

        private @Nullable KitDeclaration kit(JsonNode root) {
            var node = optional(root, NAME_KIT).orElse(null);
            if (node == null) {
                return null;
            }
            var pointer = pointer("", NAME_KIT);
            object(node, pointer, NAME_KIT, Set.of(NAME_ECOSYSTEM), KIT_MEMBERS);
            var ecosystem = text(required(node, pointer, NAME_ECOSYSTEM), pointer + "/" + NAME_ECOSYSTEM,
                    NAME_ECOSYSTEM, DescriptorReader.MAX_STRING);
            if (!KitDeclaration.ECOSYSTEMS.contains(ecosystem)) {
                throw DomainDescriptorRefusal.invalid(document, pointer + "/" + NAME_ECOSYSTEM,
                        "'ecosystem' is not a compiled ecosystem: '%s'".formatted(ecosystem));
            }
            var technology = kitTechnology(node, pointer);
            var skills = kitSkills(node, pointer);
            return KitDeclaration.builder().ecosystem(ecosystem).technology(technology).skills(skills).build();
        }

        private KitDeclaration.@Nullable KitTechnology kitTechnology(JsonNode kitNode, String kitPointer) {
            var node = optional(kitNode, NAME_TECHNOLOGY).orElse(null);
            if (node == null) {
                return null;
            }
            var pointer = kitPointer + "/" + NAME_TECHNOLOGY;
            object(node, pointer, NAME_TECHNOLOGY, KIT_TECHNOLOGY_MEMBERS, KIT_TECHNOLOGY_MEMBERS);
            var name = kitLabelId(required(node, pointer, NAME_NAME), pointer + "/" + NAME_NAME,
                    "kit.technology.name");
            var parent = kitLabelId(required(node, pointer, NAME_PARENT), pointer + "/" + NAME_PARENT,
                    "kit.technology.parent");
            var concerns = kitConcerns(required(node, pointer, NAME_CONCERNS), pointer + "/" + NAME_CONCERNS,
                    "kit.technology.concerns");
            return new KitDeclaration.KitTechnology(name, parent, concerns);
        }

        private Map<String, KitDeclaration.KitSkill> kitSkills(JsonNode kitNode, String kitPointer) {
            var node = optional(kitNode, NAME_SKILLS).orElse(null);
            if (node == null) {
                return Map.of();
            }
            var pointer = kitPointer + "/" + NAME_SKILLS;
            if (!node.isObject()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'skills' is a JSON object");
            }
            var skills = new LinkedHashMap<String, KitDeclaration.KitSkill>();
            for (var member : node.members().entrySet()) {
                var name = member.getKey();
                if (!SKILL_SHORT_NAME.matcher(name).matches()) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + name,
                            "not a skill name: '%s'".formatted(name));
                }
                skills.put(name, kitSkill(member.getValue(), pointer + "/" + name, name));
            }
            return skills;
        }

        private KitDeclaration.KitSkill kitSkill(JsonNode node, String pointer, String name) {
            if (!node.isObject()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'kit.skills' is a JSON object");
            }
            for (var member : node.members().keySet()) {
                if (!KIT_SKILL_MEMBERS.contains(member)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + member,
                            "'kit.skills.%s' declares no member '%s'".formatted(name, member));
                }
            }
            var concerns = optional(node, NAME_CONCERNS)
                    .map(value -> kitConcerns(value, pointer + "/" + NAME_CONCERNS, "kit.skills.concerns"))
                    .orElse(Set.of());
            var technology = optional(node, NAME_TECHNOLOGY)
                    .map(value -> kitLabelId(value, pointer + "/" + NAME_TECHNOLOGY, "kit.skills.technology"))
                    .orElse(null);
            var use = optional(node, NAME_USE)
                    .map(value -> text(value, pointer + "/" + NAME_USE, NAME_USE, DescriptorReader.MAX_STRING))
                    .orElse(null);
            if (use != null && !"reference".equals(use)) {
                throw DomainDescriptorRefusal.invalid(document, pointer + "/" + NAME_USE,
                        "'use' is 'reference': '%s'".formatted(use));
            }
            var refines = optional(node, NAME_REFINES)
                    .map(value -> providesId(value, pointer + "/" + NAME_REFINES, "kit.skills.refines"))
                    .orElse(null);
            var provides = optional(node, NAME_PROVIDES)
                    .map(value -> providesId(value, pointer + "/" + NAME_PROVIDES, "kit.skills.provides"))
                    .orElse(null);
            return KitDeclaration.KitSkill.builder().concerns(concerns).technology(technology).use(use)
                    .refines(refines).provides(provides).build();
        }

        private Set<String> kitConcerns(JsonNode node, String pointer, String name) {
            var elements = array(node, pointer, name, 0, 64);
            var concerns = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var elementPointer = pointer + "/" + index;
                var concern = text(elements.get(index), elementPointer, name + "[" + index + "]",
                        DescriptorReader.MAX_STRING);
                if (!KIT_LABEL.matcher(concern).matches()) {
                    throw DomainDescriptorRefusal.invalid(document, elementPointer,
                            "not a concern label: '%s'".formatted(concern));
                }
                if (!concerns.add(concern)) {
                    throw DomainDescriptorRefusal.invalid(document, elementPointer,
                            "the concern '%s' occurs twice".formatted(concern));
                }
            }
            return concerns;
        }

        private String kitLabelId(JsonNode node, String pointer, String name) {
            var value = text(node, pointer, name, DescriptorReader.MAX_STRING);
            if (!KIT_LABEL.matcher(value).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "not a kit label: '%s'".formatted(value));
            }
            return value;
        }

        private String providesId(JsonNode node, String pointer, String name) {
            var value = text(node, pointer, name, DescriptorReader.MAX_STRING);
            if (!PROVIDES.matcher(value).matches()) {
                throw DomainDescriptorRefusal.invalid(document, pointer,
                        "not a provides of the form <kind>:<subject>: '%s'".formatted(value));
            }
            return value;
        }

        private Set<ActivatableProfile> activatableProfiles(JsonNode node, String pointer) {
            var elements = array(node, pointer, NAME_ACTIVATE_PROFILES, 1, 64);
            var profiles = new LinkedHashSet<ActivatableProfile>();
            for (var index = 0; index < elements.size(); index++) {
                var profile = activatableProfile(elements.get(index), pointer + "/" + index,
                        NAME_ACTIVATE_PROFILES + "[" + index + "]");
                if (!profiles.add(profile)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            "the profile '%s' occurs twice".formatted(profile.wire()));
                }
            }
            return profiles;
        }

        private ActivatableProfile activatableProfile(JsonNode node, String pointer, String name) {
            var value = text(node, pointer, name, 32);
            for (var profile : ActivatableProfile.values()) {
                if (profile.wire().equals(value)) {
                    return profile;
                }
            }
            throw DomainDescriptorRefusal.invalid(document, pointer, "'%s' is not an activatable profile: '%s'"
                    .formatted(name, value));
        }

        private List<String> stringArray(JsonNode node, String pointer, String name, boolean unique) {
            var elements = array(node, pointer, name, 0, 1024);
            var values = new ArrayList<String>();
            var seen = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var value = text(elements.get(index), pointer + "/" + index, name + "[" + index + "]",
                        DescriptorReader.MAX_STRING);
                if (unique && !seen.add(value)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer + "/" + index,
                            "the value '%s' occurs twice".formatted(value));
                }
                values.add(value);
            }
            return values;
        }

        private void object(JsonNode node, String pointer, String name, Set<String> required, Set<String> allowed) {
            if (!node.isObject()) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'%s' is a JSON object".formatted(name));
            }
            for (var member : node.members().keySet()) {
                if (!allowed.contains(member)) {
                    throw DomainDescriptorRefusal.invalid(document, pointer(pointer, member),
                            "'%s' declares no member '%s'".formatted(name, member));
                }
            }
            for (var member : new TreeSet<>(required)) {
                if (node.member(member).isEmpty()) {
                    throw DomainDescriptorRefusal.invalid(document, pointer(pointer, member),
                            "'%s' requires '%s'".formatted(name, member));
                }
            }
        }

        private void requireMembers(JsonNode node, String pointer, Set<String> required) {
            for (var member : new TreeSet<>(required)) {
                if (node.member(member).isEmpty()) {
                    throw DomainDescriptorRefusal.invalid(document, pointer(pointer, member),
                            "the document requires '%s'".formatted(member));
                }
            }
        }

        private JsonNode required(JsonNode node, String pointer, String name) {
            return node.member(name).orElseThrow(() -> DomainDescriptorRefusal.invalid(document, pointer(pointer, name),
                    "the document requires '%s'".formatted(name)));
        }

        private Optional<JsonNode> optional(JsonNode node, String name) {
            return node.member(name);
        }

        private List<JsonNode> array(JsonNode node, String pointer, String name, int min, int max) {
            if (!node.isArray()) {
                throw DomainDescriptorRefusal.invalid(document, pointer,
                        "'%s' is a JSON array".formatted(name));
            }
            var elements = node.elements();
            if (elements.size() < min || elements.size() > max) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'%s' holds %d values, outside %d..%d"
                        .formatted(name, elements.size(), min, max));
            }
            return elements;
        }

        private String text(JsonNode node, String pointer, String name, int max) {
            var value = node.text().orElseThrow(() -> DomainDescriptorRefusal.invalid(document, pointer,
                    "'%s' is a JSON string".formatted(name)));
            var characters = value.codePointCount(0, value.length());
            if (characters > max) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'%s' has %d characters, more than %d"
                        .formatted(name, characters, max));
            }
            return value;
        }

        private int integer(JsonNode node, String pointer, String name, int min, int max) {
            var value = integralValue(node, pointer, name);
            if (value < min || value > max) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'%s' is %d, outside %d..%d"
                        .formatted(name, value, min, max));
            }
            return Math.toIntExact(value);
        }

        private long integralValue(JsonNode node, String pointer, String name) {
            var integer = node.integerValue();
            if (integer.isPresent()) {
                return integer.getAsLong();
            }
            var decimal = node.decimalValue().orElseThrow(() -> DomainDescriptorRefusal.invalid(document, pointer,
                    "'%s' is a JSON integer".formatted(name)));
            if (decimal.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) < 0
                    || decimal.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'%s' is outside the range of a long"
                        .formatted(name));
            }
            try {
                return decimal.longValueExact();
            } catch (ArithmeticException _) {
                throw DomainDescriptorRefusal.invalid(document, pointer, "'%s' is not an integer".formatted(name));
            }
        }

        private boolean bool(JsonNode node, String pointer, String name) {
            return node.booleanValue().orElseThrow(() -> DomainDescriptorRefusal.invalid(document, pointer,
                    "'%s' is a JSON boolean".formatted(name)));
        }

        private String pointer(String parent, String name) {
            return DomainDescriptorRefusal.pointer(parent, name);
        }
    }
}
