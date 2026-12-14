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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.domain.EmailGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.util.List;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.BlameInput;
import de.planmarshall.provider.git.GitOperations.BlameLine;
import de.planmarshall.provider.git.GitOperations.CommitInfo;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.GitOperations.LineRange;

/**
 * {@code git.blame} on an initialised repository: the last commit of each line over three commits of two authors, a line
 * moved by a later commit, a line of a renamed file, a revision before a change, the range and its refusal, the absent
 * path, the binary file, the refused path, the ambiguous and unknown revisions, and the untouched worktree.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the blame at a revision")
class JGitOperationsBlameTest extends JGitOperationsFixtures {

    /** The path the story fixture writes; only its lines are the contract of the attribution. */
    private static final String STORY = "story.txt";

    @Test
    @DisplayName("attributes each line of three commits to its last commit and author")
    void attributesEveryLine() throws Exception {
        var story = story();

        var lines = git.blame(new BlameInput(repo, HEAD, STORY, null)).value();

        assertAll(
                () -> assertEquals(3, lines.size(), "the file has three lines"),
                () -> assertEquals(story.first().id(), commitOf(lines, 1), "the first line is the first commit's"),
                () -> assertEquals(story.second().id(), commitOf(lines, 2), "the changed line is the second commit's"),
                () -> assertEquals(story.third().id(), commitOf(lines, 3), "the last line is the third commit's"),
                () -> assertEquals(author, authorOf(lines, 1), "the first line keeps its first author"),
                () -> assertEquals(story.other(), authorOf(lines, 2), "the changed line keeps the second author"),
                () -> assertEquals(author, authorOf(lines, 3), "the last line keeps its author"),
                () -> assertEquals(STORY, lines.getFirst().originalPath(), "the original path is the file's"),
                () -> assertEquals(story.third().committedAt(), lines.get(2).committedAt(),
                        "the commit time is the commit's own"));
    }

    @Test
    @DisplayName("a line moved by a later commit attributes to the move")
    void movedLineAttributesToTheMove() throws Exception {
        write("moved.txt", "a\nb\nc\n");
        var first = commitAs(author, text());
        // "c" moves to the top and "d" is added, so the common subsequence of the two versions is "a", "b":
        // "c" is an insertion at its new position and attributes to this commit
        write("moved.txt", "c\na\nb\nd\n");
        var move = commitAs(author, text());

        var lines = git.blame(new BlameInput(repo, HEAD, "moved.txt", null)).value();

        assertAll(
                () -> assertEquals(move.id(), commitOf(lines, 1), "the moved line is the move commit's"),
                () -> assertEquals(first.id(), commitOf(lines, 2), "the unmoved line keeps its commit"),
                () -> assertEquals(author, authorOf(lines, 1), "the moved line keeps its author"));
    }

    @Test
    @DisplayName("a line of a file renamed in its history attributes to the commit before the rename")
    void renamedFileKeepsItsCommit() throws Exception {
        write("before.txt", "alpha\nbeta\n");
        var original = commitAs(author, text());
        Files.move(repo.resolve("before.txt"), repo.resolve("after.txt"));
        commitAs(author, text());

        var lines = git.blame(new BlameInput(repo, HEAD, "after.txt", null)).value();

        assertAll(
                () -> assertEquals(2, lines.size(), "the renamed file has both lines"),
                () -> assertEquals(original.id(), commitOf(lines, 1), "the renamed line keeps its commit"),
                () -> assertEquals("before.txt", lines.getFirst().originalPath(),
                        "the original path is the path before the rename"));
    }

    @Test
    @DisplayName("a revision before a change attributes the older commit")
    void revisionBeforeTheChange() throws Exception {
        var story = story();

        var lines = git.blame(new BlameInput(repo, story.first().id(), STORY, null)).value();

        assertAll(
                () -> assertEquals(story.first().id(), commitOf(lines, 1), "the older revision keeps its commit"),
                () -> assertEquals(story.first().id(), commitOf(lines, 2), "the changed line is older here"),
                () -> assertEquals(story.first().id(), commitOf(lines, 3), "the last line is older here"));
    }

    @Test
    @DisplayName("a range answers only its lines")
    void rangeAnswersItsLines() throws Exception {
        var story = story();

        var lines = git.blame(new BlameInput(repo, HEAD, STORY, new LineRange(2, 1))).value();

        assertAll(
                () -> assertEquals(1, lines.size(), "the range answers one line"),
                () -> assertEquals(2, lines.getFirst().number(), "the line keeps its number"),
                () -> assertEquals(story.second().id(), lines.getFirst().commit(), "the range keeps its commit"));
    }

    @Test
    @DisplayName("a range outside the file is refused")
    void rangeOutsideTheFile() throws Exception {
        story();

        var result = git.blame(new BlameInput(repo, HEAD, STORY, new LineRange(4, 1)));

        assertAll("the refused range",
                () -> assertEquals(GitOutcome.FAILED, result.outcome(), "a range past the file is refused"),
                () -> assertTrue(result.detail().startsWith("range refused:"), "the detail names the range"));
    }

    @Test
    @DisplayName("an absent path is not found")
    void absentPath() throws Exception {
        story();

        var result = git.blame(new BlameInput(repo, HEAD, names.next() + ".txt", null));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an absent path is not found");
    }

    @Test
    @DisplayName("a binary file is refused, never an empty result")
    void binaryFile() throws Exception {
        Files.write(repo.resolve("bin.dat"), new byte[]{0x00, 0x01, 0x02});
        commit(text());

        var result = git.blame(new BlameInput(repo, HEAD, "bin.dat", null));

        assertAll("the binary file",
                () -> assertEquals(GitOutcome.FAILED, result.outcome(), "a binary file is refused"),
                () -> assertTrue(result.detail().startsWith("binary file:"), "the detail names the binary file"));
    }

    @Test
    @DisplayName("a refused path is refused")
    void refusedPath() throws Exception {
        story();

        var result = git.blame(new BlameInput(repo, HEAD, "src/*", null));

        assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "a glob is no literal path");
    }

    @Test
    @DisplayName("an empty path is refused with the fixed non-blank detail")
    void emptyPathIsRefused() throws Exception {
        story();

        var result = git.blame(new BlameInput(repo, HEAD, "", null));
        // "empty path" is the contract: the fixed wording a blank path answers with

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "the empty path is refused"),
                () -> assertEquals("empty path", result.detail(), "the refusal names the empty path"));
    }

    @Test
    @DisplayName("an ambiguous revision is refused")
    void ambiguousRevision() throws Exception {
        story();
        var head = git.open(repo).value().head();
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(head).setStartPoint(head).call();
        }

        var result = git.blame(new BlameInput(repo, head, STORY, null));

        assertEquals(GitOutcome.AMBIGUOUS, result.outcome(), "a branch named like the id is ambiguous");
    }

    @Test
    @DisplayName("an unknown revision is refused")
    void unknownRevision() throws Exception {
        story();

        var result = git.blame(new BlameInput(repo, names.next(), STORY, null));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an unknown name is an unknown revision");
    }

    @Test
    @DisplayName("the blame leaves the worktree untouched")
    void worktreeUntouched() throws Exception {
        story();
        var before = sha(repo);

        git.blame(new BlameInput(repo, HEAD, STORY, null));
        var after = sha(repo);

        assertEquals(before, after, "the blame does not change the worktree digest");
    }

    @Test
    @DisplayName("a bracket in the path is a literal path, not a glob")
    void bracketIsLiteral() throws Exception {
        var name = "bracket]name.txt";
        write(name, "one\ntwo\n");
        commitAs(author, text());

        var lines = git.blame(new BlameInput(repo, HEAD, name, null)).value();

        assertAll(
                () -> assertEquals(2, lines.size(), "the bracket file has both lines"),
                () -> assertEquals(name, lines.getFirst().originalPath(), "the bracket path is a literal path"));
    }

    /** The story fixture: three commits of two authors, each changing one line of {@value #STORY}. */
    private Story story() throws Exception {
        var other = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        write(STORY, "one\ntwo\nthree\n");
        var first = commitAs(author, text());
        write(STORY, "one\nTWO\nthree\n");
        var second = commitAs(other, text());
        write(STORY, "one\nTWO\nTHREE\n");
        var third = commitAs(author, text());
        return new Story(first, second, third, other);
    }

    private record Story(CommitInfo first, CommitInfo second, CommitInfo third, Identity other) {
    }

    private static String commitOf(List<BlameLine> lines, int number) {
        return lines.get(number - 1).commit();
    }

    private static Identity authorOf(List<BlameLine> lines, int number) {
        return lines.get(number - 1).author();
    }
}
