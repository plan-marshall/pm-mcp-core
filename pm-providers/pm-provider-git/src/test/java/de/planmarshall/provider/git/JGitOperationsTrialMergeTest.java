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

import de.cuioss.git.document.core.GitIdentity;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.MergePreview;
import de.planmarshall.provider.git.GitOperations.MergePreviewInput;

/**
 * {@code git.merge-preview} on initialised repositories: a clean merge, content conflicts and their distinct paths, a
 * file that conflicts in two hunks, the rename post-processing (a clean and a conflicting rename, and the exact-only
 * fallback above the rename limit), a delete without a rename, a conflicting binary file, a criss-cross history,
 * unrelated histories ({@code NO_COMMON_ANCESTOR}), the ambiguous, abbreviated and unknown refusals, and the untouched
 * worktree and object database.
 * <p>
 * The branch names and most contents are generated; the file names, the merge shape of each case and the few contents a
 * case needs literal are the fixture's contract, and the loose-object directories are git's. The objects are counted from
 * the object directories, which is how a write to the object database would show.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the trial merge")
class JGitOperationsTrialMergeTest extends JGitOperationsFixtures {

    /** The length of an abbreviated commit id: a boundary of the identity rule. */
    private static final int ABBREVIATED = 8;

    /** The number of added paths of the above-limit fixture: git's rename limit counts the larger side, so one more. */
    private static final int RENAME_LIMIT_PATHS = 7001;

    /** The content of the file both rename cases start from: three lines, two of them shared by every side. */
    private static final String RENAMED = "one\ntwo\nthree\n";

    /** The binary content of the binary-rename fixture: a NUL byte makes JGit's heuristic report it binary. */
    private static final String BINARY = "bin\u0000one\ntwo\nthree\nfour\nfive\n";

    @Test
    @DisplayName("a clean merge writes nothing and reports no conflict")
    void cleanMerge() throws Exception {
        var base = commitFiles(names.next(), Map.of("seed.txt", text()));
        var left = commitOn(base, Map.of("left.txt", text()));
        var right = commitOn(base, Map.of("right.txt", text()));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "a clean merge is a preview"),
                () -> assertTrue(result.value().clean(), "a clean merge is reported clean"),
                () -> assertEquals(List.of(), result.value().conflictedPaths(), "a clean merge has no conflict path"));
    }

    @Test
    @DisplayName("two changed files are two conflicted paths")
    void twoContentConflicts() throws Exception {
        var base = commitFiles(names.next(), Map.of("first.txt", "a\nb\n", "second.txt", "c\nd\n"));
        var left = commitOn(base, Map.of("first.txt", "left\nb\n", "second.txt", "left\nd\n"));
        var right = commitOn(base, Map.of("first.txt", "right\nb\n", "second.txt", "right\nd\n"));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the conflicting merge is a preview"),
                () -> assertEquals(List.of("first.txt", "second.txt"), result.value().conflictedPaths(),
                        "both files are one conflicted path each"),
                () -> assertEquals(2, result.value().conflictedPaths().size(), "the count is the number of files"));
    }

    @Test
    @DisplayName("one file conflicting in two hunks is named once")
    void oneFileTwoHunks() throws Exception {
        var base = commitFiles(names.next(), Map.of("shared.txt", lines()));
        var left = commitOn(base, Map.of("shared.txt", edited(0, 18)));
        var right = commitOn(base, Map.of("shared.txt", otherEdited(0, 18)));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the two-hunk merge is a preview"),
                () -> assertEquals(List.of("shared.txt"), result.value().conflictedPaths(),
                        "one file conflicting twice is named once"));
    }

    @Test
    @DisplayName("a rename against an edit that merges clean leaves no conflicted path")
    void renameAgainstCleanEdit() throws Exception {
        var base = commitFiles(names.next(), Map.of("renamed.txt", "one\ntwo\nthree\n"));
        var left = commitOn(base, Map.of("target.txt", "one\ntwo\nthree\n"), List.of("renamed.txt"));
        var right = commitOn(base, Map.of("renamed.txt", "ONE\ntwo\nthree\n"));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the rename merge is a preview"),
                () -> assertTrue(result.value().clean(), "a rename against a clean edit merges clean"),
                () -> assertEquals(List.of(), result.value().conflictedPaths(), "the discharged path leaves the list"));
    }

    @Test
    @DisplayName("a rename whose edit conflicts keeps its path")
    void renameAgainstConflictingEdit() throws Exception {
        var base = commitFiles(names.next(), Map.of("renamed.txt", "one\ntwo\nthree\n"));
        var left = commitOn(base, Map.of("target.txt", "ours\ntwo\nthree\n"), List.of("renamed.txt"));
        var right = commitOn(base, Map.of("renamed.txt", "theirs\ntwo\nthree\n"));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the conflicting rename is a preview"),
                () -> assertEquals(List.of("renamed.txt"), result.value().conflictedPaths(),
                        "the rename whose edit conflicts keeps its path"));
    }

    @Test
    @DisplayName("a delete against a modify without a rename is a conflict")
    void deleteAgainstModify() throws Exception {
        var base = commitFiles(names.next(), Map.of("deleted.txt", text()));
        var left = commitOn(base, Map.of(), List.of("deleted.txt"));
        var right = commitOn(base, Map.of("deleted.txt", text()));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the delete/modify merge is a preview"),
                () -> assertEquals(List.of("deleted.txt"), result.value().conflictedPaths(),
                        "a delete against a modify is a conflict"));
    }

    @Test
    @DisplayName("above the rename limit only exact renames are paired")
    void renameLimitFallback() throws Exception {
        var base = commitFiles(names.next(), Map.of("renamed.txt", RENAMED));
        var control = preview(renameSide(base, false), editedSide(base));
        var fallback = preview(renameSide(base, true), editedSide(base));

        assertAll(
                () -> assertEquals(GitOutcome.OK, control.outcome(), "the control rename merge is a preview"),
                () -> assertTrue(control.value().clean(), "below the limit the clean rename leaves the list"),
                () -> assertEquals(GitOutcome.OK, fallback.outcome(), "the over-limit merge is a preview"),
                () -> assertEquals(List.of("renamed.txt"), fallback.value().conflictedPaths(),
                        "above the rename limit no inexact rename is found"));
    }

    @Test
    @DisplayName("a conflicting binary file counts its path")
    void conflictingBinaryFile() throws Exception {
        var base = commitFiles(names.next(), Map.of("binary.bin", binary(0)));
        var left = commitOn(base, Map.of("binary.bin", binary(1)));
        var right = commitOn(base, Map.of("binary.bin", binary(2)));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the binary merge is a preview"),
                () -> assertEquals(List.of("binary.bin"), result.value().conflictedPaths(),
                        "a conflicting binary file counts its path"));
    }

    @Test
    @DisplayName("a criss-cross history is merged on the recursive base")
    void crissCrossHistory() throws Exception {
        var base = commitFiles(names.next(), Map.of("a.txt", "a\n", "b.txt", "b\n"));
        var left = commitOn(base, Map.of("a.txt", "left\n"));
        var right = commitOn(base, Map.of("b.txt", "right\n"));
        var first = merge(left, right);
        var second = merge(right, left);
        var objectsBefore = looseObjects(repo);

        var result = preview(first, second);
        var objectsAfter = looseObjects(repo);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the criss-cross preview is answered"),
                () -> assertEquals(List.of(), result.value().conflictedPaths(),
                        "a criss-cross history merges on the recursive base"),
                () -> assertEquals(objectsBefore, objectsAfter,
                        "the virtual base of the criss-cross writes no object"));
    }

    @Test
    @DisplayName("two unrelated histories are no common ancestor")
    void unrelatedHistories() throws Exception {
        var left = commitFiles(names.next(), Map.of("a.txt", text()));
        var root = insertRootCommit();

        var result = preview(left, root);

        assertAll("the unrelated histories",
                () -> assertEquals(GitOutcome.CONFLICT, result.outcome(), "unrelated histories conflict"),
                () -> assertTrue(result.detail().startsWith("no common ancestor:"),
                        "the detail names the missing ancestor"));
    }

    @Test
    @DisplayName("an ambiguous revision is refused")
    void ambiguousRevision() throws Exception {
        var left = commitFiles(names.next(), Map.of("a.txt", text()));
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(left).setStartPoint(left).call();
        }

        var result = git.mergePreview(new MergePreviewInput(repo, left, HEAD));

        assertEquals(GitOutcome.AMBIGUOUS, result.outcome(), "an ambiguous revision is refused");
    }

    @Test
    @DisplayName("an unknown revision is refused")
    void unknownRevision() {
        var result = git.mergePreview(new MergePreviewInput(repo, names.next(), HEAD));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an unknown revision is refused");
    }

    @Test
    @DisplayName("an abbreviated revision is refused, never widened")
    void abbreviatedRevision() {
        var head = git.open(repo).value().head();

        var result = git.mergePreview(new MergePreviewInput(repo, head.substring(0, ABBREVIATED), HEAD));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an abbreviated revision is never widened");
    }

    @Test
    @DisplayName("a binary rename against an edit keeps its conflict")
    void renameOfBinaryIsNotDischarged() throws Exception {
        var base = commitFiles(names.next(), Map.of("blob.bin", BINARY));
        var left = commitOn(base, Map.of("target.bin", "bin\u0000OURS\ntwo\nthree\nfour\nfive\n"),
                List.of("blob.bin"));
        var right = commitOn(base, Map.of("blob.bin", "bin\u0000one\ntwo\nthree\nfour\nTHEIRS\n"));

        var result = preview(left, right);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the binary rename merge is a preview"),
                () -> assertEquals(List.of("blob.bin"), result.value().conflictedPaths(),
                        "a binary rename is never discharged by a text merge"));
    }

    @Test
    @DisplayName("the preview changes neither the worktree nor the object database")
    void untouchedWorktreeAndObjects() throws Exception {
        var base = commitFiles(names.next(), Map.of("first.txt", "a\nb\n", "binary.bin", binary(0)));
        var left = commitOn(base, Map.of("first.txt", "left\nb\n", "binary.bin", binary(1)));
        var right = commitOn(base, Map.of("first.txt", "right\nb\n", "binary.bin", binary(2)));
        var clean = commitOn(base, Map.of("clean.txt", text()));
        var digestBefore = sha(repo);
        var objectsBefore = looseObjects(repo);

        var conflicting = preview(left, right);
        var cleanResult = preview(clean, left);
        var digestAfter = sha(repo);
        var objectsAfter = looseObjects(repo);

        assertAll(
                () -> assertEquals(GitOutcome.OK, conflicting.outcome(), "the conflicting preview is answered"),
                () -> assertEquals(GitOutcome.OK, cleanResult.outcome(), "the clean preview is answered"),
                () -> assertEquals(digestBefore, digestAfter, "the worktree digest is unchanged by the preview"),
                () -> assertEquals(objectsBefore, objectsAfter, "the object database keeps its loose objects"));
    }

    private GitResult<MergePreview> preview(String ours, String theirs) {
        return git.mergePreview(new MergePreviewInput(repo, ours, theirs));
    }

    /** A root commit without a parent, the fixture of an unrelated history. */
    private String insertRootCommit() throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            var repository = jgit.getRepository();
            try (var inserter = repository.newObjectInserter()) {
                var builder = new CommitBuilder();
                builder.setTreeId(inserter.insert(new TreeFormatter()));
                builder.setAuthor(new PersonIdent(author.name(), author.email()));
                builder.setCommitter(new PersonIdent(agent.name(), agent.email()));
                builder.setMessage(text());
                var id = inserter.insert(builder);
                inserter.flush();
                return id.name();
            }
        }
    }

    /** Cuts {@code target} at {@code start} when it does not exist yet and checks it out. */
    private void cut(String target, String start) throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            if (jgit.getRepository().exactRef(
                    GitIdentity.branchRef(target)) == null) {
                jgit.branchCreate().setName(target).setStartPoint(start).call();
            }
            jgit.checkout().setName(target).call();
        }
    }

    /** Creates the branch at the head and commits every change, answering the branch's head. */
    private String commitFiles(String target, Map<String, String> files) throws Exception {
        return commitOn(HEAD, target, files, List.of());
    }

    /** Cuts a branch at {@code start}, writes and deletes the paths, and commits them. */
    private String commitOn(String start, Map<String, String> files) throws Exception {
        return commitOn(start, names.next(), files, List.of());
    }

    /** Cuts a branch at {@code start}, writes and deletes the paths, and commits them. */
    private String commitOn(String start, Map<String, String> files, List<String> deletes) throws Exception {
        return commitOn(start, names.next(), files, deletes);
    }

    /** Cuts {@code target} at {@code start}, writes and deletes the paths, and commits them. */
    private String commitOn(String start, String target, Map<String, String> files, List<String> deletes)
            throws Exception {
        cut(target, start);
        for (var path : deletes) {
            Files.delete(repo.resolve(path));
        }
        for (var entry : files.entrySet()) {
            write(entry.getKey(), entry.getValue());
        }
        return commit(text()).id();
    }

    /** Merges {@code other} into a branch cut at {@code start}, without a fast-forward. */
    private String merge(String start, String other) throws Exception {
        var target = names.next();
        cut(target, start);
        try (var jgit = Git.open(repo.toFile())) {
            jgit.merge().include(jgit.getRepository().resolve(other))
                    .setFastForward(MergeCommand.FastForwardMode.NO_FF).call();
        }
        return git.open(repo).value().head();
    }

    /** The head of the branch that renames {@code renamed.txt} to {@code target.txt}, with the above-limit churn beside it. */
    private String renameSide(String base, boolean aboveLimit) throws Exception {
        var added = new LinkedHashMap<String, String>();
        added.put("target.txt", "ours\ntwo\nthree\n");
        if (aboveLimit) {
            for (var index = 0; index < RENAME_LIMIT_PATHS; index++) {
                added.put("added-" + index + ".txt", text());
            }
        }
        return commitOn(base, added, List.of("renamed.txt"));
    }

    /** The head of the other side: an edit of the renamed file that merges cleanly into the rename target. */
    private String editedSide(String base) throws Exception {
        return commitOn(base, Map.of("renamed.txt", "one\ntwo\ntheirs\n"));
    }

    /** The 21 lines of the two-hunk fixture. */
    private static String lines() {
        var lines = new ArrayList<String>();
        for (var index = 0; index < 21; index++) {
            lines.add("line-" + index);
        }
        return String.join("\n", lines) + "\n";
    }

    /** The fixture's lines with two of them replaced by this side's text. */
    private static String edited(int first, int second) {
        return lineReplaced(first, lineReplaced(second, lines(), "left"), "left");
    }

    /** The fixture's lines with the same two replaced by the other side's text. */
    private static String otherEdited(int first, int second) {
        return lineReplaced(first, lineReplaced(second, lines(), "right"), "right");
    }

    private static String lineReplaced(int index, String content, String replacement) {
        var lines = content.split("\n", -1);
        lines[index] = replacement;
        return String.join("\n", lines);
    }

    /** The contents of a binary file, with a NUL byte so JGit's heuristic reports it binary. */
    private static String binary(int marker) {
        return "bin\u0000" + marker + "\u0000tail";
    }

    /**
     * The loose objects of the repository, counted from the two-character object directories; a packed repository holds
     * none, which is the fixture's case.
     */
    private static long looseObjects(Path worktree) throws IOException {
        Path objects = worktree.resolve(Constants.DOT_GIT).resolve(Constants.OBJECTS);
        long count = 0;
        try (var directories = Files.list(objects)) {
            for (var directory : directories.filter(Files::isDirectory).toList()) {
                if (!directory.getFileName().toString().matches("[0-9a-f]{2}")) {
                    continue;
                }
                try (var files = Files.list(directory)) {
                    count += files.count();
                }
            }
        }
        return count;
    }
}
