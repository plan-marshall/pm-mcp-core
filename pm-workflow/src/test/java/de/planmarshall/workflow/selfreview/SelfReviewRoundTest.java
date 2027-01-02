/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.Category;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.Severity;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Hunk;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;
import de.planmarshall.core.store.JsonlStoreFile.Refused;
import de.planmarshall.core.store.SelfReviewRoundLog.Lines;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.ConsumerLookup.NotDerived;
import de.planmarshall.workflow.selfreview.RoundCandidate.Origin;
import de.planmarshall.workflow.selfreview.RoundInput.FileVersion;
import de.planmarshall.workflow.selfreview.asciidoc.CountProseDetector;
import de.planmarshall.workflow.selfreview.asciidoc.DocumentationSurfacer;
import de.planmarshall.workflow.selfreview.java.JavaSurfacer;
import de.planmarshall.workflow.selfreview.java.RemovedGuardDetector;
import de.planmarshall.workflow.selfreview.java.RestatedSetDetector;

/**
 * The scenarios of a round over the two built surfacers. The texts, the detector names, the outcomes and their reasons
 * are the contract; the commits only differ from each other.
 */
@EnableGeneratorController
@DisplayName("A round of the self-review")
class SelfReviewRoundTest {

    private static final String BASE = "a".repeat(40);
    private static final String ANCHOR = "b".repeat(40);
    private static final String HEAD = "c".repeat(40);
    private static final Path LOG = Path.of("self-review-rounds.jsonl");
    private static final RoundScope.Full FULL = new RoundScope.Full(RoundScope.Reason.FIRST_ROUND);
    private static final String GUARDED = """
            class A {
                void store(String name) {
                    Objects.requireNonNull(name);
                    write(name);
                }
            }
            """;
    private static final String UNGUARDED = GUARDED.replace("        Objects.requireNonNull(name);\n", "");

    private final List<Surfacer> registered = List.of(new JavaSurfacer(), new DocumentationSurfacer());
    private final ConsumerLookup lookup = createMock(ConsumerLookup.class);

    @BeforeEach
    void noLanguageServer() {
        expect(lookup.consumers(anyObject())).andReturn(new NotDerived("lsp_unavailable")).anyTimes();
        replay(lookup);
    }

    private static ChangedContent changed(String path, @Nullable String base, @Nullable String head) {
        return new ChangedContent(path, null, base, head);
    }

    private static RoundInput input(RoundScope.Reviewable scope, List<ChangedContent> footprint,
            ChangedContent... sinceAnchor) {
        return RoundInput.builder().scope(scope).surface(ReviewSurface.of(footprint))
                .detectedDomains(Set.of("java", "documentation")).diagnostics(List.of()).worktree("/work")
                .sinceAnchor(List.of(sinceAnchor)).versions(List.of()).build();
    }

    private static RoundInput input(ChangedContent... footprint) {
        return input(FULL, List.of(footprint));
    }

    private static RoundScope.Delta delta(String path, Hunk... hunks) {
        return new RoundScope.Delta(ANCHOR, List.of(new ChangedFile(path, ChangeKind.MODIFIED, false, 1, 1,
                List.of(hunks))));
    }

    private static Lines lines(SelfReviewRoundRecord... rounds) {
        return new Lines(LOG, Stream.of(rounds).<Entry<SelfReviewRoundRecord>>map(round -> new Accepted<>(1, round))
                .toList(), null);
    }

    private SelfReviewRound open(RoundInput input) {
        return SelfReviewRound.open(registered, input, lookup);
    }

    private static List<SurfaceCandidate> of(SelfReviewRound round, Origin origin) {
        return round.candidates().stream().filter(each -> each.origin() == origin).map(RoundCandidate::candidate)
                .toList();
    }

    private static final Set<String> TASKS = Set.of("review-requirement", "review-code");

    /** The queue task ids that attribute findings to the review tasks. */
    private static final Map<String, String> TASK_IDS = Map.of("review-requirement", "qt-0000000000000001",
            "review-code", "qt-0000000000000002", "review-code:1", "qt-0000000000000003",
            "review-code:2", "qt-0000000000000004");

    private static Map<String, String> queueTaskIds(Set<String> tasks) {
        var ids = new HashMap<String, String>();
        tasks.forEach(task -> ids.put(task, Objects.requireNonNull(TASK_IDS.get(task))));
        return ids;
    }

    private static RoundClosing closing(@Nullable RoundOutcome verdict, Finding... findings) {
        var verdicts = new HashMap<String, @Nullable RoundOutcome>();
        TASKS.forEach(task -> verdicts.put(task, verdict));
        return new RoundClosing(TASKS, queueTaskIds(TASKS), verdicts, null, List.of(findings), List.of(), Set.of(), BASE,
                HEAD, Instant.EPOCH);
    }

    private static Finding finding(@Nullable String path, @Nullable Integer line) {
        return CoreGenerators.findings().next().toBuilder().filePath(path).line(line).blocking(true).build();
    }

    @Nested
    @DisplayName("over a delta")
    class DeltaRound {

        private static final String TABLE = """
                = B

                Intro.

                |===
                |State |Reopens?

                |one |yes
                |two |yes
                |===

                End.
                """;

        @Test
        @DisplayName("a file that still names a symbol renamed in another file is listed")
        void renamedElsewhere() {
            var before = "public class A {\n    public void store() {\n    }\n}\n";
            var after = before.replace("store", "put");
            var stale = changed("doc/b.adoc", "= B\n", "= B\n\nCall `store` first.\n");

            var round = open(input(delta("A.java", new Hunk(2, 1, 2, 1)),
                    List.of(changed("A.java", null, after), stale), changed("A.java", before, after)));

            var references = of(round, Origin.REFERENCE);
            assertEquals(List.of("doc/b.adoc"), references.stream().map(SurfaceCandidate::path).toList(),
                    "the unedited file is listed");
            assertEquals("store", references.getFirst().cause(), "it names the old symbol");
        }

        @Test
        @DisplayName("a fix of one row brings the whole table, and two hunks of it are one place")
        void wholePassage() {
            var fixed = TABLE.replace("|one |yes", "|one |no");

            var round = open(input(delta("b.adoc", new Hunk(8, 1, 8, 1), new Hunk(9, 1, 9, 1)),
                    List.of(changed("b.adoc", null, fixed)), changed("b.adoc", TABLE, fixed)));

            var passages = of(round, Origin.PASSAGE);
            assertEquals(List.of(new LineRange(5, 10)), passages.stream().map(SurfaceCandidate::lines).toList(),
                    "the row the fix missed is in the passage");
            assertEquals(SelfReviewRound.FIX_PASSAGE, passages.getFirst().detector(), "the candidate says what it is");
        }

        @Test
        @DisplayName("a deleted clause brings the passage it stood in")
        void deletion() {
            var fixed = TABLE.replace("|two |yes\n", "");

            var round = open(input(delta("b.adoc", new Hunk(9, 1, 8, 0)), List.of(changed("b.adoc", null, fixed)),
                    changed("b.adoc", TABLE, fixed)));

            assertEquals(List.of(new LineRange(5, 9)),
                    of(round, Origin.PASSAGE).stream().map(SurfaceCandidate::lines).toList(),
                    "the remaining rows are read again");
        }

        @Test
        @DisplayName("a change of a file no surfacer covers brings the lines around it")
        void uncoveredClass() {
            var text = "a = 1\n\nb = 2\nc = 3\n";

            var round = open(input(delta("x.py", new Hunk(3, 1, 3, 1)),
                    List.of(changed("x.py", null, text), changed("b.adoc", null, TABLE)),
                    changed("x.py", "a = 1\n", text)));

            assertEquals(List.of(new LineRange(3, 4)),
                    of(round, Origin.PASSAGE).stream().map(SurfaceCandidate::lines).toList(),
                    "the block of lines is the passage");
        }

        @Test
        @DisplayName("a guard removed in round 1 is a candidate again when round 2 edits the file")
        void measuredAgainstTheBase() {
            var edited = UNGUARDED.replace("write(name)", "save(name)");

            var round = open(input(delta("A.java", new Hunk(3, 1, 3, 1)),
                    List.of(changed("A.java", GUARDED, edited)), changed("A.java", UNGUARDED, edited)));

            assertEquals(List.of(RemovedGuardDetector.DETECTOR),
                    of(round, Origin.DETECTED).stream().map(SurfaceCandidate::detector).toList(),
                    "the hunk is measured against the base");
        }

        @Test
        @DisplayName("a file that did not change and names nothing that did brings no candidate of a detector")
        void narrowed() {
            var other = changed("B.java", GUARDED, UNGUARDED);
            var document = changed("b.adoc", "= B\n", "= B\n\nText.\n");

            var full = open(input(other, document));
            var narrow = open(input(delta("b.adoc", new Hunk(1, 0, 2, 2)), List.of(other, document), document));

            assertEquals(1, of(full, Origin.DETECTED).size(), "the full round has the candidate");
            assertTrue(of(narrow, Origin.DETECTED).isEmpty(), "the delta leaves it to the closing round");
            assertEquals(full.reach(), narrow.reach(), "the reach is over the whole footprint");
        }

