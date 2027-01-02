/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.store.JobRecord.TemplateSource;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;

/**
 * {@link RecordDefaultTemplates} reads the default canonical templates from the build-system records and reports the
 * catalogue level it was built for.
 */
@DisplayName("Record default templates")
class RecordDefaultTemplatesTest {

    private static final DefaultTemplates TEMPLATES = new RecordDefaultTemplates();

    private static List<String> arguments(Argv argv) {
        var arguments = new ArrayList<String>();
        for (var element : argv.elements()) {
            switch (element) {
                case Argv.Literal(var value) -> arguments.add(value);
                case Argv.ModuleGroup(var group) -> arguments.add(String.join(" ", group));
                case Argv.ChangeGroup(var group) -> arguments.add(String.join(" ", group));
            }
        }
        return arguments;
    }

    @Test
    @DisplayName("a canonical template of a build system record is answered at the release level")
    void canonicalTemplateOfTheRecordIsAnswered() {
        var template = TEMPLATES.template(BuildSystem.MAVEN, "verify").orElseThrow();

        assertAll(
                () -> assertEquals(List.of("verify"), arguments(template.template()),
                        "The Maven record's verify template is answered"),
                () -> assertEquals(TemplateSource.RELEASE, template.source(),
                        "The shipped record supplies the release level"));
    }

    @Test
    @DisplayName("a machine-level port reports the machine level for the template")
    void machineLevelPortReportsMachineLevel() {
        var machine = new RecordDefaultTemplates(BuildSystemRecords.compiled(), TemplateSource.MACHINE);

        var template = machine.template(BuildSystem.MAVEN, "verify").orElseThrow();

        assertEquals(TemplateSource.MACHINE, template.source(), "The machine port reports the machine level");
    }

    @Test
    @DisplayName("a verb the record does not declare has no default")
    void undeclaredVerbHasNoDefault() {
        assertAll(
                () -> assertFalse(TEMPLATES.template(BuildSystem.GRADLE, "deploy").isPresent(),
                        "An undeclared verb has no default template"),
                () -> assertFalse(TEMPLATES.template(BuildSystem.NPM, "verify").isPresent(),
                        "The npm record carries no verify default template"),
                () -> assertTrue(TEMPLATES.template(BuildSystem.NPM, "install").isPresent(),
                        "The npm record declares its install template"));
    }

    @Test
    @DisplayName("npm alone has a template that prepares a tree")
    void npmAlonePreparesATree() {
        assertEquals(List.of(BuildSystem.NPM), Arrays.stream(BuildSystem.values())
                        .filter(buildSystem -> TEMPLATES.template(buildSystem, TreePreparation.VERB).isPresent()).toList(),
                "the others keep no dependencies inside the tree");
    }

    @Test
    @DisplayName("a disabled record supplies no default template")
    void disabledRecordSuppliesNoDefault() {
        var catalogue = """
                {"format_version":1,"records":[
                  {"build_system_id":"maven","served_domain":"maven",
                   "classify_globs":[{"glob":"pom.xml","role":"config","build_class":"verify"}],
                   "wrappers":["mvnw"],"canonical_templates":{"verify":["verify"]},"command_names":{},
                   "discovery_templates":{"modules":["help:all-profiles"]},
                   "discovery":"maven","log_parser":"maven","coverage_parser":"jacoco","enabled":false}
                ],"retired":[]}
                """;
        var records = BuildSystemRecords.parse(catalogue.getBytes(UTF_8), "build-systems.json",
                BuildSystemRecords.compiledRegistries());
        var templates = new RecordDefaultTemplates(records);

        assertFalse(templates.template(BuildSystem.MAVEN, "verify").isPresent(),
                "A disabled record supplies no default template");
    }
}
