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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * When a tree is prepared (PM-EXEC-4), without a runner. Contract literals that stay: the names of the descriptors and
 * lockfiles, the arguments of npm and the verb.
 */
@EnableGeneratorController
@DisplayName("TreePreparation")
class TreePreparationTest {

    @TempDir
    Path tree;

    private final TreePreparation preparation = new TreePreparation(new TreeSetup());
    private JobId job;

    @BeforeEach
    void describe() throws IOException {
        job = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        write("package.json", "{}");
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(tree.resolve(name), content);
    }

    private TreePreparation.Need need() {
        return TreePreparation.needOf(tree, BuildSystem.NPM).orElseThrow();
    }

    private TreePreparation.Run begun() {
        var run = preparation.before(tree, List.of(need())).orElseThrow().run();
        preparation.bind(run, job);
        return run;
    }

    private JobRecord ended(Fate fate) {
        return JobRecord.builder().jobId(job).execution(JobRecord.Execution.PROCESS)
                .scope(new Scope(Scope.Type.WORKSPACE, null)).budgetKey("npm:prepare").budgetSeconds(300)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .argvDigest(RuntimeGenerators.sha256Digests().next()).status(Status.ENDED).fate(fate).outcomeRow(9)
                .confinement(JobRecord.Confinement.UNAVAILABLE).egress(JobRecord.Egress.UNENFORCED)
                .clampedValues(List.of())
                .createdAt(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next())).build();
    }

    @Test
    @DisplayName("a tree without a descriptor of the build system needs nothing")
    void nothingToPrepare() {
        assertAll(
                () -> assertEquals(Optional.empty(), TreePreparation.needOf(tree, BuildSystem.GRADLE),
                        "there is no Gradle descriptor"),
                () -> assertEquals("npm:prepare", new TreePreparation.Step.Install(BuildSystem.NPM).budgetKey(),
                        "the budget key names the build system"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"package.json", "package-lock.json", "npm-shrinkwrap.json"})
    @DisplayName("each file npm installs from makes the preparation due again")
    void changedInput(String name) throws Exception {
        begun();
        preparation.settled(ended(Fate.SUCCEEDED), false);
        var unchanged = preparation.before(tree, List.of(need()));

        write(name, "{\"changed\":true}");

        assertAll(
                () -> assertTrue(unchanged.isEmpty(), "the prepared tree needs nothing"),
                () -> assertTrue(preparation.before(tree, List.of(need())).orElseThrow().fresh(), "the change begins a new run"));
    }

    @Test
    @DisplayName("a file npm does not install from changes nothing")
    void otherFile() throws Exception {
        begun();
        preparation.settled(ended(Fate.SUCCEEDED), false);

        write("index.js", "changed");

        assertTrue(preparation.before(tree, List.of(need())).isEmpty(), "the prepared tree needs nothing");
    }

    @Test
    @DisplayName("while a run goes on, a build that needs it and one that does not both wait for it")
    void waiting() {
        var run = begun();

        var same = preparation.before(tree, List.of(need())).orElseThrow();
        var other = preparation.before(tree, List.of()).orElseThrow();
        var elsewhere = preparation.before(tree.resolveSibling("elsewhere"), List.of());

        assertAll(
                () -> assertEquals(new TreePreparation.Wait(run, true, false), same, "the second build needs the run"),
                () -> assertEquals(new TreePreparation.Wait(run, false, false), other, "another build only waits"),
                () -> assertTrue(elsewhere.isEmpty(), "a build of another tree starts"));
    }

    @ParameterizedTest
    @EnumSource(value = Fate.class, mode = EnumSource.Mode.EXCLUDE, names = "SUCCEEDED")
    @DisplayName("a run that did not succeed is its waiters' failure, and the tree is still due")
    void failedRun(Fate fate) {
        var run = begun();
        var failed = ended(fate == Fate.REFUSED ? Fate.FAILED : fate).toBuilder().spawnedAt(Instant.now()).build();

        preparation.settled(failed, false);

        assertAll(
                () -> assertEquals(Optional.of(failed), run.failure(), "the waiters read the failed job"),
                () -> assertFalse(preparation.prepares(job), "the job prepares nothing any more"),
                () -> assertTrue(preparation.before(tree, List.of(need())).orElseThrow().fresh(), "the next build tries again"));
    }

    @Test
    @DisplayName("a worktree keeps its creation, also where the file system reports the last change in its place")
    void creationOfWorktree() {
        var added = FileTime.from(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()));
        var earlier = FileTime.from(added.toInstant().minusMillis(Generators.integers(1, 500).next()));
        var installed = FileTime.from(added.toInstant().plusSeconds(Generators.integers(1, 600).next()));

        assertAll(
                () -> assertEquals(earlier.toInstant(), TreePreparation.createdAt(earlier, added),
                        "a recorded creation is taken"),
                () -> assertEquals(added.toInstant(), TreePreparation.createdAt(installed, added),
                        "a later change of the directory is not"));
    }

    @Test
    @DisplayName("the remembered trees that are gone are forgotten, the others are not")
    void forgetsGoneTrees() throws Exception {
        begun();
        preparation.settled(ended(Fate.SUCCEEDED), false);
        preparation.forgetGoneTrees();
        var kept = preparation.before(tree, List.of(need()));
        var asked = need();
        Files.delete(tree.resolve("package.json"));
        Files.delete(tree);

        preparation.forgetGoneTrees();

        assertAll(
                () -> assertTrue(kept.isEmpty(), "the tree that is there is remembered"),
                () -> assertTrue(preparation.before(tree, List.of(asked)).orElseThrow().fresh(), "the tree that is gone is not"));
    }

    @Test
    @DisplayName("an abandoned or refused run leaves the tree due and names no failure of a job")
    void withoutSettledJob() {
        var drained = begun();
        preparation.settled(ended(Fate.KILLED), true);
        var unrecorded = begun();
        preparation.abandon(job);
        var refused = begun();
        preparation.refused(refused, "executable_digest_mismatch");
        preparation.abandon(refused);

        assertAll(
                () -> assertTrue(drained.failure().isEmpty(), "a drain says nothing about the tree"),
                () -> assertTrue(unrecorded.failure().isEmpty(), "an unrecorded end names no job"),
                () -> assertNotEquals(drained, unrecorded, "each attempt is a run of its own"),
                () -> assertEquals(Optional.of("executable_digest_mismatch"), refused.refusal(),
                        "the waiters read the refusal"),
                () -> assertTrue(preparation.before(tree, List.of(need())).orElseThrow().fresh(), "the tree is still due"));
    }

    @Test
    @DisplayName("the default of npm is a lockfile install only where a lockfile is; another template stays")
    void npmTemplate() throws Exception {
        DefaultTemplates shipped = new RecordDefaultTemplates();
        var templates = TreePreparation.templates(shipped, tree);
        var without = templates.template(BuildSystem.NPM, TreePreparation.VERB).orElseThrow();
        var install = templates.template(BuildSystem.NPM, "install").orElseThrow();
        var verify = templates.template(BuildSystem.NPM, "verify");

        write("npm-shrinkwrap.json", "{}");
        var with = templates.template(BuildSystem.NPM, TreePreparation.VERB).orElseThrow();

        assertAll(
                () -> assertEquals(Argv.of("install", "--no-package-lock"), without.template(), "no lockfile is written"),
                () -> assertEquals(JobRecord.TemplateSource.RELEASE, without.source(), "the level is the record's"),
                () -> assertEquals(Argv.of("ci"), with.template(), "the lockfile is installed"),
                () -> assertEquals(Argv.of("install"), install.template(), "another npm template stays without a lockfile"),
                () -> assertEquals(JobRecord.TemplateSource.RELEASE, install.source(),
                        "the other template keeps its level"),
                () -> assertTrue(verify.isEmpty(), "no shipped npm verify default remains"));
    }

    @Test
    @DisplayName("a tree that is gone has no identity; one that cannot be read is an error")
    void identity() throws Exception {
        var loop = tree.resolve("loop");
        Files.createSymbolicLink(loop, loop);
        var below = loop.resolve("child");

        assertAll(
                () -> assertTrue(TreePreparation.identityOf(tree.resolve("gone")).isEmpty(), "a missing tree has none"),
                () -> assertThrows(UncheckedIOException.class, () -> TreePreparation.identityOf(below),
                        "a path through a link to itself cannot be read"));
    }

    @Test
    @DisplayName("a template the operator set for the machine stays, also without a lockfile")
    void machineTemplate() {
        var machine = new DefaultTemplates.DefaultTemplate(Argv.of("ci"), JobRecord.TemplateSource.MACHINE);
        DefaultTemplates defaults = createMock(DefaultTemplates.class);
        expect(defaults.template(BuildSystem.NPM, TreePreparation.VERB)).andReturn(Optional.of(machine));
        replay(defaults);

        var found = TreePreparation.templates(defaults, tree).template(BuildSystem.NPM, TreePreparation.VERB);

        assertEquals(Optional.of(machine), found, "the operator's template is not replaced");
    }

    @Test
    @DisplayName("where no creation is recorded, a checkout is told apart by the file git writes once at its creation")
    void checkoutWithoutCreation(@TempDir Path checkout) throws Exception {
        var description = Files.writeString(Files.createDirectory(checkout.resolve(".git")).resolve("description"), "");
        var written = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        Files.setLastModifiedTime(description, FileTime.from(written));
        // the last change in the place of the creation, as a file system without creation times reports it
        Files.setLastModifiedTime(checkout,
                Files.readAttributes(checkout, BasicFileAttributes.class).creationTime());

        var before = TreePreparation.identityOf(checkout);
        var again = TreePreparation.identityOf(checkout);
        Files.setLastModifiedTime(description, FileTime.from(written.plusSeconds(1)));
        var another = TreePreparation.identityOf(checkout);

        assertAll(
                () -> assertEquals(before, again, "the same checkout keeps its identity"),
                () -> assertNotEquals(before, another, "a checkout created later is another one"));
    }

    @Test
    @DisplayName("a checkout has the creation its file system records, and none where that reports the last change")
    void creationOfCheckout() {
        var created = FileTime.from(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()));
        var changed = FileTime.from(created.toInstant().plusSeconds(Generators.integers(1, 600).next()));

        assertAll(
                () -> assertEquals(Optional.of(created.toInstant()), TreePreparation.recordedCreation(created, changed),
                        "a recorded creation is taken"),
                () -> assertEquals(Optional.empty(), TreePreparation.recordedCreation(changed, changed),
                        "the last change in its place is not"));
    }
}
