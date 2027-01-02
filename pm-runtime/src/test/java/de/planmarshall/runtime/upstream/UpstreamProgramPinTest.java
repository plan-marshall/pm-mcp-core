/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.catalogue.Catalogue;
import de.planmarshall.core.catalogue.ServerTemplate;
import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.runtime.job.InstallationDigest;
import de.planmarshall.runtime.kit.KitDigests;
import de.planmarshall.runtime.kit.KitItemKind;
import de.planmarshall.runtime.kit.KitItemRecord;
import de.planmarshall.runtime.kit.KitItemUsers;
import de.planmarshall.runtime.kit.KitOrigin;
import de.planmarshall.runtime.kit.KitProgramRefusal;
import de.planmarshall.runtime.kit.KitRegistryStore;
import de.planmarshall.runtime.kit.KitServer;
import de.planmarshall.runtime.kit.KitSource;
import de.planmarshall.runtime.kit.KitSourceKind;
import de.planmarshall.runtime.kit.KitStatus;
import de.planmarshall.runtime.kit.KitVerdicts;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The verification of a local upstream MCP server's program against its template pin before every start (Job Runtime
 * § Local Upstream MCP Servers; Domain Extensions § Local MCP Server Templates; PM-WATCH-JOB-52): a changed executable, a
 * changed, added or retargeted package file, a bare {@code argv[0]}, a shared prefix and a script outside the pin are
 * refused {@code program_unverified} before any spawn, told to the item refusal port; a relative {@code argv} element that
 * names a file of the project refuses that start alone; an unchanged executable and package start.
 */
