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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;

/**
 * {@link RecordDefaultTemplates} reads the default canonical templates from the build-system records.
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
            }
        }
        return arguments;
    }

    @Test
    @DisplayName("a canonical template of a build system record is answered")
    void canonicalTemplateOfTheRecordIsAnswered() {
        var template = TEMPLATES.template(BuildSystem.MAVEN, "verify").orElseThrow();

        assertEquals(List.of("verify"), arguments(template), "The Maven record's verify template is answered");
    }

    @Test
    @DisplayName("a verb the record does not declare has no default")
    void undeclaredVerbHasNoDefault() {
        assertAll(
                () -> assertFalse(TEMPLATES.template(BuildSystem.GRADLE, "deploy").isPresent(),
                        "An undeclared verb has no default template"),
                () -> assertTrue(TEMPLATES.template(BuildSystem.NPM, "verify").isPresent(),
                        "The npm record declares its verify template"));
    }
}
