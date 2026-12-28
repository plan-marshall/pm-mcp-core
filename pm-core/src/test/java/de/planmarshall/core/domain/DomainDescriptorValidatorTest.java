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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.domain.DomainDescriptorRefusal.Outcome;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link DomainDescriptorValidator} is hand-written over the streaming reader {@link DescriptorReader}, like
 * {@code ProfileValidator}: each fixture shape of the closed schema validates, and an unknown member, an unknown axis
 * value, an unparsable document, a {@code domain_id} that is not its file, a profile that is listed and minimal, an
 * unknown or cyclic {@code additive_to}, a duplicate skill and a technique with diverging preconditions each refuse the
 * descriptor with the key and the file, never partially applied (Domain Extensions § Declarative Domain Descriptor
 * Schema; Core Architectural Invariants; Core Domain Developer Guide).
 * <p>
 * The fixture documents are golden files written for the test, and the member names, the enumeration values and the
 * skill URI grammar are the wire format; the mutations below are the contract of the refusal cases.
 * <p>
 * Every literal of this class is the contract: the descriptor documents and their mutations, the domain ids and the
 * file names that carry them (a descriptor file is named {@code <domain_id>.json}), the keys, pointers and reasons of
 * a refusal. Generated are the values without meaning: the name of a file that is refused before its domain id is
 * read or for not being {@code java.json}, and the domain ids and display names of the descriptors built in memory.
 */
@EnableGeneratorController
@DisplayName("Domain descriptor validation")
class DomainDescriptorValidatorTest {

    private static final String JAVA = "domains/java.json";
    private static final String JAVA_CUI = "domains/java-cui.json";
    private static final String FULL = "domains/full.json";
    private static final String DOCUMENTATION = "domains/documentation.json";

    static final DomainDescriptorRegistries REGISTRIES = DomainDescriptorRegistries.compiled(
            Set.of("skill://pm/domain/java/1cdi",
                    "skill://pm/domain/java/java-core", "skill://pm/domain/java/java-lombok",
                    "skill://pm/domain/java/java-cdi", "skill://pm/domain/java/junit-core",
                    "skill://pm/domain/java/javadoc", "skill://pm/domain/java-cui/cui-logging",
                    "skill://pm/domain/java-cui/cui-java", "skill://pm/domain/java-cui/cui-http-testing",
                    "skill://pm/domain/documentation/doc-core", "skill://pm/domain/documentation/asciidoc",
                    "skill://pm/domain/documentation/narrative-styles", "skill://pm/domain/full/core",
                    "skill://pm/domain/full/implementation", "skill://pm/domain/full/module-testing",
                    "skill://pm/domain/full/lint", "skill://pm/domain/empty-profile/impl",
                    "skill://pm/domain/empty-profile/test", "skill://pm/domain/missing-member/impl",
                    "skill://pm/domain/missing-member/test", "skill://pm/domain/techniques/impl",
                    "skill://pm/domain/techniques/test"),
            Set.of("java", "javascript", "python"));

    private static String fixture(String resource) {
        return SchemaResource.text(resource);
    }

    private static DomainDescriptor validate(String document, String fileName) {
        return DomainDescriptorValidator.validate(document.getBytes(UTF_8), fileName, REGISTRIES);
    }

    private static String mutated(String resource, String from, String to) {
        var text = fixture(resource).replace("\r\n", "\n");
        assertTrue(text.contains(from), "The fixture carries the mutated text");
        return text.replace(from, to);
    }

