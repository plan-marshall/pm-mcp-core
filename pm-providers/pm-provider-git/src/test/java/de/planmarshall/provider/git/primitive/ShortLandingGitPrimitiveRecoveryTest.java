/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.Outcome;
import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitChange;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitExpectation;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.provider.git.GitOperations;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * The git half of a short landing loses, repeats and strands nothing (PM-WF-16), on a real repository fixture: the
 * unit's change is explicit, a leftover branch is never pushed, the base is fetched before it is read, a worktree a
 * crash left is cleared, a rejected push is never a landing, and a removal checks every path before it deletes one and
 * keeps a document that changed after the intake.
 */
@EnableGeneratorController
@DisplayName("ShortLandingGitPrimitive: nothing lost, repeated or stranded")
class ShortLandingGitPrimitiveRecoveryTest {

    // the three landing variants are the contract values of the project's landing in force
    private static final String FILES = "landing.files";
    private static final String PULL_REQUEST = "landing.pull-request";
    private static final String MAIN = "landing.main";

    @TempDir
    Path temp;

    private ShortLandingRepository fixture;
    private ShortLandingGitPrimitive primitive;

    @BeforeEach
    void setUp() throws Exception {
        fixture = new ShortLandingRepository(temp);
        primitive = fixture.primitive();
    }

    private static String branch() {
        return "pm-mcp/land-" + Generators.letterStrings(4, 8).next();
    }

    private static String unitPath() {
        return ".marshall/config/unit-" + Generators.letterStrings(4, 8).next() + ".pmwf";
    }

    private static String text() {
        return "# " + Generators.letterStrings(4, 20).next() + "\n";
    }

    private PrepareRequest unit(String landing, String path, UnitChange change, @Nullable String branch) {
        return PrepareRequest.builder()
                .kind(ShortLandingKind.UNIT)
                .landing(landing)
                .primaryCheckout(fixture.repo)
                .baseBranch(fixture.defaultBranch)
                .branch(branch)
                .message(ShortLandingRepository.message())
                .paths(List.of(path))
                .unitChange(change)
                .build();
    }

    private PrepareRequest removal(String landing, Map<String, String> stored, @Nullable String branch) {
        return PrepareRequest.builder()
                .kind(ShortLandingKind.REMOVAL)
                .landing(landing)
                .primaryCheckout(fixture.repo)
                .baseBranch(fixture.defaultBranch)
                .branch(branch)
                .message(ShortLandingRepository.message())
                .paths(stored.keySet().stream().sorted().toList())
                .removalDigests(stored)
                .build();
    }

    private static PrepareRequest expecting(PrepareRequest request, UnitExpectation expectation) {
        return PrepareRequest.builder().kind(request.kind()).landing(request.landing())
                .primaryCheckout(request.primaryCheckout()).baseBranch(request.baseBranch())
                .branch(request.branch()).message(request.message()).paths(request.paths())
                .unitChange(request.unitChange()).unitExpectation(expectation).build();
    }

