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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link ShippedLabelsCheck} reports every label violation of a directory of descriptors and accepts the clean matched
 * control (Kits § Labels of the Shipped Skills; Domain Extensions § Kit Labels of the Shipped Skills and Technologies).
 */
@DisplayName("Shipped labels check")
class ShippedLabelsCheckTest {

    private static final Pattern SKILL_URI = Pattern.compile(
            "skill://pm/domain/[a-z0-9][a-z0-9-]*/[a-z0-9][a-z0-9-]*");

    private static Path fixtures() {
        try {
            return Path.of(ShippedLabelsCheckTest.class.getClassLoader().getResource("labels").toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException("The labels fixture directory resolves", e);
        }
    }

    private static List<ShippedLabelsCheck.Violation> check(Path directory) throws IOException {
        return ShippedLabelsCheck.check(directory, skillsIn(directory), Set.of());
    }

    private static Set<String> skillsIn(Path directory) throws IOException {
        var skills = new TreeSet<String>();
        try (var files = Files.list(directory)) {
            for (var file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                var matcher = SKILL_URI.matcher(Files.readString(file).replace("\\/", "/"));
                while (matcher.find()) {
                    skills.add(matcher.group());
                }
            }
        }
        return Set.copyOf(skills);
    }

    @Test
    @DisplayName("the clean descriptor alone reports no violation")
    void cleanDescriptorReportsNoViolation(@TempDir Path directory) throws Exception {
        Files.copy(fixtures().resolve("clean.json"), directory.resolve("clean.json"));

        var violations = check(directory);

        assertTrue(violations.isEmpty(), "The clean descriptor has no label violation: " + violations);
    }

    @Test
    @DisplayName("the fixture directory reports one violation per violating descriptor and none for the clean one")
    void fixtureDirectoryReportsEveryViolation() throws Exception {
        var violations = check(fixtures());
        var byDescriptor = new LinkedHashMap<String, Set<String>>();
        for (var violation : violations) {
            byDescriptor.computeIfAbsent(violation.descriptor(), key -> new TreeSet<>()).add(violation.rule());
        }
        var expected = Map.ofEntries(
                Map.entry("no-tech.json", Set.of(ShippedLabelsCheck.RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY)),
                Map.entry("kit-missing.json", Set.of(ShippedLabelsCheck.RULE_KIT_MISSING,
                        ShippedLabelsCheck.RULE_SHIPPED_NAME_DUPLICATE)),
                Map.entry("invalid.json", Set.of(ShippedLabelsCheck.RULE_DESCRIPTOR_INVALID)),
                Map.entry("no-provides.json", Set.of(ShippedLabelsCheck.RULE_PROVIDES_MISSING,
                        ShippedLabelsCheck.RULE_SHIPPED_NAME_DUPLICATE)),
                Map.entry("dup-provides.json", Set.of(ShippedLabelsCheck.RULE_PROVIDES_DUPLICATE,
                        ShippedLabelsCheck.RULE_SHIPPED_NAME_DUPLICATE)),
                Map.entry("bad-refines.json", Set.of(ShippedLabelsCheck.RULE_REFINES_UNKNOWN)),
                Map.entry("docs-testing.json", Set.of(ShippedLabelsCheck.RULE_DOCS_TESTING_ACTIVITY)),
                Map.entry("wrong-tech.json", Set.of(ShippedLabelsCheck.RULE_TECHNOLOGY_ECOSYSTEM,
                        ShippedLabelsCheck.RULE_SHIPPED_NAME_DUPLICATE)),
                Map.entry("no-rule.json", Set.of(ShippedLabelsCheck.RULE_TECHNOLOGY_DETECTION_RULE,
                        ShippedLabelsCheck.RULE_SHIPPED_NAME_DUPLICATE)));

        assertAll(
                () -> assertFalse(byDescriptor.containsKey("clean.json"),
                        "The clean descriptor reports no violation"),
                () -> assertEquals(expected, byDescriptor,
                        "Every violating descriptor reports its rule and no other: " + violations));
    }

    @Test
    @DisplayName("an optional-skill violation names the skill and the descriptor")
    void optionalSkillViolationNamesTheSkillAndDescriptor() throws Exception {
        var violations = check(fixtures()).stream()
                .filter(violation -> ShippedLabelsCheck.RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY.equals(violation.rule()))
                .toList();

        assertAll(
                () -> assertEquals(1, violations.size(), "One optional-skill violation is reported"),
                () -> assertEquals("no-tech.json", violations.getFirst().descriptor(),
                        "The violation names the descriptor"),
                () -> assertTrue(violations.getFirst().detail().contains("skill://pm/domain/no-tech/opt"),
                        "The violation names the skill"));
    }

    @Test
    @DisplayName("a clean descriptor with JSON-escaped skill URI slashes reports no violation")
    void escapedSkillUrisAreReadDecoded(@TempDir Path directory) throws Exception {
        var escaped = Files.readString(fixtures().resolve("clean.json")).replace("skill://", "skill:\\/\\/");
        Files.writeString(directory.resolve("clean.json"), escaped);

        var violations = check(directory);

        assertTrue(violations.isEmpty(), "The escaped clean descriptor has no violation: " + violations);
    }

    @Test
    @DisplayName("a technology parent outside the descriptor's ecosystem is reported")
    void technologyParentOutsideEcosystemIsReported(@TempDir Path directory) throws Exception {
        var wrongParent = Files.readString(fixtures().resolve("clean.json"))
                .replace("\"parent\": \"java\"", "\"parent\": \"docs\"");
        Files.writeString(directory.resolve("clean.json"), wrongParent);

        var violations = check(directory);

        assertTrue(violations.stream().anyMatch(violation -> ShippedLabelsCheck.RULE_TECHNOLOGY_ECOSYSTEM
                        .equals(violation.rule()) && violation.detail().contains("parent")),
                "The parent outside the ecosystem is reported: " + violations);
    }

    @Test
    @DisplayName("two descriptors declaring one technology in different ecosystems are reported")
    void conflictingTechnologyEcosystemsAreReported(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("clean.json"), Files.readString(fixtures().resolve("clean.json")));
        var conflicting = Files.readString(fixtures().resolve("clean.json"))
                .replace("\"domain_id\": \"clean\"", "\"domain_id\": \"clean-two\"")
                .replace("skill://pm/domain/clean/", "skill://pm/domain/clean-two/")
                .replace("\"ecosystem\": \"java\"", "\"ecosystem\": \"javascript\"")
                .replace("\"parent\": \"java\"", "\"parent\": \"javascript\"");
        Files.writeString(directory.resolve("clean-two.json"), conflicting);

        var violations = check(directory);

        assertTrue(violations.stream().anyMatch(violation -> ShippedLabelsCheck.RULE_TECHNOLOGY_ECOSYSTEM
                        .equals(violation.rule()) && violation.detail().contains("belongs to ecosystem")),
                "The conflicting technology ecosystem is reported: " + violations);
    }