        @Test
        @DisplayName("a count that went stale in a document the fix did not touch is a candidate")
        void staleCountElsewhere() {
            var list = "= L\n\n[#flags]\n== Flags\n\n* a\n* b\n";
            var grown = list + "* c\n";
            var guide = "= G\n\nThe two flags of xref:l.adoc#flags[the list].\n";

            var round = open(input(delta("l.adoc", new Hunk(8, 0, 8, 1)),
                    List.of(changed("l.adoc", list, grown), ChangedContent.unchanged("g.adoc", guide)),
                    changed("l.adoc", list, grown)));

            assertEquals(List.of("g.adoc"), of(round, Origin.DETECTED).stream().map(SurfaceCandidate::path).toList(),
                    "the document names the changed list");
        }

        @Test
        @DisplayName("a file that was moved before the last round and deleted since brings its removed guard")
        void deletedAfterAMove() {
            var deleted = changed("old/A.java", GUARDED, null);

            var moved = open(input(delta("new/A.java", new Hunk(1, 9, 0, 0)), List.of(deleted),
                    changed("new/A.java", GUARDED, null)));
            var elsewhere = open(input(delta("b.adoc", new Hunk(1, 1, 1, 1)), List.of(deleted,
                    changed("b.adoc", null, "= B\n")), changed("b.adoc", "= C\n", "= B\n")));

            assertEquals(List.of("old/A.java"),
                    of(moved, Origin.DETECTED).stream().map(SurfaceCandidate::path).toList(),
                    "the guard is gone with the file");
            assertTrue(of(elsewhere, Origin.DETECTED).isEmpty(), "an earlier deletion was reviewed before");
        }

        @Test
        @DisplayName("a fix in a file that was moved as a deletion and an addition brings the guard it removed")
        void editedAfterAMove() {
            var round = open(input(delta("new/A.java", new Hunk(3, 1, 3, 0)), List.of(
                            changed("old/A.java", GUARDED, null), changed("new/A.java", null, UNGUARDED)),
                    changed("new/A.java", GUARDED, UNGUARDED)));

            assertEquals(List.of("old/A.java"),
                    of(round, Origin.DETECTED).stream().map(SurfaceCandidate::path).toList(),
                    "the guard stood in the deleted file");
        }

        @Test
        @DisplayName("a file the fix deleted brings its text at the last reviewed round")
        void deletedFile() {
            var round = open(input(delta("b.adoc", new Hunk(1, 12, 0, 0)), List.of(changed("b.adoc", TABLE, null),
                    changed("c.adoc", null, "= C\n")), changed("b.adoc", TABLE, null)));

            var candidate = (Map<?, ?>) ((List<?>) round.facts(lines()).get("candidates")).getFirst();
            assertAll(() -> assertEquals("passage", candidate.get("origin"), "the deletion is a change to look at"),
                    () -> assertEquals("anchor", candidate.get("lines_at"), "the lines are those of the old text"),
                    () -> assertEquals(1, candidate.get("first_line"), "the text began at its first line"),
                    () -> assertEquals(12, candidate.get("last_line"), "the whole text is gone"),
                    () -> assertFalse(candidate.containsKey("removed_by"), "a passage names no writer"));
        }

        @Test
        @DisplayName("a file the fix put back to the text of the base brings the passage it changed")
        void restoredFile() {
            var before = TABLE.replace("|one |yes", "|one |no");

            var input = input(delta("b.adoc", new Hunk(8, 1, 8, 1)), List.of(changed("c.adoc", null, "= C\n")),
                    changed("b.adoc", before, TABLE));
            var written = new FileVersion("b.adoc", "TASK-1", before);
            var other = new FileVersion("c.adoc", "TASK-1", "= C\n");

            assertAll(() -> assertEquals(List.of(new LineRange(5, 10)), passages(input, List.of()),
                            "the file is no longer part of the change"),
                    () -> assertEquals(List.of(new LineRange(5, 10)),
                            passages(input, List.of(written, other)), "a task had written the file"),
                    () -> assertEquals(List.of(), passages(input, List.of(other)),
                            "a file no task wrote came with a merge"));
        }

        private List<LineRange> passages(RoundInput input, List<FileVersion> versions) {
            var handed = RoundInput.builder().scope(input.scope()).surface(input.surface())
                    .detectedDomains(input.detectedDomains()).diagnostics(input.diagnostics())
                    .worktree(input.worktree()).sinceAnchor(input.sinceAnchor()).versions(versions).build();
            return of(open(handed), Origin.PASSAGE).stream().map(SurfaceCandidate::lines).toList();
        }

        @Test
        @DisplayName("a document that names a changed file behind an attribute or with a slash is a candidate")
        void referenceBehindAnAttributeOrSlash() {
            var target = changed("doc/spec/states.adoc", "= S\n", "= S\n\nA.\n");
            var attribute = changed("doc/guide.adoc", "= G\n", "= G\n\nSee link:{spec}/states.adoc[States].\n");
            var slash = changed("src/Loader.java", "class Loader {}\n",
                    "class Loader {\nObject load() { return getClass().getResource(\"/doc/spec/states.adoc\"); }\n}\n");

            var round = open(input(delta("doc/spec/states.adoc", new Hunk(3, 1, 3, 1)),
                    List.of(target, attribute, slash), target));

            var references = of(round, Origin.REFERENCE).stream().map(SurfaceCandidate::path).toList();
            assertAll(() -> assertTrue(references.contains("doc/guide.adoc"), "the attribute names the file"),
                    () -> assertTrue(references.contains("src/Loader.java"), "the leading slash names it too"));
        }

        @Test
        @DisplayName("a changed file without its versions is named, one whose versions place it elsewhere is not")
        void changedFileWithoutVersions() {
            var scope = delta("other/b.adoc", new Hunk(3, 1, 3, 1));
            var footprint = List.of(changed("A.java", GUARDED, UNGUARDED));
            var versioned = RoundInput.builder().scope(scope).surface(ReviewSurface.of(footprint))
                    .detectedDomains(Set.of("java")).diagnostics(List.of()).worktree("/work").sinceAnchor(List.of())
                    .versions(List.of(new FileVersion("A.java", "TASK-1", UNGUARDED))).build();

            assertAll(() -> assertEquals(List.of(new LineRange(3, 3)),
                            of(open(input(scope, footprint)), Origin.PASSAGE).stream().map(SurfaceCandidate::lines)
                                    .toList(), "without versions the changed file is named"),
                    () -> assertTrue(of(open(versioned), Origin.PASSAGE).isEmpty(),
                            "a version of another file tells it came with a merge"));
        }

        @Test
        @DisplayName("a changed file whose two texts are missing is refused")
        void missingTexts() {
            var scope = delta("A.java", new Hunk(1, 1, 1, 1));
            var footprint = List.of(changed("A.java", GUARDED, UNGUARDED));

            assertThrows(IllegalArgumentException.class, () -> input(scope, footprint),
                    "the symbols could not be told");
        }
    }

    @Nested
    @DisplayName("brings to the reviewer")
    class Candidates {

        @Test
        @DisplayName("a diagnostic a run of the plan emitted about the footprint")
        void diagnostic() {
            var diagnostic = new Diagnostic("A.java", 2, null, "drift", Category.TEST_FAILURE, Severity.ERROR, null);
            var input = RoundInput.builder().scope(FULL).surface(ReviewSurface.of(List.of(changed("A.java", null,
                    UNGUARDED)))).detectedDomains(Set.of("java")).diagnostics(List.of(diagnostic)).worktree("/work")
                    .sinceAnchor(List.of()).versions(List.of()).build();

            assertEquals(List.of("drift"),
                    of(open(input), Origin.DIAGNOSTIC).stream().map(SurfaceCandidate::cause).toList(),
                    "the message is the cause");
        }

        private RoundInput target(String targetClass, ChangedContent... files) {
            return RoundInput.builder().scope(FULL).surface(ReviewSurface.of(List.of(files)))
                    .detectedDomains(Set.of("documentation", "java")).targetClass(targetClass).diagnostics(List.of())
                    .worktree("/work").sinceAnchor(List.of()).versions(List.of()).build();
        }

        @Test
        @DisplayName("every place of the class the outline names, also one that was there at the base")
        void targetClass() {
            var stale = "= B\n\nThe three flags:\n\n* a\n* b\n";

            var round = open(target(CountProseDetector.DETECTOR, ChangedContent.unchanged("b.adoc", stale)));

            assertTrue(of(round, Origin.DETECTED).isEmpty(), "the change did not bring the place");
            assertEquals(1, of(round, Origin.SEEDED).size(), "the plan has not removed it");
            assertNull(round.unknownTarget(), "a detector knows the class");
            assertTrue(round.reach().examinedZero().isEmpty(), "the file has a candidate");
            assertEquals(1, round.close(closing(RoundOutcome.CLEAN), lines()).cohortSize(),
                    "a seeded candidate counts like any other");
        }

