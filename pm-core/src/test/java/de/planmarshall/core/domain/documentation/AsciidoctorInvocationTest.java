/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.documentation.AsciidoctorInvocation.Missing;
import de.planmarshall.core.domain.documentation.AsciidoctorInvocation.Ready;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.CapabilityMissing;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.HostTool;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.Interpreter;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link AsciidoctorInvocation} builds the argument vector per file of {@code asciidoc.validate} through the enrolled
 * Ruby interpreter and reports a missing enrolment as {@code capability_missing} naming the operator act (Domain
 * Extensions § Documentation Domain Verbs).
 * <p>
 * The tool names, the interpreter path and the SHA-256 values are the enrolment's wire contract, and the display names
 * say so where the test uses one literally.
 */
@EnableGeneratorController
@DisplayName("Asciidoctor invocation")
class AsciidoctorInvocationTest {

    // Fixture host-tool coordinates: the tool names are the enrolment wire names, the paths and digests fixture values.
    private static final String RUBY_PATH = "/opt/fixture/bin/ruby";
    private static final String ASCIIDOCTOR_PATH = "/opt/fixture/bin/asciidoctor";
    private static final String RUBY_DIGEST = "a".repeat(64);
    private static final String ASCIIDOCTOR_DIGEST = "b".repeat(64);

    private static ProjectEnrolment enrolmentWith(List<HostTool> tools) {
        return CoreGenerators.projectEnrolments().next().toBuilder().hostTools(tools).build();
    }

    private static HostTool ruby() {
        return new HostTool(HostToolName.RUBY, RUBY_PATH, RUBY_DIGEST, null, null);
    }

    private static HostTool asciidoctor(@Nullable Interpreter interpreter) {
        return new HostTool(HostToolName.ASCIIDOCTOR, ASCIIDOCTOR_PATH, ASCIIDOCTOR_DIGEST, interpreter, null);
    }

    @Test
    @DisplayName("starts the vector with the enrolled Ruby interpreter and pins both digests")
    void vectorStartsWithEnrolledInterpreter() {
        var invocation = AsciidoctorInvocation.prepare(enrolmentWith(List.of(ruby(), asciidoctor(Interpreter.RUBY))),
                "guide.adoc");

        var ready = assertInstanceOf(Ready.class, invocation, "The enrolled host tools produce an invocation");
        assertAll("The invocation vector",
                () -> assertEquals(List.of(RUBY_PATH, ASCIIDOCTOR_PATH, "-v", "--failure-level=WARN", "-o", "/dev/null",
                        "--", "guide.adoc"), ready.argv(), "The vector starts with the interpreter as contract"),
                () -> assertEquals(RUBY_DIGEST, ready.interpreter().sha256(), "The interpreter digest is carried"),
                () -> assertEquals(ASCIIDOCTOR_DIGEST, ready.script().sha256(), "The script digest is carried"));
    }

    @Test
    @DisplayName("places -- before a file whose name starts with a hyphen")
    void doubleDashPinsHyphenFile() {
        var invocation = AsciidoctorInvocation.prepare(enrolmentWith(List.of(ruby(), asciidoctor(Interpreter.RUBY))),
                "-x.adoc");

        var ready = assertInstanceOf(Ready.class, invocation, "The enrolled host tools produce an invocation");
        assertAll("The hyphen-prefixed file",
                () -> assertEquals(List.of("--", "-x.adoc"),
                        ready.argv().subList(ready.argv().size() - 2, ready.argv().size()),
                        "The -- marker pins the hyphen-prefixed file"),
                () -> assertTrue(ready.argv().contains("--"), "The argument vector carries the -- marker"));
    }

