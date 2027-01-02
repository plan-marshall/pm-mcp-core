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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.buildsystem.BuildSystemRecordRefusal.Outcome;
import de.planmarshall.core.buildsystem.BuildSystemRecordValidator.Registries;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.store.ArgumentTemplateRules;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * {@link BuildSystemRecordValidator} keeps parity with the closed build-system record schema and refuses every rule
 * violation with its code and pointer (Domain Extensions § Catalogues as Data, Build Systems; § Validation).
 * <p>
 * The fixture document is a golden file written for the test, and the member names, the enumerations and the id
 * grammars are the wire format.
 */
@DisplayName("Build-system record validation")
class BuildSystemRecordValidatorTest {

    private static final String SCHEMA = "de/planmarshall/core/buildsystem/build-system-v1.schema.json";
    private static final String FIXTURE = "build-system.json";

    /**
     * The canonical build verbs, the contract: the table of Job Runtime § Canonical Build Verb Set
     * ({@code doc/specification/job-runtime/02-confinement-and-environment.adoc}), the server-only verbs
     * {@code prepare} and {@code mutation} among them.
     */
    private static final Set<String> SPECIFIED_VERBS = Set.of("prepare", "clean", "compile", "test-compile",
            "module-tests", "integration-tests", "e2e", "coverage", "mutation", "benchmark", "quality-gate",
            "arch-gate", "verify", "install", "clean-install", "package");

    private static final Registries REGISTRIES = new Registries(Set.of("maven", "gradle", "npm", "pyproject"),
            Set.of("maven", "gradle", "npm", "pyproject"),
            Set.of("jacoco", "cobertura", "lcov", "istanbul"),
            Set.of("pit-xml", "mutation-report-json"));

    private static String fixture() {
        return SchemaResource.text("buildsystem/" + FIXTURE);
    }

    private static BuildSystemRecord validate(String document) {
        return BuildSystemRecordValidator.validate(document.getBytes(UTF_8), FIXTURE, REGISTRIES);
    }

    private static String mutated(String from, String to) {
        var text = fixture();
        assertTrue(text.contains(from), "The fixture carries the mutated text");
        return text.replace(from, to);
    }

    private static BuildSystemRecordRefusal refused(String document) {
        return assertThrows(BuildSystemRecordRefusal.class, () -> validate(document),
                "The record is refused as a whole");
    }

    private static void assertRefused(BuildSystemRecordRefusal refusal, String key, Outcome outcome) {
        assertAll(
                () -> assertEquals(outcome, refusal.outcome(), "The refusal carries the expected outcome"),
                () -> assertTrue(refusal.getMessage().contains(FIXTURE), "The refusal names the file"),
                () -> assertTrue(refusal.getMessage().contains(key), "The refusal names the key"),
                () -> assertTrue(refusal.pointer().contains("/" + key), "The refusal points at the key"));
    }

    @Nested
    @DisplayName("accepted shapes")
    class Accepted {

        @Test
        @DisplayName("the clean fixture validates into its members")
        void cleanFixtureValidates() {
            var buildSystem = validate(mutated(",\n  \"enabled\": true", ""));

            assertAll(
                    () -> assertEquals("maven", buildSystem.buildSystemId(), "The build system id is the record's"),
                    () -> assertEquals("maven", buildSystem.servedDomain(), "The served domain is the record's"),
                    () -> assertEquals(1, buildSystem.classifyGlobs().size(), "The one glob is carried"),
                    () -> assertEquals(BuildMapRole.CONFIG, buildSystem.classifyGlobs().getFirst().role(),
                            "The glob role is carried"),
                    () -> assertEquals(BuildClass.VERIFY, buildSystem.classifyGlobs().getFirst().buildClass(),
                            "The glob build class is carried"),
                    () -> assertEquals(List.of("mvnw"), buildSystem.wrappers(), "The wrapper is carried"),
                    () -> assertEquals(Argv.of("verify"), buildSystem.canonicalTemplates().get("verify"),
                            "The literal template is carried"),
                    () -> assertEquals(Map.of(), buildSystem.commandNames(),
                            "The record's command names are carried"),
                    () -> assertTrue(buildSystem.enabled(), "The switch defaults to true when absent"));
        }