        @Test
        @DisplayName("a place that is new and of the named class once")
        void newAndSeeded() {
            var set = "class A { Object a = Set.of(\"a\", \"b\"); }";
            var round = open(target(RestatedSetDetector.DETECTOR, changed("A.java", null, set),
                    changed("Kind.java", null, "enum Kind { a, b }")));

            assertEquals(List.of(Origin.DETECTED), round.candidates().stream()
                    .filter(each -> RestatedSetDetector.DETECTOR.equals(each.candidate().detector()))
                    .map(RoundCandidate::origin).toList(), "seeding the class adds no second one");
        }

        @Test
        @DisplayName("a class no detector knows is said, in the facts and in the stored round")
        void unknownTarget() {
            var round = open(target("race_condition", changed("A.java", GUARDED, UNGUARDED)));

            assertEquals("race_condition", round.facts(lines()).get("unknown_target_class"),
                    "the facts name the class");
            assertEquals("race_condition",
                    round.close(closing(RoundOutcome.CLEAN), lines()).unknownTargetClass(),
                    "the stored round names it");
        }

        @Test
        @DisplayName("a class whose surfacer has no file in this change is known and said to be unapplicable")
        void targetOfAnotherDomain() {
            var round = open(target(RestatedSetDetector.DETECTOR, changed("b.adoc", null, "= B\n")));

            assertNull(round.unknownTarget(), "a registered detector knows the class");
            assertEquals(RestatedSetDetector.DETECTOR, round.facts(lines()).get("unapplicable_target_class"),
                    "it has no file to look at");
        }

        @Test
        @DisplayName("a guard moved into a helper and deleted there names the one who deleted it")
        void writerInAnotherFile() {
            var moved = GUARDED.replace("Objects.requireNonNull(name)", "B.demand(name)");
            var helper = """
                    class B {
                        static void demand(String value) {
                            Objects.requireNonNull(value);
                        }
                    }
                    """;
            var empty = helper.replace("        Objects.requireNonNull(value);\n", "");
            var input = RoundInput.builder().scope(FULL)
                    .surface(ReviewSurface.of(List.of(changed("A.java", GUARDED, moved), changed("B.java", null,
                            empty)))).detectedDomains(Set.of("java")).diagnostics(List.of()).worktree("/work")
                    .sinceAnchor(List.of()).versions(List.of(new FileVersion("B.java", "TASK-1", helper),
                    new FileVersion("A.java", "TASK-1", moved), new FileVersion("B.java", "TASK-2", empty)))
                    .build();

            assertEquals("TASK-2", open(input).candidates().getFirst().removedBy(), "the move lost nothing");
        }

        @Test
        @DisplayName("a guard moved into a helper that is deleted again names the one who deleted it")
        void writerInADeletedFile() {
            var moved = GUARDED.replace("Objects.requireNonNull(name)", "B.demand(name)");
            var helper = """
                    class B {
                        static void demand(String value) {
                            Objects.requireNonNull(value);
                        }
                    }
                    """;

            assertEquals("TASK-2", removedBy(new FileVersion("B.java", "TASK-1", helper),
                    new FileVersion("A.java", "TASK-1", moved), new FileVersion("B.java", "TASK-2", null),
                    new FileVersion("A.java", "TASK-2", UNGUARDED)), "the helper is not in the footprint");
        }

        @Test
        @DisplayName("a file that was renamed later names the one who removed the guard before")
        void writerBeforeARename() {
            var renamed = new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED);
            var before = new FileVersion("old/A.java", "TASK-1", UNGUARDED);

            assertEquals("TASK-1", removedBy(renamed, before, new FileVersion("old/A.java", "TASK-2", null),
                    new FileVersion("new/A.java", "TASK-2", UNGUARDED)), "the move removed nothing");
            assertEquals("TASK-1", removedBy(renamed, before), "the text under the old path shows the removal");
        }

        @Test
        @DisplayName("a file that moved back and away again names the last one who removed the guard")
        void writerBetweenTwoMoves() {
            var renamed = new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED);

