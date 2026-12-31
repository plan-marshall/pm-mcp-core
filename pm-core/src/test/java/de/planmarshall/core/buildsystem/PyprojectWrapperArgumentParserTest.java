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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * Asks the argument parser of the real pyprojectx wrapper test resource alone, without the network (Domain
 * Extensions § Commands a Project Names Itself): every template the lookup proposes for {@code pw} is accepted and the
 * old {@code -m pytest} form is refused.
 */
@EnableGeneratorController
@DisplayName("Pyprojectx wrapper argument parser")
class PyprojectWrapperArgumentParserTest {

    private static final String WRAPPER_RESOURCE = "pyprojectx/pw";

    private static final String PARSER = """
            import sys
            source = open(sys.argv[1], encoding="utf-8").read()
            namespace = {"__name__": "pw_wrapper"}
            exec(compile(source, sys.argv[1], "exec"), namespace)
            namespace["arg_parser"]().parse_args(sys.argv[2:])
            """;

    private record Parsed(int exitCode, String output) {
    }

    private static Path wrapper() throws Exception {
        var url = Objects.requireNonNull(PyprojectWrapperArgumentParserTest.class.getClassLoader()
                .getResource(WRAPPER_RESOURCE), "The wrapper test resource is present");
        return Path.of(url.toURI());
    }

    private static Parsed parse(List<String> arguments) throws Exception {
        var command = new ArrayList<String>();
        command.add("python3");
        command.add("-c");
        command.add(PARSER);
        command.add(wrapper().toString());
        command.addAll(arguments);
        var output = Files.createTempFile("pw-args-", ".log");
        try {
            var process = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(output.toFile()).start();
            if (!process.waitFor(Duration.ofSeconds(30))) {
                process.destroyForcibly();
                process.waitFor(Duration.ofSeconds(5));
                throw new IOException("The wrapper argument parser did not finish in time");
            }
            return new Parsed(process.exitValue(), Files.readString(output, UTF_8));
        } finally {
            Files.deleteIfExists(output);
        }
    }

    private static List<String> arguments(Argv argv, String module) {
        var arguments = new ArrayList<String>();
        for (var element : argv.elements()) {
            switch (element) {
                case Argv.Literal(var value) -> arguments.add(value);
                case Argv.ModuleGroup(var group) -> group.stream().map(value -> value.replace("{module}", module))
                        .forEach(arguments::add);
                case Argv.ChangeGroup(var group) -> group.forEach(arguments::add);
            }
        }
        return arguments;
    }

    @Test
    @DisplayName("every template proposed for pw is accepted by the real wrapper parser")
    void proposedTemplatesAreAccepted() throws Exception {
        var buildSystems = BuildSystemRecords.compiled().require("pyproject");
        var aliases = buildSystems.commandNames().values().stream().flatMap(List::stream).collect(Collectors.toSet());
        var proposals = CommandNameLookup.propose(buildSystems, aliases, true);
        var module = Generators.letterStrings(4, 16).next();
        var failures = new ArrayList<String>();
        for (var proposal : proposals.entrySet()) {
            var parsed = parse(arguments(proposal.getValue(), module));
            if (parsed.exitCode() != 0) {
                failures.add(proposal.getKey() + ": " + parsed.output());
            }
        }

        assertEquals(List.of(), failures, "Every proposed pw template parses cleanly");
    }

    @Test
    @DisplayName("the old -m pytest form is refused by the real wrapper parser")
    void oldMinusMOptionIsRefused() throws Exception {
        var parsed = parse(List.of("-m", "pytest"));

        assertAll(
                () -> assertNotEquals(0, parsed.exitCode(), "The wrapper refuses the old -m option"),
                () -> assertTrue(parsed.output().contains("unrecognized arguments"),
                        "The refusal names the unrecognized argument"));
    }
}