    @Test
    @DisplayName("a skill technology that is not narrower than the descriptor's is reported")
    void skillTechnologyNotNarrowerThanDescriptorTechnologyIsReported(@TempDir Path directory) throws Exception {
        var other = Files.readString(fixtures().resolve("clean.json"))
                .replace("\"domain_id\": \"clean\"", "\"domain_id\": \"other\"")
                .replace("skill://pm/domain/clean/", "skill://pm/domain/other/")
                .replace("\"name\": \"label-demo\"", "\"name\": \"other-tech\"")
                .replace("\"technology\": \"label-demo\"", "\"technology\": \"other-tech\"")
                .replace("practice:base", "practice:other-base")
                .replace("practice:opt", "practice:other-opt")
                .replace("practice:test", "practice:other-test");
        Files.writeString(directory.resolve("other.json"), other);
        var clean = Files.readString(fixtures().resolve("clean.json"))
                .replace("\"core-base\": {\"technology\": \"label-demo\"",
                        "\"core-base\": {\"technology\": \"other-tech\"");
        Files.writeString(directory.resolve("clean.json"), clean);

        var violations = check(directory);

        assertTrue(violations.stream().anyMatch(violation -> ShippedLabelsCheck.RULE_TECHNOLOGY_ECOSYSTEM
                        .equals(violation.rule()) && "clean.json".equals(violation.descriptor())
                        && violation.detail().contains("narrower")),
                "The skill technology outside the descriptor is reported: " + violations);
    }