    /** The digests of documents the intake stored as the primary checkout holds them now. */
    private Map<String, String> stored(String... paths) {
        var digests = new HashMap<String, String>();
        for (var path : paths) {
            try {
                digests.put(path, StoreDigest.of(Files.readAllBytes(fixture.repo.resolve(path))).sha256());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return digests;
    }

    /**
     * The real git contract behind an EasyMock double, so one test replaces the answer of one operation; the calls
     * the primitive makes are delegated to the real repository.
     */
    private GitOperations delegating(Consumer<GitOperations> override) {
        GitOperations git = createMock(GitOperations.class);
        override.accept(git);
        expect(git.fetch(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.log(anyObject(), anyObject(), anyInt())).andDelegateTo(fixture.git).anyTimes();
        expect(git.worktreeList(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.worktreeAdd(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.worktreeRemove(anyObject(), anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.open(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.readFile(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.diff(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.commit(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.push(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.status(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.unstage(anyObject())).andDelegateTo(fixture.git).anyTimes();
        expect(git.releaseInitializingLock(anyObject(), anyObject())).andDelegateTo(fixture.git).anyTimes();
        replay(git);
        return git;
    }

    /** Adds the landing's own worktree at the base, as a run that stopped afterwards left it. */
    private Path leftoverOf(PrepareRequest request) throws IOException {
        return leftoverAt(request, fixture.baseHead);
    }

    private Path leftoverAt(PrepareRequest request, String startPoint) throws IOException {
        var leftover = ShortLandingGitPrimitive.worktreePath(request);
        Files.createDirectories(leftover.getParent());
        assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                        .createBranch(false).startPoint(startPoint).build()).isOk(),
                "the stopped run left its worktree");
        return leftover;
    }

    /** The administration directory git keeps for a linked worktree: git's own layout. */
    private Path adminOf(Path worktree) {
        var name = fixture.git.worktreeList(fixture.repo).value().stream()
                .filter(entry -> entry.path().endsWith(worktree.getFileName())).findFirst().orElseThrow().name();
        return fixture.repo.resolve(".git/worktrees").resolve(name);
    }

    /** Marks the index entry of a path as {@code git update-index --assume-unchanged} does. */
    private static void assumeUnchanged(Path worktree, String path) throws IOException {
        try (var opened = Git.open(worktree.toFile())) {
            var index = opened.getRepository().lockDirCache();
            try {
                index.getEntry(path).setAssumeValid(true);
                index.write();
                assertTrue(index.commit(), "the marked index is written");
            } finally {
                index.unlock();
            }
        }
    }

    /** Stages a path in a worktree through git itself, as the commit does before it records anything. */
    private static void stage(Path worktree, String path) {
        try (var opened = Git.open(worktree.toFile())) {
            opened.add().addFilepattern(path).call();
            opened.add().addFilepattern(path).setUpdate(true).call();
        } catch (IOException | GitAPIException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(String text) {
        return StoreDigest.of(text.getBytes(StandardCharsets.UTF_8)).sha256();
    }

    private static long countEntries(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            return entries.count();
        }
    }

    private ShortLandingGitPrimitive over(GitOperations git) {
        return new ShortLandingGitPrimitive(git, fixture.author, fixture.committer);
    }

    @Nested
    @DisplayName("the unit's change is explicit")
    class ExplicitUnitChange {

        @Test
        @DisplayName("landing.files leaves the requested text in place and removes the file only on a removal")
        void filesWritesTheTextAndRemovesOnlyOnRemoval() throws Exception {
            var path = unitPath();
            var content = text();

            var written = primitive.prepare(unit(FILES, path, new UnitChange.Write(content), null));
            var again = primitive.prepare(unit(FILES, path, new UnitChange.Write(content), null));
            var afterWrites = Files.readString(fixture.repo.resolve(path), StandardCharsets.UTF_8);
            var removed = primitive.prepare(unit(FILES, path, new UnitChange.Remove(), null));

            assertAll("the unit under landing.files",
                    () -> assertEquals(Outcome.LEFT, written.outcome(), "the write is left uncommitted"),
                    () -> assertEquals(Outcome.LEFT, again.outcome(), "a repeated write is left as well"),
                    () -> assertEquals(content, afterWrites, "the requested text stays in place"),
                    () -> assertEquals(Outcome.LEFT, removed.outcome(), "the removal is left uncommitted"),
                    () -> assertFalse(Files.exists(fixture.repo.resolve(path)),
                            "the file is gone only after the explicit removal"));
        }

        @ParameterizedTest
        @ValueSource(strings = {MAIN, PULL_REQUEST})
        @DisplayName("a write under landing.main and landing.pull-request never writes the primary checkout")
        void writeOutsideFilesLeavesThePrimaryCheckout(String landing) throws Exception {
            var path = unitPath();
            var content = text();
            var branch = PULL_REQUEST.equals(landing) ? branch() : null;
            var readme = Files.readAllBytes(fixture.repo.resolve("README.md"));

            var result = primitive.prepare(unit(landing, path, new UnitChange.Write(content), branch));
            var pushed = fixture.originHead(branch == null ? fixture.defaultBranch : branch).orElseThrow();

            assertAll("the unit write under " + landing,
                    () -> assertEquals(result.head(), pushed, "the commit reached the remote"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(pushed, path),
                            "the pushed commit carries the unit's text"),
                    () -> assertFalse(Files.exists(fixture.repo.resolve(path)),
                            "the unit is not written into the primary checkout"),
                    () -> assertFalse(Files.exists(fixture.repo.resolve(".marshall/config")),
                            "not even its directory is created there"),
                    () -> assertEquals(new String(readme, StandardCharsets.UTF_8),
                            Files.readString(fixture.repo.resolve("README.md"), StandardCharsets.UTF_8),
                            "the tracked files keep their bytes"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the short-lived worktree is gone"));
        }

        @Test
        @DisplayName("landing.files writes over the expected version only: another one is unit_changed and stays")
        void filesChecksTheExpectedVersion() throws Exception {
            var path = unitPath();
            var shown = text();
            ShortLandingRepository.write(fixture.repo, path, shown);
            var expected = UnitExpectation.holding(StoreDigest.of(shown.getBytes(StandardCharsets.UTF_8)).sha256());
            var newer = shown + text();
            ShortLandingRepository.write(fixture.repo, path, newer);
            var content = text();

            var overNewer = primitive.prepare(expecting(unit(FILES, path, new UnitChange.Write(content), null),
                    expected));
            var removalOfNewer = primitive.prepare(expecting(unit(FILES, path, new UnitChange.Remove(), null),
                    expected));
            var afterBoth = Files.readString(fixture.repo.resolve(path), StandardCharsets.UTF_8);
            ShortLandingRepository.write(fixture.repo, path, shown);
            var overShown = primitive.prepare(expecting(unit(FILES, path, new UnitChange.Write(content), null),
                    expected));

            assertAll("the unit write under landing.files with an expectation",
                    () -> assertEquals(ShortLandingGitPort.UNIT_CHANGED, overNewer.refusal(),
                            "a write over another version is refused"),
                    () -> assertEquals(ShortLandingGitPort.UNIT_CHANGED, removalOfNewer.refusal(),
                            "a removal of another version is refused"),
                    () -> assertEquals(newer, afterBoth, "the other version keeps its bytes"),
                    () -> assertEquals(Outcome.LEFT, overShown.outcome(), "the expected version is replaced"),
                    () -> assertEquals(content, Files.readString(fixture.repo.resolve(path), StandardCharsets.UTF_8),
                            "the requested text is in place"));
        }

        @Test
        @DisplayName("an expected absence refuses a unit that is there, and writes one that is not")
        void expectedAbsenceIsChecked() throws Exception {
            var taken = unitPath();
            var free = unitPath();
            var existing = text();
            ShortLandingRepository.write(fixture.repo, taken, existing);

            var overExisting = primitive.prepare(expecting(unit(FILES, taken, new UnitChange.Write(text()), null),
                    UnitExpectation.absent()));
            var created = primitive.prepare(expecting(unit(FILES, free, new UnitChange.Write(text()), null),
                    UnitExpectation.absent()));

            assertAll("the unit write that expects no file",
                    () -> assertEquals(ShortLandingGitPort.UNIT_CHANGED, overExisting.refusal(),
                            "a file that is there is not written over"),
                    () -> assertEquals(existing, Files.readString(fixture.repo.resolve(taken),
                            StandardCharsets.UTF_8), "the existing unit keeps its bytes"),
                    () -> assertEquals(Outcome.LEFT, created.outcome(), "an absent unit is created"));
        }

        @ParameterizedTest
        @ValueSource(strings = {MAIN, PULL_REQUEST})
        @DisplayName("outside landing.files the expectation is checked against the fetched base, not the checkout")
        void theBaseIsCheckedForTheExpectedVersion(String landing) throws Exception {
            var path = unitPath();
            var shown = text();
            fixture.commitAndPush(path, shown);
            var expected = UnitExpectation.holding(StoreDigest.of(shown.getBytes(StandardCharsets.UTF_8)).sha256());
            var colleague = fixture.remoteMoves(fixture.defaultBranch, path, shown + text());
            var branch = PULL_REQUEST.equals(landing) ? branch() : null;

            var result = primitive.prepare(expecting(unit(landing, path, new UnitChange.Write(text()), branch),
                    expected));

            assertAll("the unit write over a version a colleague landed, under " + landing,
                    () -> assertEquals(ShortLandingGitPort.UNIT_CHANGED, result.refusal(),
                            "the newer commit of the base is not written over"),
                    () -> assertEquals(Optional.of(colleague), fixture.originHead(fixture.defaultBranch),
                            "the base branch is where the colleague left it"),
                    () -> assertTrue(branch == null || fixture.originHead(branch).isEmpty(),
                            "no branch reaches the remote"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the short-lived worktree is gone"));
        }

        @Test
        @DisplayName("a unit request without a change is no request: absence never means removal")
        void absentChangeIsRefused() throws Exception {
            var path = unitPath();
            ShortLandingRepository.write(fixture.repo, path, text());
            var builder = PrepareRequest.builder().kind(ShortLandingKind.UNIT).landing(FILES)
                    .primaryCheckout(fixture.repo).baseBranch(fixture.defaultBranch)
                    .message(ShortLandingRepository.message()).paths(List.of(path));

            assertThrows(IllegalArgumentException.class, builder::build, "a unit request names its change");

            assertTrue(Files.exists(fixture.repo.resolve(path)), "the unit the caller wrote is not lost");
        }

        @Test
        @DisplayName("an explicit removal lands on the base branch and the primary checkout keeps its bytes")
        void removalLandsOnTheBase() throws Exception {
            var path = unitPath();
            fixture.commitAndPush(path, text());
            var before = Files.readAllBytes(fixture.repo.resolve(path));

            var result = primitive.prepare(unit(MAIN, path, new UnitChange.Remove(), null));
            var landed = fixture.originHead(fixture.defaultBranch).orElseThrow();

            assertAll("the unit removal under landing.main",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the removal lands on the base"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(landed, path),
                            "the base branch lost the unit"),
                    () -> assertEquals(new String(before, StandardCharsets.UTF_8),
                            Files.readString(fixture.repo.resolve(path), StandardCharsets.UTF_8),
                            "the primary checkout is not written"));
        }
    }

    @Nested
    @DisplayName("a leftover branch")
    class LeftoverBranch {

        @Test
        @DisplayName("a branch left by a nothing_to_land run is not pushed after the base moved")
        void nothingToLandBranchIsNotPushed() throws Exception {
            var branch = branch();
            var request = unit(PULL_REQUEST, unitPath(), new UnitChange.Remove(), branch);
            var first = primitive.prepare(request);
            fixture.commitAndPush("moved.md", text());

            var second = primitive.prepare(request);

            assertAll("the replay after the base moved",
                    () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, first.refusal(),
                            "the first run has nothing to land"),
                    () -> assertEquals(Outcome.REFUSED, second.outcome(), "the replay lands nothing either"),
                    () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, second.refusal(),
                            "the replay refuses nothing_to_land"),
                    () -> assertEquals(Optional.empty(), fixture.originHead(branch),
                            "no branch without a change reached the remote"),
                    () -> assertFalse(fixture.git.log(fixture.repo, "refs/heads/" + branch, 1).isOk(),
                            "the run left no local branch behind"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is removed after both runs"));
        }

        @Test
        @DisplayName("a remote branch that carries the change is reported again with its head, also after the base moved")
        void carryingBranchIsResumed() throws Exception {
            var path = unitPath();
            var branch = branch();
            var request = unit(PULL_REQUEST, path, new UnitChange.Write(text()), branch);
            var first = primitive.prepare(request);
            fixture.remoteMoves(fixture.defaultBranch, "remote.md", text());

            var second = primitive.prepare(request);

            assertAll("the resumed branch",
                    () -> assertEquals(Outcome.BRANCH_PUSHED, second.outcome(), "the resume reports the branch"),
                    () -> assertEquals(first.head(), second.head(), "no second commit is made"),
                    () -> assertEquals(Optional.ofNullable(first.head()), fixture.originHead(branch),
                            "the remote branch keeps the first head"));
        }

        @Test
        @DisplayName("a branch the provider updated from the base is reported with its new head, no second commit")
        void updatedBranchIsResumed() throws Exception {
            var branch = branch();
            var request = unit(PULL_REQUEST, unitPath(), new UnitChange.Write(text()), branch);
            var first = primitive.prepare(request);
            fixture.remoteMoves(fixture.defaultBranch, "remote.md", text());
            var updated = fixture.remoteUpdatesBranch(branch);

            var second = primitive.prepare(request);

            assertAll("the landing started anew after the update of the branch",
                    () -> assertNotEquals(first.head(), updated, "the update gave the branch another head"),
                    () -> assertEquals(Outcome.BRANCH_PUSHED, second.outcome(), "the landing goes on with the branch"),
                    () -> assertEquals(updated, second.head(), "the new head is the one reported"),
                    () -> assertEquals(Optional.of(updated), fixture.originHead(branch),
                            "the remote branch keeps the updated head"));
        }

        @Test
        @DisplayName("a remote branch with another content is never built on and its rejected push is no landing")
        void rejectedPushIsNeverLanded() throws Exception {
            var path = unitPath();
            var branch = branch();
            var foreign = fixture.remoteMoves(branch, "foreign.md", text());

            var result = primitive.prepare(unit(PULL_REQUEST, path, new UnitChange.Write(text()), branch));

            // refused_push is the cause of the hold landing_failed, the contract name of the hold record
            assertAll("the rejected push",
                    () -> assertEquals(Outcome.REFUSED, result.outcome(), "a rejected push is refused"),
                    () -> assertEquals("refused_push", result.refusal(), "the cause is the refused push"),
                    () -> assertNotEquals(foreign, result.head(), "the refused commit is not the foreign one"),
                    () -> assertEquals(Optional.of(foreign), fixture.originHead(branch),
                            "the remote branch keeps its own head"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is gone after a rejected push"));
        }

        @Test
        @DisplayName("a push the remote refuses under landing.main is refused_push, never landed")
        void refusedPushOntoTheBaseIsNeverLanded() {
            var git = delegating(mock -> expect(mock.push(anyObject()))
                    .andReturn(GitResult.of(GitOutcome.REJECTED, "non-fast-forward")));

            var result = over(git).prepare(unit(MAIN, unitPath(), new UnitChange.Write(text()), null));

            assertAll("the refused push onto the base",
                    () -> assertEquals(Outcome.REFUSED, result.outcome(), "a refused push is never landed"),
                    () -> assertEquals(ShortLandingGitPort.REFUSED_PUSH, result.refusal(),
                            "the cause is the refused push"),
                    () -> assertEquals(GitOutcome.REJECTED.name(), result.detail(), "the detail names the answer"),
                    () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                            "the remote base is where it was"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is gone after the refusal"));
        }
    }

    @Nested
    @DisplayName("the base branch")
    class BaseBranch {

        @Test
        @DisplayName("landing.main lands after the remote base moved without a fetch by the caller")
        void landsAfterTheRemoteBaseMoved() throws Exception {
            var path = unitPath();
            var content = text();
            var moved = fixture.remoteMoves(fixture.defaultBranch, "remote.md", text());

            var result = primitive.prepare(unit(MAIN, path, new UnitChange.Write(content), null));
            var landed = fixture.originHead(fixture.defaultBranch).orElseThrow();

            assertAll("the landing on a moved base",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the landing lands on the base"),
                    () -> assertEquals(result.head(), landed, "the base branch is at the landed head"),
                    () -> assertEquals(moved, fixture.git.log(fixture.origin, landed, 2).value().getLast().id(),
                            "the landed commit follows the remote's commit"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(landed, path),
                            "the landed commit carries the unit"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is removed"));
        }

        @Test
        @DisplayName("landing.main never starts from the local base branch: an unpushed commit stays unpublished")
        void unpushedLocalCommitIsNotPublished() throws Exception {
            var local = "local-" + Generators.letterStrings(4, 8).next() + ".md";
            ShortLandingRepository.write(fixture.repo, local, text());
            assertTrue(fixture.git.commit(GitOperations.CommitInput.builder().root(fixture.repo)
                            .message(ShortLandingRepository.message()).author(fixture.author)
                            .committer(fixture.committer).paths(List.of(local)).build()).isOk(),
                    "the local commit is recorded and not pushed");

            var result = primitive.prepare(unit(MAIN, unitPath(), new UnitChange.Write(text()), null));
            var landed = fixture.originHead(fixture.defaultBranch).orElseThrow();

            assertAll("the landing beside an unpushed commit",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the landing lands on the base"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(landed, local),
                            "the unpushed local commit is not published"));
        }

        @Test
        @DisplayName("a failed fetch is base_unreachable and nothing is pushed")
        void failedFetchIsBaseUnreachable() throws Exception {
            fixture.remoteUnreachable(temp.resolve("nowhere-" + Generators.letterStrings(4, 8).next()));

            var result = primitive.prepare(unit(MAIN, unitPath(), new UnitChange.Write(text()), null));

            assertAll("the unreachable base",
                    () -> assertEquals(Outcome.REFUSED, result.outcome(), "the landing is refused"),
                    () -> assertEquals(ShortLandingGitPort.BASE_UNREACHABLE, result.refusal(),
                            "the cause is base_unreachable"),
                    () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                            "the remote base is where it was"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "no worktree is left behind"));
        }

        @Test
        @DisplayName("a base branch the remote does not have is base_unreachable")
        void unknownBaseIsBaseUnreachable() {
            var unknown = "absent-" + Generators.letterStrings(4, 8).next();
            var request = PrepareRequest.builder().kind(ShortLandingKind.UNIT).landing(MAIN)
                    .primaryCheckout(fixture.repo).baseBranch(unknown).message(ShortLandingRepository.message())
                    .paths(List.of(unitPath())).unitChange(new UnitChange.Write(text())).build();

            var result = primitive.prepare(request);

            assertAll("the unknown base",
                    () -> assertEquals(ShortLandingGitPort.BASE_UNREACHABLE, result.refusal(),
                            "the cause is base_unreachable"),
                    () -> assertTrue(result.detail() != null && result.detail().startsWith(unknown),
                            "the detail names the base branch"));
        }
    }

    @Nested
    @DisplayName("a crash")
    class Crash {

        @Test
        @DisplayName("a worktree and branch left by a simulated crash do not block the next prepare")
        void leftoverBranchWorktreeDoesNotBlock() {
            var path = unitPath();
            var content = text();
            var branch = branch();
            var stranded = fixture.repo.resolve(".marshall/local/worktrees/crashed-"
                    + Generators.letterStrings(4, 8).next());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(stranded)
                    .branch(branch).createBranch(true).startPoint("origin/" + fixture.defaultBranch).build())
                    .isOk(), "the crashed run left a worktree on the branch");

            var result = primitive.prepare(unit(PULL_REQUEST, path, new UnitChange.Write(content), branch));

            assertAll("the prepare after the crash",
                    () -> assertEquals(Outcome.BRANCH_PUSHED, result.outcome(), "the next prepare pushes"),
                    () -> assertEquals(Optional.of(content),
                            fixture.originFile(fixture.originHead(branch).orElseThrow(), path),
                            "the pushed branch carries the unit"),
                    () -> assertTrue(Files.isDirectory(stranded), "the worktree of another landing is not touched"));
        }

        @Test
        @DisplayName("the placing and the removal of one unit, and another text, have worktrees of their own")
        void theChangeIsPartOfTheWorktreesIdentity() {
            var path = unitPath();
            var content = text();
            var placing = ShortLandingGitPrimitive.worktreePath(unit(MAIN, path, new UnitChange.Write(content), null));
            var again = ShortLandingGitPrimitive.worktreePath(unit(MAIN, path, new UnitChange.Write(content), null));
            var removal = ShortLandingGitPrimitive.worktreePath(unit(MAIN, path, new UnitChange.Remove(), null));
            var otherText = ShortLandingGitPrimitive.worktreePath(
                    unit(MAIN, path, new UnitChange.Write(content + text()), null));

            assertAll("the worktree of a unit landing",
                    () -> assertEquals(placing, again, "the same landing has the same worktree"),
                    () -> assertNotEquals(placing, removal, "the removal never meets the placing's worktree"),
                    () -> assertNotEquals(placing, otherText, "another text is another landing"));
        }

        @Test
        @DisplayName("a remote branch that changes more than the set's paths is nobody's retry and is not adopted")
        void aBranchWithOtherChangesIsNotAdopted() throws Exception {
            var path = unitPath();
            var content = text();
            var branch = branch();
            fixture.remoteMoves(branch, Generators.letterStrings(6, 10).next() + ".md", text());
            var foreign = fixture.remoteMoves(branch, path, content);

            var result = primitive.prepare(unit(PULL_REQUEST, path, new UnitChange.Write(content), branch));

            assertAll("the landing beside a branch with other changes",
                    () -> assertEquals(ShortLandingGitPort.REFUSED_PUSH, result.refusal(),
                            "the branch is not built on or adopted"),
                    () -> assertNotEquals(foreign, result.head(), "the foreign head is not reported"),
                    () -> assertEquals(Optional.of(foreign), fixture.originHead(branch),
                            "the remote branch is where it was"));
        }

        @Test
        @DisplayName("the content a setup landing carries is part of its worktree's identity")
        void theSetupContentIsPartOfTheWorktreesIdentity() throws Exception {
            var path = ".marshall/config/" + Generators.letterStrings(4, 8).next() + ".json";
            var request = PrepareRequest.builder().kind(ShortLandingKind.SETUP).landing(MAIN)
                    .primaryCheckout(fixture.repo).baseBranch(fixture.defaultBranch)
                    .message(ShortLandingRepository.message()).paths(List.of(path)).build();
            var absent = ShortLandingGitPrimitive.worktreePath(request);
            var content = text();
            ShortLandingRepository.write(fixture.repo, path, content);
            var first = ShortLandingGitPrimitive.worktreePath(request);
            var again = ShortLandingGitPrimitive.worktreePath(request);
            ShortLandingRepository.write(fixture.repo, path, content + text());
            var second = ShortLandingGitPrimitive.worktreePath(request);

            assertAll("the worktree of a setup landing",
                    () -> assertEquals(first, again, "the same content has the same worktree"),
                    () -> assertNotEquals(first, second, "other content is another landing"),
                    () -> assertNotEquals(first, absent, "an absent file is another landing"));
        }

        @Test
        @DisplayName("a unit is put in place in one step: no staged file stays beside it")
        void theUnitIsReplacedInOneStep() throws Exception {
            var path = unitPath();
            ShortLandingRepository.write(fixture.repo, path, text());
            var content = text();

            var result = primitive.prepare(unit(FILES, path, new UnitChange.Write(content), null));

            var target = fixture.repo.resolve(path);
            try (var siblings = Files.list(target.getParent())) {
                var staged = siblings.map(sibling -> sibling.getFileName().toString())
                        .filter(name -> name.startsWith(ShortLandingGitPrimitive.STAGED_PREFIX)).toList();
                assertAll("the replaced unit",
                        () -> assertEquals(Outcome.LEFT, result.outcome(), "the files landing leaves the file"),
                        () -> assertEquals(content, Files.readString(target), "the unit holds the new text"),
                        () -> assertEquals(List.of(), staged, "no staged file stays in the directory"));
            }
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a replaced unit keeps the permissions its file had")
        void theReplacedUnitKeepsItsPermissions() throws Exception {
            var path = unitPath();
            ShortLandingRepository.write(fixture.repo, path, text());
            var target = fixture.repo.resolve(path);
            var before = PosixFilePermissions.fromString("rw-rw-r--");
            Files.setPosixFilePermissions(target, before);

            primitive.prepare(unit(FILES, path, new UnitChange.Write(text()), null));

            assertEquals(before, Files.getPosixFilePermissions(target), "the permissions are the earlier ones");
        }

        @Test
        @DisplayName("the staged file a stopped write left in the worktree is the landing's own and is cleared")
        void aStagedFileInALeftoverIsCleared() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint(fixture.baseHead).build()).isOk(),
                    "the crashed run left its worktree");
            var unit = Path.of(path);
            var staged = unit.resolveSibling(ShortLandingGitPrimitive.STAGED_PREFIX + unit.getFileName() + ".tmp");
            ShortLandingRepository.write(leftover, staged.toString(), content);

            var result = primitive.prepare(request);

            assertAll("the prepare after a write that stopped before its move",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(result.head(), staged.toString()),
                            "the staged file is not committed"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the leftover and the new worktree are gone"));
        }

        @Test
        @DisplayName("a write that fails in the created worktree leaves no worktree behind")
        void aFailingApplyRemovesItsWorktree() throws Exception {
            var blocking = ".marshall/config/" + Generators.letterStrings(4, 8).next();
            fixture.commitAndPush(blocking, text());
            var path = blocking + "/" + Generators.letterStrings(4, 8).next() + ".json";
            var request = unit(MAIN, path, new UnitChange.Write(text()), null);

            var failure = assertThrows(UncheckedIOException.class, () -> primitive.prepare(request),
                    "a file stands where the unit's directory is needed");

            assertAll("the failed write in the worktree",
                    () -> assertTrue(failure.getMessage().contains(path), "the failure names the unit's path"),
                    () -> assertTrue(Files.isDirectory(ShortLandingGitPrimitive.worktreePath(request).getParent()),
                            "the worktree's directory was reached"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is removed after the failure"));
        }

        @Test
        @DisplayName("the worktree a crash left with the prepared change is cleared by the same landing's next prepare")
        void ownLeftoverIsCleared() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint(fixture.baseHead).build()).isOk(),
                    "the crashed run left its worktree");
            ShortLandingRepository.write(leftover, path, content);

            var result = primitive.prepare(request);

            assertAll("the prepare after the own crash",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the leftover and the new worktree are gone"));
        }

        @Test
        @DisplayName("stated limit: a file git ignores does not hold a leftover, it goes with the worktree as git removes it")
        void anIgnoredFileInALeftover() throws Exception {
            var ignored = Generators.letterStrings(6, 10).next() + ".ignored";
            var ignoring = fixture.commitAndPush(".gitignore", "*.ignored\n");
            var path = unitPath();
            var request = unit(MAIN, path, new UnitChange.Write(text()), null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint(ignoring).build()).isOk(),
                    "the crashed run left its worktree");
            ShortLandingRepository.write(leftover, ignored, text());

            var result = primitive.prepare(request);

            assertAll("the prepare over a leftover with an ignored file",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertFalse(Files.exists(leftover.resolve(ignored)), "the ignored file went with it"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the leftover worktree is gone"));
        }

        @Test
        @DisplayName("a leftover that holds a file outside the change set is never forced away: worktree_failed")
        void foreignContentInLeftoverIsKept() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint(fixture.baseHead).build()).isOk(),
                    "a worktree stands at the landing's path");
            var foreign = "foreign-" + Generators.letterStrings(4, 8).next() + ".md";
            ShortLandingRepository.write(leftover, foreign, text());

            var result = primitive.prepare(request);

            assertAll("the leftover with foreign content",
                    () -> assertEquals(Outcome.REFUSED, result.outcome(), "the prepare is refused"),
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertTrue(Files.exists(leftover.resolve(foreign)), "the foreign file is not deleted"),
                    () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                            "nothing is pushed to the remote"));
        }

        @Test
        @DisplayName("a missing path read as NOT_FOUND, the contract's name for it, clears the own leftover as well")
        void aMissingPathNamedNotFoundIsAbsent() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint(fixture.baseHead).build()).isOk(),
                    "the crashed run left its worktree");
            ShortLandingRepository.write(leftover, path, content);
            // the ownership check and the restore each read the unit's path at the leftover's head once
            var git = delegating(mock -> expect(mock.readFile(anyObject()))
                    .andReturn(GitResult.of(GitOutcome.NOT_FOUND, path)).times(2));

            var result = new ShortLandingGitPrimitive(git, fixture.author, fixture.committer).prepare(request);

            assertAll("the prepare after the own crash, the path read as NOT_FOUND",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the leftover and the new worktree are gone"));
        }

        @Test
        @DisplayName("a leftover whose unit file holds another text than the landing's is somebody's edit and stays")
        void foreignEditAtTheLandingsPathIsKept() throws Exception {
            var path = unitPath();
            var request = unit(MAIN, path, new UnitChange.Write(text()), null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint(fixture.baseHead).build()).isOk(),
                    "a worktree stands at the landing's path");
            var edit = text() + text();
            ShortLandingRepository.write(leftover, path, edit);

            var result = primitive.prepare(request);

            assertAll("the leftover with an edit at the landing's own path",
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertTrue(result.detail() != null
                            && result.detail().startsWith(ShortLandingGitPrimitive.LEFTOVER_FOREIGN),
                            "the detail names the foreign content"),
                    () -> assertEquals(edit, Files.readString(leftover.resolve(path), StandardCharsets.UTF_8),
                            "the edit is neither reset nor deleted"),
                    () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                            "nothing is pushed to the remote"));
        }

        @Test
        @DisplayName("a worktree that cannot be removed after the push does not hide the push")
        void removalFailureDoesNotHideThePush() {
            var path = unitPath();
            var content = text();
            var git = delegating(mock -> expect(mock.worktreeRemove(anyObject(), anyObject()))
                    .andReturn(GitResult.of(GitOutcome.WORKTREE_LOCKED, "locked")).once());

            var result = over(git).prepare(unit(MAIN, path, new UnitChange.Write(content), null));

            assertAll("the landing with a stuck worktree",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the pushed landing stays landed"),
                    () -> assertEquals(Optional.of(content),
                            fixture.originFile(fixture.originHead(fixture.defaultBranch).orElseThrow(), path),
                            "the base branch carries the unit"),
                    () -> assertEquals(ShortLandingGitPrimitive.WORKTREE_NOT_REMOVED + ": "
                            + GitOutcome.WORKTREE_LOCKED.name(), result.detail(), "the detail names the leftover"));
        }

        @Test
        @DisplayName("a symbolic link at .marshall/local is refused before a worktree is written through it")
        void symbolicLinkOnTheWayIsRefused() throws Exception {
            var outside = Files.createDirectories(temp.resolve("outside-" + Generators.letterStrings(4, 8).next()));
            Files.createDirectories(fixture.repo.resolve(".marshall"));
            Files.createSymbolicLink(fixture.repo.resolve(".marshall/local"), outside);
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);

            assertThrows(IllegalStateException.class, () -> primitive.prepare(request),
                    "a symbolic link is never followed");

            try (var entries = Files.list(outside)) {
                assertEquals(0L, entries.count(), "nothing is written outside the project");
            }
        }
    }

    @Nested
    @DisplayName("a failure of the worktree or the commit")
    class OwnCauses {

        @Test
        @DisplayName("a worktree that cannot be added is worktree_failed, not base_unreachable")
        void failedWorktreeAddHasItsOwnCause() {
            var git = delegating(mock -> expect(mock.worktreeAdd(anyObject()))
                    .andReturn(GitResult.of(GitOutcome.FAILED, "disk")));

            var result = over(git).prepare(unit(MAIN, unitPath(), new UnitChange.Write(text()), null));

            assertAll("the failed worktree add",
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(GitOutcome.FAILED.name(), result.detail(), "the detail names the answer"));
        }

        @Test
        @DisplayName("a commit that fails is commit_failed, nothing is pushed and the worktree is gone")
        void failedCommitHasItsOwnCause() {
            var git = delegating(mock -> expect(mock.commit(anyObject()))
                    .andReturn(GitResult.of(GitOutcome.FAILED, "index")));

            var result = over(git).prepare(unit(MAIN, unitPath(), new UnitChange.Write(text()), null));

            assertAll("the failed commit",
                    () -> assertEquals(ShortLandingGitPort.COMMIT_FAILED, result.refusal(),
                            "the cause is commit_failed"),
                    () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                            "nothing is pushed to the remote"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is gone after the failure"));
        }
    }

    @Nested
    @DisplayName("a removal")
    class Removal {

        @Test
        @DisplayName("a removal with one bad path deletes nothing")
        void oneBadPathDeletesNothing() throws Exception {
            var good = "a-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(good, text());
            var outside = temp.resolve("outside-" + Generators.letterStrings(4, 8).next() + ".md");
            Files.writeString(outside, text(), StandardCharsets.UTF_8);
            var linked = "z-" + Generators.letterStrings(4, 8).next();
            Files.createSymbolicLink(fixture.repo.resolve(linked), outside.getParent());
            var below = linked + "/" + outside.getFileName();
            var digests = stored(good);
            digests.put(below, digests.get(good));
            var request = removal(FILES, digests, null);

            assertThrows(IllegalArgumentException.class, () -> primitive.prepare(request),
                    "a link above the path is never followed");

            assertAll("the refused removal",
                    () -> assertTrue(Files.exists(fixture.repo.resolve(good)), "the good path is not deleted"),
                    () -> assertTrue(Files.exists(outside), "the file outside is untouched"));
        }

        @Test
        @DisplayName("a tracked link the removal keeps does not block the recovery of the landing's leftover")
        void aKeptTrackedLinkDoesNotBlockRecovery() throws Exception {
            var good = "a-" + Generators.letterStrings(4, 8).next() + ".md";
            var link = "z-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(good, text());
            var withLink = fixture.commitAndPushLink(link, good);
            var digests = stored(good);
            digests.put(link, digests.get(good));
            var request = removal(MAIN, digests, null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint(withLink).build()).isOk(),
                    "the crashed run left its worktree");
            Files.delete(leftover.resolve(good));

            var result = primitive.prepare(request);

            assertAll("the removal over a leftover that holds a tracked link",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(List.of(link), result.kept(), "the linked document is named as kept"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(result.head(), good),
                            "the stored document is removed on the base"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the leftover and the new worktree are gone"));
        }

        @Test
        @DisplayName("a document replaced by a symbolic link is kept and named; the other documents are removed")
        void aLinkInPlaceOfTheDocumentIsKept() throws Exception {
            var good = "a-" + Generators.letterStrings(4, 8).next() + ".md";
            var link = "z-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(good, text());
            var outside = temp.resolve("outside-" + Generators.letterStrings(4, 8).next() + ".md");
            Files.writeString(outside, text(), StandardCharsets.UTF_8);
            Files.createSymbolicLink(fixture.repo.resolve(link), outside);
            var digests = stored(good);
            digests.put(link, digests.get(good));

            var result = primitive.prepare(removal(FILES, digests, null));

            assertAll("the removal beside a linked document",
                    () -> assertEquals(Outcome.LEFT, result.outcome(), "the files removal is carried out"),
                    () -> assertEquals(List.of(link), result.kept(), "the linked document is named as kept"),
                    () -> assertFalse(Files.exists(fixture.repo.resolve(good)), "the stored document is removed"),
                    () -> assertTrue(Files.isSymbolicLink(fixture.repo.resolve(link)), "the link itself stays"),
                    () -> assertTrue(Files.exists(outside), "the file outside is untouched"));
        }

        @Test
        @DisplayName("a path below .git/ is refused path_outside_set and stays")
        void gitDirectoryIsOutsideTheSet() {
            var request = removal(FILES, stored(".git/config"), null);

            var result = primitive.prepare(request);

            assertAll("the path below .git/",
                    () -> assertEquals(Outcome.REFUSED, result.outcome(), "the removal is refused"),
                    () -> assertEquals(ShortLandingGitPort.PATH_OUTSIDE_SET, result.refusal(),
                            "the cause is path_outside_set"),
                    () -> assertTrue(Files.exists(fixture.repo.resolve(".git/config")),
                            "the git configuration is not deleted"));
        }

        @Test
        @DisplayName("a removal is decided under landing.main: the base branch loses the document")
        void removalLandsOnTheBaseBranch() throws Exception {
            var document = "moved-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(document, text());

            var result = primitive.prepare(removal(MAIN, stored(document), null));
            var landed = fixture.originHead(fixture.defaultBranch).orElseThrow();

            assertAll("the removal under landing.main",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the removal lands on the base"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(landed, document),
                            "the base branch lost the document"),
                    () -> assertTrue(Files.exists(fixture.repo.resolve(document)),
                            "the primary checkout keeps its file"),
                    () -> assertNotEquals(fixture.baseHead, landed, "the base branch moved"));
        }

        @Test
        @DisplayName("a removal without the digest of one of its paths is no request")
        void missingDigestIsRefused() {
            var builder = PrepareRequest.builder().kind(ShortLandingKind.REMOVAL).landing(FILES)
                    .primaryCheckout(fixture.repo).baseBranch(fixture.defaultBranch)
                    .message(ShortLandingRepository.message()).paths(List.of("README.md"));

            assertThrows(IllegalArgumentException.class, builder::build, "a removal names every digest");
        }
    }

    @Nested
    @DisplayName("a document edited after the intake")
    class EditedDocument {

        private String edited;
        private String untouched;
        private Map<String, String> atIntake;

        @BeforeEach
        void intake() throws Exception {
            edited = "edited-" + Generators.letterStrings(4, 8).next() + ".md";
            untouched = "untouched-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(edited, text());
            fixture.commitAndPush(untouched, text());
            atIntake = stored(edited, untouched);
        }

        @Test
        @DisplayName("landing.files keeps the edited document, names it, and removes the untouched one")
        void filesKeepsTheEditedDocument() throws Exception {
            var newer = text();
            ShortLandingRepository.write(fixture.repo, edited, newer);

            var result = primitive.prepare(removal(FILES, atIntake, null));

            assertAll("the removal under landing.files",
                    () -> assertEquals(Outcome.LEFT, result.outcome(), "the change is left uncommitted"),
                    () -> assertEquals(List.of(edited), result.kept(), "the edited document is named"),
                    () -> assertEquals(newer, Files.readString(fixture.repo.resolve(edited), StandardCharsets.UTF_8),
                            "the newer content is kept"),
                    () -> assertFalse(Files.exists(fixture.repo.resolve(untouched)),
                            "the untouched document is removed"));
        }

        @Test
        @DisplayName("landing.pull-request keeps a document edited in the primary checkout and removes the other")
        void pullRequestKeepsTheLocallyEditedDocument() throws Exception {
            ShortLandingRepository.write(fixture.repo, edited, text());
            var branch = branch();

            var result = primitive.prepare(removal(PULL_REQUEST, atIntake, branch));
            var pushed = fixture.originHead(branch).orElseThrow();

            assertAll("the removal under landing.pull-request",
                    () -> assertEquals(Outcome.BRANCH_PUSHED, result.outcome(), "the branch is pushed"),
                    () -> assertEquals(List.of(edited), result.kept(), "the edited document is named"),
                    () -> assertTrue(fixture.originFile(pushed, edited).isPresent(),
                            "the edited document stays tracked"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(pushed, untouched),
                            "the untouched document is removed from git"));
        }

        @Test
        @DisplayName("landing.main keeps a document whose edit already reached the base branch")
        void mainKeepsTheDocumentEditedOnTheBase() throws Exception {
            var newer = text();
            fixture.remoteMoves(fixture.defaultBranch, edited, newer);

            var result = primitive.prepare(removal(MAIN, atIntake, null));
            var landed = fixture.originHead(fixture.defaultBranch).orElseThrow();

            assertAll("the removal under landing.main",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the removal lands on the base"),
                    () -> assertEquals(List.of(edited), result.kept(), "the edited document is named"),
                    () -> assertEquals(Optional.of(newer), fixture.originFile(landed, edited),
                            "the base branch keeps the newer content"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(landed, untouched),
                            "the untouched document is removed from git"));
        }

        @Test
        @DisplayName("a document replaced by a directory is kept and named, not deleted")
        void aDirectoryInPlaceOfTheDocumentIsKept() throws Exception {
            Files.delete(fixture.repo.resolve(edited));
            Files.createDirectory(fixture.repo.resolve(edited));

            var result = primitive.prepare(removal(FILES, atIntake, null));

            assertAll("the removal of a path that became a directory",
                    () -> assertEquals(List.of(edited), result.kept(), "the directory's path is named as kept"),
                    () -> assertTrue(Files.isDirectory(fixture.repo.resolve(edited)), "the directory stays where it is"),
                    () -> assertFalse(Files.exists(fixture.repo.resolve(untouched)),
                            "the untouched document is removed"));
        }

        @Test
        @DisplayName("a branch that removes a document this prepare keeps is not adopted: its head is not reported")
        void aBranchRemovingAKeptDocumentIsNotAdopted() throws Exception {
            var branch = branch();
            var first = primitive.prepare(removal(PULL_REQUEST, atIntake, branch));
            ShortLandingRepository.write(fixture.repo, edited, text());

            var retry = primitive.prepare(removal(PULL_REQUEST, atIntake, branch));

            assertAll("the retry after one original was edited",
                    () -> assertEquals(Outcome.BRANCH_PUSHED, first.outcome(), "the first attempt pushed both"),
                    () -> assertEquals(List.of(edited), retry.kept(), "the retry keeps the edited document"),
                    () -> assertEquals(ShortLandingGitPort.REFUSED_PUSH, retry.refusal(),
                            "the old branch is not built on or adopted"),
                    () -> assertNotEquals(first.head(), retry.head(), "the old head is not reported again"),
                    () -> assertEquals(Optional.of(first.head()), fixture.originHead(branch),
                            "the remote branch is where it was"));
        }

        @Test
        @DisplayName("a request whose every file changed opens no landing")
        void everyFileChangedLandsNothing() throws Exception {
            ShortLandingRepository.write(fixture.repo, edited, text());
            ShortLandingRepository.write(fixture.repo, untouched, text());
            var branch = branch();

            var pullRequest = primitive.prepare(removal(PULL_REQUEST, atIntake, branch));
            var files = primitive.prepare(removal(FILES, atIntake, null));

            assertAll("the removal of changed documents only",
                    () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, pullRequest.refusal(),
                            "the pull-request landing has nothing to land"),
                    () -> assertEquals(List.of(edited, untouched), pullRequest.kept(), "both documents are named"),
                    () -> assertEquals(Optional.empty(), fixture.originHead(branch), "no branch reaches the remote"),
                    () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, files.refusal(),
                            "the files landing has nothing to land"),
                    () -> assertTrue(Files.exists(fixture.repo.resolve(edited))
                            && Files.exists(fixture.repo.resolve(untouched)), "both files stay in the checkout"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is removed"));
        }
    }

    @Nested
    @DisplayName("a landing stopped at any moment is prepared again")
    class StoppedLanding {

        // git's own word for the lock of a worktree that is being added, and its lock file
        private static final String INITIALIZING = "initializing";
        private static final String LOCK_FILE = "locked";
        // git's own layout: the lock file of a worktree's index in its administration directory
        private static final String INDEX_LOCK = "index.lock";
        // fixture file name: something a directory holds that no addition wrote
        private static final String HELD_FILE = "held.txt";

        @Test
        @DisplayName("stopped while the worktree is added: the next prepare lands elsewhere and names the directory")
        void stoppedWhileTheWorktreeIsAdded() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = leftoverOf(request);
            var admin = adminOf(leftover);
            // what an addition that stops in its checkout leaves: its lock, no index, the lock of the index it wrote
            Files.writeString(admin.resolve(LOCK_FILE), INITIALIZING, StandardCharsets.UTF_8);
            Files.delete(admin.resolve("index"));
            Files.createFile(admin.resolve(INDEX_LOCK));

            var result = primitive.prepare(request);

            assertAll("the prepare after a stop in the addition",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_INITIALIZING + ": " + leftover,
                            result.detail(), "the result names the directory left behind"),
                    () -> assertTrue(Files.isDirectory(leftover), "the locked directory is not removed"),
                    () -> assertEquals(INITIALIZING, Files.readString(admin.resolve(LOCK_FILE)),
                            "the lock of the addition is not released"),
                    () -> assertEquals(2, fixture.git.worktreeList(fixture.repo).value().size(),
                            "the directory the prepare worked in is gone"));
        }

        @Test
        @DisplayName("stopped before the worktree is registered: the empty claimed directory is removed and reused")
        void stoppedBeforeTheWorktreeIsRegistered() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var claimed = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(claimed);
            // the claim of the target an addition makes first: git's own file of a linked worktree, still empty
            Files.createFile(claimed.resolve(".git"));

            var result = primitive.prepare(request);

            assertAll("the prepare after a stop before the registration",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertNull(result.detail(), "no directory is left behind to name"),
                    () -> assertFalse(Files.exists(claimed), "the claimed directory is gone with the worktree"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the directory the prepare worked in is gone"));
        }

        @Test
        @DisplayName("an unregistered directory that holds something is walked around, named and left as it is")
        void anUnregisteredDirectoryWithContentIsWalkedAround() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var claimed = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(claimed);
            Files.createFile(claimed.resolve(".git"));
            Files.writeString(claimed.resolve(HELD_FILE), text(), StandardCharsets.UTF_8);

            var result = primitive.prepare(request);

            assertAll("the prepare beside a directory nobody registered",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the prepare lands elsewhere"),
                    () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_INITIALIZING + ": " + claimed,
                            result.detail(), "the result names the directory left behind"),
                    () -> assertEquals(2, countEntries(claimed), "the directory keeps what it holds"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the directory the prepare worked in is gone"));
        }

        @Test
        @DisplayName("every directory of the landing held: worktree_failed names all four (cause contract)")
        void everyDirectoryOfTheLandingIsHeld() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var held = new ArrayList<Path>();
            for (var attempt = 0; attempt < 4; attempt++) {
                var claimed = ShortLandingGitPrimitive.worktreePath(request, attempt);
                Files.createDirectories(claimed);
                Files.writeString(claimed.resolve(HELD_FILE), text(), StandardCharsets.UTF_8);
                held.add(claimed);
            }

            var result = primitive.prepare(request);

            assertAll("the prepare with no directory left",
                    () -> assertEquals(Outcome.REFUSED, result.outcome(), "the prepare is refused"),
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_INITIALIZING + ": " + held.stream()
                            .map(Path::toString).collect(Collectors.joining(", ")), result.detail(),
                            "the refusal names every held directory"));
        }

        @Test
        @DisplayName("a lock of the addition that cannot be released: the clean leftover is walked around and named")
        void aLockThatIsNotReleasedIsWalkedAround() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var leftover = leftoverOf(request);
            Files.writeString(adminOf(leftover).resolve(LOCK_FILE), INITIALIZING, StandardCharsets.UTF_8);
            var git = delegating(mock -> expect(mock.releaseInitializingLock(anyObject(), anyObject()))
                    .andReturn(GitResult.of(GitOutcome.FAILED, text())).once());

            var result = over(git).prepare(request);

            assertAll("the prepare beside a lock that stays",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the prepare lands elsewhere"),
                    () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_INITIALIZING + ": " + leftover,
                            result.detail(), "the result names the directory left behind"),
                    () -> assertTrue(Files.isDirectory(leftover), "the locked leftover is not removed"));
        }

        @Test
        @DisplayName("a released leftover whose removal fails refuses worktree_failed with git's outcome")
        void aReleasedLeftoverThatIsNotRemovedRefuses() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var leftover = leftoverOf(request);
            Files.writeString(adminOf(leftover).resolve(LOCK_FILE), INITIALIZING, StandardCharsets.UTF_8);
            var git = delegating(mock -> expect(mock.worktreeRemove(anyObject(), anyObject()))
                    .andReturn(GitResult.of(GitOutcome.FAILED, text())).once());

            var result = over(git).prepare(request);

            assertAll("the prepare over a leftover git does not remove",
                    () -> assertEquals(Outcome.REFUSED, result.outcome(), "the prepare is refused"),
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(GitOutcome.FAILED.name(), result.detail(), "the detail is git's outcome"),
                    () -> assertTrue(Files.isDirectory(leftover), "the leftover stays for the next prepare"));
        }

        @Test
        @DisplayName("locked as being added and holding nothing but the base: the next prepare removes it and lands")
        void aCompleteAdditionThatKeptItsLockIsRemoved() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = leftoverOf(request);
            Files.writeString(adminOf(leftover).resolve(LOCK_FILE), INITIALIZING, StandardCharsets.UTF_8);

            var result = primitive.prepare(request);

            assertAll("the prepare over a complete addition that kept its lock",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertNull(result.detail(), "no directory is left behind to name"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the leftover and the new worktree are gone"));
        }

        @Test
        @DisplayName("stopped after the staging: the next prepare clears the index and the files, and lands")
        void stoppedAfterTheStaging() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = leftoverOf(request);
            ShortLandingRepository.write(leftover, path, content);
            stage(leftover, path);

            var result = primitive.prepare(request);

            assertAll("the prepare after a stop behind the staging",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertNull(result.detail(), "no leftover is named in the detail"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "no leftover of the stopped run stays"));
        }

        @ParameterizedTest(name = "staged: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("stopped while git wrote the index: the locked leftover is walked around, named and not touched")
        void stoppedWhileTheIndexIsWritten(boolean staged) throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = leftoverOf(request);
            if (staged) {
                ShortLandingRepository.write(leftover, path, content);
                stage(leftover, path);
            }
            var lock = Files.createFile(adminOf(leftover).resolve(INDEX_LOCK));

            var result = primitive.prepare(request);
            var lockKept = Files.exists(lock);
            var leftoverKept = Files.isDirectory(leftover);
            Files.deleteIfExists(lock);
            var repeated = primitive.prepare(request);

            assertAll("the prepare beside a leftover with a locked index",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_INDEX_LOCKED + ": " + leftover,
                            result.detail(), "the result names the locked leftover"),
                    () -> assertTrue(lockKept, "the lock file is never deleted"),
                    () -> assertTrue(leftoverKept, "the locked leftover is not removed"),
                    () -> assertNull(repeated.detail(), "once unlocked it is no leftover to name"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "once unlocked the leftover is removed"));
        }

        @Test
        @DisplayName("an index locked between the listing and the reset: the leftover is walked around as well")
        void theIndexIsLockedBehindTheListing() throws Exception {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = leftoverOf(request);
            ShortLandingRepository.write(leftover, path, content);
            stage(leftover, path);
            var git = delegating(mock -> expect(mock.unstage(anyObject()))
                    .andReturn(GitResult.of(GitOutcome.WORKTREE_LOCKED, text())).once());

            var result = over(git).prepare(request);

            assertAll("the prepare beside an index locked late",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the prepare lands elsewhere"),
                    () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_INDEX_LOCKED + ": " + leftover,
                            result.detail(), "the result names the locked leftover"),
                    () -> assertTrue(Files.isDirectory(leftover), "the locked leftover is not removed"));
        }