            assertEquals("TASK-3", removedBy(renamed, new FileVersion("old/A.java", "TASK-1", null),
                    new FileVersion("new/A.java", "TASK-1", UNGUARDED),
                    new FileVersion("old/A.java", "TASK-2", GUARDED),
                    new FileVersion("new/A.java", "TASK-2", null), new FileVersion("old/A.java", "TASK-3", null),
                    new FileVersion("new/A.java", "TASK-3", UNGUARDED)), "the second task had restored it");
            assertEquals("TASK-2", removedBy(renamed, new FileVersion("old/A.java", "TASK-1", GUARDED),
                    new FileVersion("new/A.java", "TASK-2", UNGUARDED)), "the text of the old path is older");
        }

        @Test
        @DisplayName("a new file at the old path of a moved one does not hide who changed the moved one")
        void reusedPath() {
            var renamed = new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED);
            var other = "class Other { }";
            var files = List.of(renamed, changed("old/A.java", null, other));
            var gone = new FileVersion("old/A.java", "TASK-2", null);
            var moved = new FileVersion("new/A.java", "TASK-2", UNGUARDED);
            var reused = new FileVersion("old/A.java", "TASK-3", other);

            assertEquals("TASK-1", removedBy(files, new FileVersion("old/A.java", "TASK-1", UNGUARDED), gone, moved,
                    reused), "the guard went before the move");
            assertEquals("TASK-2", removedBy(files, new FileVersion("old/A.java", "TASK-1", GUARDED), gone, moved,
                    reused), "the guard went with the move");
            assertEquals("TASK-4", removedBy(files, gone, new FileVersion("new/A.java", "TASK-2", GUARDED), reused,
                    new FileVersion("new/A.java", "TASK-4", UNGUARDED)), "the guard went after the move");
        }

        @Test
        @DisplayName("a file that moved to the place another one had left names the one who removed its guard")
        void chainOfMoves() {
            var other = "class Other { }";
            var files = List.of(new ChangedContent("B.java", "A.java", GUARDED, UNGUARDED),
                    new ChangedContent("C.java", "B.java", other, other));

            assertEquals("TASK-2", removedBy(files, new FileVersion("B.java", "TASK-1", null),
                    new FileVersion("C.java", "TASK-1", other), new FileVersion("A.java", "TASK-2", null),
                    new FileVersion("B.java", "TASK-2", UNGUARDED)), "the first move left the guard alone");
        }

        @Test
        @DisplayName("two files that changed places name the one who removed the guard before")
        void swappedFiles() {
            var other = "class Other { }";
            var files = List.of(new ChangedContent("B.java", "A.java", GUARDED, UNGUARDED),
                    new ChangedContent("A.java", "B.java", "class Old { }", other));

            assertEquals("TASK-2", removedBy(files, new FileVersion("B.java", "TASK-1", other),
                    new FileVersion("A.java", "TASK-2", UNGUARDED), new FileVersion("A.java", "TASK-3", other),
                    new FileVersion("B.java", "TASK-3", UNGUARDED)), "the edit of the other file moved nothing");
        }

        @Test
        @DisplayName("two files edited together beside their change of places name the one who removed the guard")
        void editedBesideTheSwap() {
            // both files have the method, so the guard in the other one is no moved one
            var old = UNGUARDED.replace("write(name)", "save(name)");
            var other = UNGUARDED.replace("write(name)", "save(name, 1)");
            var edited = GUARDED.replace("write(name)", "write(name, 1)");
            var files = List.of(new ChangedContent("B.java", "A.java", GUARDED, UNGUARDED),
                    new ChangedContent("A.java", "B.java", old, other));

            assertEquals("TASK-2", removedBy(files, new FileVersion("B.java", "TASK-1", other),
                    new FileVersion("A.java", "TASK-1", edited), new FileVersion("A.java", "TASK-2", other),
                    new FileVersion("B.java", "TASK-2", UNGUARDED)), "the first edit of both moved nothing");
            assertEquals("TASK-2", removedBy(files, new FileVersion("A.java", "TASK-1", old),
                    new FileVersion("B.java", "TASK-1", GUARDED), new FileVersion("A.java", "TASK-2", other),
                    new FileVersion("B.java", "TASK-2", UNGUARDED)), "the edit after the move removed it");
        }

        @Test
        @DisplayName("two files that changed places at a time the texts do not show name nobody")
        void unknownSwap() {
            var other = "class Other { }";
            var files = List.of(new ChangedContent("B.java", "A.java", GUARDED, UNGUARDED),
                    new ChangedContent("A.java", "B.java", "class Old { }", other));

            assertNull(removedBy(files, new FileVersion("B.java", "TASK-1", "class Old { int a; }"),
                    new FileVersion("A.java", "TASK-1", GUARDED.replace("write(name)", "write(name, 1)")),
                    new FileVersion("A.java", "TASK-2", other), new FileVersion("B.java", "TASK-2", UNGUARDED)),
                    "either change can be the one that moved them");
        }

        @Test
        @DisplayName("two files that changed places in several changes name the one who removed the guard before")
        void swapOfSeveralChanges() {
            var other = UNGUARDED.replace("write(name)", "save(name, 1)");
            var files = List.of(new ChangedContent("B.java", "A.java", GUARDED, UNGUARDED),
                    new ChangedContent("A.java", "B.java", UNGUARDED.replace("write(name)", "save(name)"), other));
            var first = new FileVersion("B.java", "TASK-1", other);
            var removal = new FileVersion("A.java", "TASK-2", UNGUARDED);
            var away = new FileVersion("A.java", "TASK-3", null);
            var kept = new FileVersion("tmp.java", "TASK-3", UNGUARDED);
            var last = new FileVersion("B.java", "TASK-6", UNGUARDED);

            assertAll(() -> assertEquals("TASK-2", removedBy(files, first,
                            new FileVersion("A.java", "TASK-1", GUARDED.replace("write(name)", "write(name, 1)")), removal,
                            away, kept, new FileVersion("B.java", "TASK-4", null), new FileVersion("A.java", "TASK-4", other),
                            new FileVersion("tmp.java", "TASK-6", null), last), "the edit of both files moved nothing"),
                    () -> assertEquals("TASK-2", removedBy(files, first, removal, away, kept,
                            new FileVersion("B.java", "TASK-4", null), new FileVersion("tmp2.java", "TASK-4", other),
                            new FileVersion("tmp2.java", "TASK-5", null), new FileVersion("A.java", "TASK-5", other),
                            new FileVersion("tmp.java", "TASK-6", null), last), "no change wrote both paths"));
        }

        @Test
        @DisplayName("two files that changed places name nobody when the only change of both shows no move")
        void editOfBothWithoutAMove() {
            var files = List.of(new ChangedContent("B.java", "A.java", GUARDED, UNGUARDED),
                    new ChangedContent("A.java", "B.java", "class Old { }", "class Other { }"));
            var edited = new FileVersion("A.java", "TASK-1", UNGUARDED.replace("write(name)", "write(name, 1)"));

            assertAll(() -> assertNull(removedBy(files,
                            new FileVersion("B.java", "TASK-1", "class Old { int a; }"), edited),
                            "the versions do not tell of the move"),
                    () -> assertNull(removedBy(files, edited), "one edited file tells of no move either"));
        }

        @Test
        @DisplayName("a file that lay under a third path names the one who removed the guard, wherever it lay then")
        void renamedOverAThirdPath() {
            var renamed = new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED);
            var before = new FileVersion("old/A.java", "TASK-1", UNGUARDED);
            var away = new FileVersion("old/A.java", "TASK-2", null);
            var kept = new FileVersion("tmp/A.java", "TASK-2", GUARDED);
            var left = new FileVersion("tmp/A.java", "TASK-4", null);
            var moved = new FileVersion("new/A.java", "TASK-4", UNGUARDED);
            var second = "Objects.requireNonNull(name);\n        Objects.checkIndex(0, name.length());";
            var two = new ChangedContent("new/A.java", "old/A.java",
                    GUARDED.replace("Objects.requireNonNull(name);", second), GUARDED);

            assertAll(() -> assertEquals("TASK-3", removedBy(renamed, away, kept,
                            new FileVersion("tmp/A.java", "TASK-3", UNGUARDED), left, moved), "the guard went on the way"),
                    () -> assertEquals("TASK-1", removedBy(renamed, before, away,
                            new FileVersion("tmp/A.java", "TASK-2", UNGUARDED), left, moved),
                            "the guard was gone before the moves"),
                    () -> assertEquals("TASK-4", removedBy(renamed, before, away, kept, left, moved),
                            "the guard was back on the way"),
                    () -> assertEquals("TASK-5", removedBy(renamed, away, kept, left,
                            new FileVersion("new/A.java", "TASK-4", GUARDED),
                            new FileVersion("new/A.java", "TASK-5", UNGUARDED)), "the guard went after the moves"),
                    () -> assertEquals("TASK-2", removedBy(two, away, kept, left,
                            new FileVersion("new/A.java", "TASK-4", GUARDED)), "the move removed one of two guards"));
        }

        @Test
        @DisplayName("two guards of one method name the one who removed both, also when the file went later")
        void severalGuardsOfOneMember() {
            var both = GUARDED.replace("Objects.requireNonNull(name);",
                    "Objects.requireNonNull(name);\n        Objects.checkIndex(0, name.length());");
            var renamed = new ChangedContent("new/A.java", "old/A.java", both, UNGUARDED);
            var gone = new FileVersion("A.java", "TASK-2", null);

            assertAll(() -> assertEquals("TASK-1", removedBy(changed("A.java", both, null),
                            new FileVersion("A.java", "TASK-1", UNGUARDED), gone), "the deletion removed no guard"),
                    () -> assertEquals("TASK-2", removedBy(changed("A.java", both, null),
                            new FileVersion("A.java", "TASK-1", GUARDED), gone), "the deletion removed the second one"),
                    () -> assertEquals("TASK-2", removedBy(renamed, new FileVersion("old/A.java", "TASK-2", null),
                            new FileVersion("tmp/A.java", "TASK-2", UNGUARDED),
                            new FileVersion("tmp/A.java", "TASK-4", null),
                            new FileVersion("new/A.java", "TASK-4", UNGUARDED)), "the way back removed nothing"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"Objects.requireNonNull(name); Objects.requireNonNull(name);",
                "Validate.notBlank(name); Validate.notNull(name);"})
        @DisplayName("two guards of one value on one line name the one who removed the second")
        void twoGuardsOfOneValue(String both) {
            var changed = changed("A.java", GUARDED.replace("Objects.requireNonNull(name);", both), UNGUARDED);
            var kept = both.substring(both.indexOf(' ') + 1);

            assertAll(() -> assertEquals("TASK-2", removedBy(changed,
                            new FileVersion("A.java", "TASK-1", GUARDED.replace("Objects.requireNonNull(name);", kept)),
                            new FileVersion("A.java", "TASK-2", UNGUARDED)), "the first one left a guard on the line"),
                    () -> assertEquals("TASK-1", removedBy(changed, new FileVersion("A.java", "TASK-1", UNGUARDED),
                            new FileVersion("A.java", "TASK-2", UNGUARDED + "\n")), "both guards went at once"));
        }

        @Test
        @DisplayName("a guard written back is not taken for another one of its value")
        void restoredGuardOfOneValue() {
            var both = GUARDED.replace("Objects.requireNonNull(name);",
                    "Validate.notBlank(name);\n        Validate.notNull(name);");
            var second = GUARDED.replace("Objects.requireNonNull(name);", "Validate.notNull(name);");

            assertEquals("TASK-2", removedBy(changed("A.java", both, second),
                    new FileVersion("A.java", "TASK-1", GUARDED.replace("Objects.requireNonNull(name);",
                            "Validate.notBlank(name);")),
                    new FileVersion("A.java", "TASK-2", second)), "the second change took the first guard");
        }

        @Test
        @DisplayName("without a removal the files of the changes are not rebuilt")
        void nothingRemoved() {
            Detector detector = createMock(Detector.class);
            Surfacer surfacer = createMock(Surfacer.class);
            expect(detector.name()).andReturn("removed_guard").anyTimes();
            expect(detector.contentClasses()).andReturn(Set.of("java")).anyTimes();
            expect(detector.detect(anyObject())).andReturn(List.of()).anyTimes();
            expect(detector.removals(anyObject())).andReturn(Map.of()).once();
            expect(surfacer.registration()).andReturn(new JavaSurfacer().registration()).anyTimes();
            expect(surfacer.domainId()).andReturn("java").anyTimes();
            expect(surfacer.contentClasses()).andReturn(Set.of("java")).anyTimes();
            expect(surfacer.changedSymbols(anyObject())).andReturn(List.of()).anyTimes();
            expect(surfacer.detectors()).andReturn(List.of(detector)).anyTimes();
            replay(detector, surfacer);

            var input = versioned(List.of(changed("A.java", GUARDED, UNGUARDED)),
                    new FileVersion("A.java", "TASK-1", UNGUARDED));
            var round = SelfReviewRound.open(List.of(surfacer), input, lookup);

            assertTrue(round.candidates().isEmpty(), "the detector finds nothing");
            verify(detector);
        }

        @Test
        @DisplayName("two equal guards of one method name each its own writer")
        void equalGuardsOfOneMethod() {
            var both = """
                    class A {
                        void f() {
                            try { first(); } catch (IOException e) { log(e); }
                            try { second(); } catch (IOException e) { log(e); }
                        }
                    }
                    """;
            var one = both.replace("try { first(); } catch (IOException e) { log(e); }", "first();");
            var none = one.replace("try { second(); } catch (IOException e) { log(e); }", "second();");

            assertEquals(List.of("3 TASK-1", "4 TASK-2"), writersByLine(changed("A.java", both, none),
                    new FileVersion("A.java", "TASK-1", one), new FileVersion("A.java", "TASK-2", none)),
                    "each guard went with its own change");
        }

        @Test
        @DisplayName("a condition and a call that check the same value name each its own writer")
        void equalChecksOfOneValue() {
            var both = """
                    class A {
                        void store(String name) {
                            if (name == null || key == null) throw new Refused();
                            run();
                            Objects.requireNonNull(name);
                        }
                    }
                    """;
            var one = both.replace("        if (name == null || key == null) throw new Refused();\n", "");
            var none = one.replace("        Objects.requireNonNull(name);\n", "");

            assertEquals(List.of("3 TASK-1", "5 TASK-2"), writersByLine(changed("A.java", both, none),
                    new FileVersion("A.java", "TASK-1", one), new FileVersion("A.java", "TASK-2", none)),
                    "each guard went with its own change");
        }

        @Test
        @DisplayName("a change that moves the last of two equal guards removed none")
        void movedEqualGuard() {
            var check = "Objects.requireNonNull(name);\n";
            var body = "class A {\nvoid f(String name) {\n%srun();\n%ssave();\n}\n}\n";
            var both = body.formatted(check, check);
            var first = new FileVersion("A.java", "TASK-1", body.formatted("", check));
            var moved = body.formatted(check, "");
            var none = body.formatted("", "");

            assertAll(() -> assertEquals("TASK-1", removedBy(changed("A.java", both, moved), first,
                            new FileVersion("A.java", "TASK-2", moved)), "the second change has as many guards"),
                    () -> assertEquals(Set.of("TASK-1", "TASK-3"), candidates(List.of(changed("A.java", both, none)),
                            first, new FileVersion("A.java", "TASK-2", moved),
                            new FileVersion("A.java", "TASK-3", none)).stream().map(RoundCandidate::removedBy)
                            .collect(Collectors.toSet()), "the two changes that removed a guard"));
        }

        @Test
        @DisplayName("a guard that was restored stands for no other one that is equal to it")
        void restoredEqualGuard() {
            var check = "Objects.requireNonNull(name);\n";
            var body = "class A {\nvoid f(String name) {\n%srun();\n%ssave();\n}\n}\n";
            var both = body.formatted(check, check);
            var none = body.formatted("", "");
            var first = new FileVersion("A.java", "TASK-1", body.formatted("", check));
            var second = new FileVersion("A.java", "TASK-2", none);
            var restored = new FileVersion("A.java", "TASK-3", body.formatted(check, ""));

            assertAll(() -> assertEquals(List.of("5 TASK-2"), writersByLine(changed("A.java", both,
                            body.formatted(check, "")), first, second, restored), "the first removal was undone"),
                    () -> assertEquals(List.of("3 TASK-4", "5 TASK-2"), writersByLine(changed("A.java", both, none),
                            first, second, restored, new FileVersion("A.java", "TASK-4", none)),
                            "the restored one went once more"),
                    () -> assertEquals(List.of("5 TASK-1"), writersByLine(changed("A.java", both,
                            body.formatted(check, "")), first, new FileVersion("A.java", "TASK-2",
                            body.formatted("", check) + "\n"), restored), "an edit and a move removed none"));
        }

        private List<String> writersByLine(ChangedContent file, FileVersion... versions) {
            return candidates(List.of(file), versions).stream()
                    .map(each -> each.candidate().lines().first() + " " + each.removedBy()).sorted().toList();
        }

        @Test
        @DisplayName("guards of two methods on one line name each its own writer")
        void guardsOfTwoMethodsOnOneLine() {
            var first = "void a(String x) { Objects.requireNonNull(x); }";
            var second = "void b(String y) { Objects.requireNonNull(y); }";
            var text = "class A { " + first + " " + second + " }\n";
            var one = text.replace("Objects.requireNonNull(x); ", "");
            var none = one.replace("Objects.requireNonNull(y); ", "");
            var candidates = candidates(List.of(changed("A.java", text, none)),
                    new FileVersion("A.java", "TASK-1", one), new FileVersion("A.java", "TASK-2", none));

            assertEquals(List.of("A#a TASK-1", "A#b TASK-2"), candidates.stream()
                    .map(each -> (each.candidate().reason().contains("A#a") ? "A#a " : "A#b ") + each.removedBy())
                    .sorted().toList(), "each guard went with its own change");
        }

        @Test
        @DisplayName("a file deleted, written anew and deleted again names nobody for what the first deletion took")
        void deletedAgain() {
            var deleted = changed("A.java", GUARDED, null);
            var first = new FileVersion("A.java", "TASK-1", null);
            var last = new FileVersion("A.java", "TASK-3", null);

            assertAll(() -> assertNull(removedBy(deleted, first, new FileVersion("A.java", "TASK-2", UNGUARDED), last),
                            "one deleted it, one wrote it anew"),
                    () -> assertEquals("TASK-3", removedBy(deleted, first,
                            new FileVersion("A.java", "TASK-2", GUARDED), last), "the second one had brought it back"),
                    () -> assertEquals("TASK-1", removedBy(deleted, first,
                            new FileVersion("B.java", "TASK-2", "class B { }")), "a plain deletion has its writer"));
        }

        @Test
        @DisplayName("two guards of one condition name the one who removed the second")
        void twoGuardsOfOneCondition() {
            var condition = GUARDED.replace("Objects.requireNonNull(name);",
                    "if (name == null || key == null) throw new IllegalStateException();");
            var changed = changed("A.java", condition, UNGUARDED);
            var first = new FileVersion("A.java", "TASK-1", condition.replace(" || key == null", ""));

            assertAll(() -> assertEquals("TASK-2", removedBy(changed, first,
                            new FileVersion("A.java", "TASK-2", UNGUARDED)), "the first one left a guard on the line"),
                    () -> assertEquals("TASK-1", removedBy(changed, new FileVersion("A.java", "TASK-1", UNGUARDED),
                            new FileVersion("A.java", "TASK-2", UNGUARDED + "\n")), "both guards went at once"));
        }

        @Test
        @DisplayName("a file whose old path another one took names nobody that the versions do not show")
        void severalPossibleMoves() {
            var files = List.of(new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED),
                    changed("old/A.java", null, "class Other { }"));
            var stub = new FileVersion("new/A.java", "TASK-1", "class A { }");
            var removal = new FileVersion("old/A.java", "TASK-2", UNGUARDED);
            var moved = new FileVersion("new/A.java", "TASK-3", UNGUARDED.replace("write(name)", "write(name, 1)"));

            assertAll(() -> assertNull(removedBy(files, stub, new FileVersion("old/A.java", "TASK-1",
                                    GUARDED.replace("write(name)", "write(name, 1)")), removal, moved,
                            new FileVersion("old/A.java", "TASK-3", "class Other { }")), "two changes wrote both paths"),
                    () -> assertNull(removedBy(files, stub, removal, moved,
                            new FileVersion("old/A.java", "TASK-4", "class Other { }")), "no change wrote both paths"),
                    () -> assertEquals("TASK-4", removedBy(files,
                            new FileVersion("old/A.java", "TASK-1", UNGUARDED),
                            new FileVersion("old/A.java", "TASK-2", null),
                            new FileVersion("old/A.java", "TASK-3", GUARDED),
                            new FileVersion("new/A.java", "TASK-4", UNGUARDED),
                            new FileVersion("old/A.java", "TASK-4", "class Other { }")),
                            "the third one had restored it"));
        }

        @Test
        @DisplayName("a file that no version tells of for a while names only one who removed the guard before or after")
        void unseenForAWhile() {
            var renamed = new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED);
            var before = new FileVersion("old/A.java", "TASK-1", UNGUARDED);
            var away = new FileVersion("old/A.java", "TASK-2", null);
            var kept = new FileVersion("old/A.bak", "TASK-2", GUARDED);
            var licence = "/*\n * Copyright\n * One\n * Two\n * Three\n * Four\n * Five\n * Six\n * Seven\n */\n";
            var moved = new FileVersion("new/A.java", "TASK-4", UNGUARDED);

            assertAll(() -> assertNull(removedBy(renamed, away, kept, moved), "nobody reads that file"),
                    () -> assertNull(removedBy(renamed, new FileVersion("Scratch.java", "TASK-1", "class Scratch { }"),
                            away, kept, moved, new FileVersion("Scratch.java", "TASK-5", null)),
                            "an unrelated new file is not that one"),
                    () -> assertNull(removedBy(new ChangedContent("new/A.java", "old/A.java", licence + GUARDED,
                                    licence + UNGUARDED), new FileVersion("S.java", "TASK-1", licence + "class S { }"), away,
                            kept, new FileVersion("new/A.java", "TASK-4", licence + UNGUARDED)),
                            "nor is one with the same licence"),
                    () -> assertEquals("TASK-1", removedBy(renamed, before, away,
                            new FileVersion("old/A.bak", "TASK-2", UNGUARDED), moved), "the guard was gone before"),
                    () -> assertEquals("TASK-5", removedBy(renamed, away, kept,
                            new FileVersion("new/A.java", "TASK-4", GUARDED),
                            new FileVersion("new/A.java", "TASK-5", UNGUARDED)), "the guard went after"),
                    () -> assertNull(removedBy(new FileVersion("A.java", "TASK-1", null),
                            new FileVersion("A.java", "TASK-2", UNGUARDED)), "one deleted it, one wrote it anew"));
        }

        @Test
        @DisplayName("a file lies under its old path until that is emptied, whatever was written under the new one")
        void writtenUnderTheNewPathFirst() {
            var renamed = new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED);
            var other = "class Other { }";
            var reused = List.of(renamed, changed("old/A.java", null, other));
            var stub = new FileVersion("new/A.java", "TASK-1", "class A { }");
            var removal = new FileVersion("old/A.java", "TASK-2", UNGUARDED);
            var away = new FileVersion("old/A.java", "TASK-3", null);
            var moved = new FileVersion("new/A.java", "TASK-3", UNGUARDED);

            assertAll(() -> assertEquals("TASK-2", removedBy(renamed, stub, removal, away, moved),
                            "the guard stood under the old path"),
                    () -> assertEquals("TASK-2", removedBy(reused, stub, removal, away, moved,
                            new FileVersion("old/A.java", "TASK-4", other)), "also when another file took that"),
                    () -> assertEquals("TASK-3", removedBy(renamed, new FileVersion("new/A.java", "TASK-1", GUARDED),
                            new FileVersion("old/A.java", "TASK-2", null), moved), "the copy was the move"),
                    () -> assertNull(removedBy(reused, new FileVersion("new/A.java", "TASK-1", "class A { }"),
                            new FileVersion("old/A.java", "TASK-1", UNGUARDED), away, moved,
                            new FileVersion("old/A.java", "TASK-4", other)), "the edit of both can be the move"));
        }

        @Test
        @DisplayName("two files that changed places over a third path name the one who removed the guard before")
        void swappedOverAThirdPath() {
            var other = "class Other { }";
            var files = List.of(new ChangedContent("B.java", "A.java", GUARDED, UNGUARDED),
                    new ChangedContent("A.java", "B.java", other, other));

            assertEquals("TASK-2", removedBy(files, new FileVersion("B.java", "TASK-1", null),
                    new FileVersion("tmp.java", "TASK-1", other), new FileVersion("A.java", "TASK-2", UNGUARDED),
                    new FileVersion("A.java", "TASK-3", null), new FileVersion("B.java", "TASK-3", UNGUARDED),
                    new FileVersion("tmp.java", "TASK-4", null), new FileVersion("A.java", "TASK-4", other)),
                    "the moves before and after left the guard alone");
        }

        @Test
        @DisplayName("a file its writer edited first and deleted later names that writer")
        void writerOfADeletion() {
            var deleted = changed("A.java", GUARDED, null);
            var edited = new FileVersion("A.java", "simplify", GUARDED);
            var gone = new FileVersion("A.java", "simplify", null);

            assertEquals("simplify", removedBy(deleted, edited, gone), "the last version is the one that counts");
            assertEquals("simplify", removedBy(deleted, edited, new FileVersion("B.java", "TASK-9", "class B { }"),
                    gone), "another writer in between changes nothing");
        }

        @Test
        @DisplayName("a file whose texts were not handed names nobody, whatever another file has")
        void writerOfAnotherFile() {
            assertNull(removedBy(new FileVersion("B.java", "TASK-1", UNGUARDED.replace("class A", "class B"))),
                    "the other file says nothing about this one");
        }

        @Test
        @DisplayName("a candidate that the seeding brings names its writer too")
        void writerOfASeededCandidate() {
            var input = RoundInput.builder().scope(delta("b.adoc", new Hunk(1, 1, 1, 1)))
                    .surface(ReviewSurface.of(List.of(changed("A.java", GUARDED, UNGUARDED),
                            changed("b.adoc", "= A\n", "= B\n"))))
                    .detectedDomains(Set.of("java", "documentation")).targetClass(RemovedGuardDetector.DETECTOR)
                    .diagnostics(List.of()).worktree("/work").sinceAnchor(List.of(changed("b.adoc", "= A\n", "= B\n")))
                    .versions(List.of(new FileVersion("A.java", "TASK-1", UNGUARDED))).build();

            var seeded = open(input).candidates().stream().filter(each -> each.origin() == Origin.SEEDED).toList();

            assertEquals(List.of("TASK-1"), seeded.stream().map(RoundCandidate::removedBy).toList(),
                    "the handed text shows the removal");
        }

        private @Nullable String removedBy(FileVersion... versions) {
            return removedBy(changed("A.java", GUARDED, UNGUARDED), versions);
        }

        private @Nullable String removedBy(ChangedContent file, FileVersion... versions) {
            return removedBy(List.of(file), versions);
        }

        private @Nullable String removedBy(List<ChangedContent> files, FileVersion... versions) {
            return candidates(files, versions).getFirst().removedBy();
        }

        private List<RoundCandidate> candidates(List<ChangedContent> files, FileVersion... versions) {
            return open(versioned(files, versions)).candidates();
        }

        private RoundInput versioned(List<ChangedContent> files, FileVersion... versions) {
            return RoundInput.builder().scope(FULL).surface(ReviewSurface.of(files))
                    .detectedDomains(Set.of("java")).diagnostics(List.of()).worktree("/work").sinceAnchor(List.of())
                    .versions(List.of(versions)).build();
        }

        @Test
        @DisplayName("a removed guard with the step or task whose change removed it for good")
        void writerOfARemoval() {
            var edited = UNGUARDED.replace("write(name)", "save(name)");

            assertEquals("TASK-2", removedBy(new FileVersion("A.java", "TASK-1", UNGUARDED),
                    new FileVersion("A.java", "simplify", GUARDED), new FileVersion("A.java", "TASK-2", UNGUARDED),
                    new FileVersion("B.java", "TASK-3", GUARDED), new FileVersion("A.java", "TASK-4", edited)),
                    "a later edit did not remove it");
            assertNull(removedBy(new FileVersion("A.java", "TASK-1", GUARDED)), "no handed text shows the removal");
            assertNull(removedBy(), "without a text nobody is named");
        }

        @Test
        @DisplayName("a guard removed from a renamed file with the path its lines had at the base")
        void basePath() {
            var renamed = new ChangedContent("new/A.java", "old/A.java", GUARDED, UNGUARDED);

            var fact = (Map<?, ?>) ((List<?>) open(input(renamed)).facts(lines()).get("candidates")).getFirst();
            var same = (Map<?, ?>) ((List<?>) open(input(changed("A.java", GUARDED, UNGUARDED))).facts(lines())
                    .get("candidates")).getFirst();

            assertEquals("new/A.java", fact.get("path"), "the file at the head");
            assertEquals("old/A.java", fact.get("base_path"), "the file that has the lines");
            assertFalse(same.containsKey("base_path"), "a file that kept its path has one");
        }

        @Test
        @DisplayName("what each surfacer that ran says about its own limits")
        void statements() {
            var java = new JavaSurfacer();

            var facts = open(input(changed("A.java", GUARDED, UNGUARDED))).facts(lines());

            assertEquals(List.of(Map.of("domain", java.domainId(), "scope_statement", java.scopeStatement(),
                            "structural_limit", java.structuralLimit(), "delta_coverage", java.deltaCoverage())),
                    facts.get("surfacers"), "only the surfacer that ran speaks");
        }

        @Test
        @DisplayName("the facts with the lines at the base, the consumers and the earlier rounds")
        void facts() {
            var earlier = CoreGenerators.selfReviewRounds().next();
            var round = open(input(changed("A.java", GUARDED.replace("    void", "    public void"),
                    UNGUARDED.replace("    void", "    public void"))));

            var facts = round.facts(lines(earlier));

            var candidate = (Map<?, ?>) ((List<?>) facts.get("candidates")).getFirst();
            var symbol = (Map<?, ?>) ((List<?>) facts.get("symbols")).getFirst();
            assertAll(
                    () -> assertEquals("base", candidate.get("lines_at"), "the guard is gone at the head"),
                    () -> assertEquals("not_derived", candidate.get("removed_by"), "nobody is guessed as the writer"),
                    () -> assertEquals("not_derived", symbol.get("consumers"), "no server says who uses the method"),
                    () -> assertEquals(1, facts.get("consumers_not_derived"), "the symbols without an answer count"),
                    () -> assertEquals("first_round", facts.get("scope_reason"), "the facts say why it is full"),
                    () -> assertEquals(List.of(Map.of("round", earlier.round(), "cohort_size", earlier.cohortSize(),
                                    "findings_total", 2, "findings_self_seeded", 1, "repeat_sites", 1)),
                            facts.get("earlier_rounds"), "the share of the earlier rounds is published"));
        }
    }

    @Nested
    @DisplayName("closes")
    class Closing {

        private final SelfReviewRound full = open(input(changed("A.java", GUARDED, UNGUARDED)));
        private final SelfReviewRound delta = open(input(delta("A.java", new Hunk(3, 1, 3, 0)),
                List.of(changed("A.java", GUARDED, UNGUARDED)), changed("A.java", GUARDED, UNGUARDED)));

        @ParameterizedTest
        @EnumSource(names = {"CLEAN", "CLEAN_UNVERIFIED"})
        @DisplayName("the step after a clean full round and never after a clean delta")
        void clean(RoundOutcome verdict) {
            var closed = full.close(closing(verdict), lines());
            var open = delta.close(closing(verdict), lines());

            assertAll(
                    () -> assertTrue(closed.mayClose(), "a clean full round closes the step"),
                    () -> assertFalse(open.mayClose(), "a clean delta round never does"),
                    () -> assertEquals(verdict, open.verdict(), "the delta keeps its verdict"),
                    () -> assertEquals(Scope.DELTA, open.scope(), "it is stored as a delta"),
                    () -> assertEquals(ANCHOR, open.anchor(), "it is stored with its anchor"));
        }

        @Test
        @DisplayName("as not_run without a verdict when a review task submitted none")
        void notSubmitted() {
            var verdicts = new HashMap<String, @Nullable RoundOutcome>();
            verdicts.put("review-code", RoundOutcome.CLEAN);
            verdicts.put("review-requirement", null);
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), verdicts, null, List.of(), List.of(), Set.of(),
                    BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, round.outcome(), "half a review is none"),
                    () -> assertEquals("not_submitted", round.reason(), "the round names its reason"),
                    () -> assertNull(round.verdict(), "the round never reads as clean"),
                    () -> assertFalse(round.mayClose(), "it does not close the step"),
                    () -> assertEquals(Outcome.NOT_RUN, full.close(new RoundClosing(Set.of(), Map.of(), Map.of(), null,
                                    List.of(), List.of(), Set.of(), BASE, HEAD, Instant.EPOCH), lines()).outcome(),
                            "no task is no review"));
        }

        @Test
        @DisplayName("as not_run when the verdict of one expected role is missing")
        void missingRole() {
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), Map.of("review-code", RoundOutcome.CLEAN), null,
                    List.of(), List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, round.outcome(), "a missing task is a task without a verdict"),
                    () -> assertEquals("not_submitted", round.reason(), "the round names the missing task"),
                    () -> assertNull(round.verdict(), "the round takes no verdict over"),
                    () -> assertFalse(round.mayClose(), "the round closes nothing"));
        }

        @Test
        @DisplayName("as not_run when one of two code readings is missing, and clean when both are there")
        void bothCodeReadings() {
            var tasks = Set.of("review-requirement", "review-code:1", "review-code:2");
            var lost = new RoundClosing(tasks, queueTaskIds(tasks), Map.of("review-requirement", RoundOutcome.CLEAN,
                            "review-code:2", RoundOutcome.CLEAN), "attempts_spent", List.of(), List.of(), Set.of(), BASE,
                    HEAD, Instant.EPOCH);
            var both = new RoundClosing(tasks, queueTaskIds(tasks), Map.of("review-requirement", RoundOutcome.CLEAN,
                            "review-code:1", RoundOutcome.CLEAN, "review-code:2", RoundOutcome.CLEAN), null, List.of(),
                    List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var missing = full.close(lost, lines());
            var complete = full.close(both, lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, missing.outcome(), "the lost reading leaves no verdict"),
                    () -> assertEquals("attempts_spent", missing.reason(), "the reason the task closed with is kept"),
                    () -> assertNull(missing.verdict(), "half the readings is none"),
                    () -> assertFalse(missing.mayClose(), "the missing reading closes nothing"),
                    () -> assertEquals(Outcome.REVIEWED, complete.outcome(), "both readings reviewed the change"),
                    () -> assertEquals(RoundOutcome.CLEAN, complete.verdict(), "both readings are clean"),
                    () -> assertTrue(complete.mayClose(), "a clean full round closes the step"));
        }

        @Test
        @DisplayName("a reason outside the form of the record is refused where it is handed in")
        void reasonForm() {
            var verdicts = Map.of("review-requirement", RoundOutcome.CLEAN, "review-code", RoundOutcome.CLEAN);
            var findings = List.<Finding>of();
            var notes = List.<String>of();
            var fixCommits = Set.<String>of();
            var taskIds = queueTaskIds(TASKS);
            var thrown = assertThrows(IllegalArgumentException.class,
                    () -> new RoundClosing(TASKS, taskIds, verdicts, "Not A Reason", findings, notes,
                            fixCommits, BASE, HEAD, Instant.EPOCH), "the reason form is refused at hand-in");

            assertEquals("not a reason: Not A Reason", thrown.getMessage(), "the reason form is named at hand-in");
        }

        @Test
        @DisplayName("a verdict for a task the round does not expect is refused where it is handed in")
        void unknownTask() {
            var verdicts = Map.of("review-unknown", RoundOutcome.CLEAN);
            var findings = List.<Finding>of();
            var notes = List.<String>of();
            var fixCommits = Set.<String>of();
            var taskIds = queueTaskIds(TASKS);

            var thrown = assertThrows(IllegalArgumentException.class,
                    () -> new RoundClosing(TASKS, taskIds, verdicts, null, findings, notes, fixCommits,
                            BASE, HEAD, Instant.EPOCH), "an unknown task is refused at hand-in");

            assertEquals("unknown task: review-unknown", thrown.getMessage(), "the unknown task is named");
        }

        @Test
        @DisplayName("a queue task id for a task the round does not expect is refused")
        void unknownQueueTaskId() {
            var ids = Map.of("review-unknown", TASK_IDS.get("review-code"));
            var thrown = assertThrows(IllegalArgumentException.class,
                    () -> new RoundClosing(TASKS, ids, Map.of(), null, List.of(), List.of(), Set.of(), BASE, HEAD,
                            Instant.EPOCH), "an id of an unknown task is refused at hand-in");

            assertEquals("unknown task: review-unknown", thrown.getMessage(), "the unknown task is named");
        }

        @Test
        @DisplayName("as clean_unverified with a finding that blocks nothing, which a criterion nobody could check is")
        void notVerified() {
            var open = finding(null, null).toBuilder().blocking(false).build();

            var round = full.close(closing(RoundOutcome.CLEAN_UNVERIFIED, open), lines());

            assertAll(
                    () -> assertEquals(RoundOutcome.CLEAN_UNVERIFIED, round.verdict(), "it is no defect to fix"),
                    () -> assertTrue(round.mayClose(), "the round continues like a clean one"),
                    () -> assertEquals(1, round.findingsTotal(), "the finding is still counted"));
        }

        @Test
        @DisplayName("with the reason a review task was closed with, and not as reviewed (the reason is a wire name)")
        void unqualified() {
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS),
                    Collections.singletonMap("review-code", null), "role_unqualified", List.of(), List.of(), Set.of(),
                    BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, round.outcome(), "nobody reviewed the change"),
                    () -> assertEquals("role_unqualified", round.reason(), "the reason of the task is kept"));
        }

        @Test
        @DisplayName("with findings when one task raised one, whatever the others submitted")
        void findingsWin() {
            var round = full.close(closing(null, finding("A.java", 2)), lines());

            assertEquals(Outcome.REVIEWED, round.outcome(), "a finding is one all the same");
            assertEquals(RoundOutcome.FINDINGS, round.verdict(), "the round is not clean");
        }

        @Test
        @DisplayName("as findings when a blocking finding is raised over a change no detector covered")
        void blockingOverUncovered() {
            var python = open(input(changed("x.py", null, "a = 1\n")));

            var round = python.close(closing(null, finding("x.py", 1)), lines());

            assertAll(
                    () -> assertEquals(Outcome.REVIEWED, round.outcome(), "the blocking finding decides the round"),
                    () -> assertEquals(RoundOutcome.FINDINGS, round.verdict(), "the round is findings"),
                    () -> assertNull(round.reason(), "a reviewed round carries no reason"),
                    () -> assertEquals(List.of("x.py"), round.notScanned(), "the uncovered path stays named"),
                    () -> assertEquals(List.of("python"), round.uncoveredContentClasses(),
                            "the uncovered class stays named"),
                    () -> assertFalse(round.mayClose(), "the round does not close the step"));
        }

        @Test
        @DisplayName("a non-blocking finding of a task that submitted findings keeps the round open")
        void nonBlockingFindingKeepsOpen() {
            var soft = finding("A.java", 2).toBuilder().blocking(false)
                    .queueTaskId(TASK_IDS.get("review-code")).build();
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), Map.of("review-requirement", RoundOutcome.CLEAN,
                            "review-code", RoundOutcome.FINDINGS), null, List.of(soft), List.of(), Set.of(), BASE, HEAD,
                    Instant.EPOCH);

            var round = full.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.REVIEWED, round.outcome(), "the task submitted its findings"),
                    () -> assertEquals(RoundOutcome.FINDINGS, round.verdict(), "the round stays open"),
                    () -> assertFalse(round.mayClose(), "the round does not close the step"));
        }

        @Test
        @DisplayName("findings of one task keep the round open when the other submitted none")
        void findingsBesideMissingTask() {
            var soft = finding("A.java", 2).toBuilder().blocking(false)
                    .queueTaskId(TASK_IDS.get("review-code")).build();
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), Map.of("review-code", RoundOutcome.FINDINGS),
                    "attempts_spent", List.of(soft), List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.REVIEWED, round.outcome(), "the findings decide the round"),
                    () -> assertEquals(RoundOutcome.FINDINGS, round.verdict(), "the round stays open"),
                    () -> assertFalse(round.mayClose(), "the round does not close the step"));
        }

        @Test
        @DisplayName("a non-blocking finding of no task that submitted findings does not stand in over missing")
        void nonBlockingFindingOfAnotherTask() {
            var soft = finding("A.java", 2).toBuilder().blocking(false)
                    .queueTaskId(TASK_IDS.get("review-requirement")).build();
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), Map.of("review-code", RoundOutcome.FINDINGS),
                    "attempts_spent", List.of(soft), List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, round.outcome(), "the missing task still leaves no verdict"),
                    () -> assertEquals("attempts_spent", round.reason(), "the reason the missing task closed with stays"),
                    () -> assertNull(round.verdict(), "a finding of another task decides nothing"));
        }

        @Test
        @DisplayName("a task that says findings without owning one delivered no verdict")
        void findingsWithoutOwnedFindingBesideAnother() {
            var soft = finding("A.java", 2).toBuilder().blocking(false)
                    .queueTaskId(TASK_IDS.get("review-requirement")).build();
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS),
                    Map.of("review-requirement", RoundOutcome.CLEAN_UNVERIFIED, "review-code", RoundOutcome.FINDINGS),
                    null, List.of(soft), List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, round.outcome(), "the findings task delivered no verdict"),
                    () -> assertEquals("not_submitted", round.reason(), "the round names the missing verdict"));
        }

        @Test
        @DisplayName("as not_covered over paths no detector examines, and as not_run without a surfacer")
        void uncovered() {
            var python = open(input(changed("x.py", null, "a = 1\n")));
            var noDomain = open(RoundInput.builder().scope(FULL).surface(ReviewSurface.of(List.of(changed("x.py",
                    null, "a = 1\n")))).detectedDomains(Set.of("python")).diagnostics(List.of()).worktree("/work")
                    .sinceAnchor(List.of()).versions(List.of()).build());

            var notCovered = python.close(closing(RoundOutcome.CLEAN), lines());
            var notRun = noDomain.close(closing(RoundOutcome.CLEAN), lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_COVERED, notCovered.outcome(), "nobody examined the change"),
                    () -> assertEquals("no_covered_content_class", notCovered.reason(), "the round names its reason"),
                    () -> assertEquals(List.of("x.py"), notCovered.notScanned(), "the path is listed for it"),
                    () -> assertEquals(Outcome.NOT_RUN, notRun.outcome(), "the domain has no surfacer"),
                    () -> assertEquals("no_domain_surfacer", notRun.reason(), "the round names its reason"),
                    () -> assertNull(notCovered.verdict(), "a clean verdict is not taken over"),
                    () -> assertNull(notRun.verdict(), "nor is it without a surfacer"),
                    () -> assertEquals("not_covered", python.facts(lines()).get("coverage"),
                            "the facts say it before the review"));
        }

        @Test
        @DisplayName("as not_run when an expected task has no verdict, over uncovered paths too")
        void missingVerdictBeforeNotCovered() {
            var python = open(input(changed("x.py", null, "a = 1\n")));
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), Map.of("review-code", RoundOutcome.CLEAN), null,
                    List.of(), List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = python.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, round.outcome(), "a missing task outranks not_covered"),
                    () -> assertEquals("not_submitted", round.reason(), "the missing task names the reason"),
                    () -> assertNull(round.verdict(), "the round takes no verdict over"),
                    () -> assertEquals(List.of("x.py"), round.notScanned(), "the uncovered path stays named"));
        }

        @Test
        @DisplayName("as findings when a blocking finding decides an uncovered round without all verdicts")
        void findingsDecideOverMissingVerdictAndUncovered() {
            var python = open(input(changed("x.py", null, "a = 1\n")));
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), Map.of(), null, List.of(finding("x.py", 1)),
                    List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = python.close(closing, lines());

            assertAll(
                    () -> assertEquals(Outcome.REVIEWED, round.outcome(), "the blocking finding decides"),
                    () -> assertEquals(RoundOutcome.FINDINGS, round.verdict(), "the round is findings"),
                    () -> assertEquals(List.of("x.py"), round.notScanned(), "the uncovered path stays named"));
        }

        @Test
        @DisplayName("as not_covered when the detectors of the surfacer do not examine the class it covers")
        void surfacerWithoutADetectorOfTheClass() {
            Surfacer surfacer = createMock(Surfacer.class);
            var declared = new JavaSurfacer();
            expect(surfacer.registration()).andReturn(declared.registration()).anyTimes();
            expect(surfacer.domainId()).andReturn("java").anyTimes();
            expect(surfacer.contentClasses()).andReturn(Set.of("java")).anyTimes();
            expect(surfacer.changedSymbols(anyObject())).andReturn(List.of()).anyTimes();
            expect(surfacer.detectors()).andReturn(List.of(new CountProseDetector())).anyTimes();
            replay(surfacer);

            var round = SelfReviewRound.open(List.of(surfacer), input(changed("A.java", GUARDED, UNGUARDED)), lookup)
                    .close(closing(RoundOutcome.CLEAN), lines());

            assertEquals(Outcome.NOT_COVERED, round.outcome(), "the paths are all not_scanned");
            assertEquals("zero_detectors", round.reason(), "no detector is the reason");
        }

        @Test
        @DisplayName("with the cohort of the round and in total, the repeat sites and what lies outside the surface")
        void accounting() {
            var again = finding("A.java", 2);
            var first = full.close(closing(RoundOutcome.FINDINGS, again), lines());
            var second = full.close(closing(RoundOutcome.FINDINGS, again), lines(first));
            var seeded = finding("A.java", 3);
            var third = full.close(new RoundClosing(TASKS, queueTaskIds(TASKS),
                            Map.of("review-requirement", RoundOutcome.CLEAN, "review-code", RoundOutcome.FINDINGS), null,
                            List.of(again, seeded, finding(null, null)), List.of("two contradictions"),
                            Set.of(Objects.requireNonNull(seeded.introducedBy()).commitSha()), BASE, HEAD, Instant.EPOCH),
                    lines(first, second));

            assertAll(
                    () -> assertEquals(List.of(1, 2, 3), List.of(first.round(), second.round(), third.round()),
                            "the rounds are numbered"),
                    () -> assertEquals(3 * first.cohortSize(), third.cohortSizeTotal(), "the total spans the rounds"),
                    () -> assertEquals(List.of(2, 0, 0), third.findings().stream()
                            .map(SelfReviewRoundRecord.Site::repeatCount).toList(), "one line is flagged a third time"),
                    () -> assertEquals(List.of("two contradictions"), third.observedOutOfSurface(),
                            "what lies outside reaches the summary"),
                    () -> assertTrue(third.findings().get(1).selfSeeded(), "the fix of the last round brought it"),
                    () -> assertEquals(0, second.findingsSelfSeeded(), "without a fix nothing is self-seeded"));
        }

        @Test
        @DisplayName("behind a line that cannot be read, which still counts as a round and is said in the facts")
        void refusedLine() {
            var first = full.close(closing(RoundOutcome.CLEAN), lines());
            var log = new Lines(LOG, List.of(new Accepted<>(1, first),
                    new Refused<>(2, StoreRefusal.ofVersion(LOG, 9, 1))), null);

            assertEquals(3, full.close(closing(RoundOutcome.CLEAN), log).round(), "no number is given twice");
            assertEquals(1, full.facts(log).get("earlier_rounds_unreadable"), "the reviewer knows what is missing");
            assertEquals(0, full.facts(lines(first)).get("earlier_rounds_unreadable"), "nothing is missing here");
            assertEquals(1, full.facts(new Lines(LOG, List.of(new Accepted<>(1, first)), 7L))
                    .get("earlier_rounds_unreadable"), "a torn last line is missing too");
        }

        @Test
        @DisplayName("with a finding on no file that names a line, and with a note that is too long or empty")
        void storable() {
            var note = "n".repeat(SelfReviewRoundRecord.MAX_NOTE);
            var closing = new RoundClosing(TASKS, queueTaskIds(TASKS), Map.of("review-requirement", RoundOutcome.CLEAN,
                            "review-code", RoundOutcome.CLEAN), null, List.of(finding(null, 5)),
                    List.of(note + "x", " "), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, lines());

            assertNull(round.findings().getFirst().line(), "a line without a file says nothing");
            assertEquals(1, round.observedOutOfSurface().size(), "an empty note is none");
            assertEquals(SelfReviewRoundRecord.MAX_NOTE, round.observedOutOfSurface().getFirst().length(),
                    "the note is cut to what the store takes");
        }

        @Test
        @DisplayName("without a verdict when a task says findings and none was raised")
        void findingsWithoutAFinding() {
            var round = full.close(closing(RoundOutcome.FINDINGS), lines());

            assertEquals(Outcome.NOT_RUN, round.outcome(), "nobody can fix what is not named");
            assertEquals("not_submitted", round.reason(), "the round names its reason");
        }

        @Test
        @DisplayName("with the detectors that examined a file, so that a clean verdict claims no other")
        void examinedDetectors() {
            var round = full.close(closing(RoundOutcome.CLEAN), lines());

            assertTrue(round.detectors().contains(RemovedGuardDetector.DETECTOR), "the detectors of Java are named");
            assertFalse(round.detectors().contains(CountProseDetector.DETECTOR), "no document was examined");
            assertEquals(List.of("documentation", "java"), round.domains(), "the detected domains are stored");
        }
    }
}