@EnableGeneratorController
@Timeout(value = 120, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server program pin verification")
class UpstreamProgramPinTest {

    private static final String SHARED = "is a shared directory; install the server in a directory of its own";

    @TempDir
    Path temp;

    private UpstreamFixture.Pool pool;

    @BeforeEach
    void setUp() throws IOException {
        pool = new UpstreamFixture.Pool(temp);
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.close();
        }
    }

    private static Path executable(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, Files.readAllBytes(UpstreamFixture.fixtureServer()));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"));
        return file;
    }

    private static InstallationDigest.Result.Digest packageDigest(Path prefix) {
        return assertInstanceOf(InstallationDigest.Result.Digest.class,
                InstallationDigest.packageInstallation(prefix), "the fixture package can be digested");
    }

    private Path packageFixture(int dependencies) throws IOException {
        var prefix = Files.createDirectories(temp.resolve("pkg-" + UpstreamFixture.templateId()));
        executable(prefix.resolve("bin/srv"));
        Files.createDirectories(prefix.resolve("lib"));
        for (var index = 0; index < dependencies; index++) {
            Files.writeString(prefix.resolve("lib/dep" + index + ".txt"), "dependency " + index);
        }
        return prefix;
    }

    private UpstreamFixture.TemplateSpec packageSpec(Path prefix, String... arguments) {
        var argv = new ArrayList<String>();
        argv.add(prefix.resolve("bin/srv").toString());
        argv.addAll(List.of(arguments));
        return UpstreamFixture.templateWithPin(UpstreamFixture.templateId(), UpstreamFixture.version(), argv,
                List.of(), List.of(), ServerTemplate.State.PER_WORKER,
                new ServerTemplate.PackagePin("package", "srv", "1.0.0", packageDigest(prefix).sha256()));
    }

    private UpstreamFixture.TemplateSpec executableSpec(Path program, String... arguments) {
        var argv = new ArrayList<String>();
        argv.add(program.toString());
        argv.addAll(List.of(arguments));
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(), argv, List.of(),
                List.of(), ServerTemplate.State.PER_WORKER);
    }

    private UpstreamRefusal refused(Catalogue catalogue, UpstreamFixture.TemplateSpec spec) {
        UpstreamProgramRefusal port = createMock(UpstreamProgramRefusal.class);
        port.programUnverified(spec.reference(), UpstreamFixture.pin(catalogue));
        expectLastCall().once();
        replay(port);
        return refused(catalogue, spec, port);
    }

    /** A start refused by what this project holds: the port is not told, and the message names the file. */
    private void refusedHere(UpstreamFixture.TemplateSpec spec, String file) {
        var refusal = refused(UpstreamFixture.catalogue(pool.base, spec), spec, UpstreamFixture.Pool.untold());

        assertTrue(refusal.getMessage().contains("the project holds a file '" + file + "'"),
                "the message names the file of the project");
    }

    private UpstreamRefusal refused(Catalogue catalogue, UpstreamFixture.TemplateSpec spec,
            UpstreamProgramRefusal port) {
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reference = spec.reference();
        var pin = UpstreamFixture.pin(catalogue);
        var launcher = pool.launcher(catalogue, port);

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(reference, pin, pool.enrolment, owner),
                "the program is refused before the spawn");

        verify(port);
        assertAll("The program_unverified refusal",
                () -> assertEquals(UpstreamRefusal.Reason.PROGRAM_UNVERIFIED, refusal.reason(),
                        "the refusal reason is program_unverified"),
                () -> assertEquals("program_unverified", refusal.code(), "the refusal code is program_unverified"),
                () -> assertEquals(spec.reference(), refusal.template(), "the refusal names the template"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
        return refusal;
    }

    @Test
    @DisplayName("a changed executable is refused before the spawn")
    void changedExecutable() throws Exception {
        var program = executable(temp.resolve("executable/server"));
        var spec = executableSpec(program);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        Files.writeString(program, "#!/bin/sh\necho changed\n");

        refused(catalogue, spec);
    }

    @Test
    @DisplayName("a package with a changed dependency file is refused before the spawn")
    void changedDependency() throws Exception {
        var prefix = packageFixture(1);
        var spec = packageSpec(prefix);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        Files.writeString(prefix.resolve("lib/dep0.txt"), "changed dependency");

        refused(catalogue, spec);
    }

    @Test
    @DisplayName("a package with a file added is refused before the spawn")
    void addedFile() throws Exception {
        var prefix = packageFixture(1);
        var spec = packageSpec(prefix);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        Files.writeString(prefix.resolve("lib/added.txt"), "added");

        refused(catalogue, spec);
    }

    @Test
    @DisplayName("a package with a link retargeted is refused before the spawn")
    void retargetedLink() throws Exception {
        var prefix = packageFixture(2);
        var link = Files.createSymbolicLink(prefix.resolve("lib/link"), Path.of("dep0.txt"));
        var spec = packageSpec(prefix);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        Files.delete(link);
        Files.createSymbolicLink(prefix.resolve("lib/link"), Path.of("dep1.txt"));

        refused(catalogue, spec);
    }

    @Test
    @DisplayName("a bare name as argv[0] is refused before the spawn")
    void bareName() {
        var spec = UpstreamFixture.templateWithPin(UpstreamFixture.templateId(), UpstreamFixture.version(),
                List.of("sh"), List.of(), List.of(), ServerTemplate.State.PER_WORKER,
                new ServerTemplate.PackagePin("executable", "sh", null, UpstreamFixture.digest()));
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);

        refused(catalogue, spec);
    }

    @Test
    @DisplayName("a package below a shared system directory is refused before a file is read")
    void sharedPrefix() {
        // Contract: /etc/hosts is a regular file whose installation prefix is the shared root
        var spec = UpstreamFixture.templateWithPin(UpstreamFixture.templateId(), UpstreamFixture.version(),
                List.of("/etc/hosts"), List.of(), List.of(), ServerTemplate.State.PER_WORKER,
                new ServerTemplate.PackagePin("package", "hosts", "1.0.0", UpstreamFixture.digest()));
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);

        var refusal = refused(catalogue, spec);

        assertTrue(refusal.getMessage().contains("directory of its own"),
                "the message says how to install it");
    }

    @Test
    @DisplayName("a package below the home, above the home and below ~/.local is refused before the spawn")
    void sharedHomePrefixesRefused() throws Exception {
        var previousHome = System.getProperty("user.home");
        // Contract: InstallationDigest reads the user.home system property for the home shared prefixes
        var home = Files.createDirectories(temp.resolve("fake-home/owner"));
        try {
            System.setProperty("user.home", home.toString());
            var homeFile = writeProgram(home.resolve("bin/server"));
            var aboveFile = writeProgram(home.getParent().resolve("bin/server"));
            var localFile = writeProgram(home.resolve(".local/bin/server"));
            var homeSpec = packageSpecWithFile(homeFile);
            var aboveSpec = packageSpecWithFile(aboveFile);
            var localSpec = packageSpecWithFile(localFile);

            var atHome = refused(UpstreamFixture.catalogue(pool.base, homeSpec), homeSpec);
            var above = refused(UpstreamFixture.catalogue(pool.base, aboveSpec), aboveSpec);
            var local = refused(UpstreamFixture.catalogue(pool.base, localSpec), localSpec);

            // the digest of each pin is no digest of anything, so only the message tells the rule from a mismatch
            assertAll("The refusal of a shared home directory",
                    () -> assertTrue(atHome.getMessage().contains(SHARED), "the home is a shared directory"),
                    () -> assertTrue(above.getMessage().contains(SHARED), "the directory above it is shared"),
                    () -> assertTrue(local.getMessage().contains(SHARED), "~/.local is a shared directory"));
        } finally {
            System.setProperty("user.home", previousHome);
        }
    }

    private static Path writeProgram(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#!/bin/sh\n");
        return file;
    }

    private static UpstreamFixture.TemplateSpec packageSpecWithFile(Path file) {
        return UpstreamFixture.templateWithPin(UpstreamFixture.templateId(), UpstreamFixture.version(),
                List.of(file.toString()), List.of(), List.of(), ServerTemplate.State.PER_WORKER,
                new ServerTemplate.PackagePin("package", "server", "1.0.0", UpstreamFixture.digest()));
    }

    @Test
    @DisplayName("a failing refusal port leaves the primary program refusal and keeps its fault")
    void failingRefusalPortKeepsPrimaryRefusal() throws Exception {
        var prefix = packageFixture(0);
        var spec = packageSpec(prefix);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        UpstreamProgramRefusal port = createMock(UpstreamProgramRefusal.class);
        var fault = new IllegalStateException("the registry is unreadable");
        port.programUnverified(spec.reference(), pin);
        expectLastCall().andThrow(fault);
        replay(port);
        Files.writeString(prefix.resolve("bin/srv"), "#!/bin/sh\necho changed\n");
        var reference = spec.reference();
        var launcher = pool.launcher(catalogue, port);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(reference, pin, pool.enrolment, owner),
                "the primary refusal still reaches the caller");

        assertAll("The primary refusal",
                () -> assertEquals(UpstreamRefusal.Reason.PROGRAM_UNVERIFIED, refusal.reason(),
                        "the primary reason is program_unverified"),
                () -> assertTrue(refusal.getSuppressed().length == 1 && refusal.getSuppressed()[0] == fault,
                        "the port fault is suppressed on the refusal"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
    }

    @Test
    @DisplayName("an unreadable file of a package is refused before the spawn")
    void unreadableFile() throws Exception {
        var prefix = packageFixture(0);
        var dependency = Files.writeString(prefix.resolve("lib/dep.txt"), "dependency");
        var spec = packageSpec(prefix);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        Files.setPosixFilePermissions(dependency, PosixFilePermissions.fromString("---------"));
        try {
            refused(catalogue, spec);
        } finally {
            Files.setPosixFilePermissions(dependency, PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    @DisplayName("a script named outside the pin is refused for an executable, absolute and relative")
    void scriptOutsideExecutablePin() throws Exception {
        var program = executable(temp.resolve("executable/server"));
        var absolute = executable(temp.resolve("outside/script.sh"));
        var relativeName = "script-" + UpstreamFixture.templateId() + ".sh";
        executable(pool.projectRoot.resolve(relativeName));
        var absoluteSpec = executableSpec(program, absolute.toString());
        var relativeSpec = executableSpec(program, relativeName);

        refused(UpstreamFixture.catalogue(pool.base, absoluteSpec), absoluteSpec);
        refusedHere(relativeSpec, relativeName);
    }

    @Test
    @DisplayName("a script named outside the pin is refused for a package, absolute and relative")
    void scriptOutsidePackagePin() throws Exception {
        var prefix = packageFixture(0);
        var absolute = executable(temp.resolve("outside/script.sh"));
        var relativeName = "script-" + UpstreamFixture.templateId() + ".sh";
        executable(pool.projectRoot.resolve(relativeName));
        var absoluteSpec = packageSpec(prefix, absolute.toString());
        var relativeSpec = packageSpec(prefix, relativeName);

        var refusal = refused(UpstreamFixture.catalogue(pool.base, absoluteSpec), absoluteSpec);
        refusedHere(relativeSpec, relativeName);
        assertTrue(refusal.getMessage().contains("start script of its installation"),
                "the message says to use the start script");
    }

    @Test
    @DisplayName("a relative script that crosses a symbolic link is refused outside the pin")
    void relativeScriptAcrossSymlinkRefused() throws Exception {
        var prefix = packageFixture(0);
        var target = Files.createDirectories(pool.projectRoot.resolve("deep/sub"));
        writeProgram(target.getParent().resolve("server.sh"));
        var link = Files.createSymbolicLink(pool.projectRoot.resolve("link"), pool.projectRoot.relativize(target));
        var spec = packageSpec(prefix, link.getFileName() + "/../server.sh");

        refusedHere(spec, link.getFileName() + "/../server.sh");
    }

    @Test
    @DisplayName("matched control: a program that runs a script of the project is refused and not started")
    void interpreterWithAScriptOfTheProject() throws Exception {
        // Contract: node server.js is the form in which a server is started by the script of a package
        var node = executable(temp.resolve("executable/node"));
        writeProgram(pool.projectRoot.resolve("server.js"));

        refusedHere(executableSpec(node, "server.js"), "server.js");
    }

    @Test
    @DisplayName("an absolute file outside the pin is told to the port also behind a relative file of the project")
    void absoluteFileBehindARelativeOne() throws Exception {
        var program = executable(temp.resolve("executable/server"));
        var absolute = executable(temp.resolve("outside/script.sh"));
        writeProgram(pool.projectRoot.resolve("stdio"));
        var spec = executableSpec(program, "stdio", absolute.toString());

        var refusal = refused(UpstreamFixture.catalogue(pool.base, spec), spec);

        assertTrue(refusal.getMessage().contains(absolute.toString()), "the message names the absolute file");
    }

    @Test
    @DisplayName("an unchanged executable and package start, also with a directory outside the pin")
    void matchedControlsStart() throws Exception {
        var program = executable(temp.resolve("executable/server"));
        var outsideDirectory = Files.createDirectories(temp.resolve("outside-dir"));
        var executableSpec = executableSpec(program, outsideDirectory.toString());
        var executableCatalogue = UpstreamFixture.catalogue(pool.base, executableSpec);
        var executable = pool.start(executableCatalogue, executableSpec,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        var prefix = packageFixture(1);
        var packageSpec = packageSpec(prefix, prefix.resolve("lib/dep0.txt").toString(),
                outsideDirectory.toString());
        var packageCatalogue = UpstreamFixture.catalogue(pool.base, packageSpec);
        var packaged = pool.start(packageCatalogue, packageSpec,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));

        assertAll("The matched controls start",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, executable.state(),
                        "the unchanged executable starts"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, packaged.state(),
                        "the unchanged package starts"));
    }

    private KitRegistryStore registry() {
        KitItemUsers users = createMock(KitItemUsers.class);
        expect(users.usersOf(anyString())).andStubReturn(List.of());
        replay(users);
        return new KitRegistryStore(KitRegistryStore.file(temp.resolve("registry-base")),
                new FileLockManager(_ -> {
                }), List::of, users);
    }

    /** @return the id of the active item registered for the template and pin */
    private static String registeredServer(KitRegistryStore registry, TemplateRef reference, String pin) {
        var itemId = "s" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        var item = KitItemRecord.builder().id(itemId).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                .source(new KitSource(KitSourceKind.TEMPLATE, reference.text(), null, pin, null))
                .recordedAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .licence(null).digests(Map.of(KitDigests.TOOL_LIST, UpstreamFixture.digest()))
                .verdicts(KitVerdicts.clean())
                .labels(new ItemLabels("general", Set.of(), Set.of("ui"), Set.of()))
                .provides("browser:" + UpstreamFixture.templateId()).refines(null).reference(false)
                .status(KitStatus.active()).server(new KitServer(false, null, null, List.of())).build();
        registry.add(item, 0L);
        return itemId;
    }

    @Test
    @DisplayName("argv stdio is refused where the project holds a file stdio; the item stays active and starts elsewhere")
    void projectFileLeavesTheItemActive() throws Exception {
        // Contract: stdio is the transport argument many servers take
        var spec = executableSpec(executable(temp.resolve("executable/server")), "stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var registry = registry();
        var itemId = registeredServer(registry, spec.reference(), pin);
        var launcher = pool.launcher(catalogue, new KitProgramRefusal(registry));
        var reference = spec.reference();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var file = writeProgram(pool.projectRoot.resolve("stdio"));

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(reference, pin, pool.enrolment, owner), "the start in this project is refused");
        var launchesOfTheRefusal = UpstreamFixture.launches(pool.argsLog);
        var statusAfterTheRefusal = registry.read().registered().get(itemId).status();
        var otherRoot = Files.createDirectories(temp.resolve("other-project"));
        var elsewhere = launcher.start(reference, pin, UpstreamFixture.enrolment(otherRoot), owner);
        pool.started.add(elsewhere);

        assertAll("The server with the argument stdio",
                () -> assertEquals(UpstreamRefusal.Reason.PROGRAM_UNVERIFIED, refusal.reason(),
                        "the refusal is program_unverified"),
                () -> assertTrue(Files.exists(file), "the project holds the file of that name"),
                () -> assertTrue(launchesOfTheRefusal.isEmpty(), "the refused start spawned nothing"),
                () -> assertEquals(KitStatus.active(), statusAfterTheRefusal, "the item stays active"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, elsewhere.state(),
                        "the server starts in a project without the file"));
    }

    @Test
    @DisplayName("a program refusal marks the registered item of the template and pin refused")
    void refusalMarksRegisteredItemRefused() throws Exception {
        var prefix = packageFixture(0);
        var spec = packageSpec(prefix);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var registry = registry();
        var itemId = registeredServer(registry, spec.reference(), pin);
        Files.writeString(prefix.resolve("bin/srv"), "#!/bin/sh\necho changed\n");
        var refusalPort = new KitProgramRefusal(registry);
        var launcher = pool.launcher(catalogue, refusalPort);
        var reference = spec.reference();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(reference, pin, pool.enrolment, owner),
                "the changed package is refused");

        assertAll("The registered item of the template and pin",
                () -> assertEquals(UpstreamRefusal.Reason.PROGRAM_UNVERIFIED, refusal.reason(),
                        "the refusal is program_unverified"),
                () -> assertEquals(KitStatus.refused(KitProgramRefusal.PROGRAM_UNVERIFIED),
                        registry.read().registered().get(itemId).status(), "the item reads refused"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
    }

    @Test
    @DisplayName("a template the catalogue does not hold is refused template_unknown and tells no refusal port")
    void unknownTemplate() throws Exception {
        var held = executableSpec(executable(temp.resolve("executable/server")));
        var catalogue = UpstreamFixture.catalogue(pool.base, held);
        var unknown = TemplateRef.parse(
                UpstreamFixture.templateId() + "@" + UpstreamFixture.version());
        UpstreamProgramRefusal port = createMock(UpstreamProgramRefusal.class);
        replay(port);
        var pin = UpstreamFixture.pin(catalogue);
        var launcher = pool.launcher(catalogue, port);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(unknown, pin, pool.enrolment, owner),
                "the unknown template is refused");

        verify(port);
        assertEquals(UpstreamRefusal.Reason.TEMPLATE_UNKNOWN, refusal.reason(),
                "the refusal is template_unknown");
    }
}
