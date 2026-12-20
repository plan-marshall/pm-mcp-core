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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The build read set (Job Runtime § Build Egress &amp; Build Read Set): a build job's listed read set adds the credential
 * files the enrolment names, and a worker of the same project never reads them.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Build read set")
class BuildReadSetTest {

    @TempDir
    Path temp;

    private Path base;
    private Path project;
    private Path home;
    private JobConfinementComposer composer;
    private ProjectEnrolment enrolment;

    @BeforeEach
    void setUp() throws IOException {
        base = Files.createDirectories(temp.resolve("base"));
        project = Files.createDirectories(temp.resolve("project"));
        home = Files.createDirectories(temp.resolve("home"));
        composer = new JobConfinementComposer(base, Files.createDirectories(temp.resolve("system-temp")),
                Files.createDirectories(temp.resolve("dev")), null);
        enrolment = new ProjectEnrolment("project-one", project.toString(), Instant.parse("2026-12-15T10:00:00Z"),
                false, null, null, List.of(), List.of(), Build.defaults(), Map.of(), new TreeMap<>(), new TreeMap<>(),
                new TreeMap<>(), List.of(), List.of(), null, List.of("~/.m2/settings.xml"), new TreeMap<>(), null, null);
    }

    @Test
    @DisplayName("a build job reads the named credential file and a worker of the same project does not")
    void buildReadsNamedCredentialFileAndWorkerDoesNot() {
        var build = composer.forJob(enrolment,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), null, null, false);
        var worker = composer.forJob(enrolment,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), RoleClass.WRITER, null, false);
        var credential = home.resolve(".m2/settings.xml").toAbsolutePath().normalize();

        assertAll("the credential grant is build-only",
                () -> assertTrue(build.listedReadSet(), "the build read set is listed"),
                () -> assertTrue(build.readPaths().contains(credential), "the build reads the named credential file"),
                () -> assertFalse(build.readPaths().contains(home.resolve(".ssh").toAbsolutePath().normalize()),
                        "the build does not read an unnamed credential location"),
                () -> assertTrue(worker.listedReadSet(), "the worker read set stays listed"),
                () -> assertFalse(worker.readPaths().contains(credential),
                        "the worker never reads the build credential file"));
    }

    @Test
    @DisplayName("a build's listed read set carries no base, session bus or engine socket and no deny list")
    void buildListedReadSetOmitsDenials() throws Exception {
        var bus = Files.createDirectories(temp.resolve("run-user")).resolve("bus");
        var listedComposer = new JobConfinementComposer(base, Files.createDirectories(temp.resolve("system-temp")),
                Files.createDirectories(temp.resolve("dev")), bus);
        var build = listedComposer.forJob(enrolment,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), null, null, false);

        assertAll("the build's listed read set omits the denials",
                () -> assertTrue(build.listedReadSet(), "the build read set is listed"),
                () -> assertTrue(build.deniedPaths().isEmpty(), "the listed read set has an empty deny list"),
                () -> assertFalse(build.readPaths().contains(base.toAbsolutePath().normalize()),
                        "the runtime base is absent from the listed read set"),
                () -> assertFalse(build.readPaths().contains(bus.toAbsolutePath().normalize()),
                        "the session bus socket is absent from the listed read set"),
                () -> {
                    for (var socket : List.of("/var/run/docker.sock", "/run/docker.sock",
                            "/run/docker/docker.sock")) {
                        assertFalse(build.readPaths().contains(Path.of(socket)),
                                "an engine socket is absent from the listed read set");
                    }
                },
                () -> assertTrue(build.launcherArguments().contains("--listed-read"),
                        "the launcher vector carries the listed-read flag"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a named credential file that links to another credential file is refused")
    void symlinkToAnotherCredentialIsRefused() throws Exception {
        Files.createDirectories(home.resolve(".m2"));
        Files.writeString(home.resolve(".netrc"), "machine example.invalid");
        Files.createSymbolicLink(home.resolve(".m2/settings.xml"), home.resolve(".netrc"));
        var build = composer.forJob(enrolment,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), null, null, false);
        var credential = home.resolve(".m2/settings.xml").toAbsolutePath().normalize();

        assertFalse(build.readPaths().contains(credential),
                "a symlink to another credential file is not granted");
    }

    @Test
    @DisplayName("the selected Java installation is granted to a build job")
    void javaHomeIsGranted() throws Exception {
        var javaHome = Files.createDirectories(temp.resolve("jdk"));
        var withJava = enrolment.toBuilder()
                .buildEnvironment(new TreeMap<>(Map.of("JAVA_HOME", javaHome.toString()))).build();
        var build = composer.forJob(withJava,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), null, null, false);

        assertTrue(build.readPaths().contains(javaHome.toAbsolutePath().normalize()),
                "the build reads the selected Java installation");
    }

    @Test
    @DisplayName("a JAVA_HOME that is relative or lies under the credential location is refused")
    void javaHomeRefusal() throws Exception {
        var withRelative = enrolment.toBuilder()
                .buildEnvironment(new TreeMap<>(Map.of("JAVA_HOME", "relative-jdk"))).build();
        var build = composer.forJob(withRelative,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), null, null, false);

        assertFalse(build.readPaths().stream().anyMatch(path -> path.endsWith(Path.of("relative-jdk"))),
                "a relative JAVA_HOME is never granted to a build job");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a write path containing a compiled credential file is not granted")
    void writePathContainingCredentialIsRefused() throws Exception {
        var gradleHome = Files.createDirectories(home.resolve(".gradle"));
        Files.writeString(gradleHome.resolve("gradle.properties"), "token=value");
        var withWritePath = enrolment.toBuilder().writePaths(List.of(gradleHome.toString())).build();
        var build = composer.forJob(withWritePath,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()),
                WorkerReadSet.builder().home(home).build(), List.of(), null, null, false);

        assertFalse(build.readPaths().contains(gradleHome.toAbsolutePath().normalize()),
                "a write path containing a credential file is not granted");
    }
}
