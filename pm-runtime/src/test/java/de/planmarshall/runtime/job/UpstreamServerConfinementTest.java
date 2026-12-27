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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.CredentialLocations;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The confinement of a local upstream MCP server (PM-SEC-5; Job Runtime § Local Upstream MCP Servers): a listed read
 * set that holds the project root, the program of the template and the owner's worktree, and that reaches neither the
 * credential file an enrolment names for its builds nor a home credential location, by reading or by writing.
 * <p>
 * Contract literals that stay: the credential locations {@code .m2/settings.xml}, {@code .m2} and {@code .ssh} of
 * Job Runtime § Worker Read Set, the device directory {@code /dev}, the root {@code /pm-absent} no machine has, and
 * the option names of {@code pm-exec}. The home, the project, the cache, the worktree, the program and the withheld file are generated or
 * temporary directories.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Upstream server confinement")
class UpstreamServerConfinementTest {

    private static final Path DEV = Path.of("/dev");

    @TempDir
    Path base;

    @TempDir
    Path project;

    @TempDir
    Path home;

    /**
     * @return a composer whose system temporary directory holds neither the home nor the project, which a
     *         {@link TempDir} below {@code /tmp} would otherwise lie in
     */
    private JobConfinementComposer composer() {
        return new JobConfinementComposer(base, Path.of("/pm-absent", words().next()), DEV, null);
    }

    /** @return an instance id of the pool's form, {@code u-} and 16 lower-case hex digits */
    private static String instanceId() {
        return "u-" + RuntimeGenerators.sha256Digests().next().substring(0, 16);
    }

    private static UpstreamServerScope scope(String program, Path worktree) {
        return new UpstreamServerScope(instanceId(), program, worktree);
    }

    private ProjectEnrolment enrolment(List<String> writePaths, List<String> credentialFiles) {
        return ConfinementFixture.enrolment(project, null, writePaths, Map.of(), List.of()).toBuilder()
                .buildCredentialFiles(credentialFiles).build();
    }

    /** @return whether a set of the confinement reaches the location: a path that equals, contains or lies inside it */
    private static boolean reaches(JobConfinement confinement, Path location) {
        var paths = new ArrayList<>(confinement.readPaths());
        paths.addAll(confinement.writePaths());
        return paths.stream().anyMatch(path -> path.startsWith(location) || location.startsWith(path));
    }