        @Test
        @DisplayName("held for two reasons: the result names each directory behind its own reason")
        void twoReasonsAreNamedApart() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var leftover = leftoverOf(request);
            Files.createFile(adminOf(leftover).resolve(INDEX_LOCK));
            var claimed = ShortLandingGitPrimitive.worktreePath(request, 1);
            Files.createDirectories(claimed);
            Files.writeString(claimed.resolve(HELD_FILE), text(), StandardCharsets.UTF_8);

            var result = primitive.prepare(request);

            assertEquals(ShortLandingGitPrimitive.LEFTOVER_INITIALIZING + ": " + claimed + "; "
                    + ShortLandingGitPrimitive.LEFTOVER_INDEX_LOCKED + ": " + leftover, result.detail(),
                    "each directory stands behind its reason");
        }

        @Test
        @DisplayName("stopped after the staging under text=auto: a unit with CRLF line ends is the landing's own")
        void stoppedAfterTheStagingOfConvertedLineEnds() throws Exception {
            // git's own attribute line: every text file is stored with LF
            fixture.commitAndPush(".gitattributes", "* text=auto\n");
            var path = unitPath();
            var content = "# one\r\ntwo\r\n";
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = leftoverAt(request, "origin/" + fixture.defaultBranch);
            ShortLandingRepository.write(leftover, path, content);
            stage(leftover, path);

            var result = primitive.prepare(request);

            assertAll("the prepare after a stop behind a converting staging",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertNull(result.detail(), "no leftover is named in the detail"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "no leftover of the stopped run stays"));
        }

        @Test
        @DisplayName("stopped after the staging over a file checked out with converted line ends: the head's file is back")
        void stoppedAfterTheStagingOverAConvertedCheckout() throws Exception {
            // git's own attribute line: every text file is stored with LF and checked out with CRLF
            fixture.commitAndPush(".gitattributes", "* text=auto eol=crlf\n");
            var path = unitPath();
            fixture.commitAndPush(path, "# one\r\n");
            var content = "# one\r\ntwo\r\n";
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var leftover = leftoverAt(request, "origin/" + fixture.defaultBranch);
            ShortLandingRepository.write(leftover, path, content);
            stage(leftover, path);

            var result = primitive.prepare(request);

            assertAll("the prepare after a stop over a converted checkout",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertNull(result.detail(), "no leftover is named in the detail"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "no leftover of the stopped run stays"));
        }

        @Test
        @DisplayName("a file git checked out with converted line ends is the head's, not somebody's edit")
        void aCheckedOutFileWithConvertedLineEndsIsTheHeads() throws Exception {
            // git's own attribute line: every text file is stored with LF and checked out with CRLF
            fixture.commitAndPush(".gitattributes", "* text=auto eol=crlf\n");
            var first = "converted-a-" + Generators.letterStrings(4, 8).next() + ".md";
            var second = "converted-b-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(first, "one\r\n");
            fixture.commitAndPush(second, "two\r\n");
            var request = removal(MAIN, stored(first, second), null);
            var leftover = leftoverAt(request, "origin/" + fixture.defaultBranch);
            Files.delete(leftover.resolve(first));

            var result = primitive.prepare(request);

            assertAll("the removal after a stop between its two deletions",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(result.head(), second),
                            "the base branch lost the document"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "no leftover of the stopped run stays"));
        }

        @ParameterizedTest(name = "beside a change of the stopped run: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("a person's edit behind an entry marked assume-unchanged is refused and stays, although git hides it")
        void anEditGitDoesNotReportStays(boolean besideAChange) throws Exception {
            var first = "assumed-a-" + Generators.letterStrings(4, 8).next() + ".md";
            var second = "assumed-b-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(first, text());
            fixture.commitAndPush(second, text());
            var request = removal(MAIN, stored(first, second), null);
            var leftover = leftoverAt(request, "origin/" + fixture.defaultBranch);
            var edit = "edited " + text();
            assumeUnchanged(leftover, second);
            ShortLandingRepository.write(leftover, second, edit);
            if (besideAChange) {
                Files.delete(leftover.resolve(first));
            }

            var result = primitive.prepare(request);

            assertAll("the leftover with an edit git does not report",
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_FOREIGN + ": " + second, result.detail(),
                            "the detail names the edited path"),
                    () -> assertEquals(edit, Files.readString(leftover.resolve(second), StandardCharsets.UTF_8),
                            "the edit stays in the file"));
        }

        @Test
        @DisplayName("stopped after the staging of a removal: the staged deletion is put back and the removal lands")
        void stoppedAfterTheStagingOfARemoval() throws Exception {
            var document = "staged-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(document, text());
            var request = removal(MAIN, stored(document), null);
            var leftover = ShortLandingGitPrimitive.worktreePath(request);
            Files.createDirectories(leftover.getParent());
            assertTrue(fixture.git.worktreeAdd(WorktreeAddInput.builder().root(fixture.repo).path(leftover)
                            .createBranch(false).startPoint("origin/" + fixture.defaultBranch).build()).isOk(),
                    "the stopped run left its worktree");
            Files.delete(leftover.resolve(document));
            stage(leftover, document);

            var result = primitive.prepare(request);

            assertAll("the removal after a stop behind the staging",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(result.head(), document),
                            "the base branch lost the document"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "no leftover of the stopped run stays"));
        }

        @Test
        @DisplayName("a commit that fails after the staging leaves no worktree, and the next prepare lands")
        void theCommitFailsAfterTheStaging() {
            var path = unitPath();
            var content = text();
            var request = unit(MAIN, path, new UnitChange.Write(content), null);
            var git = delegating(mock -> expect(mock.commit(anyObject())).andAnswer(() -> {
                stage(((GitOperations.CommitInput) getCurrentArguments()[0]).root(), path);
                return GitResult.of(GitOutcome.FAILED, "index");
            }));

            var failed = over(git).prepare(request);
            var worktreesAfterTheFailure = fixture.git.worktreeList(fixture.repo).value().size();
            var result = primitive.prepare(request);

            assertAll("the commit that fails behind its staging",
                    () -> assertEquals(ShortLandingGitPort.COMMIT_FAILED, failed.refusal(),
                            "the cause is commit_failed"),
                    () -> assertEquals(GitOutcome.FAILED.name(), failed.detail(), "the detail names no leftover"),
                    () -> assertEquals(1, worktreesAfterTheFailure, "the worktree is gone after the failure"),
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the next prepare lands"),
                    () -> assertEquals(Optional.of(content), fixture.originFile(result.head(), path),
                            "the landed commit carries the requested text"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "no leftover of the failed run stays"));
        }

        @Test
        @DisplayName("control: a staged leftover with a person's edit is refused and stays as it is, index included")
        void aPersonsEditInAStagedLeftoverStays() throws Exception {
            var path = unitPath();
            var request = unit(MAIN, path, new UnitChange.Write(text()), null);
            var leftover = leftoverOf(request);
            var edit = text();
            ShortLandingRepository.write(leftover, path, edit);
            stage(leftover, path);

            var result = primitive.prepare(request);

            try (var opened = Git.open(leftover.toFile())) {
                var status = opened.status().call();
                assertAll("the staged leftover with a person's edit",
                        () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                                "the cause is worktree_failed"),
                        () -> assertEquals(ShortLandingGitPrimitive.LEFTOVER_FOREIGN + ": " + path, result.detail(),
                                "the detail names the foreign content"),
                        () -> assertEquals(edit, Files.readString(leftover.resolve(path), StandardCharsets.UTF_8),
                                "the person's edit keeps its bytes"),
                        () -> assertTrue(status.getAdded().contains(path), "the person's staging is not undone"),
                        () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                                "nothing is pushed to the remote"));
            }
        }

        @Test
        @DisplayName("a person's staged edit whose file is back at the head is refused and stays in the index")
        void aPersonsStagedEditBehindARestoredFileStays() throws Exception {
            var path = unitPath();
            var request = unit(MAIN, path, new UnitChange.Write(text()), null);
            var leftover = leftoverOf(request);
            ShortLandingRepository.write(leftover, path, text());
            stage(leftover, path);
            Files.delete(leftover.resolve(path));

            var result = primitive.prepare(request);

            try (var opened = Git.open(leftover.toFile())) {
                var status = opened.status().call();
                assertAll("the leftover whose index alone holds a person's edit",
                        () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                                "the cause is worktree_failed"),
                        () -> assertEquals(GitOutcome.WORKTREE_DIRTY.name(), result.detail(),
                                "the detail is the refused unstage"),
                        () -> assertTrue(status.getAdded().contains(path), "the person's staging is not undone"),
                        () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                                "nothing is pushed to the remote"));
            }
        }

        @Test
        @DisplayName("control: a leftover locked for another reason is somebody's lock: refused and unchanged")
        void aLockWithAnotherReasonStays() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var leftover = leftoverOf(request);
            var reason = Generators.letterStrings(4, 20).next();
            var lock = adminOf(leftover).resolve(LOCK_FILE);
            Files.writeString(lock, reason, StandardCharsets.UTF_8);

            var result = primitive.prepare(request);

            assertAll("the leftover somebody locked",
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(GitOutcome.WORKTREE_LOCKED.name(), result.detail(),
                            "the detail names the lock"),
                    () -> assertEquals(reason, Files.readString(lock, StandardCharsets.UTF_8),
                            "the lock keeps its reason text"),
                    () -> assertTrue(Files.isDirectory(leftover), "the locked worktree stays"),
                    () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                            "nothing is pushed to the remote"));
        }

        @Test
        @DisplayName("a leftover somebody locked whose index is locked too is refused, not walked around")
        void aPersonsLockWithALockedIndexIsRefused() throws Exception {
            var request = unit(MAIN, unitPath(), new UnitChange.Write(text()), null);
            var leftover = leftoverOf(request);
            var reason = Generators.letterStrings(4, 20).next();
            var lock = adminOf(leftover).resolve(LOCK_FILE);
            Files.writeString(lock, reason, StandardCharsets.UTF_8);
            var indexLock = adminOf(leftover).resolve(INDEX_LOCK);
            Files.createFile(indexLock);

            var result = primitive.prepare(request);

            assertAll("the leftover somebody locked, its index locked",
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(GitOutcome.WORKTREE_LOCKED.name(), result.detail(),
                            "the detail names the person's lock"),
                    () -> assertEquals(reason, Files.readString(lock, StandardCharsets.UTF_8),
                            "the lock keeps its reason text"),
                    () -> assertTrue(Files.exists(indexLock), "the lock of the index is not removed"),
                    () -> assertTrue(Files.isDirectory(leftover), "the locked worktree stays"),
                    () -> assertEquals(Optional.of(fixture.baseHead), fixture.originHead(fixture.defaultBranch),
                            "nothing is pushed to the remote"));
        }

        @Test
        @DisplayName("a lock somebody placed behind the first removal refuses and nothing is restored")
        void aLockPlacedBehindTheFirstRemovalIsRefused() throws Exception {
            var path = unitPath();
            var edit = text();
            var request = unit(MAIN, path, new UnitChange.Write(edit), null);
            var leftover = leftoverOf(request);
            Files.createDirectories(leftover.resolve(path).getParent());
            Files.writeString(leftover.resolve(path), edit, StandardCharsets.UTF_8);
            // the first removal finds the leftover dirty, the one of the discard meets the lock
            var git = delegating(mock -> expect(mock.worktreeRemove(anyObject(), anyObject()))
                    .andReturn(GitResult.of(GitOutcome.WORKTREE_DIRTY, text())).once()
                    .andReturn(GitResult.of(GitOutcome.WORKTREE_LOCKED, text())).once());

            var result = over(git).prepare(request);

            assertAll("the leftover somebody locked behind the first removal",
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(GitOutcome.WORKTREE_LOCKED.name(), result.detail(),
                            "the detail names the person's lock"),
                    () -> assertEquals(edit, Files.readString(leftover.resolve(path), StandardCharsets.UTF_8),
                            "the content of the locked worktree stays"));
        }

        @Test
        @DisplayName("a lock somebody placed after the listing refuses at the removal and nothing is discarded")
        void aLockPlacedAfterTheListingIsRefused() throws Exception {
            var path = unitPath();
            var edit = text();
            var request = unit(MAIN, path, new UnitChange.Write(edit), null);
            var leftover = leftoverOf(request);
            Files.createDirectories(leftover.resolve(path).getParent());
            Files.writeString(leftover.resolve(path), edit, StandardCharsets.UTF_8);
            // the removal is the first call that sees a lock placed since the listing
            var git = delegating(mock -> expect(mock.worktreeRemove(anyObject(), anyObject()))
                    .andReturn(GitResult.of(GitOutcome.WORKTREE_LOCKED, text())).once());

            var result = over(git).prepare(request);

            assertAll("the leftover somebody locked during the prepare",
                    () -> assertEquals(ShortLandingGitPort.WORKTREE_FAILED, result.refusal(),
                            "the cause is worktree_failed"),
                    () -> assertEquals(GitOutcome.WORKTREE_LOCKED.name(), result.detail(),
                            "the detail names the person's lock"),
                    () -> assertEquals(edit, Files.readString(leftover.resolve(path), StandardCharsets.UTF_8),
                            "the content of the locked worktree stays"));
        }
    }

    @Nested
    @DisplayName("a removal lands what is there")
    class RemovalOfWhatIsThere {

        private String onBase;
        private String notOnBase;

        @BeforeEach
        void documents() throws Exception {
            onBase = "on-base-" + Generators.letterStrings(4, 8).next() + ".md";
            notOnBase = "not-on-base-" + Generators.letterStrings(4, 8).next() + ".md";
            fixture.commitAndPush(onBase, text());
            ShortLandingRepository.write(fixture.repo, notOnBase, text());
        }

        @ParameterizedTest
        @ValueSource(strings = {MAIN, PULL_REQUEST})
        @DisplayName("a document the base does not have is left out, and named while the primary checkout holds it")
        void theDocumentMissingOnTheBaseIsNamed(String landing) {
            var branch = PULL_REQUEST.equals(landing) ? branch() : null;

            var result = primitive.prepare(removal(landing, stored(onBase, notOnBase), branch));

            assertAll("the removal of two documents, one not on the base",
                    () -> assertEquals(PULL_REQUEST.equals(landing) ? Outcome.BRANCH_PUSHED : Outcome.LANDED,
                            result.outcome(), "the other document is removed"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(result.head(), onBase),
                            "the pushed commit lost the document"),
                    () -> assertEquals(List.of(notOnBase), result.kept(), "the original still there is named"),
                    () -> assertTrue(Files.exists(fixture.repo.resolve(notOnBase)),
                            "the primary checkout keeps the original"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is removed"));
        }

        @Test
        @DisplayName("a document that is in neither place is done and not named")
        void theDocumentInNeitherPlaceIsDone() throws Exception {
            var digests = stored(onBase, notOnBase);
            Files.delete(fixture.repo.resolve(notOnBase));

            var result = primitive.prepare(removal(MAIN, digests, null));

            assertAll("the removal of a document that is nowhere",
                    () -> assertEquals(Outcome.LANDED, result.outcome(), "the other document is removed"),
                    () -> assertEquals(Optional.empty(), fixture.originFile(result.head(), onBase),
                            "the base branch lost the document"),
                    () -> assertEquals(List.of(), result.kept(), "a document that is gone is not named"));
        }

        @Test
        @DisplayName("a removal in which no document is on the base is nothing_to_land and names the originals")
        void noDocumentOnTheBase() {
            var result = primitive.prepare(removal(MAIN, stored(notOnBase), null));

            assertAll("the removal of a document the base never had",
                    () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, result.refusal(),
                            "there is nothing to land"),
                    () -> assertEquals(List.of(notOnBase), result.kept(), "the original still there is named"),
                    () -> assertTrue(Files.exists(fixture.repo.resolve(notOnBase)),
                            "the primary checkout keeps the original"),
                    () -> assertEquals(Optional.of(fixture.git.log(fixture.repo, "HEAD", 1).value().getFirst().id()),
                            fixture.originHead(fixture.defaultBranch), "nothing is pushed to the remote"));
        }
    }

    @Nested
    @DisplayName("the repeat of a finished landing of a unit")
    class RepeatOfAFinishedLanding {

        @ParameterizedTest
        @ValueSource(strings = {MAIN, PULL_REQUEST})
        @DisplayName("a placing whose text the base already holds is nothing_to_land, not unit_changed")
        void theRepeatOfAPlacing(String landing) {
            var path = unitPath();
            var content = text();
            var placing = expecting(unit(MAIN, path, new UnitChange.Write(content), null), UnitExpectation.absent());
            var placed = primitive.prepare(placing);
            var head = fixture.originHead(fixture.defaultBranch);
            var branch = PULL_REQUEST.equals(landing) ? branch() : null;

            var repeat = primitive.prepare(expecting(unit(landing, path, new UnitChange.Write(content), branch),
                    UnitExpectation.absent()));

            assertAll("the repeat of a placing",
                    () -> assertEquals(Outcome.LANDED, placed.outcome(), "the first placing landed"),
                    () -> assertEquals(Outcome.REFUSED, repeat.outcome(), "the repeat changes nothing"),
                    () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, repeat.refusal(),
                            "the repeat has nothing to land"),
                    () -> assertEquals(head, fixture.originHead(fixture.defaultBranch), "the base did not move"),
                    () -> assertTrue(fixture.onlyPrimaryWorktree(), "the worktree is removed"));
        }

        @ParameterizedTest
        @ValueSource(strings = {MAIN, PULL_REQUEST})
        @DisplayName("a removal whose file the base no longer holds is nothing_to_land, not unit_changed")
        void theRepeatOfARemoval(String landing) throws Exception {
            var path = unitPath();
            var content = text();
            fixture.commitAndPush(path, content);
            var expected = UnitExpectation.holding(sha256(content));
            var removed = primitive.prepare(expecting(unit(MAIN, path, new UnitChange.Remove(), null), expected));
            var head = fixture.originHead(fixture.defaultBranch);
            var branch = PULL_REQUEST.equals(landing) ? branch() : null;

            var repeat = primitive.prepare(expecting(unit(landing, path, new UnitChange.Remove(), branch), expected));

            assertAll("the repeat of a removal",
                    () -> assertEquals(Outcome.LANDED, removed.outcome(), "the first removal landed"),
                    () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, repeat.refusal(),
                            "the repeat has nothing to land"),
                    () -> assertEquals(head, fixture.originHead(fixture.defaultBranch), "the base did not move"));
        }

        @Test
        @DisplayName("landing.files answers left for a placing and a removal that already took effect")
        void theRepeatUnderLandingFiles() throws Exception {
            var placedPath = unitPath();
            var content = text();
            var placing = expecting(unit(FILES, placedPath, new UnitChange.Write(content), null),
                    UnitExpectation.absent());
            var removedPath = unitPath();
            var removedText = text();
            ShortLandingRepository.write(fixture.repo, removedPath, removedText);
            var removing = expecting(unit(FILES, removedPath, new UnitChange.Remove(), null),
                    UnitExpectation.holding(sha256(removedText)));
            var placed = primitive.prepare(placing);
            var removed = primitive.prepare(removing);

            var placedAgain = primitive.prepare(placing);
            var removedAgain = primitive.prepare(removing);

            assertAll("the repeats under landing.files",
                    () -> assertEquals(Outcome.LEFT, placed.outcome(), "the placing took effect"),
                    () -> assertEquals(Outcome.LEFT, removed.outcome(), "the removal took effect"),
                    () -> assertEquals(Outcome.LEFT, placedAgain.outcome(), "the repeated placing answers left"),
                    () -> assertEquals(Outcome.LEFT, removedAgain.outcome(), "the repeated removal answers left"),
                    () -> assertEquals(content, Files.readString(fixture.repo.resolve(placedPath),
                            StandardCharsets.UTF_8), "the placed text is still in place"),
                    () -> assertFalse(Files.exists(fixture.repo.resolve(removedPath)), "the removed file is gone"));
        }

        @ParameterizedTest
        @ValueSource(strings = {FILES, MAIN, PULL_REQUEST})
        @DisplayName("control: a unit with a third content is unit_changed and keeps its bytes")
        void aThirdContentIsRefused(String landing) throws Exception {
            var path = unitPath();
            var third = text();
            fixture.commitAndPush(path, third);
            var head = fixture.originHead(fixture.defaultBranch);
            var branch = PULL_REQUEST.equals(landing) ? branch() : null;

            var placing = primitive.prepare(expecting(unit(landing, path, new UnitChange.Write(text()), branch),
                    UnitExpectation.absent()));
            var removing = primitive.prepare(expecting(unit(landing, path, new UnitChange.Remove(), branch),
                    UnitExpectation.holding(sha256(text()))));

            assertAll("a unit with a third content",
                    () -> assertEquals(ShortLandingGitPort.UNIT_CHANGED, placing.refusal(),
                            "the placing is refused unit_changed"),
                    () -> assertEquals(ShortLandingGitPort.UNIT_CHANGED, removing.refusal(),
                            "the removal is refused unit_changed"),
                    () -> assertEquals(third, Files.readString(fixture.repo.resolve(path), StandardCharsets.UTF_8),
                            "the checkout keeps the third content"),
                    () -> assertEquals(head, fixture.originHead(fixture.defaultBranch), "the base did not move"));
        }
    }
}