        @Test
        @DisplayName("log_parser may name project-script and a null coverage parser is carried")
        void operatorRecordShapeValidates() {
            var document = mutated("\"log_parser\": \"maven\"", "\"log_parser\": \"project-script\"")
                    .replace("\"coverage_parser\": \"jacoco\"", "\"coverage_parser\": null");

            var buildSystem = validate(document);

            assertAll(
                    () -> assertEquals("project-script", buildSystem.logParser(), "project-script is admitted"),
                    () -> assertNull(buildSystem.coverageParser(), "A null coverage parser is carried as null"));
        }

        @Test
        @DisplayName("an enabled false switch is carried")
        void disabledSwitchIsCarried() {
            var buildSystem = validate(mutated("\"enabled\": true", "\"enabled\": false"));

            assertFalse(buildSystem.enabled(), "The disabled switch is carried");
        }

        @Test
        @DisplayName("template keys stay sorted when the recorded map is a HashMap, catching a TreeMap removal")
        void templateKeysAreReadInStableOrder() {
            var canonical = new HashMap<String, Argv>();
            var discovery = new HashMap<String, Argv>();
            for (var index = 0; index < 12; index++) {
                canonical.put("verb-%02d".formatted(11 - index), Argv.of("v"));
                discovery.put("template-%02d".formatted(11 - index), Argv.of("t"));
            }
            var buildSystem = BuildSystemRecord.builder().buildSystemId("maven").servedDomain("maven")
                    .classifyGlobs(List.of()).wrappers(List.of()).canonicalTemplates(canonical)
                    .commandNames(Map.of()).discoveryTemplates(discovery).discovery("maven").logParser("maven")
                    .enabled(true).build();

            assertAll(
                    () -> assertEquals(canonical.keySet().stream().sorted().toList(),
                            List.copyOf(buildSystem.canonicalTemplates().keySet()),
                            "Canonical templates are in sorted key order"),
                    () -> assertEquals(discovery.keySet().stream().sorted().toList(),
                            List.copyOf(buildSystem.discoveryTemplates().keySet()),
                            "Discovery templates are in sorted key order"));
        }

        @Test
        @DisplayName("a hyphenated record id validates as the budget-key prefix grammar")
        void hyphenatedRecordIdValidates() {
            var document = mutated("\"build_system_id\": \"maven\"", "\"build_system_id\": \"mvnd-tool\"");

            var buildSystem = validate(document);
            var idGrammar = BuildSystemRecordValidator.BUILD_SYSTEM_ID_PATTERN.replace("^", "").replace("$", "");

            assertAll(
                    () -> assertEquals("mvnd-tool", buildSystem.buildSystemId(),
                            "The hyphenated record id is carried"),
                    () -> assertTrue(JobRecord.BUDGET_KEY_PATTERN.startsWith(idGrammar + ":"),
                            "The budget-key prefix is the record id grammar"));
        }

        @Test
        @DisplayName("the canonical verbs are the sixteen verbs of the canonical build verb set")
        void canonicalVerbsAreTheSpecificationList() {
            assertEquals(new TreeSet<>(SPECIFIED_VERBS), new TreeSet<>(BuildSystemRecordValidator.CANONICAL_VERBS),
                    "The canonical verbs are the specification's list");
        }

        @Test
        @DisplayName("command_names carries per canonical verb the names in their order")
        void commandNamesCarryPerVerbInOrder() {
            var buildSystem = validate(mutated("\"command_names\": {}",
                    "\"command_names\": {\"verify\": [\"verify\", \"test\"]}"));

            assertEquals(List.of("verify", "test"), buildSystem.commandNames().get("verify"),
                    "The command names are carried in their order");
        }

        // Contract: Domain Extensions § Build Systems, the mutation_parser member and its pit-xml id.
        @Test
        @DisplayName("a mutation template with a mutation_parser validates into its members")
        void mutationTemplateWithParserValidates() {
            var document = withMutationParser(withMutation(
                    "[\"mutation\", [\"targetClasses={changed_classes}\"], \"{job_dir}\", \"{workers}\"]"),
                    "\"pit-xml\"");

            var buildSystem = validate(document);

            assertAll(
                    () -> assertEquals("pit-xml", buildSystem.mutationParser(),
                            "The mutation parser is carried"),
                    () -> assertEquals(new Argv(List.of(new Argv.Literal("mutation"),
                                    new Argv.ChangeGroup(List.of("targetClasses={changed_classes}")),
                                    new Argv.Literal("{job_dir}"), new Argv.Literal("{workers}"))),
                            buildSystem.canonicalTemplates().get("mutation"),
                            "The mutation template is carried"));
        }
    }