    @Test
    @DisplayName("matched control: a skill technology equal to the descriptor's is accepted")
    void skillTechnologyEqualToDescriptorTechnologyIsAccepted(@TempDir Path directory) throws Exception {
        Files.copy(fixtures().resolve("clean.json"), directory.resolve("clean.json"));

        var violations = check(directory);

        assertTrue(violations.isEmpty(), "A skill carrying the descriptor technology is clean: " + violations);
    }

    @Test
    @DisplayName("a short name shared by two domains is reported as shipped_name_duplicate")
    void sameShortNameInTwoDomainsIsReported(@TempDir Path directory) throws Exception {
        var base = Files.readString(fixtures().resolve("clean.json"));
        Files.writeString(directory.resolve("clean.json"), base);
        var two = base.replace("\"domain_id\": \"clean\"", "\"domain_id\": \"zz-clean\"")
                .replace("skill://pm/domain/clean/", "skill://pm/domain/zz-clean/")
                .replace("practice:base", "practice:two-base")
                .replace("practice:opt", "practice:two-opt")
                .replace("practice:test", "practice:two-test");
        Files.writeString(directory.resolve("zz-clean.json"), two);

        var duplicates = check(directory).stream()
                .filter(violation -> ShippedLabelsCheck.RULE_SHIPPED_NAME_DUPLICATE.equals(violation.rule()))
                .toList();

        assertAll("the duplicate plain names are reported",
                () -> assertEquals(3, duplicates.size(), "Each shared short name is one violation"),
                () -> assertTrue(duplicates.stream()
                                .allMatch(violation -> "zz-clean.json".equals(violation.descriptor())),
                        "The duplicate violations name the second descriptor"),
                () -> assertTrue(duplicates.stream().anyMatch(violation -> violation.detail().contains("core-base")),
                        "The duplicate violation names the shared short name"),
                () -> assertTrue(duplicates.stream().anyMatch(violation -> violation.detail().contains("clean.json")),
                        "The duplicate violation names the first descriptor"));
    }

    @Test
    @DisplayName("one skill listed by two descriptors is one shipped name and no duplicate")
    void skillListedByTwoDescriptorsIsNoDuplicate(@TempDir Path directory) throws Exception {
        writeListedByTwo(directory, "core-base");

        assertEquals(List.of(), check(directory), "both descriptors are valid and the shared skill is clean");
    }

    @Test
    @DisplayName("one skill listed by two descriptors with a name outside the grammar is reported once")
    void invalidNameListedByTwoDescriptorsIsReportedOnce(@TempDir Path directory) throws Exception {
        writeListedByTwo(directory, "1core");

        assertEquals(List.of("clean.json " + ShippedLabelsCheck.RULE_SHIPPED_NAME_NOT_AN_ID),
                check(directory).stream().map(violation -> violation.descriptor() + " " + violation.rule()).toList(),
                "the name is the one violation, at its first lister");
    }

    @Test
    @DisplayName("two skills with one short name inside one descriptor are a duplicate")
    void sameShortNameInsideOneDescriptorIsReported(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("clean.json"), Files.readString(fixtures().resolve("clean.json"))
                .replace("\"optionals\": [\"skill://pm/domain/clean/opt\"]",
                        "\"optionals\": [\"skill://pm/domain/clean/opt\", \"skill://pm/domain/other/opt\"]"));

        var duplicates = check(directory).stream()
                .filter(violation -> ShippedLabelsCheck.RULE_SHIPPED_NAME_DUPLICATE.equals(violation.rule()))
                .toList();

