/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import static de.planmarshall.workflow.engine.ReplanFixtures.PLAN;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.spi.PlanWorktrees.PlanWorktree;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.WorktreeInit.Failed;
import de.planmarshall.workflow.execute.WorktreeInit.Ready;

/**
 * Where the branch of a plan starts ({@link WorktreeInit}), over a real repository: the mock of the worktree port answers
 * through git. The base has moved since the plan was made, and a split preserved a commit beside it. The form of the ref
 * and the names of the worktrees are the contract of the product.
 */
@EnableGeneratorController
@DisplayName("Worktree initialisation over a real repository")
class WorktreeInitRepositoryTest {

    private static final String SPLIT_REF = "refs/pm-mcp/splits/plan-source/1";
    private static final String PLANNING = "planning-" + PLAN;

    @TempDir
    Path temp;

    private ReplanFixtures plan;
    private Path repository;
    private String branch;
    private String mainSha;
    private String preserved;

    @BeforeEach
    void createRepository() throws IOException {
        plan = new ReplanFixtures(Files.createDirectories(temp.resolve("store")));
        repository = Files.createDirectories(temp.resolve("checkout")).toRealPath();
        branch = "feature/" + ExecuteTestData.text();
        git("init", "-q", "-b", "main", ".");
        mainSha = commit("base.txt");
        git("checkout", "-q", "-b", "source");
        preserved = commit("moved.txt");
        git("update-ref", SPLIT_REF, preserved);
        git("checkout", "-q", "main");
        git("branch", "-q", "-D", "source");
        commit("later.txt");
        git("worktree", "add", "-q", "--detach", worktree(PLANNING).toString(), mainSha);
        plan.update(status -> status.withMainSha(mainSha));
    }

    private String commit(String file) throws IOException {
        Files.writeString(repository.resolve(file), ExecuteTestData.text(), UTF_8);
        git("add", "-A");
        git("commit", "-q", "-m", file);
        return git("rev-parse", "HEAD");
    }

    private Path worktree(String name) {
        return repository.resolve(".marshall/local/worktrees").resolve(name);
    }

    private WorktreeInit.Outcome run(WorktreeInit.Start start) {
        var input = new WorktreeInit.Input(PLAN, branch, start);
        return plan.committed(transaction -> WorktreeInit.run(plan.scope(), transaction, input, port()));
    }

    private PlanWorktrees port() {
        PlanWorktrees port = createMock(PlanWorktrees.class);
        expect(port.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
        expect(port.branchExists(branch)).andAnswer(() -> new Outcome.Done<>(commitOf("refs/heads/" + branch).isPresent()));
        expect(port.commitOf(anyString()))
                .andAnswer(() -> new Outcome.Done<>(commitOf((String) getCurrentArguments()[0]))).anyTimes();
        expect(port.create(anyString(), anyString(), anyString())).andAnswer(() -> {
            var arguments = getCurrentArguments();
            var tree = worktree((String) arguments[0]);
            git("worktree", "add", "-q", "-b", (String) arguments[1], tree.toString(), (String) arguments[2]);
            return new Outcome.Done<>(new PlanWorktree(tree.toString(), (String) arguments[1]));
        }).anyTimes();
        expect(port.discardDetached(PLANNING)).andAnswer(() -> {
            git("worktree", "remove", worktree(PLANNING).toString());
            return new Outcome.Done<>(true);
        }).anyTimes();
        replay(port);
        return port;
    }

    private Optional<String> commitOf(String ref) {
        var found = git("for-each-ref", "--format=%(objectname)", ref);
        return found.isEmpty() ? Optional.empty() : Optional.of(found);
    }

    private String git(String... arguments) {
        var command = new ArrayList<>(List.of("git", "-c", "user.name=Fixture", "-c", "user.email=fixture@example.org",
                "-c", "commit.gpgSign=false"));
        command.addAll(List.of(arguments));
        var builder = new ProcessBuilder(command).directory(repository.toFile()).redirectErrorStream(true);
        // the configuration of the machine is no input of the test
        builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        builder.environment().put("GIT_CONFIG_GLOBAL", temp.resolve("no-gitconfig").toString());
        try {
            var process = builder.start();
            var output = new String(process.getInputStream().readAllBytes(), UTF_8).strip();
            assertEquals(0, process.waitFor(), () -> "git ends without an error: " + output);
            return output;
        } catch (IOException e) {
            throw new AssertionError("git cannot be run", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("git was interrupted", e);
        }
    }

    @Test
    @DisplayName("the branch of a split's follow-up starts at the preserved commit, and its planning tree goes")
    void startsAtThePreservedRef() {
        var ready = assertInstanceOf(Ready.class, run(new WorktreeInit.AtPreservedRef(SPLIT_REF)),
                "the entry ends ready");

        assertAll(
                () -> assertEquals(Optional.of(preserved), commitOf("refs/heads/" + branch),
                        "the branch starts at the preserved commit"),
                () -> assertTrue(Files.exists(Path.of(ready.worktreePath()).resolve("moved.txt")),
                        "the worktree holds the moved change"),
                () -> assertFalse(Files.exists(worktree(PLANNING)), "the planning tree is gone"));
    }

    @Test
    @DisplayName("the branch of a plan without a preserved ref starts at its main_sha, although the base has moved")
    void startsAtMainSha() {
        assertInstanceOf(Ready.class, run(new WorktreeInit.AtBase()), "the entry ends ready");

        assertEquals(Optional.of(mainSha), commitOf("refs/heads/" + branch), "the branch starts at main_sha");
    }

    @Test
    @DisplayName("a preserved ref that is gone is a failure of its own and creates nothing")
    void missingRef() {
        git("update-ref", "-d", SPLIT_REF);
        var before = git("for-each-ref") + git("worktree", "list");

        var outcome = run(new WorktreeInit.AtPreservedRef(SPLIT_REF));

        assertAll(
                () -> assertEquals(new Failed("preserved_ref_missing"), outcome, "the reason names the missing ref"),
                () -> assertEquals(before, git("for-each-ref") + git("worktree", "list"),
                        "no branch and no worktree is created"));
    }
}
