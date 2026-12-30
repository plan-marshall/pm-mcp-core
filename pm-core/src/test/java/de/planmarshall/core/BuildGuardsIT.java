/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Controls of the build guards of this repository (PM-IMPL-1): each fixture project below
 * {@code src/guard-controls} breaks one rule of the root POM, and its build must fail in the enforcer
 * execution of that rule. Five fixtures are positive controls: a provider adapter that depends on the
 * shared HTTP base, a provider adapter that depends on the CI contract, and the test-scope test JARs of
 * the foundation consumed by the engine, the runtime and a provider, each admitted by the rule that
 * governs it.
 * <p>
 * Hazards the guards answer: a framework dependency in the engine ties the plain-Java modules to the
 * assembly; a dependency of the foundation on a module of the product other than {@code pm-api}, or on JGit
 * or {@code cui-http}, turns the dependency direction; so does the engine {@code pm-workflow} when it reaches a
 * provider module, {@code pm-runtime}, JGit or {@code cui-http}; a provider module that reaches the engine,
 * {@code pm-runtime} or another provider implementation sees internals it must not, and a contract module that
 * reaches another provider module does the same; so does a code analysis adapter that reaches the CI contract
 * module, which Sonar does not depend on; {@code commonmark} or LSP4J outside {@code pm-runtime}
 * spreads its dependencies; the shared workflow core {@code de.cuioss:workflow-core} in the foundation, in
 * {@code pm-runtime} or in a provider module lets a module other than the engine build on the generic half of the
 * engine, which {@code pm-workflow} alone consumes; model-facing content in a module of this repository is published with its JAR; a
 * public repository that is asked for a coordinate of the product before the organisation registry learns the
 * coordinate and could answer (the fixture {@code central-before-registry} has its own {@code .mvn} with Maven
 * Central listed first). A guard that never fails proves nothing, hence these controls.
 */
@EnableGeneratorController
@DisplayName("Build guards of the repository")
class BuildGuardsIT {

    /** The name of the log file of a fixture build, arbitrary and generated per run. */
    // static: only the file name under the temp directory; no assertion depends on its value.
    private static final String FIXTURE_LOG = Generators.letterStrings(6, 12).next() + ".log";

    /**
     * The message a guard fails with, where a fixture is to prove the message and not the failure alone: without it,
     * a dependency of the fixture that does not resolve would pass for the guard. The text is the contract.
     */
    private static final Map<String, String> MESSAGES = Map.of("shared-engine",
            "Only pm-workflow depends on the shared workflow core de.cuioss:workflow-core.");

    @ParameterizedTest(name = "{0} fails in {2}")
    @CsvSource({
            "framework, validate, no-framework-no-later-repository",
            "foundation-product-module, validate, foundation",
            "foundation-jgit, validate, foundation",
            "workflow-product-module, validate, workflow",
            "workflow-cui-http, validate, workflow",
            "runtime-product-module, validate, runtime",
            "runtime-library, validate, runtime-libraries",
            "provider-product-module, validate, provider",
            "provider-sibling-module, validate, provider",
            "provider-contract-module, validate, provider-contract",
            "provider-contract-ci-module, validate, provider-contract",
            "provider-analysis-ci-module, validate, provider-analysis",
            "model-facing-content, prepare-package, no-model-facing-content",
            "runtime-workflow-tests, validate, runtime",
            "workflow-runtime-tests, validate, workflow",
            "foundation-shared-engine, validate, shared-engine",
            "runtime-shared-engine, validate, shared-engine",
            "provider-shared-engine, validate, shared-engine",
            "central-before-registry, validate, product-coordinates-from-the-organisation-registry"})
    @DisplayName("a fixture that breaks a rule fails the build")
    void fixtureFails(String fixture, String phase, String execution, @TempDir Path temp) throws Exception {
        var root = Path.of(System.getProperty("pm.root"));
        var pom = root.resolve("src/guard-controls").resolve(fixture).resolve("pom.xml");
        var fixtureDir = pom.getParent();
        // Started in the fixture's directory, so that Maven takes the .mvn of the fixture where it has one
        // (central-before-registry) and the one of the repository otherwise.
        // The repository's maven.config names the global settings relative to the repository root, because
        // m2e cannot expand ${session.rootDirectory}. A fixture without its own .mvn would resolve that
        // relative path against its own directory, so the root settings are named explicitly; the command
        // line wins over maven.config.
        // The output goes to a file: reading the pipe to its end would wait for a build that hangs, and the
        // time limit below would never apply.
        var log = temp.resolve(FIXTURE_LOG);
        var command = new ArrayList<>(
                List.of(root.resolve("mvnw").toString(), "-B", "--no-transfer-progress"));
        if (!Files.exists(fixtureDir.resolve(".mvn/maven.config"))) {
            command.add("-gs");
            command.add(root.resolve(".mvn/settings.xml").toString());
        }
        command.add("-f");
        command.add(pom.toString());
        command.add(phase);
        var builder = new ProcessBuilder(command).directory(fixtureDir.toFile()).redirectErrorStream(true)
                .redirectOutput(log.toFile());

        var process = builder.start();
        if (!process.waitFor(Duration.ofMinutes(5))) {
            // mvnw is a script and Maven its child: both are ended, and the log is read when they are gone
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly().waitFor(Duration.ofSeconds(30));
            fail("the build of the fixture did not end:\n" + Files.readString(log));
        }
        var output = Files.readString(log);

        assertNotEquals(0, process.exitValue(), output);
        assertTrue(output.contains("enforce (" + execution + ")"), output);
        assertTrue(output.contains("BUILD FAILURE"), output);
        assertTrue(output.contains(MESSAGES.getOrDefault(execution, "")), output);
    }

    @ParameterizedTest(name = "{0} passes in {2}")
    @CsvSource({"provider-http-allowed, validate, provider",
            "provider-ci-allowed, validate, provider",
            "workflow-core-tests, validate, workflow",
            "runtime-core-tests, validate, runtime",
            "provider-core-tests, validate, provider"})
    @DisplayName("a fixture the rule admits passes the build")
    void fixturePasses(String fixture, String phase, String execution, @TempDir Path temp) throws Exception {
        var root = Path.of(System.getProperty("pm.root"));
        var pom = root.resolve("src/guard-controls").resolve(fixture).resolve("pom.xml");
        var fixtureDir = pom.getParent();
        // Same invocation as the failing controls: started in the fixture's directory, with the repository's global
        // settings when the fixture carries no .mvn of its own, and the output in a file the time limit can outlive.
        var log = temp.resolve(FIXTURE_LOG);
        var command = new ArrayList<>(
                List.of(root.resolve("mvnw").toString(), "-B", "--no-transfer-progress"));
        if (!Files.exists(fixtureDir.resolve(".mvn/maven.config"))) {
            command.add("-gs");
            command.add(root.resolve(".mvn/settings.xml").toString());
        }
        command.add("-f");
        command.add(pom.toString());
        command.add(phase);
        var builder = new ProcessBuilder(command).directory(fixtureDir.toFile()).redirectErrorStream(true)
                .redirectOutput(log.toFile());

        var process = builder.start();
        if (!process.waitFor(Duration.ofMinutes(5))) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly().waitFor(Duration.ofSeconds(30));
            fail("the build of the fixture did not end:\n" + Files.readString(log));
        }
        var output = Files.readString(log);

        assertEquals(0, process.exitValue(), output);
        assertTrue(output.contains("enforce (" + execution + ")"), output);
        assertTrue(output.contains("BUILD SUCCESS"), output);
    }
}