        assertAll("The two skills with one short name",
                () -> assertEquals(1, duplicates.size(), "the shared short name is one violation"),
                () -> assertTrue(duplicates.getFirst().detail().contains("skill://pm/domain/clean/opt")
                                && duplicates.getFirst().detail().contains("skill://pm/domain/other/opt"),
                        "the violation names both skills"));
    }

    /**
     * Writes the clean descriptor with its base skill under the given name, and a second valid descriptor with skills of
     * its own that lists that base skill as well.
     */
    private static void writeListedByTwo(Path directory, String name) throws IOException {
        var clean = Files.readString(fixtures().resolve("clean.json"));
        Files.writeString(directory.resolve("clean.json"), clean.replace("core-base", name));
        Files.writeString(directory.resolve("zz-clean.json"), clean
                .replace("\"domain_id\": \"clean\"", "\"domain_id\": \"zz-clean\"")
                .replace("skill://pm/domain/clean/", "skill://pm/domain/zz-clean/")
                .replace("core-base", "zz-base").replace("test-base", "zz-test")
                .replace("/opt\"", "/zz-opt\"").replace("\"opt\":", "\"zz-opt\":")
                .replace("practice:", "practice:zz-")
                .replace("\"defaults\": [\"skill://pm/domain/zz-clean/zz-base\"]",
                        "\"defaults\": [\"skill://pm/domain/zz-clean/zz-base\", \"skill://pm/domain/clean/%s\"]"
                                .formatted(name)));
    }

    @Test
    @DisplayName("matched control: distinct plain names in two domains are clean")
    void distinctShortNamesInTwoDomainsAreClean(@TempDir Path directory) throws Exception {
        var base = Files.readString(fixtures().resolve("clean.json"));
        Files.writeString(directory.resolve("clean.json"), base);
        var two = base.replace("\"domain_id\": \"clean\"", "\"domain_id\": \"zz-clean\"")
                .replace("skill://pm/domain/clean/", "skill://pm/domain/zz-clean/")
                .replace("core-base", "other-base")
                .replace("\"opt\":", "\"other-opt\":")
                .replace("/opt\"", "/other-opt\"")
                .replace("test-base", "other-test")
                .replace("practice:base", "practice:two-base")
                .replace("practice:opt", "practice:two-opt")
                .replace("practice:test", "practice:two-test");
        Files.writeString(directory.resolve("zz-clean.json"), two);

        var violations = check(directory);

        assertTrue(violations.isEmpty(), "Distinct plain names of two domains are clean");
    }

    @Test
    @DisplayName("a shipped plain name starting with a digit is reported")
    void shippedNameStartingWithDigitIsReported(@TempDir Path directory) throws Exception {
        var digit = Files.readString(fixtures().resolve("clean.json")).replace("core-base", "1core");
        Files.writeString(directory.resolve("clean.json"), digit);

        var violations = check(directory).stream()
                .filter(violation -> ShippedLabelsCheck.RULE_SHIPPED_NAME_NOT_AN_ID.equals(violation.rule()))
                .toList();

        assertAll("the digit-start plain name is reported",
                () -> assertEquals(1, violations.size(), "One not-an-id name is reported"),
                () -> assertEquals("clean.json", violations.getFirst().descriptor(),
                        "The violation names the descriptor"),
                () -> assertTrue(violations.getFirst().detail().contains("1core"),
                        "The violation names the skill plain name"));
    }

    @Test
    @DisplayName("a shipped plain name of 49 characters is reported")
    void shippedNameOfFortyNineCharactersIsReported(@TempDir Path directory) throws Exception {
        var tooLong = "a" + "b".repeat(48);
        var longName = Files.readString(fixtures().resolve("clean.json")).replace("core-base", tooLong);
        Files.writeString(directory.resolve("clean.json"), longName);

        var violations = check(directory).stream()
                .filter(violation -> ShippedLabelsCheck.RULE_SHIPPED_NAME_NOT_AN_ID.equals(violation.rule()))
                .toList();

        assertAll("the 49-character plain name is reported",
                () -> assertEquals(1, violations.size(), "One overlong name is reported"),
                () -> assertEquals("clean.json", violations.getFirst().descriptor(),
                        "The violation names the descriptor"),
                () -> assertTrue(violations.getFirst().detail().contains(tooLong),
                        "The violation names the overlong skill plain name"));
    }

    @Test
    @DisplayName("a technology descriptor refused for an empty rule list stays in the later label checks")
    void refusedTechnologyDescriptorStaysForLaterChecks(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("gate.json"), """
                {
                  "format_version": 1,
                  "domain_id": "gate",
                  "display_name": "Gate without detection rule",
                  "provides_file_globs": ["**/*.gate"],
                  "skills_by_profile": {
                    "core": {"defaults": ["skill://pm/domain/gate/gate-base"], "optionals": []}
                  },
                  "minimal_profiles": ["implementation", "module_testing", "integration_testing", "quality",
                    "security", "documentation"],
                  "applicability_rules": [],
                  "kit": {
                    "ecosystem": "java",
                    "technology": {"name": "shared-tech", "parent": "java", "concerns": []},
                    "skills": {"gate-base": {"provides": "practice:gate-base"}}
                  }
                }
                """);
        Files.writeString(directory.resolve("user.json"), """
                {
                  "format_version": 1,
                  "domain_id": "user",
                  "display_name": "User of the shared technology",
                  "provides_file_globs": ["**/*.user"],
                  "skills_by_profile": {
                    "core": {"defaults": ["skill://pm/domain/user/user-base"], "optionals": []}
                  },
                  "minimal_profiles": ["implementation", "module_testing", "integration_testing", "quality",
                    "security", "documentation"],
                  "applicability_rules": [],
                  "kit": {
                    "ecosystem": "java",
                    "skills": {"user-base": {"technology": "shared-tech", "provides": "practice:user-base"}}
                  }
                }
                """);

        var violations = check(directory);
        var user = violations.stream().filter(violation -> "user.json".equals(violation.descriptor())).toList();

        assertAll(
                () -> assertTrue(violations.stream().anyMatch(violation -> "gate.json".equals(violation.descriptor())
                                && ShippedLabelsCheck.RULE_TECHNOLOGY_DETECTION_RULE.equals(violation.rule())),
                        "The refused descriptor reports its missing detection rule"),
                () -> assertTrue(user.isEmpty(),
                        "The refused technology prevents cascading violations"));
    }

    @Test
    @DisplayName("a violated rule is classified by the typed refusal reason, not its detail")
    void ruleClassificationUsesTheTypedReason() {
        var optional = DomainDescriptorRefusal.invalid("x.json", "/opt",
                DomainDescriptorRefusal.Reason.OPTIONAL_SKILL_WITHOUT_TECHNOLOGY, "renamed detail");
        var detection = DomainDescriptorRefusal.invalid("x.json", "/rules",
                DomainDescriptorRefusal.Reason.TECHNOLOGY_DETECTION_RULE, "renamed detail");

        assertAll(
                () -> assertEquals(ShippedLabelsCheck.RULE_OPTIONAL_SKILL_WITHOUT_TECHNOLOGY,
                        ShippedLabelsCheck.ruleOf(optional), "The optional-skill reason maps to its rule"),
                () -> assertEquals(ShippedLabelsCheck.RULE_TECHNOLOGY_DETECTION_RULE,
                        ShippedLabelsCheck.ruleOf(detection), "The detection reason maps to its rule"));
    }

    @Test
    @DisplayName("the registries come from the caller, not from the descriptors under check")
    void registriesComeFromTheCaller(@TempDir Path directory) throws Exception {
        Files.copy(fixtures().resolve("clean.json"), directory.resolve("clean.json"));

        var withoutRegistries = ShippedLabelsCheck.check(directory, Set.of(), Set.of());
        var withRegistries = check(directory);

        assertAll(
                () -> assertTrue(withoutRegistries.stream().anyMatch(violation -> "clean.json"
                                .equals(violation.descriptor()) && violation.detail().contains("unknown implementation")),
                        "An absent skill registry reports the unknown skill: " + withoutRegistries),
                () -> assertTrue(withRegistries.isEmpty(),
                        "The caller's registries validate the descriptor: " + withRegistries));
    }
}