    private static String withMutation(String template) {
        return mutated("\"verify\": [\"verify\"],",
                "\"verify\": [\"verify\"],\n    \"mutation\": " + template + ",");
    }

    private static String withMutationParser(String document, String parser) {
        var coverage = "\"coverage_parser\": \"jacoco\",";
        assertTrue(document.contains(coverage), "The document carries the coverage_parser member");
        return document.replace(coverage, coverage + "\n  \"mutation_parser\": " + parser + ",");
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an unknown member is refused with its name")
        void unknownMemberRefused() {
            assertRefused(refused(mutated("\"enabled\": true", "\"extra\": true, \"enabled\": true")), "extra",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a missing required member is refused")
        void missingRequiredMemberRefused() {
            var document = mutated("\"discovery\": \"maven\",\n", "");
            assertRefused(refused(document), "discovery", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a build system id outside the grammar is refused")
        void malformedBuildSystemIdRefused() {
            assertRefused(refused(mutated("\"build_system_id\": \"maven\"", "\"build_system_id\": \"Maven!\"")),
                    "build_system_id", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a served domain outside the grammar is refused")
        void malformedServedDomainRefused() {
            assertRefused(refused(mutated("\"served_domain\": \"maven\"", "\"served_domain\": \"Bad!_domain\"")),
                    "served_domain", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown classify role is refused")
        void unknownClassifyRoleRefused() {
            assertRefused(refused(mutated("\"role\": \"config\"", "\"role\": \"docs\"")), "classify_globs",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown build class is refused")
        void unknownBuildClassRefused() {
            assertRefused(refused(mutated("\"build_class\": \"verify\"", "\"build_class\": \"deploy\"")),
                    "classify_globs", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a duplicate wrapper is refused")
        void duplicateWrapperRefused() {
            assertRefused(refused(mutated("[\"mvnw\"]", "[\"mvnw\", \"mvnw\"]")), "wrappers",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a wrapper outside the wrapper grammar is refused")
        void malformedWrapperRefused() {
            assertRefused(refused(mutated("[\"mvnw\"]", "[\"Mvnw!\"]")), "wrappers",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown discovery template name is refused")
        void malformedDiscoveryTemplateNameRefused() {
            assertRefused(refused(mutated("\"modules\": [", "\"Bad_name\": [")), "discovery_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty template is refused")
        void emptyTemplateRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"verify\": []")), "canonical_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty module-argument group is refused")
        void emptyModuleGroupRefused() {
            var document = mutated("[\"test\", [\"-pl\", \"{module}\"]]", "[\"test\", []]");
            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown classify glob member is refused")
        void unknownClassifyMemberRefused() {
            var document = mutated("\"role\": \"config\",", "\"role\": \"config\", \"extra\": true,");
            assertRefused(refused(document), "classify_globs", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a non-string template element is refused")
        void nonStringTemplateElementRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"verify\": [1]")), "canonical_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown canonical verb is refused")
        void unknownCanonicalVerbRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"deploy\": [\"verify\"]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a template with module outside the group is refused")
        void moduleOutsideGroupRefused() {
            assertRefused(refused(mutated("[\"verify\"]", "[\"verify\", \"{module}\"]")), "canonical_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a template with two module groups is refused")
        void twoModuleGroupsRefused() {
            var document = mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"{module}\"], [\"-am\", \"{module}\"]]");
            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty literal template argument is refused")
        void emptyLiteralArgumentRefused() {
            var refusal = refused(mutated("\"verify\": [\"verify\"]", "\"verify\": [\"\"]"));

            assertAll(
                    () -> assertRefused(refusal, "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID),
                    () -> assertTrue(refusal.pointer().endsWith("/verify/0"),
                            "The refusal points at the empty literal"));
        }

        @Test
        @DisplayName("an empty module-argument string is refused")
        void emptyModuleArgumentRefused() {
            var refusal = refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"\"]]"));

            assertAll(
                    () -> assertRefused(refusal, "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID),
                    () -> assertTrue(refusal.pointer().endsWith("/module-tests/1/1"),
                            "The refusal points at the empty module argument"));
        }

        @Test
        @DisplayName("an unknown placeholder in a literal argument is refused")
        void unknownPlaceholderInLiteralRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"verify\": [\"{other}\"]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown placeholder in a module-argument group is refused")
        void unknownPlaceholderInModuleGroupRefused() {
            assertRefused(refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"{other}\"]]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a module-argument group without {module} is refused")
        void moduleGroupWithoutModuleSlotRefused() {
            assertRefused(refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"fixed\"]]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a template without a literal outside the module group is refused")
        void templateWithoutLiteralOutsideGroupRefused() {
            assertRefused(refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[[\"-pl\", \"{module}\"]]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown discovery implementation is refused naming it")
        void unknownDiscoveryRefused() {
            var refusal = refused(mutated("\"discovery\": \"maven\"", "\"discovery\": \"ant\""));
            assertAll(
                    () -> assertRefused(refusal, "discovery", Outcome.UNKNOWN_IMPLEMENTATION),
                    () -> assertTrue(refusal.getMessage().contains("ant"), "The refusal names the unknown id"));
        }

        @Test
        @DisplayName("an unknown log parser is refused naming it")
        void unknownLogParserRefused() {
            var refusal = refused(mutated("\"log_parser\": \"maven\"", "\"log_parser\": \"ant\""));
            assertAll(
                    () -> assertRefused(refusal, "log_parser", Outcome.UNKNOWN_IMPLEMENTATION),
                    () -> assertTrue(refusal.getMessage().contains("ant"), "The refusal names the unknown id"));
        }

        @Test
        @DisplayName("an unknown coverage parser is refused naming it")
        void unknownCoverageParserRefused() {
            var refusal = refused(mutated("\"coverage_parser\": \"jacoco\"", "\"coverage_parser\": \"clover\""));
            assertAll(
                    () -> assertRefused(refusal, "coverage_parser", Outcome.UNKNOWN_IMPLEMENTATION),
                    () -> assertTrue(refusal.getMessage().contains("clover"), "The refusal names the unknown id"));
        }

        @Test
        @DisplayName("a non-boolean enabled switch is refused")
        void nonBooleanEnabledRefused() {
            assertRefused(refused(mutated("\"enabled\": true", "\"enabled\": \"yes\"")), "enabled",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a command name for a verb outside the closed set is refused")
        void commandNameForUnknownVerbRefused() {
            assertRefused(refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"deploy\": [\"deploy\"]}")), "command_names",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a command name for prepare is refused")
        void commandNameForPrepareRefused() {
            assertRefused(refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"prepare\": [\"prepare\"]}")), "command_names",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a command name for mutation is refused")
        void commandNameForMutationRefused() {
            assertRefused(refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"mutation\": [\"mutation\"]}")), "command_names",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a mutation template without a mutation_parser is refused")
        void mutationTemplateWithoutParserRefused() {
            var document = withMutation("[\"mutation\", [\"targetClasses={changed_classes}\"]]");

            assertRefused(refused(document), "mutation_parser", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown mutation parser is refused naming it")
        void unknownMutationParserRefused() {
            var document = withMutationParser(withMutation("[\"mutation\", [\"{changed_files}\"]]"),
                    "\"stryker\"");

            var refusal = refused(document);

            assertAll(
                    () -> assertRefused(refusal, "mutation_parser", Outcome.UNKNOWN_IMPLEMENTATION),
                    () -> assertTrue(refusal.getMessage().contains("stryker"),
                            "The refusal names the unknown mutation parser"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "[\"mutation\"]",
                "[\"mutation\", [\"{changed_classes}\"], [\"{changed_files}\"]]",
                "[\"mutation\", [\"{changed_classes}\", \"{changed_ranges}\"]]",
                "[\"mutation\", [\"--files={{changed_files}}\"]]",
                "[\"mutation\", [\"--files={changed_files}}\"]]"
        })
        @DisplayName("a mutation template that does not carry exactly one change group is refused")
        void malformedMutationTemplateRefused(String template) {
            var document = withMutationParser(withMutation(template), "\"pit-xml\"");

            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a change group in verify is refused")
        void changeGroupInVerifyRefused() {
            var document = mutated("\"verify\": [\"verify\"]",
                    "\"verify\": [\"verify\", [\"-Dtarget={changed_classes}\"]]");

            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"{job_dir}", "{workers}"})
        @DisplayName("a mutation placeholder in another verb is refused")
        void mutationPlaceholderInAnotherVerbRefused(String placeholder) {
            var document = mutated("\"verify\": [\"verify\"]",
                    "\"verify\": [\"verify\", \"" + placeholder + "\"]");

            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty command-name list is refused")
        void emptyCommandNameListRefused() {
            assertRefused(refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"verify\": []}")), "command_names",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a repeated command name is refused")
        void repeatedCommandNameRefused() {
            assertRefused(refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"verify\": [\"test\", \"test\"]}")), "command_names",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"-m", "--workspace", "-Dfoo"})
        @DisplayName("a command name that npm or pw reads as an option is refused")
        void optionLikeCommandNameRefused(String name) {
            assertRefused(refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"verify\": [\"" + name + "\"]}")), "command_names",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a blank command name is refused")
        void blankCommandNameRefused() {
            var refusal = refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"verify\": [\" \"]}"));

            assertAll(
                    () -> assertRefused(refusal, "command_names", Outcome.BUILD_SYSTEM_RECORD_INVALID),
                    () -> assertTrue(refusal.getMessage().contains("not blank"),
                            "The refusal says the command name is blank"));
        }

        @Test
        @DisplayName("a command name carrying a placeholder is refused")
        void placeholderCommandNameRefused() {
            var refusal = refused(mutated("\"command_names\": {}",
                    "\"command_names\": {\"verify\": [\"test{module}\"]}"));

            assertAll(
                    () -> assertRefused(refusal, "command_names", Outcome.BUILD_SYSTEM_RECORD_INVALID),
                    () -> assertTrue(refusal.getMessage().contains("placeholder"),
                            "The refusal says the command name carries a placeholder"));
        }

        @Test
        @DisplayName("an unparsable document is refused as unreadable")
        void unparsableDocumentRefused() {
            assertEquals(Outcome.BUILD_SYSTEM_RECORD_UNREADABLE, refused("{\"build_system_id\":").outcome(),
                    "The document is not readable as JSON");
        }

        @ParameterizedTest
        @ValueSource(strings = {"none", "documentation", "marshall-plugin"})
        @DisplayName("a reserved file-tree system id is refused as a record id")
        void reservedFileTreeIdRefused(String id) {
            var document = mutated("\"build_system_id\": \"maven\"", "\"build_system_id\": \"" + id + "\"");

            assertRefused(refused(document), "build_system_id", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("two globs claiming one file name in one record are refused")
        void duplicateGlobInOneRecordRefused() {
            var glob = "{ \"glob\": \"pom.xml\", \"role\": \"config\", \"build_class\": \"verify\" }";
            var document = mutated(glob, glob + ", " + glob);

            assertRefused(refused(document), "classify_globs", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("two records claiming one glob are refused")
        void duplicateGlobAcrossRecordsRefused() {
            var second = fixture().replace("\"build_system_id\": \"maven\"", "\"build_system_id\": \"second\"");
            var catalogue = ("{\"format_version\":1,\"records\":[" + fixture() + "," + second
                    + "],\"retired\":[]}").getBytes(UTF_8);

            var refusal = assertThrows(BuildSystemRecordRefusal.class,
                    () -> BuildSystemRecords.parse(catalogue, "build-systems.json", REGISTRIES),
                    "The duplicate glob across records is refused");
            assertAll(
                    () -> assertEquals(Outcome.BUILD_SYSTEM_RECORD_INVALID, refusal.outcome(),
                            "The duplicate glob is an invalid record"),
                    () -> assertTrue(refusal.getMessage().contains("pom.xml"),
                            "The refusal names the duplicated glob"));
        }

        @Test
        @DisplayName("a glob with a path separator is refused; a bare file name is accepted")
        void globIsABareFileName() {
            var onPath = mutated("\"glob\": \"pom.xml\"", "\"glob\": \"sub/pom.xml\"");
            var bare = validate(fixture());

            assertAll(
                    () -> assertRefused(refused(onPath), "classify_globs", Outcome.BUILD_SYSTEM_RECORD_INVALID),
                    () -> assertEquals("pom.xml", bare.classifyGlobs().getFirst().glob(),
                            "The bare file-name glob is accepted"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"-D", "-Dfoo=bar", "-f", "-fother.xml", "-s", "-sother.xml", "--file",
                "--file=pom.xml", "--settings", "--init-script"})
        @DisplayName("a canonical template carrying a forbidden free flag is refused")
        void forbiddenFreeFlagInCanonicalTemplateRefused(String flag) {
            var document = mutated("\"verify\": [\"verify\"]",
                    "\"verify\": [\"verify\", \"" + flag + "\"]");

            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("matched control: a non-forbidden flag in a canonical template is accepted")
        void allowedFlagInCanonicalTemplateAccepted() {
            var document = mutated("\"verify\": [\"verify\"]", "\"verify\": [\"verify\", \"-Past\"]");

            var buildSystem = validate(document);

            assertEquals(Argv.of("verify", "-Past"), buildSystem.canonicalTemplates().get("verify"),
                    "The non-forbidden flag is accepted");
        }

        @Test
        @DisplayName("a mutation template carries the tool's own -D options and placeholders")
        void mutationTemplateCarriesPropertyOptions() {
            var document = withMutationParser(withMutation("[\"test-compile\", "
                    + "\"org.pitest:pitest-maven:mutationCoverage\", [\"-DtargetClasses={changed_classes}\"], "
                    + "\"-DmutationThreshold=0\", "
                    + "\"-DreportsDirectory={job_dir}/pit-reports/${project.artifactId}\", "
                    + "\"-Dthreads={workers}\"]"), "\"pit-xml\"");

            var buildSystem = validate(document);

            assertEquals(new Argv(List.of(new Argv.Literal("test-compile"),
                            new Argv.Literal("org.pitest:pitest-maven:mutationCoverage"),
                            new Argv.ChangeGroup(List.of("-DtargetClasses={changed_classes}")),
                            new Argv.Literal("-DmutationThreshold=0"),
                            new Argv.Literal("-DreportsDirectory={job_dir}/pit-reports/${project.artifactId}"),
                            new Argv.Literal("-Dthreads={workers}"))), buildSystem.canonicalTemplates().get("mutation"),
                    "The mutation template keeps its -D options");
        }

        @Test
        @DisplayName("a build-tool property expression in another verb is refused")
        void buildToolExpressionInAnotherVerbRefused() {
            var document = mutated("\"verify\": [\"verify\"]",
                    "\"verify\": [\"verify\", \"-DreportsDirectory=${project.artifactId}\"]");

            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"-f", "-fother.xml", "-s", "--file", "--settings", "--init-script"})
        @DisplayName("a mutation template still refuses a forbidden flag other than -D")
        void mutationTemplateRefusesOtherForbiddenFlags(String flag) {
            var document = withMutationParser(withMutation("[\"mutation\", [\"{changed_classes}\"], \""
                    + flag + "\"]"), "\"pit-xml\"");

            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }
    }

    @Nested
    @DisplayName("schema parity")
    class SchemaParity {

        @Test
        @DisplayName("the fixture validates against the schema")
        void fixtureValidatesAgainstSchema() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));

            assertEquals(List.of(), SchemaValidation.validate(compiled, fixture()),
                    "The fixture record validates against the schema");
        }

        @Test
        @DisplayName("the schema enforces the command-name constraints the loader checks")
        void schemaEnforcesCommandNameConstraints() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            for (var verb : BuildSystemRecordValidator.COMMAND_NAME_VERBS) {
                var valid = mutated("\"command_names\": {}",
                        "\"command_names\": {\"" + verb + "\": [\"check\"]}");
                assertEquals(List.of(), SchemaValidation.validate(compiled, valid),
                        "Every command-name verb validates against the schema");
            }
            var invalid = List.of(
                    mutated("\"command_names\": {}", "\"command_names\": {\"prepare\": [\"check\"]}"),
                    mutated("\"command_names\": {}", "\"command_names\": {\"verify\": [\" \"]}"),
                    mutated("\"command_names\": {}", "\"command_names\": {\"verify\": [\"test{module}\"]}"),
                    mutated("\"command_names\": {}", "\"command_names\": {\"verify\": [\"-m\"]}"),
                    mutated("\"command_names\": {}", "\"command_names\": {\"mutation\": [\"check\"]}"));

            assertAll(
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(0)).isEmpty(),
                            "The schema refuses a command name for prepare"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(1)).isEmpty(),
                            "The schema refuses a blank command name"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(2)).isEmpty(),
                            "The schema refuses a command-name placeholder"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(3)).isEmpty(),
                            "The schema refuses an option-like command name"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(4)).isEmpty(),
                            "The schema refuses a command name for mutation"));
        }

        @Test
        @DisplayName("the schema accepts a mutation template with a mutation_parser")
        void schemaAcceptsMutationTemplate() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var document = withMutationParser(withMutation(
                    "[\"mutation\", [\"targetClasses={changed_classes}\"], \"{job_dir}\", \"{workers}\"]"),
                    "\"pit-xml\"");

            assertEquals(List.of(), SchemaValidation.validate(compiled, document),
                    "The valid mutation record validates");
        }

        @Test
        @DisplayName("the schema requires a mutation_parser with a mutation template")
        void schemaRequiresMutationParser() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var document = withMutation("[\"mutation\", [\"targetClasses={changed_classes}\"]]");

            assertFalse(SchemaValidation.validate(compiled, document).isEmpty(),
                    "The schema refuses a mutation template without a parser");
        }

        @Test
        @DisplayName("the schema accepts a build-tool property expression in a mutation literal")
        void schemaAcceptsBuildToolExpressionInMutationLiteral() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var document = withMutationParser(withMutation(
                    "[\"mutation\", [\"targetClasses={changed_classes}\"], "
                            + "\"-DreportsDirectory={job_dir}/${project.artifactId}\"]"), "\"pit-xml\"");

            assertEquals(List.of(), SchemaValidation.validate(compiled, document),
                    "The mutation template passes the build-tool property expression");
        }

        @Test
        @DisplayName("the schema refuses every wrong mutation template")
        void schemaRefusesWrongMutationTemplates() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var invalid = List.of(
                    withMutationParser(withMutation("[\"mutation\"]"), "\"pit-xml\""),
                    withMutationParser(withMutation(
                            "[\"mutation\", [\"{changed_classes}\"], [\"{changed_files}\"]]"), "\"pit-xml\""),
                    withMutationParser(withMutation(
                            "[\"mutation\", [\"{changed_classes}\", \"{changed_ranges}\"]]"), "\"pit-xml\""),
                    withMutationParser(withMutation(
                            "[\"mutation\", [\"--files={{changed_files}}\"]]"), "\"pit-xml\""));

            assertAll(
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(0)).isEmpty(),
                            "The schema refuses a mutation template without a group"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(1)).isEmpty(),
                            "The schema refuses two change groups"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(2)).isEmpty(),
                            "The schema refuses two change placeholders"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(3)).isEmpty(),
                            "The schema refuses braces around a change placeholder"));
        }

        @Test
        @DisplayName("the schema enforces the template constraints the loader checks")
        void schemaEnforcesTemplateConstraints() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var invalid = List.of(
                    mutated("\"verify\": [\"verify\"]", "\"verify\": [\"\"]"),
                    mutated("\"verify\": [\"verify\"]", "\"verify\": [\"{other}\"]"),
                    mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                            "[\"test\", [\"-pl\", \"fixed\"]]"),
                    mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                            "[[\"-pl\", \"{module}\"]]"),
                    mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                            "[\"test\", [\"-pl\", \"{module}\"], [\"-am\", \"{module}\"]]"));

            assertAll(
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(0)).isEmpty(),
                            "The schema refuses an empty literal argument"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(1)).isEmpty(),
                            "The schema refuses an unknown literal placeholder"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(2)).isEmpty(),
                            "The schema refuses a group without {module}"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(3)).isEmpty(),
                            "The schema refuses a template without a literal"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(4)).isEmpty(),
                            "The schema refuses two module-argument groups"));
        }

        @Test
        @DisplayName("the validator's members and required set are the schema's")
        void membersAreTheSchemas() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));

            assertAll(
                    () -> assertEquals(BuildSystemRecordValidator.MEMBERS, properties.keySet(),
                            "The members are the schema's properties"),
                    () -> assertEquals(BuildSystemRecordValidator.REQUIRED,
                            Set.copyOf(SchemaResource.array(schema.get("required")).stream().map(String::valueOf)
                                    .toList()), "The required members are the schema's"));
        }

        @Test
        @DisplayName("the grammars and enumerations are the schema's")
        void grammarsAreTheSchemas() {
            var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
            var defs = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("$defs")));
            var id = SchemaResource.object(defs.get("id"));
            var classify = SchemaResource.object(SchemaResource.object(properties.get("classify_globs")).get("items"));
            var classifyProperties = SchemaResource.object(classify.get("properties"));
            var canonicalVerbs = SchemaResource.object(properties.get("canonical_templates"));
            var commandNames = SchemaResource.object(properties.get("command_names"));

            assertAll(
                    () -> assertEquals(BuildSystemRecordValidator.BUILD_SYSTEM_ID_PATTERN,
                            SchemaResource.object(properties.get("build_system_id")).get("pattern"),
                            "The build system id grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.SERVED_DOMAIN_PATTERN,
                            SchemaResource.object(properties.get("served_domain")).get("pattern"),
                            "The served domain grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.IMPLEMENTATION_ID_PATTERN, id.get("pattern"),
                            "The implementation id grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.WRAPPER_PATTERN,
                            SchemaResource.object(SchemaResource.object(properties.get("wrappers")).get("items"))
                                    .get("pattern"), "The wrapper grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.TEMPLATE_NAME_PATTERN,
                            SchemaResource.object(SchemaResource.object(properties.get("discovery_templates"))
                                    .get("propertyNames")).get("pattern"),
                            "The template name grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.CANONICAL_VERBS,
                            Set.copyOf(SchemaResource.array(SchemaResource.object(canonicalVerbs.get("propertyNames"))
                                    .get("enum")).stream().map(String::valueOf).toList()),
                            "The canonical verbs are the schema's enum"),
                    () -> assertEquals("#/properties/canonical_templates/propertyNames",
                            SchemaResource.object(SchemaResource.array(SchemaResource.object(
                                    commandNames.get("propertyNames")).get("allOf")).getFirst()).get("$ref"),
                            "The command-name verbs reference the canonical verbs"),
                    () -> {
                        var rules = SchemaResource.object(commandNames.get("propertyNames"));
                        var last = SchemaResource.object(SchemaResource.array(rules.get("allOf")).getLast());
                        var excluded = SchemaResource.object(last.get("not"));
                        assertEquals(ArgumentTemplateRules.SERVER_ONLY_VERBS,
                                Set.copyOf(SchemaResource.array(excluded.get("enum")).stream().map(String::valueOf)
                                        .toList()),
                                "The command-name verbs exclude the server-only verbs");
                    },
                    () -> assertEquals(Set.copyOf(Arrays.stream(BuildMapRole.values()).map(BuildMapRole::wire).toList()),
                            Set.copyOf(SchemaResource.array(SchemaResource.object(classifyProperties.get("role"))
                                    .get("enum")).stream().map(String::valueOf).toList()),
                            "The classify roles are the runtime enum's"),
                    () -> assertEquals(Set.copyOf(Arrays.stream(BuildClass.values()).map(BuildClass::wire).toList()),
                            Set.copyOf(SchemaResource.array(SchemaResource.object(classifyProperties.get("build_class"))
                                    .get("enum")).stream().map(String::valueOf).toList()),
                            "The build classes are the runtime enum's"));
        }

        @Test
        @DisplayName("the schema is a file of the module's own resources")
        void schemaIsTheModulesOwnFile() {
            var resource = BuildSystemRecordValidatorTest.class.getClassLoader().getResource(SCHEMA);

            assertTrue(resource != null && "file".equals(resource.getProtocol()),
                    "The schema file resolves from the module's resources");
        }
    }

    @Test
    @DisplayName("an empty document is refused at the same member on every run")
    void firstAbsentRequiredMemberIsTheSameOnEveryRun() {
        assertEquals("/build_system_id", refused("{}").pointer(), "the first absent member in order is named");
    }
}