    @Test
    @DisplayName("the read set reaches neither ~/.m2/settings.xml nor ~/.ssh, and the project root stays readable")
    void theReadSetReachesNoCredentialLocation() throws Exception {
        var settings = Files.createDirectories(home.resolve(".m2")).resolve("settings.xml");
        Files.createFile(settings);
        var ssh = Files.createDirectories(home.resolve(".ssh"));
        var repository = Files.createDirectories(home.resolve(".m2/repository"));
        var enrolment = enrolment(List.of(home.resolve(".m2").toString(), repository.toString()),
                List.of("~/.m2/settings.xml"));

        var confinement = composer().forUpstreamServer(enrolment, scope(null, null), List.of(), home);

        assertAll("The server's sets",
                () -> assertTrue(confinement.listedReadSet(), "the server's read set is the listed one"),
                () -> assertEquals(List.of(), confinement.deniedPaths(), "a listed read set denies nothing"),
                () -> assertFalse(reaches(confinement, settings), "the build credential file is out of reach"),
                () -> assertFalse(reaches(confinement, ssh), "the SSH directory is out of reach"),
                () -> assertFalse(confinement.writePaths().contains(home.resolve(".m2")),
                        "a write path holding a credential is left out"),
                () -> assertTrue(confinement.writePaths().contains(repository),
                        "a cache without a credential stays writable"),
                () -> assertTrue(confinement.readPaths().contains(project), "the project root stays readable"),
                () -> assertTrue(confinement.writePaths().contains(project), "the project root stays writable"),
                () -> assertEquals(List.of(), confinement.readOnlyPaths(), "nothing is made read-only"),
                () -> assertEquals(List.of(), confinement.socketPaths(), "the server is given no socket"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, home.resolve(".m2").toString());
    }

    @Test
    @DisplayName("every compiled credential location of the home is out of reach of the server's sets")
    void noCompiledCredentialLocationIsReachable() {
        var confinement = composer().forUpstreamServer(enrolment(List.of(), List.of()), scope(null, null),
                List.of(), home);

        var reached = CredentialLocations.under(home).stream()
                .filter(location -> reaches(confinement, location)).toList();

        assertEquals(List.of(), reached, "no credential location is reachable");
    }

    @Test
    @DisplayName("the template's absolute program and the owner's worktree are read, a bare program name grants nothing")
    void theProgramAndTheWorktreeAreGranted(@TempDir Path install, @TempDir Path worktree) throws Exception {
        var program = Files.createFile(Files.createDirectories(install.resolve(words().next()).resolve("bin"))
                .resolve(words().next()));
        var enrolment = enrolment(List.of(), List.of());
        var composer = composer();

        var absolute = composer.forUpstreamServer(enrolment, scope(program.toString(), worktree), List.of(), home);
        var bare = composer.forUpstreamServer(enrolment, scope(words().next(), null), List.of(), home);

        assertAll("The grants of the scope",
                () -> assertTrue(absolute.readPaths().contains(program.toRealPath()), "the program is readable"),
                () -> assertTrue(absolute.readPaths().contains(program.toRealPath().getParent().getParent()),
                        "the program's installation prefix is readable"),
                () -> assertTrue(absolute.readPaths().contains(worktree.toAbsolutePath().normalize()),
                        "the owner's worktree is readable"),
                () -> assertFalse(absolute.writePaths().contains(worktree.toAbsolutePath().normalize()),
                        "a worktree outside the root is not writable"),
                () -> assertFalse(bare.readPaths().contains(program.toRealPath()),
                        "a bare program name grants no executable"),
                () -> assertEquals(absolute.writePaths(), bare.writePaths(), "the program changes no write path"));
    }

    @Test
    @DisplayName("a worktree in a credential location or the runtime base is left out and named in the refusal")
    void aRefusedWorktreeIsLeftOut() throws Exception {
        var ssh = Files.createDirectories(home.resolve(".ssh"));
        var inBase = base.resolve(words().next());
        var enrolment = enrolment(List.of(), List.of());

        var credential = composer().forUpstreamServer(enrolment, scope(null, ssh), List.of(), home);
        var protectedBase = composer().forUpstreamServer(enrolment, scope(null, inBase), List.of(), home);

        assertAll("The refused worktrees",
                () -> assertFalse(reaches(credential, ssh), "a credential worktree is not readable"),
                () -> assertFalse(protectedBase.readPaths().contains(inBase), "a worktree in the base is not readable"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, ssh.toString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, inBase.toString());
    }

    @Test
    @DisplayName("a program below .plan-marshall of the home grants no read of that tree")
    void aProgramInThePlanMarshallTreeGrantsNothing() throws Exception {
        // Contract: .plan-marshall is the protected tree of the home; bin is the directory an installation prefix has
        var tree = home.resolve(".plan-marshall");
        var program = Files.createFile(Files.createDirectories(tree.resolve("bin")).resolve(words().next()));
        var direct = Files.createFile(tree.resolve(words().next()));
        var enrolment = enrolment(List.of(), List.of());
        var composer = composer();

        var prefixed = composer.forUpstreamServer(enrolment, scope(program.toString(), null), List.of(), home);
        var beside = composer.forUpstreamServer(enrolment, scope(direct.toString(), null), List.of(), home);

        assertAll("The protected tree",
                () -> assertFalse(reaches(prefixed, tree), "a prefix that is the tree is not granted"),
                () -> assertFalse(reaches(beside, tree), "a program in the tree grants nothing of it"),
                () -> assertTrue(prefixed.readPaths().contains(project), "the project root stays readable"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a system temporary directory that holds the home is left out of the write set")
    void aTemporaryDirectoryThatHoldsTheHomeIsNotWritable() throws Exception {
        var ssh = Files.createDirectories(home.resolve(".ssh"));
        var holdsHome = new JobConfinementComposer(base, home.getParent(), DEV, null);
        var apart = composer();
        var enrolment = enrolment(List.of(), List.of());

        var confined = holdsHome.forUpstreamServer(enrolment, scope(null, null), List.of(), home);
        var control = apart.forUpstreamServer(enrolment, scope(null, null), List.of(), home);

        assertAll("The temporary directory",
                () -> assertFalse(confined.writePaths().contains(home.getParent()),
                        "a directory holding the home is not writable"),
                () -> assertFalse(reaches(confined, ssh), "the SSH directory stays out of reach"),
                () -> assertEquals(3, control.writePaths().size(),
                        "a directory apart from the home stays writable"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, home.getParent().toString());
    }

    @Test
    @DisplayName("a system temporary directory that holds the runtime base is left out of the write set")
    void aTemporaryDirectoryThatHoldsTheBaseIsNotWritable() throws Exception {
        // the base lies in a directory that holds neither the home nor the project, so only the base refuses it
        var nested = Files.createDirectories(base.resolve(words().next()));
        var holdsBase = new JobConfinementComposer(nested, base, DEV, null);
        var enrolment = enrolment(List.of(), List.of());

        var confined = holdsBase.forUpstreamServer(enrolment, scope(null, null), List.of(), home);

        assertFalse(confined.writePaths().stream().anyMatch(nested::startsWith),
                "no write path holds the runtime base");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, base.toString());
    }

    @Test
    @DisplayName("the ignored secret files it is given are the withheld list, logged and not passed to the launcher")
    void theWithheldFilesAreListedAndLogged() {
        // Contract: .env is a name on the compiled list of ignored secret files
        var secret = project.resolve(".env");
        var scope = scope(null, null);

        var confinement = composer().forUpstreamServer(enrolment(List.of(), List.of()), scope, List.of(secret), home);

        assertAll("The withheld files",
                () -> assertEquals(List.of(secret), confinement.withheldPaths(), "the given files are withheld"),
                () -> assertFalse(confinement.launcherArguments().contains(secret.toString()),
                        "the launcher does not take the list yet"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                RuntimeLogMessages.INFO.UPSTREAM_FILES_WITHHELD.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO, scope.instanceId());
    }

    @Test
    @DisplayName("a project root that is the home, holds a credential location or overlaps the base is refused")
    void anUnconfinableProjectRootIsRefused() {
        var atHome = ConfinementFixture.enrolment(home, null, List.of(), Map.of(), List.of());
        var inSsh = ConfinementFixture.enrolment(home.resolve(".ssh"), null, List.of(), Map.of(), List.of());
        var inBase = ConfinementFixture.enrolment(base.resolve(words().next()), null, List.of(), Map.of(), List.of());
        var writesBase = enrolment(List.of(base.resolve(words().next()).toString()), List.of());
        var scope = scope(null, null);
        var composer = composer();
        List<Path> none = List.of();

        assertAll("The refused roots",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> composer.forUpstreamServer(atHome, scope, none, home),
                        "a root that is the home is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> composer.forUpstreamServer(inSsh, scope, none, home),
                        "a root inside a credential location is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> composer.forUpstreamServer(inBase, scope, none, home),
                        "a root inside the runtime base is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> composer.forUpstreamServer(writesBase, scope, none, home),
                        "a write path inside the runtime base is refused"));
    }

    @Test
    @DisplayName("the scope refuses a blank instance id and a relative worktree")
    void theScopeRefusesABlankIdAndARelativeWorktree() {
        var id = instanceId();
        var relative = Path.of(words().next());

        assertAll("The scope's contract",
                () -> assertThrows(IllegalArgumentException.class, () -> new UpstreamServerScope(" ", null, null),
                        "a blank instance id is refused"),
                () -> assertThrows(NullPointerException.class, () -> new UpstreamServerScope(null, null, null),
                        "a null instance id is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new UpstreamServerScope(id, null, relative),
                        "a relative worktree is refused"));
    }
}
