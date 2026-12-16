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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.CapabilityMissing;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.HostTool;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.Interpreter;

/**
 * The argument vector of {@code asciidoc.validate} per file, started through the enrolled Ruby interpreter and never
 * through the script's shebang (Domain Extensions § Documentation Domain Verbs): {@code <ruby> <asciidoctor> -v
 * --failure-level=WARN -o /dev/null -- <file>}.
 * <p>
 * This module starts no process: {@link #prepare(ProjectEnrolment, String)} builds the vector and carries the enrolled
 * interpreter and script with their absolute paths and SHA-256 digests; a relative path of either enrolled tool is
 * refused, and an enrolment without the {@code asciidoctor} host tool or its Ruby interpreter answers {@link Missing}
 * with a detail naming the operator enrolment command. The {@code --} marker pins the file as a positional argument, so
 * a file whose name starts with {@code -} is never parsed as an option.
 *
 * @since 0.1
 */
public sealed interface AsciidoctorInvocation permits AsciidoctorInvocation.Ready, AsciidoctorInvocation.Missing {

    /** The wording of a missing enrolment detail, naming the specification's operator command and the host tool. */
    String ENROLMENT_HINT = "run pm-operator project add with the host tool asciidoctor and its Ruby interpreter";

    /**
     * Builds the invocation for one file from the project's enrolment.
     *
     * @param enrolment the project's enrolment
     * @param file      the document to validate, as the argument vector names it
     * @return a {@link Ready} invocation or a {@link Missing} outcome
     * @throws NullPointerException if an argument is {@code null}
     */
    static AsciidoctorInvocation prepare(ProjectEnrolment enrolment, String file) {
        Objects.requireNonNull(enrolment, "enrolment");
        Objects.requireNonNull(file, "file");
        var script = enrolment.hostTools().stream()
                .filter(tool -> tool.name() == HostToolName.ASCIIDOCTOR)
                .findFirst();
        var interpreter = enrolment.hostTools().stream()
                .filter(tool -> tool.name() == HostToolName.RUBY)
                .findFirst();
        if (script.isEmpty() || script.get().interpreter() != Interpreter.RUBY || interpreter.isEmpty()) {
            return new Missing(new CapabilityMissing(
                    "asciidoctor or its Ruby interpreter is not enrolled; " + ENROLMENT_HINT));
        }
        var relative = relativeTool(interpreter.get(), script.get());
        if (!relative.isEmpty()) {
            return new Missing(new CapabilityMissing(
                    "the enrolled " + relative.get() + " executable path is not absolute; " + ENROLMENT_HINT));
        }
        var argv = List.of(interpreter.get().executablePath(), script.get().executablePath(), "-v",
                "--failure-level=WARN", "-o", "/dev/null", "--", file);
        return new Ready(argv, interpreter.get(), script.get());
    }

    private static Optional<String> relativeTool(HostTool interpreter, HostTool script) {
        if (!isAbsolute(interpreter.executablePath())) {
            return Optional.of("Ruby interpreter");
        }
        if (!isAbsolute(script.executablePath())) {
            return Optional.of("asciidoctor");
        }
        return Optional.empty();
    }

    private static boolean isAbsolute(String executablePath) {
        try {
            return Path.of(executablePath).isAbsolute();
        } catch (InvalidPathException _) {
            return false;
        }
    }

    /**
     * The usable argument vector with the enrolled interpreter and script.
     *
     * @param argv        the argument vector, starting with the enrolled interpreter's absolute path
     * @param interpreter the enrolled Ruby interpreter with its absolute path and SHA-256 digest
     * @param script      the enrolled {@code asciidoctor} script with its absolute path and SHA-256 digest
     * @since 0.1
     */
    record Ready(List<String> argv, HostTool interpreter, HostTool script) implements AsciidoctorInvocation {

        /** @throws NullPointerException if a component is {@code null} */
        public Ready {
            argv = List.copyOf(Objects.requireNonNull(argv, "argv"));
            Objects.requireNonNull(interpreter, "interpreter");
            Objects.requireNonNull(script, "script");
        }
    }

    /**
     * The enrolment is incomplete; the verb ends {@code capability_missing}, never a synthetic pass.
     *
     * @param outcome the capability-missing outcome naming the enrolment command
     * @since 0.1
     */
    record Missing(CapabilityMissing outcome) implements AsciidoctorInvocation {

        /** @throws NullPointerException if the outcome is {@code null} */
        public Missing {
            Objects.requireNonNull(outcome, "outcome");
        }
    }
}