    @Test
    @DisplayName("refuses a relative executable path of the enrolled interpreter")
    void relativeInterpreterPathIsRefused() {
        var relativeRuby = new HostTool(HostToolName.RUBY, "bin/ruby", RUBY_DIGEST, null, null);
        var invocation = AsciidoctorInvocation.prepare(
                enrolmentWith(List.of(relativeRuby, asciidoctor(Interpreter.RUBY))), "guide.adoc");

        var missing = assertInstanceOf(Missing.class, invocation, "A relative interpreter path is refused");
        assertAll("The relative interpreter refusal",
                () -> assertTrue(missing.outcome().detail().contains("absolute"),
                        "The detail names the absolute-path requirement"),
                () -> assertTrue(missing.outcome().detail().contains("pm-operator project add"),
                        "The detail names the enrolment command"));
    }

    @Test
    @DisplayName("refuses a relative executable path of the enrolled asciidoctor script")
    void relativeScriptPathIsRefused() {
        var relativeScript = new HostTool(HostToolName.ASCIIDOCTOR, "bin/asciidoctor", ASCIIDOCTOR_DIGEST,
                Interpreter.RUBY, null);
        var invocation = AsciidoctorInvocation.prepare(enrolmentWith(List.of(ruby(), relativeScript)), "guide.adoc");

        var missing = assertInstanceOf(Missing.class, invocation, "A relative script path is refused");
        assertAll("The relative script refusal",
                () -> assertTrue(missing.outcome().detail().contains("asciidoctor"),
                        "The detail names the asciidoctor script"),
                () -> assertTrue(missing.outcome().detail().contains("absolute"),
                        "The detail names the absolute-path requirement"));
    }

    @Test
    @DisplayName("refuses an interpreter path that is not a valid path")
    void invalidInterpreterPathIsRefused() {
        var invalidRuby = new HostTool(HostToolName.RUBY, "/opt/fixture/bin/ru\u0000by", RUBY_DIGEST, null, null);
        var invocation = AsciidoctorInvocation.prepare(
                enrolmentWith(List.of(invalidRuby, asciidoctor(Interpreter.RUBY))), "guide.adoc");

        var missing = assertInstanceOf(Missing.class, invocation, "An invalid interpreter path is refused");
        assertAll("The invalid interpreter path",
                () -> assertTrue(missing.outcome().detail().contains("Ruby interpreter"),
                        "The detail names the Ruby interpreter"),
                () -> assertTrue(missing.outcome().detail().contains("absolute"),
                        "The detail names the absolute-path requirement"));
    }

    @Test
    @DisplayName("reports capability_missing when asciidoctor is not enrolled")
    void missingAsciidoctorIsCapabilityMissing() {
        var invocation = AsciidoctorInvocation.prepare(enrolmentWith(List.of(ruby())), "guide.adoc");

        var missing = assertInstanceOf(Missing.class, invocation, "An absent asciidoctor is missing");
        assertAll("The missing tool",
                () -> assertInstanceOf(CapabilityMissing.class, missing.outcome(), "The outcome is capability_missing"),
                () -> assertTrue(missing.outcome().detail().contains("pm-operator project add"),
                        "The detail names the enrolment command"),
                () -> assertTrue(missing.outcome().detail().contains("asciidoctor"),
                        "The detail names the host tool"));
    }

    @Test
    @DisplayName("reports capability_missing when the Ruby interpreter is not enrolled")
    void missingInterpreterIsCapabilityMissing() {
        var invocation = AsciidoctorInvocation.prepare(enrolmentWith(List.of(asciidoctor(Interpreter.RUBY))),
                "guide.adoc");

        var missing = assertInstanceOf(Missing.class, invocation, "An absent interpreter is missing");
        assertAll("The missing interpreter",
                () -> assertTrue(missing.outcome().detail().contains("pm-operator project add"),
                        "The detail names the enrolment command"),
                () -> assertTrue(missing.outcome().detail().contains("Ruby"),
                        "The detail names the Ruby interpreter"));
    }

    @Test
    @DisplayName("treats asciidoctor without the Ruby interpreter as not enrolled")
    void asciidoctorWithoutInterpreterIsCapabilityMissing() {
        var invocation = AsciidoctorInvocation.prepare(enrolmentWith(List.of(ruby(), asciidoctor(null))),
                "guide.adoc");

        assertInstanceOf(Missing.class, invocation, "An interpreter-less asciidoctor is not enrolled");
    }
}
