/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.domain.EmailGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.PersonIdent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.provider.git.GitOperations.CommitInfo;
import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.testing.generators.GitGenerators;

/**
 * The part of the identity rules that stays in this module after the foundation moved to {@code git-core} (PLAN-PV-10):
 * the runtime reference {@code refs/pm-mcp/<name>}, which the library dropped as a term of PM-MCP, and the one revision
 * helper the project reads share, whose outcomes are the contract's. The classification of a revision name is the
 * library's and is proved by its own tests.
 */
@EnableGeneratorController
@DisplayName("Git identity")
class GitIdentityTest {

    /** The length of an abbreviated commit id: a boundary of the identity rule. */
    private static final int ABBREVIATED = 8;

    @TempDir
    Path temp;

    private JGitOperations git;
    private Path repo;
    private CommitInfo initial;
    private Identity author;
    private TypedGenerator<String> names;

    @BeforeEach
    void initRepository() throws IOException {
        // names from letters outside the hex digits, so no name reads as an abbreviated commit id
        names = GitGenerators.repositoryNames();
        author = new Identity(names.next(), new EmailGenerator().next());
        git = new JGitOperations(RemotePolicy.localOnly());
        repo = Files.createDirectories(temp.resolve("repo"));
        git.init(repo, "main");
        Files.writeString(repo.resolve("README.md"), names.next(), StandardCharsets.UTF_8);
        initial = git.commit(new CommitInput(repo, names.next(), author, author, List.of())).value();
    }

    @Test
    @DisplayName("the runtime reference is the module's own term")
    void runtimeRef() {
        var name = names.next();

        assertAll("the runtime reference",
                () -> assertEquals("refs/pm-mcp/" + name, GitIdentity.runtimeRef(name), "the runtime ref is built"),
                () -> assertTrue(GitIdentity.isRuntimeRef(GitIdentity.runtimeRef(name)), "the ref is recognised"),
                () -> assertFalse(GitIdentity.isRuntimeRef("refs/heads/main"), "a branch is no runtime ref"));
    }

    @Test
    @DisplayName("a full commit id resolves to its commit")
    void resolvesAFullCommitId() throws Exception {
        try (var repository = CommitPathRefusals.open(repo)) {
            var resolved = GitIdentity.resolveCommit(repository, initial.id());

            assertAll("the pinned commit",
                    () -> assertEquals(GitOutcome.OK, resolved.outcome(), "the pin resolves as a commit"),
                    () -> assertEquals(initial.id(), resolved.value().name(), "the pin names its commit"));
        }
    }

    @Test
    @DisplayName("an unknown name is not found")
    void unknownName() throws Exception {
        try (var repository = CommitPathRefusals.open(repo)) {
            var resolved = GitIdentity.resolveCommit(repository, names.next());

            assertEquals(GitOutcome.NOT_FOUND, resolved.outcome(), "an unknown name is not found");
        }
    }

    @Test
    @DisplayName("an abbreviated commit id is never widened")
    void abbreviatedCommitId() throws Exception {
        try (var repository = CommitPathRefusals.open(repo)) {
            var resolved = GitIdentity.resolveCommit(repository, initial.id().substring(0, ABBREVIATED));

            assertAll("the abbreviated id",
                    () -> assertEquals(GitOutcome.NOT_FOUND, resolved.outcome(), "the abbreviation is refused"),
                    () -> assertTrue(resolved.detail().startsWith("abbreviated commit id:"),
                            "the detail names the abbreviation"));
        }
    }

    @Test
    @DisplayName("a branch named like the commit is ambiguous")
    void ambiguousName() throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(initial.id()).setStartPoint(initial.id()).call();
        }
        try (var repository = CommitPathRefusals.open(repo)) {
            var resolved = GitIdentity.resolveCommit(repository, initial.id());

            assertAll("the ambiguous name",
                    () -> assertEquals(GitOutcome.AMBIGUOUS, resolved.outcome(), "a ref and an id is ambiguous"),
                    () -> assertEquals(initial.id(), resolved.detail(), "the ambiguous detail names the input"));
        }
    }

    @Test
    @DisplayName("an annotated tag object id resolves to its tagged commit and mismatches identity")
    void annotatedTagIdIsIdentityMismatch() throws Exception {
        String tagObjectId;
        try (var jgit = Git.open(repo.toFile())) {
            var tagRef = jgit.tag().setName(names.next()).setAnnotated(true).setMessage(names.next())
                    .setTagger(new PersonIdent(author.name(), author.email())).call();
            tagObjectId = tagRef.getObjectId().name();
        }
        try (var repository = CommitPathRefusals.open(repo)) {
            var resolved = GitIdentity.resolveCommit(repository, tagObjectId);

            assertAll("the peeled tag object id",
                    () -> assertEquals(GitOutcome.IDENTITY_MISMATCH, resolved.outcome(),
                            "a peeled tag object id is an identity mismatch"),
                    () -> assertEquals("the pin " + tagObjectId + " reached " + initial.id(), resolved.detail(),
                            "the detail names both the pin and the commit reached"));
        }
    }
}