    private static String word() {
        return CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private static String anyFileName() {
        return "f" + word() + ".json";
    }

    private static DomainDescriptorRefusal refused(String document, String fileName) {
        return assertThrows(DomainDescriptorRefusal.class, () -> validate(document, fileName),
                "The descriptor is refused as a whole");
    }

    private static void assertRefused(DomainDescriptorRefusal refusal, String fileName, String key, Outcome outcome) {
        assertAll(
                () -> assertEquals(outcome, refusal.outcome(), "The refusal carries the expected outcome"),
                () -> assertTrue(refusal.getMessage().contains(fileName), "The refusal names the file"),
                () -> assertTrue(refusal.getMessage().contains(key), "The refusal names the key"),
                () -> assertTrue(refusal.pointer().contains("/" + key), "The refusal points at the key"));
    }

    @Nested
    @DisplayName("accepted shapes")
    class Accepted {

        @Test
        @DisplayName("a standalone descriptor validates into its members")
        void standaloneDescriptorValidates() {
            var descriptor = validate(fixture(JAVA), "java.json");

            assertAll(
                    () -> assertEquals(1, descriptor.formatVersion(), "The format version is the schema's"),
                    () -> assertEquals("java", descriptor.domainId(), "The domain id is the file's"),
                    () -> assertEquals("Java", descriptor.displayName(), "The display name is the descriptor's"),
                    () -> assertTrue(descriptor.parentDomain().isEmpty(), "A standalone domain has no parent"),
                    () -> assertFalse(descriptor.alwaysOn(), "The declared flag is false"),
                    () -> assertEquals(List.of("**/*.java", "pom.xml", "build.gradle"),
                            descriptor.providesFileGlobs(), "The detection globs keep their order"),
                    () -> assertEquals(Set.of(ActivatableProfile.INTEGRATION_TESTING, ActivatableProfile.QUALITY,
                            ActivatableProfile.SECURITY), descriptor.minimalProfiles(), "The minimal profiles are the declared ones"),
                    () -> assertEquals(2, descriptor.applicabilityRules().size(), "Both rules are carried"),
                    () -> assertTrue(descriptor.triageSkillUri().isEmpty(), "No triage skill is declared"));
        }

        @Test
        @DisplayName("the core profile carries its skill lists")
        void coreProfileIsParsed() {
            var descriptor = validate(fixture(JAVA), "java.json");
            var core = descriptor.coreSkills().orElse(ProfileSkills.empty());
            var implementation = descriptor.profileSkills(ActivatableProfile.IMPLEMENTATION).orElse(ProfileSkills.empty());

            assertAll(
                    () -> assertEquals(List.of("skill://pm/domain/java/java-core"), core.defaults(),
                            "The core defaults are the descriptor's"),
                    () -> assertEquals(List.of("skill://pm/domain/java/java-lombok"), implementation.defaults(),
                            "The profile defaults are the descriptor's"),
                    () -> assertEquals(List.of("skill://pm/domain/java/java-cdi"), implementation.optionals(),
                            "The profile optionals are the descriptor's"));
        }

        @Test
        @DisplayName("every declared member is carried by the record")
        void everyMemberIsCarried() {
            var descriptor = validate(fixture(FULL), "full.json");

            assertAll(
                    () -> assertTrue(descriptor.alwaysOn(), "The always-on flag is carried"),
                    () -> assertEquals("skill://pm/triage/full", descriptor.triageSkillUri().orElse(""),
                            "The triage skill is carried"),
                    () -> assertEquals(ArchGateEngine.ARCHUNIT,
                            descriptor.archGateDeclaration().orElseThrow().engine(), "The gate engine is carried"),
                    () -> assertEquals(1, descriptor.techniquePreconditions().size(), "The precondition is carried"),
                    () -> assertEquals(Set.of("markdown", "lsp"), descriptor.edgeResolvers(),
                            "The resolver ids are carried"),
                    () -> assertEquals(1, descriptor.claimPaths().size(), "The path claim is carried"),
                    () -> assertEquals(Set.of("asciidoc.validate"), descriptor.domainVerbs(),
                            "The domain verb is carried"));
        }

        @Test
        @DisplayName("a documentation-only descriptor declares its minimal profiles")
        void documentationShapeValidates() {
            var descriptor = validate(fixture(DOCUMENTATION), "documentation.json");

            assertAll(
                    () -> assertTrue(descriptor.declaresMinimal(ActivatableProfile.IMPLEMENTATION),
                            "The implementation profile is minimal"),
                    () -> assertTrue(descriptor.profileSkills(ActivatableProfile.DOCUMENTATION).isPresent(),
                            "The documentation profile is listed"));
        }

        @Test
        @DisplayName("a descriptor whose empty when matches every module validates")
        void emptyWhenValidates() {
            var descriptor = validate(fixture(FULL), "full.json");

            assertTrue(descriptor.applicabilityRules().getFirst().when().isEmpty(),
                    "The empty when carries no predicate");
        }

        @Test
        @DisplayName("an integral decimal format version is accepted")
        void integralDecimalFormatVersionAccepted() {
            var descriptor = validate(mutated(JAVA, "\"format_version\": 1", "\"format_version\": 1.0"), "java.json");

            assertEquals(1, descriptor.formatVersion(), "An integral decimal is the format version");
        }

        @Test
        @DisplayName("a display name of emoji code points is counted as characters")
        void emojiDisplayNameAccepted() {
            var name = "😀".repeat(41);
            var document = mutated(JAVA, "\"display_name\": \"Java\"", "\"display_name\": \"" + name + "\"");
            var descriptor = validate(document, "java.json");

            assertEquals(name, descriptor.displayName(), "The code points are the schema's characters");
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an unknown key is refused with its name")
        void unknownKeyRefused() {
            var document = mutated(JAVA, "\"format_version\": 1,",
                    "\"config_defaults\": {}," + System.lineSeparator() + "  \"format_version\": 1,");

            assertRefused(refused(document, "java.json"), "java.json", "config_defaults", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("an unknown build-system axis is refused with its name")
        void unknownBuildSystemRefused() {
            var document = mutated(JAVA, "\"build_system\": \"maven\"", "\"build_system\": \"ant\"");

            assertRefused(refused(document, "java.json"), "java.json", "build_system",
                    Outcome.UNKNOWN_IMPLEMENTATION);
        }

        @Test
        @DisplayName("an unknown resolver id is refused with its name")
        void unknownResolverIdRefused() {
            var document = mutated(FULL, "\"markdown\"", "\"klingon\"");

            assertRefused(refused(document, "full.json"), "full.json", "edge_resolvers",
                    Outcome.UNKNOWN_IMPLEMENTATION);
        }

        @Test
        @DisplayName("an empty when predicate is refused")
        void emptyPredicateRefused() {
            var document = mutated(JAVA, "\"build_system\": \"maven\"", "\"dependency_contains\": \"\"");

            assertRefused(refused(document, "java.json"), "java.json", "dependency_contains",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a blank claim component is refused with the claim's pointer")
        void blankClaimComponentRefused() {
            var document = mutated(FULL, "\"path_prefix\": \"docs/\"", "\"path_prefix\": \"\"");

            assertRefused(refused(document, "full.json"), "full.json", "claim_paths", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a duplicate rule id is refused")
        void duplicateRuleIdRefused() {
            var document = mutated(JAVA, "\"rule_id\": \"gradle-module\"", "\"rule_id\": \"maven-module\"");

            assertRefused(refused(document, "java.json"), "java.json", "rule_id", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("core is not an activatable profile")
        void coreIsNotActivatable() {
            var document = mutated(JAVA, "\"minimal_profiles\": [\"integration_testing\"",
                    "\"minimal_profiles\": [\"core\", \"integration_testing\"");

            assertRefused(refused(document, "java.json"), "java.json", "minimal_profiles", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("an unparsable document is refused as unreadable")
        void unparsableRefused() {
            var fileName = anyFileName();
            var refusal = refused("{\"format_version\": 1", fileName);

            assertAll(
                    () -> assertEquals(Outcome.DESCRIPTOR_UNREADABLE, refusal.outcome(),
                            "The document is not readable as JSON"),
                    () -> assertTrue(refusal.getMessage().contains(fileName), "The refusal names the file"));
        }

        @Test
        @DisplayName("a domain id that is not the file's name is refused")
        void domainIdMismatchRefused() {
            var otherFileName = anyFileName();

            assertRefused(refused(fixture(JAVA), otherFileName), otherFileName, "domain_id",
                    Outcome.DESCRIPTOR_UNRESOLVED);
        }

        @Test
        @DisplayName("a profile that is listed and minimal is refused")
        void profileListedAndMinimalRefused() {
            var document = mutated(JAVA, "\"minimal_profiles\": [\"integration_testing\"",
                    "\"minimal_profiles\": [\"implementation\", \"integration_testing\"");

            assertRefused(refused(document, "java.json"), "java.json", "minimal_profiles", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a profile the schema does not admit is refused")
        void unknownProfileKeyRefused() {
            var document = mutated(JAVA, "\"module_testing\": {", "\"module_testing_disabled\": {");

            assertRefused(refused(document, "java.json"), "java.json", "module_testing_disabled",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a profile that is neither listed nor minimal is refused")
        void profileNeitherListedNorMinimalRefused() {
            var document = mutated(FULL, """
                        "module_testing": {
                          "defaults": ["skill://pm/domain/full/module-testing"],
                          "optionals": []
                        },
                    """, "");

            assertRefused(refused(document, "full.json"), "full.json", "skills_by_profile",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a listed profile without a skill is refused")
        void emptyProfileRefused() {
            var document = """
                    {
                      "format_version": 1,
                      "domain_id": "empty-profile",
                      "display_name": "Empty profile",
                      "provides_file_globs": [],
                      "skills_by_profile": {
                        "implementation": {"defaults": ["skill://pm/domain/empty-profile/impl"], "optionals": []},
                        "module_testing": {"defaults": ["skill://pm/domain/empty-profile/test"], "optionals": []},
                        "documentation": {"defaults": [], "optionals": []}
                      },
                      "minimal_profiles": ["integration_testing", "quality", "security"],
                      "applicability_rules": []
                    }
                    """;

            assertRefused(refused(document, "empty-profile.json"), "empty-profile.json", "skills_by_profile",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a duplicate skill in one profile is refused")
        void duplicateSkillRefused() {
            var document = mutated(JAVA, "\"defaults\": [\"skill://pm/domain/java/java-core\"]",
                    "\"defaults\": [\"skill://pm/domain/java/java-core\", \"skill://pm/domain/java/java-core\"]");

            assertRefused(refused(document, "java.json"), "java.json", "defaults", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a skill URI outside the grammar is refused")
        void foreignSkillRefused() {
            var document = mutated(JAVA, "skill://pm/domain/java/java-core", "skill://pm/core/java-core");

            assertRefused(refused(document, "java.json"), "java.json", "defaults", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a missing required member is refused")
        void missingRequiredMemberRefused() {
            var document = """
                    {"format_version": 1, "domain_id": "missing-member", "display_name": "Missing member",
                     "provides_file_globs": [],
                     "skills_by_profile": {
                       "implementation": {"defaults": ["skill://pm/domain/missing-member/impl"], "optionals": []},
                       "module_testing": {"defaults": ["skill://pm/domain/missing-member/test"], "optionals": []}},
                     "minimal_profiles": ["integration_testing", "quality", "security", "documentation"]}
                    """;

            assertRefused(refused(document, "missing-member.json"), "missing-member.json", "applicability_rules",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a format version other than one is refused")
        void foreignFormatVersionRefused() {
            assertRefused(refused(mutated(JAVA, "\"format_version\": 1", "\"format_version\": 2"), "java.json"),
                    "java.json", "format_version", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a fractional format version is refused")
        void fractionalFormatVersionRefused() {
            assertRefused(refused(mutated(JAVA, "\"format_version\": 1", "\"format_version\": 1.5"), "java.json"),
                    "java.json", "format_version", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a blank display name is refused")
        void blankDisplayNameRefused() {
            var document = mutated(JAVA, "\"display_name\": \"Java\"", "\"display_name\": \"   \"");

            assertRefused(refused(document, "java.json"), "java.json", "display_name",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a document beyond the reader's size is unreadable")
        void oversizedDocumentUnreadable() {
            var document = "{\"display_name\": \"" + "x".repeat(70_000) + "\"}";

            assertEquals(Outcome.DESCRIPTOR_UNREADABLE, refused(document, anyFileName()).outcome(),
                    "The size bound is a reader failure");
        }

        @Test
        @DisplayName("an empty document is unreadable")
        void emptyDocumentUnreadable() {
            assertEquals(Outcome.DESCRIPTOR_UNREADABLE, refused("", anyFileName()).outcome(),
                    "An empty document is not JSON");
        }

        @Test
        @DisplayName("a nested depth bound names its pointer")
        void nestedDepthBoundCarriesItsPointer() {
            var depth = 17;
            var document = "{\"a\":".repeat(depth) + "1" + "}".repeat(depth);
            var refusal = refused(document, anyFileName());

            assertAll(
                    () -> assertEquals(Outcome.DESCRIPTOR_UNREADABLE, refusal.outcome(),
                            "The depth bound is a reader failure"),
                    () -> assertTrue(refusal.pointer().startsWith("/a"), "The nested bound names its pointer"));
        }

        @Test
        @DisplayName("a domain id in two files is refused")
        void duplicateDomainIdRefused() {
            var documents = new LinkedHashMap<String, byte[]>();
            documents.put("java.json", fixture(JAVA).getBytes(UTF_8));
            documents.put("x/java.json", fixture(JAVA).getBytes(UTF_8));

            var refusal = assertThrows(DomainDescriptorRefusal.class,
                    () -> DomainDescriptors.validateAll(documents, REGISTRIES), "The duplicate id is refused");
            assertRefused(refusal, "x/java.json", "domain_id", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a decimal of an unbounded scale is refused without expansion")
        void unboundedScaleDecimalRefused() {
            var root = DescriptorReader.parse(fixture(FULL).getBytes(UTF_8), "full.json");
            var members = new LinkedHashMap<>(root.members());
            members.put("format_version", JsonNode.decimal(new BigDecimal("1E+2147483647")));
            var document = JsonNode.object(members);

            var refusal = assertThrows(DomainDescriptorRefusal.class,
                    () -> DomainDescriptorValidator.validate(document, "full.json", REGISTRIES),
                    "The unbounded scale is refused");
            assertRefused(refusal, "full.json", "format_version", Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a chain that reaches an absent grandparent is refused")
        void absentGrandparentRefused() {
            var documents = new LinkedHashMap<String, byte[]>();
            documents.put("java.json", mutated(JAVA, "\"domain_id\": \"java\",",
                    "\"domain_id\": \"java\"," + System.lineSeparator() + "  \"additive_to\": \"java-cui\",")
                    .getBytes(UTF_8));
            documents.put("java-cui.json", mutated(JAVA_CUI, "\"additive_to\": \"java\"",
                    "\"additive_to\": \"zz\"").getBytes(UTF_8));

            var refusal = assertThrows(DomainDescriptorRefusal.class,
                    () -> DomainDescriptors.validateAll(documents, REGISTRIES),
                    "The absent grandparent is refused");
            assertAll(
                    () -> assertEquals(Outcome.DESCRIPTOR_UNRESOLVED, refusal.outcome(),
                            "The absent grandparent is an unresolved identity"),
                    () -> assertTrue(refusal.getMessage().contains("java-cui.json"),
                            "The refusal names the file that carries the link"),
                    () -> assertTrue(refusal.getMessage().contains("zz"), "The refusal names the absent domain"));
        }

        @Test
        @DisplayName("an arch gate outside the closed values is refused")
        void foreignArchGateRefused() {
            assertRefused(refused(mutated(FULL, "\"canonical_verb\": \"arch-gate\"",
                    "\"canonical_verb\": \"lint-gate\""), "full.json"), "full.json", "arch_gate",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("a technique with diverging preconditions is refused")
        void divergingTechniqueRefused() {
            var document = """
                    {
                      "format_version": 1,
                      "domain_id": "techniques",
                      "display_name": "Techniques",
                      "provides_file_globs": [],
                      "skills_by_profile": {
                        "implementation": {"defaults": ["skill://pm/domain/techniques/impl"], "optionals": []},
                        "module_testing": {"defaults": ["skill://pm/domain/techniques/test"], "optionals": []}
                      },
                      "minimal_profiles": ["integration_testing", "quality", "security", "documentation"],
                      "applicability_rules": [],
                      "technique_preconditions": [
                        {"skill": "skill://pm/domain/techniques/impl", "section": "a",
                         "technique": "property-based", "when": {"build_system": "maven"}},
                        {"skill": "skill://pm/domain/techniques/impl", "section": "b",
                         "technique": "property-based", "when": {"build_system": "gradle"}}
                      ]
                    }
                    """;

            assertRefused(refused(document, "techniques.json"), "techniques.json", "technique_preconditions",
                    Outcome.DESCRIPTOR_INVALID);
        }

        @Test
        @DisplayName("an unknown additive parent is refused by the set")
        void unknownParentRefused() {
            var document = mutated(JAVA_CUI, "\"additive_to\": \"java\"", "\"additive_to\": \"kotlin\"");
            var documents = new LinkedHashMap<String, byte[]>();
            documents.put("java-cui.json", document.getBytes(UTF_8));

            var refusal = assertThrows(DomainDescriptorRefusal.class,
                    () -> DomainDescriptors.validateAll(documents, REGISTRIES),
                    "The descriptor set is refused");
            assertRefused(refusal, "java-cui.json", "additive_to", Outcome.DESCRIPTOR_UNRESOLVED);
        }

        @Test
        @DisplayName("an additive cycle is refused by the set")
        void additiveCycleRefused() {
            var documents = new LinkedHashMap<String, byte[]>();
            documents.put("java.json", mutated(JAVA, "\"domain_id\": \"java\",",
                    "\"domain_id\": \"java\"," + System.lineSeparator() + "  \"additive_to\": \"java-cui\",")
                    .getBytes(UTF_8));
            documents.put("java-cui.json", fixture(JAVA_CUI).getBytes(UTF_8));

            var refusal = assertThrows(DomainDescriptorRefusal.class,
                    () -> DomainDescriptors.validateAll(documents, REGISTRIES), "The cycle is refused");
            assertAll(
                    () -> assertEquals(Outcome.DESCRIPTOR_UNRESOLVED, refusal.outcome(),
                            "The cycle is an unresolved identity"),
                    () -> assertTrue(refusal.getMessage().contains("java-cui.json"),
                            "The refusal names a file on the cycle"),
                    () -> assertTrue(refusal.getMessage().contains("additive_to"), "The refusal names the link"),
                    () -> assertTrue(refusal.getMessage().contains("cycles"), "The refusal names the cycle"));
        }

        @Test
        @DisplayName("a valid set validates into its domains")
        void validSetValidates() {
            var documents = new LinkedHashMap<String, byte[]>();
            documents.put("java.json", fixture(JAVA).getBytes(UTF_8));
            documents.put("java-cui.json", fixture(JAVA_CUI).getBytes(UTF_8));

            var descriptors = DomainDescriptors.validateAll(documents, REGISTRIES);

            assertAll(
                    () -> assertEquals(Set.of("java", "java-cui"), descriptors.keySet(),
                            "Both domains are validated"),
                    () -> assertEquals("java", descriptors.get("java-cui").additiveTo(),
                            "The additive link is resolved"));
        }
    }

    @Test
    @DisplayName("a descriptor tree validates through the typed entry point")
    void treeEntryPointValidates() {
        var descriptor = DomainDescriptorValidator.validate(
                DescriptorReader.parse(fixture(FULL).getBytes(UTF_8), "full.json"), "full.json", REGISTRIES);

        assertEquals("full", descriptor.domainId(), "The tree entry point reads the same descriptor");
    }

    @Test
    @DisplayName("a descriptor with enabled false and kit members validates and is switched off")
    void enabledFalseWithKitMembersValidates() {
        var document = """
                {
                  "format_version": 1,
                  "domain_id": "java",
                  "display_name": "Catalogue demo",
                  "enabled": false,
                  "provides_file_globs": ["**/*.demo"],
                  "language_servers": ["java"],
                  "skills_by_profile": {
                    "implementation": {"defaults": ["skill://pm/domain/java/java-core"], "optionals": []},
                    "module_testing": {"defaults": ["skill://pm/domain/java/junit-core"], "optionals": []}
                  },
                  "minimal_profiles": ["integration_testing", "quality", "security", "documentation"],
                  "applicability_rules": [
                    {"rule_id": "demo", "when": {}, "activate_profiles": ["implementation"]}
                  ],
                  "kit": {
                    "ecosystem": "java",
                    "technology": {"name": "java-cui", "parent": "java", "concerns": ["ui"]},
                    "skills": {
                      "java-core": {"concerns": ["core"], "technology": "java", "use": "reference",
                        "refines": "practice:base", "provides": "practice:java-core"}
                    }
                  }
                }
                """;

        var descriptor = validate(document, "java.json");

        assertAll(
                () -> assertFalse(descriptor.active(), "The descriptor is reported switched off"),
                () -> assertEquals(Set.of("java"), descriptor.languageServers(),
                        "The language-server id is carried"),
                () -> assertNotNull(descriptor.kit(), "The kit labels are carried"),
                () -> assertEquals("java", descriptor.kit().ecosystem(), "The ecosystem is carried"));
    }

    @Test
    @DisplayName("an unknown language-server id is refused as unknown_implementation")
    void unknownLanguageServerRefused() {
        var document = mutated(FULL, "\"domain_verbs\": [\"asciidoc.validate\"]",
                "\"domain_verbs\": [\"asciidoc.validate\"], \"language_servers\": [\"cobol\"]");

        assertRefused(refused(document, "full.json"), "full.json", "language_servers",
                Outcome.UNKNOWN_IMPLEMENTATION);
    }

    @Test
    @DisplayName("an unknown skill id is refused as unknown_implementation")
    void unknownSkillRefused() {
        var document = mutated(JAVA, "skill://pm/domain/java/java-core", "skill://pm/domain/java/unknown-skill");

        assertRefused(refused(document, "java.json"), "java.json", "skills_by_profile",
                Outcome.UNKNOWN_IMPLEMENTATION);
    }

    @Test
    @DisplayName("an unknown arch-gate engine is refused as unknown_implementation")
    void unknownArchGateEngineRefused() {
        var document = mutated(FULL, "\"engine\": \"archunit\"", "\"engine\": \"pmd\"");

        assertRefused(refused(document, "full.json"), "full.json", "arch_gate", Outcome.UNKNOWN_IMPLEMENTATION);
    }

    @Test
    @DisplayName("an unknown kit member is refused as an undeclared member")
    void unknownKitMemberRefused() {
        var document = mutated(FULL, "\"domain_verbs\": [\"asciidoc.validate\"]",
                "\"domain_verbs\": [\"asciidoc.validate\"], \"kit\": {\"ecosystem\": \"java\", \"extra\": true}");

        assertRefused(refused(document, "full.json"), "full.json", "kit", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a non-boolean enabled switch is refused")
    void nonBooleanEnabledRefused() {
        var document = mutated(FULL, "\"domain_verbs\": [\"asciidoc.validate\"]",
                "\"enabled\": \"yes\", \"domain_verbs\": [\"asciidoc.validate\"]");

        assertRefused(refused(document, "full.json"), "full.json", "enabled", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a language-server list member outside the grammar is refused")
    void malformedLanguageServerRefused() {
        var document = mutated(FULL, "\"domain_verbs\": [\"asciidoc.validate\"]",
                "\"domain_verbs\": [\"asciidoc.validate\"], \"language_servers\": [\"Bad!\"]");

        assertRefused(refused(document, "full.json"), "full.json", "language_servers",
                Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a duplicate language-server id is refused")
    void duplicateLanguageServerRefused() {
        var document = mutated(FULL, "\"domain_verbs\": [\"asciidoc.validate\"]",
                "\"domain_verbs\": [\"asciidoc.validate\"], \"language_servers\": [\"java\", \"java\"]");

        assertRefused(refused(document, "full.json"), "full.json", "language_servers",
                Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a kit without an ecosystem is refused")
    void kitWithoutEcosystemRefused() {
        var document = mutated(FULL, "\"ecosystem\": \"general\",", "");

        assertRefused(refused(document, "full.json"), "full.json", "ecosystem", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a kit with an unknown ecosystem is refused")
    void kitUnknownEcosystemRefused() {
        var document = mutated(FULL, "\"ecosystem\": \"general\"", "\"ecosystem\": \"cobol\"");

        assertRefused(refused(document, "full.json"), "full.json", "ecosystem", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a kit technology without its parent is refused")
    void kitTechnologyWithoutParentRefused() {
        var document = mutated(FULL, "\"kit\": {",
                "\"kit\": {\"technology\": {\"name\": \"demo\", \"concerns\": []},");

        assertRefused(refused(document, "full.json"), "full.json", "parent", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a kit skill with an unknown member is refused")
    void kitSkillUnknownMemberRefused() {
        var document = mutated(FULL, "\"lint\": {\"technology\": \"lint\"}",
                "\"lint\": {\"technology\": \"lint\", \"extra\": true}");

        assertRefused(refused(document, "full.json"), "full.json", "extra", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a kit skill with a use other than reference is refused")
    void kitSkillBadUseRefused() {
        var document = mutated(FULL, "\"lint\": {\"technology\": \"lint\"}",
                "\"lint\": {\"technology\": \"lint\", \"use\": \"create\"}");

        assertRefused(refused(document, "full.json"), "full.json", "use", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a kit skill with a malformed provides is refused")
    void kitSkillMalformedProvidesRefused() {
        var document = mutated(FULL, "\"lint\": {\"technology\": \"lint\"}",
                "\"lint\": {\"technology\": \"lint\", \"provides\": \"practice\"}");

        assertRefused(refused(document, "full.json"), "full.json", "provides", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("a kit skill with a malformed concern is refused")
    void kitSkillMalformedConcernRefused() {
        var document = mutated(FULL, "\"lint\": {\"technology\": \"lint\"}",
                "\"lint\": {\"technology\": \"lint\", \"concerns\": [\"Bad!\"]}");

        assertRefused(refused(document, "full.json"), "full.json", "concerns", Outcome.DESCRIPTOR_INVALID);
    }

    @Test
    @DisplayName("an arch-gate id the type cannot represent is refused without a null pointer")
    void handedArchGateEngineOutsideEnumRefused() {
        var registries = DomainDescriptorRegistries.builder()
                .skills(REGISTRIES.skills())
                .domainVerbs(REGISTRIES.domainVerbs())
                .edgeResolvers(REGISTRIES.edgeResolvers())
                .archGateEngines(Set.of("pmd"))
                .buildSystems(REGISTRIES.buildSystems())
                .languageServers(REGISTRIES.languageServers())
                .build();
        var document = mutated(FULL, "\"engine\": \"archunit\"", "\"engine\": \"pmd\"");
        var bytes = document.getBytes(UTF_8);

        var refusal = assertThrows(DomainDescriptorRefusal.class,
                () -> DomainDescriptorValidator.validate(bytes, "full.json", registries),
                "The unrepresentable arch-gate engine is refused");
        assertRefused(refusal, "full.json", "arch_gate", Outcome.UNKNOWN_IMPLEMENTATION);
    }

    @Test
    @DisplayName("a compiled arch-gate id outside the handed registry is refused")
    void handedArchGateRegistryWithoutCompiledEngineRefused() {
        var registries = DomainDescriptorRegistries.builder()
                .skills(REGISTRIES.skills())
                .domainVerbs(REGISTRIES.domainVerbs())
                .edgeResolvers(REGISTRIES.edgeResolvers())
                .archGateEngines(Set.of("pmd"))
                .buildSystems(REGISTRIES.buildSystems())
                .languageServers(REGISTRIES.languageServers())
                .build();

        var bytes = fixture(FULL).getBytes(UTF_8);
        var refusal = assertThrows(DomainDescriptorRefusal.class,
                () -> DomainDescriptorValidator.validate(bytes, "full.json", registries),
                "The arch-gate engine outside the handed registry is refused");
        assertRefused(refusal, "full.json", "arch_gate", Outcome.UNKNOWN_IMPLEMENTATION);
    }

    @Test
    @DisplayName("the marshall-plugin build system is accepted by the id grammar")
    void marshallPluginBuildSystemValidates() {
        var document = mutated(FULL, "\"build_system\": \"maven\"",
                "\"build_system\": \"marshall-plugin\"");

        var descriptor = validate(document, "full.json");

        assertEquals("marshall-plugin", descriptor.techniquePreconditions().getFirst().when().buildSystem(),
                "The marshall-plugin build system is carried");
    }

    @Test
    @DisplayName("an optional skill without any technology is refused naming the skill")
    void optionalSkillWithoutTechnologyRefused() {
        var document = mutated(JAVA, "\"java-cdi\": {\"technology\": \"java-cdi\"}", "\"java-cdi\": {}");

        var refusal = refused(document, "java.json");

        assertAll(
                () -> assertEquals(Outcome.DESCRIPTOR_INVALID, refusal.outcome(),
                        "The optional skill without technology is invalid"),
                () -> assertTrue(refusal.getMessage().contains("java.json"), "The refusal names the descriptor"),
                () -> assertTrue(refusal.getMessage().contains("skill://pm/domain/java/java-cdi"),
                        "The refusal names the optional skill"));
    }

    @Test
    @DisplayName("an optional skill promoted by a rule without any technology is refused")
    void promotedOptionalSkillWithoutTechnologyRefused() {
        var document = """
                {
                  "format_version": 1,
                  "domain_id": "promoted-opt",
                  "display_name": "Promoted optional",
                  "provides_file_globs": [],
                  "skills_by_profile": {
                    "implementation": {"defaults": ["skill://pm/domain/java/java-core"], "optionals": []},
                    "module_testing": {"defaults": ["skill://pm/domain/java/junit-core"], "optionals": []}
                  },
                  "minimal_profiles": ["integration_testing", "quality", "security", "documentation"],
                  "applicability_rules": [
                    {
                      "rule_id": "promote",
                      "when": {},
                      "activate_profiles": ["implementation"],
                      "promote_optional_skills_to_default": ["skill://pm/domain/java/java-cdi"]
                    }
                  ],
                  "kit": {"ecosystem": "java"}
                }
                """;

        var refusal = refused(document, "promoted-opt.json");

        assertAll(
                () -> assertEquals(Outcome.DESCRIPTOR_INVALID, refusal.outcome(),
                        "The promoted optional without technology is invalid"),
                () -> assertTrue(refusal.getMessage().contains("promoted-opt.json"),
                        "The refusal names the descriptor"),
                () -> assertTrue(refusal.getMessage().contains("skill://pm/domain/java/java-cdi"),
                        "The refusal names the promoted skill"));
    }

    @Test
    @DisplayName("an optional skill with a declared narrow technology validates")
    void optionalSkillWithDeclaredTechnologyValidates() {
        var descriptor = validate(fixture(JAVA), "java.json");

        assertEquals("java-cdi", descriptor.kit().skills().get("java-cdi").technology(),
                "The narrow technology of the optional skill is carried");
    }

    @Test
    @DisplayName("an optional skill of a technology descriptor validates")
    void optionalSkillOfTechnologyDescriptorValidates() {
        var descriptor = validate(fixture(JAVA_CUI), "java-cui.json");

        assertEquals("java-cui", descriptor.kit().technology().name(),
                "The technology descriptor's technology is carried");
    }

    @Test
    @DisplayName("a technology descriptor with no applicability rule is refused")
    void technologyDescriptorWithoutApplicabilityRuleRefused() {
        var document = fixture(JAVA_CUI).replaceAll("(?s)\"applicability_rules\": \\[.*?\\n  \\],",
                "\"applicability_rules\": [],");

        var refusal = refused(document, "java-cui.json");

        assertAll(
                () -> assertEquals(Outcome.DESCRIPTOR_INVALID, refusal.outcome(),
                        "The technology descriptor without detection rule is invalid"),
                () -> assertTrue(refusal.getMessage().contains("applicability_rules"),
                        "The refusal names the missing detection rule"));
    }

    @Test
    @DisplayName("matched control: a technology descriptor with an applicability rule validates")
    void technologyDescriptorWithApplicabilityRuleValidates() {
        var descriptor = validate(fixture(JAVA_CUI), "java-cui.json");

        assertEquals("java-cui", descriptor.kit().technology().name(),
                "The technology descriptor with its detection rule validates");
    }

    @Test
    @DisplayName("a skill short name starting with a digit can have a kit record")
    void skillShortNameStartingWithDigitHasRecord() {
        var document = mutated(JAVA, "skill://pm/domain/java/java-cdi", "skill://pm/domain/java/1cdi")
                .replace("\"java-cdi\": {\"technology\": \"java-cdi\"}",
                        "\"1cdi\": {\"technology\": \"java-cdi\"}");

        var descriptor = validate(document, "java.json");

        assertEquals("java-cdi", descriptor.kit().skills().get("1cdi").technology(),
                "The digit-leading short name carries its kit record");
    }

    private static DomainDescriptor.DomainDescriptorBuilder minimalBuilder() {
        return DomainDescriptor.builder()
                .formatVersion(1)
                .domainId("m" + word())
                .displayName(word())
                .alwaysOn(false)
                .providesFileGlobs(List.of())
                .skillsByProfile(Map.of())
                .minimalProfiles(Set.of())
                .applicabilityRules(List.of())
                .techniquePreconditions(List.of())
                .edgeResolvers(Set.of())
                .claimPaths(List.of())
                .domainVerbs(Set.of())
                .languageServers(Set.of());
    }

    @Test
    @DisplayName("the builder enables a descriptor by default as the validator does")
    void builderDefaultEnablesDescriptor() {
        var descriptor = minimalBuilder().build();

        assertTrue(descriptor.active(), "A builder user gets an enabled descriptor");
    }

    @Test
    @DisplayName("a disabled descriptor is switched off in the domain catalogue")
    void disabledDescriptorIsSwitchedOffInTheCatalogue() {
        var disabled = minimalBuilder().enabled(false).build();

        var catalogue = DomainCatalog.of(List.of(disabled));

        assertTrue(catalogue.domains().isEmpty(), "The disabled descriptor is not in the catalogue");
    }

    @Test
    @DisplayName("an orphan kit.skills entry whose short name another domain lists is refused")
    void orphanKitSkillSharingAnotherDomainsShortNameRefused() {
        var listed = mutated(JAVA, "\"defaults\": [\"skill://pm/domain/java/java-core\"]",
                "\"defaults\": [\"skill://pm/domain/java/java-core\", \"skill://pm/domain/full/core\"]");
        var document = listed.replace("\"java-cdi\": {\"technology\": \"java-cdi\"}",
                "\"java-cdi\": {\"technology\": \"java-cdi\"}, \"core\": {\"technology\": \"java-cdi\"}");

        var refusal = refused(document, "java.json");

        assertAll(
                () -> assertEquals(Outcome.DESCRIPTOR_INVALID, refusal.outcome(),
                        "The orphan kit skill record of another domain is invalid"),
                () -> assertEquals(DomainDescriptorRefusal.Reason.ORPHAN_KIT_SKILL, refusal.reason(),
                        "The refusal carries the orphan reason"),
                () -> assertTrue(refusal.getMessage().contains("core"),
                        "The refusal names the orphan kit skill record"));
    }

    @Test
    @DisplayName("two enabled descriptors of one id are refused as a duplicate, though one is the child of a disabled"
            + " parent and would be omitted")
    void duplicateIdWithDisabledParentIsRefused() {
        var parentId = "p" + word();
        var childId = "c" + word();
        var disabledParent = minimalBuilder().domainId(parentId).enabled(false).build();
        var child = minimalBuilder().domainId(childId).additiveTo(parentId).build();
        var standalone = minimalBuilder().domainId(childId).build();
        var descriptors = List.of(disabledParent, child, standalone);

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> DomainCatalog.of(descriptors),
                "The duplicate enabled id is refused before omission");

        assertTrue(refusal.getMessage().contains(childId), "The refusal names the duplicate id");
    }

    @Test
    @DisplayName("an enabled child of a disabled additive parent is switched off with it")
    void childOfDisabledParentIsSwitchedOff() {
        var parentId = "p" + word();
        var disabledParent = minimalBuilder().domainId(parentId).enabled(false).build();
        var child = minimalBuilder().domainId("c" + word()).additiveTo(parentId).build();

        var catalogue = DomainCatalog.of(List.of(disabledParent, child));

        assertTrue(catalogue.domains().isEmpty(), "The child is switched off with its disabled parent");
    }

    @Test
    @DisplayName("an orphan kit.skills entry is refused naming the entry")
    void orphanKitSkillEntryRefused() {
        var document = mutated(JAVA, "\"java-cdi\": {\"technology\": \"java-cdi\"}",
                "\"java-cdi\": {\"technology\": \"java-cdi\"}, \"ghost\": {\"technology\": \"java-cdi\"}");

        var refusal = refused(document, "java.json");

        assertAll(
                () -> assertEquals(Outcome.DESCRIPTOR_INVALID, refusal.outcome(),
                        "The orphan kit skill record is invalid"),
                () -> assertEquals(DomainDescriptorRefusal.Reason.ORPHAN_KIT_SKILL, refusal.reason(),
                        "The refusal carries the orphan reason"),
                () -> assertTrue(refusal.getMessage().contains("ghost"),
                        "The refusal names the orphan kit skill record"));
    }

    @Test
    @DisplayName("an empty document is refused at the same member on every run")
    void firstAbsentRequiredMemberIsTheSameOnEveryRun() {
        assertEquals("/applicability_rules", refused("{}", "java.json").pointer(),
                "the first absent member in order is named");
    }
}
