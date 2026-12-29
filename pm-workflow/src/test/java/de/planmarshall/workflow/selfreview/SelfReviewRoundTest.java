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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.Category;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.Severity;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Hunk;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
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
    private static final RoundScope.Full FULL = new RoundScope.Full(RoundScope.Reason.FIRST_ROUND);
    private static final String GUARDED = "class A {\n    void store(String name) {\n"
            + "        Objects.requireNonNull(name);\n        write(name);\n    }\n}\n";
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

    private SelfReviewRound open(RoundInput input) {
        return SelfReviewRound.open(registered, input, lookup);
    }

    private static List<SurfaceCandidate> of(SelfReviewRound round, Origin origin) {
        return round.candidates().stream().filter(each -> each.origin() == origin).map(RoundCandidate::candidate)
                .toList();
    }

    private static RoundClosing closing(@Nullable RoundOutcome verdict, Finding... findings) {
        return new RoundClosing(Collections.singletonMap("review-code", verdict), List.of(findings), List.of(),
                Set.of(), BASE, HEAD, Instant.EPOCH);
    }

    private static Finding finding(@Nullable String path, @Nullable Integer line) {
        return CoreGenerators.findings().next().toBuilder().filePath(path).line(line).build();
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
            assertEquals(1, round.close(closing(RoundOutcome.CLEAN), List.of()).cohortSize(),
                    "a seeded candidate counts like any other");
        }

        @Test
        @DisplayName("a place that is new and of the named class once")
        void newAndSeeded() {
            var round = open(target(RestatedSetDetector.DETECTOR, changed("A.java", GUARDED, UNGUARDED),
                    changed("b.adoc", null, "= B\n")));

            assertEquals(round.candidates().size(), Set.copyOf(round.candidates().stream()
                    .map(RoundCandidate::candidate).toList()).size(), "no candidate stands there twice");
        }

        @Test
        @DisplayName("a class no detector knows is said, in the facts and in the stored round")
        void unknownTarget() {
            var round = open(target("race_condition", changed("A.java", GUARDED, UNGUARDED)));

            assertEquals("race_condition", round.facts(List.of()).get("unknown_target_class"),
                    "the facts name the class");
            assertEquals("race_condition",
                    round.close(closing(RoundOutcome.CLEAN), List.of()).unknownTargetClass(),
                    "the stored round names it");
        }

        private @Nullable String removedBy(FileVersion... versions) {
            var input = RoundInput.builder().scope(FULL)
                    .surface(ReviewSurface.of(List.of(changed("A.java", GUARDED, UNGUARDED))))
                    .detectedDomains(Set.of("java")).diagnostics(List.of()).worktree("/work").sinceAnchor(List.of())
                    .versions(List.of(versions)).build();
            return open(input).candidates().getFirst().removedBy();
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
        @DisplayName("the facts with the lines at the base, the consumers and the earlier rounds")
        void facts() {
            var earlier = CoreGenerators.selfReviewRounds().next();
            var round = open(input(changed("A.java", GUARDED.replace("    void", "    public void"),
                    UNGUARDED.replace("    void", "    public void"))));

            var facts = round.facts(List.of(earlier));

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
            var closed = full.close(closing(verdict), List.of());
            var open = delta.close(closing(verdict), List.of());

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
            var closing = new RoundClosing(verdicts, List.of(), List.of(), Set.of(), BASE, HEAD, Instant.EPOCH);

            var round = full.close(closing, List.of());

            assertAll(
                    () -> assertEquals(Outcome.NOT_RUN, round.outcome(), "half a review is none"),
                    () -> assertEquals("not_submitted", round.reason(), "the round names its reason"),
                    () -> assertNull(round.verdict(), "the round never reads as clean"),
                    () -> assertFalse(round.mayClose(), "it does not close the step"),
                    () -> assertEquals(Outcome.NOT_RUN, full.close(new RoundClosing(Map.of(), List.of(), List.of(),
                            Set.of(), BASE, HEAD, Instant.EPOCH), List.of()).outcome(), "no task is no review"));
        }

        @Test
        @DisplayName("with findings when one task raised one, whatever the others submitted")
        void findingsWin() {
            var round = full.close(closing(null, finding("A.java", 2)), List.of());

            assertEquals(Outcome.REVIEWED, round.outcome(), "a finding is one all the same");
            assertEquals(RoundOutcome.FINDINGS, round.verdict(), "the round is not clean");
        }

        @Test
        @DisplayName("as not_covered over paths no detector examines, and as not_run without a surfacer")
        void uncovered() {
            var python = open(input(changed("x.py", null, "a = 1\n")));
            var noDomain = open(RoundInput.builder().scope(FULL).surface(ReviewSurface.of(List.of(changed("x.py",
                    null, "a = 1\n")))).detectedDomains(Set.of("python")).diagnostics(List.of()).worktree("/work")
                    .sinceAnchor(List.of()).versions(List.of()).build());

            var notCovered = python.close(closing(RoundOutcome.CLEAN), List.of());
            var notRun = noDomain.close(closing(RoundOutcome.CLEAN), List.of());

            assertAll(
                    () -> assertEquals(Outcome.NOT_COVERED, notCovered.outcome(), "nobody examined the change"),
                    () -> assertEquals("no_covered_content_class", notCovered.reason(), "the round names its reason"),
                    () -> assertEquals(List.of("x.py"), notCovered.notScanned(), "the path is listed for it"),
                    () -> assertEquals(Outcome.NOT_RUN, notRun.outcome(), "the domain has no surfacer"),
                    () -> assertEquals("no_domain_surfacer", notRun.reason(), "the round names its reason"),
                    () -> assertNull(notCovered.verdict(), "a clean verdict is not taken over"),
                    () -> assertNull(notRun.verdict(), "nor is it without a surfacer"),
                    () -> assertEquals("not_covered", python.facts(List.of()).get("coverage"),
                            "the facts say it before the review"));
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
                    .close(closing(RoundOutcome.CLEAN), List.of());

            assertEquals(Outcome.NOT_COVERED, round.outcome(), "the paths are all not_scanned");
            assertEquals("zero_detectors", round.reason(), "no detector is the reason");
        }

        @Test
        @DisplayName("with the cohort of the round and in total, the repeat sites and what lies outside the surface")
        void accounting() {
            var again = finding("A.java", 2);
            var first = full.close(closing(RoundOutcome.FINDINGS, again), List.of());
            var second = full.close(closing(RoundOutcome.FINDINGS, again), List.of(first));
            var seeded = finding("A.java", 3);
            var third = full.close(new RoundClosing(Map.of("review-code", RoundOutcome.FINDINGS),
                    List.of(again, seeded, finding(null, null)), List.of("two contradictions"),
                    Set.of(Objects.requireNonNull(seeded.introducedBy()).commitSha()), BASE, HEAD,
                    Instant.EPOCH), List.of(first, second));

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
        @DisplayName("with the detectors that examined a file, so that a clean verdict claims no other")
        void examinedDetectors() {
            var round = full.close(closing(RoundOutcome.CLEAN), List.of());

            assertTrue(round.detectors().contains(RemovedGuardDetector.DETECTOR), "the detectors of Java are named");
            assertFalse(round.detectors().contains(CountProseDetector.DETECTOR), "no document was examined");
            assertEquals(List.of("documentation", "java"), round.domains(), "the detected domains are stored");
        }
    }
}
