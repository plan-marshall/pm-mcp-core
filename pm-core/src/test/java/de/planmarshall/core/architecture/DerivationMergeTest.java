/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.architecture.DerivationMerge.DerivationMergeResult;
import de.planmarshall.core.architecture.DerivationMerge.MergedDependencyEdge;
import de.planmarshall.core.architecture.DerivationMerge.ResolverStatusReport;
import de.planmarshall.core.domain.NonRunReason;
import de.planmarshall.core.domain.RawEdge;
import de.planmarshall.core.domain.ResolverException;
import de.planmarshall.core.domain.ResolverExecutionResult;
import de.planmarshall.core.domain.ResolverStatus;
import de.planmarshall.core.domain.WorkspaceDiscoveryContext;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The edge derivation merge over the Axis-C results (Domain Extensions § Edge Derivation Merge, rules 1 to 8): a throwing
 * resolver is an {@code ERROR} with its sanitised note while its sibling contributes, a non-run resolver reports zero
 * edges with its reason, every drop is a {@code merge: } note on the producing report, the reports are ordered by
 * resolver id and the edges by {@code (from, to)}, and two runs over one input serialise byte-identically.
 * <p>
 * The module and resolver ids are generated; the edge shape and the {@code merge: } prefix are the specification's
 * contract. A resolver that has to fail is an EasyMock double of {@link ResolverCall}, never a hand-written fake and never
 * an implementation of an axis.
 */
@EnableGeneratorController
@DisplayName("Edge derivation merge")
class DerivationMergeTest {

    private static final WorkspaceDiscoveryContext CONTEXT =
            new WorkspaceDiscoveryContext(Path.of("."), List.of(), Map.of(), List.of());

    private final DerivationMerge merge = new DerivationMerge();

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    /**
     * @return a generated word made unique by a counter, so no two ids of one test can collide
     */
    private static String word() {
        return CoreGenerators.lowerCaseWords(3, 12).next() + "-" + SEQUENCE.incrementAndGet();
    }

    private static ResolverCall call(String resolverId, ResolverExecutionResult result) throws ResolverException {
        ResolverCall call = createMock(ResolverCall.class);
        expect(call.resolverId()).andStubReturn(resolverId);
        expect(call.deriveEdges(CONTEXT)).andReturn(result);
        replay(call);
        return call;
    }

    private static ResolverCall failingCall(String resolverId, ResolverException failure) throws ResolverException {
        ResolverCall call = createMock(ResolverCall.class);
        expect(call.resolverId()).andStubReturn(resolverId);
        expect(call.deriveEdges(CONTEXT)).andThrow(failure);
        replay(call);
        return call;
    }

    private static ResolverCall uncheckedFailingCall(String resolverId, RuntimeException failure)
            throws ResolverException {
        ResolverCall call = createMock(ResolverCall.class);
        expect(call.resolverId()).andStubReturn(resolverId);
        expect(call.deriveEdges(CONTEXT)).andThrow(failure);
        replay(call);
        return call;
    }

    private static ResolverCall nullReturningCall(String resolverId) throws ResolverException {
        ResolverCall call = createMock(ResolverCall.class);
        expect(call.resolverId()).andStubReturn(resolverId);
        expect(call.deriveEdges(CONTEXT)).andReturn(null);
        replay(call);
        return call;
    }

    /** @return a canonical rendering of the result, the serialisation two runs are compared by */
    private static String render(DerivationMergeResult result) {
        var lines = new ArrayList<String>();
        result.edges().forEach(edge -> lines.add("edge " + edge.fromModule() + " -> " + edge.toModule()
                + " by " + edge.resolverIds() + " details " + edge.detailsByResolver()));
        result.resolverReports().forEach(report -> lines.add("report " + report.resolverId() + " " + report.status()
                + " " + report.nonRunReason() + " " + report.diagnosticMessage() + " " + report.contributedEdgeCount()
                + " " + report.notes()));
        lines.add("dispatched " + result.dispatchedResolverCount());
        return String.join("\n", lines);
    }

    private static ResolverStatusReport report(DerivationMergeResult result, String resolverId) {
        return result.resolverReports().stream()
                .filter(entry -> entry.resolverId().equals(resolverId))
                .findFirst()
                .orElseThrow();
    }

    @Nested
    @DisplayName("on a resolver that was dispatched")
    class Dispatched {

        @Test
        @DisplayName("merges an edge that two resolvers found with both ids in sorted order")
        void mergesAnEdgeFoundByTwoResolvers() {
            var from = word();
            var to = word();
            var first = word();
            var second = word();
            var edges = List.of(new RawEdge(from, to, word()));

            var result = merge.merge(Set.of(from, to), List.of(
                    ResolverExecutionResult.ran(second, edges),
                    ResolverExecutionResult.ran(first, edges)));

            var expectedIds = Stream.of(first, second).sorted().toList();
            assertAll("The provenance of a shared edge",
                    () -> assertEquals(1, result.edges().size(), "The two reports merge into one edge"),
                    () -> assertEquals(expectedIds, result.edges().getFirst().resolverIds(),
                            "The edge carries the sorted union of both resolver ids"),
                    () -> assertEquals(expectedIds, new ArrayList<>(result.edges().getFirst().detailsByResolver().keySet()),
                            "The producer detail is filed per contributing resolver"));
        }

        @Test
        @DisplayName("counts the distinct accepted pairs of each resolver")
        void countsDistinctAcceptedPairs() {
            var from = word();
            var to = word();
            var resolverId = word();
            var repeated = new RawEdge(from, to, null);

            var result = merge.merge(Set.of(from, to),
                    List.of(ResolverExecutionResult.ran(resolverId, List.of(repeated, repeated))));

            assertEquals(1, report(result, resolverId).contributedEdgeCount(),
                    "A repeated pair counts once for its resolver");
        }

        @Test
        @DisplayName("drops a malformed candidate, a self-edge and an unknown module, each with a merge note")
        void dropsAndReportsEveryInadmissibleCandidate() {
            var module = word();
            var other = word();
            var resolverId = word();
            var acceptable = new RawEdge(module, other, null);

            var result = merge.merge(Set.of(module, other), List.of(ResolverExecutionResult.ran(resolverId,
                    List.of(new RawEdge(null, other, null), new RawEdge(module, module, null),
                            new RawEdge(module, word() + "-absent", null), acceptable))));

            var notes = report(result, resolverId).notes();
            assertAll("The drops of an inadmissible candidate",
                    () -> assertEquals(3, notes.size(), "Each inadmissible candidate yields one note"),
                    () -> assertTrue(notes.stream().allMatch(note -> note.startsWith("merge: ")),
                            "Every drop note carries the merge prefix"),
                    () -> assertTrue(notes.stream().anyMatch(note -> note.contains("malformed")),
                            "The note names the malformed candidate"),
                    () -> assertTrue(notes.stream().anyMatch(note -> note.contains("self-edge")),
                            "The note names the self-edge"),
                    () -> assertTrue(notes.stream().anyMatch(note -> note.contains("unknown module")),
                            "The note names the unknown endpoint"),
                    () -> assertEquals(1, report(result, resolverId).contributedEdgeCount(),
                            "The acceptable edge is contributed"));
        }

        @Test
        @DisplayName("keeps the producer notes before the merge notes of its own drops")
        void keepsProducerNotesFirst() {
            var module = word();
            var resolverId = word();
            var producerNote = "suppressed " + word();

            var result = merge.merge(Set.of(module), List.of(ResolverExecutionResult.builder()
                    .resolverId(resolverId)
                    .status(ResolverStatus.RAN)
                    .nonRunReason(NonRunReason.NONE)
                    .edges(List.of(new RawEdge(module, module, null)))
                    .notes(List.of(producerNote))
                    .build()));

            var notes = report(result, resolverId).notes();
            assertAll("The note order of a producing resolver",
                    () -> assertEquals(producerNote, notes.getFirst(), "The producer's own note comes first"),
                    () -> assertTrue(notes.getLast().startsWith("merge: "), "The drop note comes after it"));
        }
    }

    @Nested
    @DisplayName("on a resolver that did not run")
    class NotRun {

        @Test
        @DisplayName("reports a non-run resolver with zero edges and its reason")
        void reportsANonRunResolver() {
            var resolverId = word();

            var result = merge.merge(Set.of(word()), List.of(ResolverExecutionResult.notRun(resolverId,
                    NonRunReason.ABSENT, "no language server")));

            var statusReport = report(result, resolverId);
            assertAll("The report of a resolver that could not run",
                    () -> assertEquals(ResolverStatus.NOT_RUN, statusReport.status(), "The status is NOT_RUN"),
                    () -> assertEquals(NonRunReason.ABSENT, statusReport.nonRunReason(), "The reason is carried"),
                    () -> assertEquals(0, statusReport.contributedEdgeCount(),
                            "A non-run resolver contributes nothing"),
                    () -> assertTrue(statusReport.dispatched(), "A dispatched resolver counts as dispatched"));
        }

        @Test
        @DisplayName("reports a disabled resolver as not dispatched and excludes it from the count")
        void reportsADisabledResolverAsNotDispatched() {
            var disabled = word();
            var running = word();
            var from = word();
            var to = word();

            var result = merge.merge(Set.of(from, to), List.of(
                    ResolverExecutionResult.builder()
                            .resolverId(disabled)
                            .status(ResolverStatus.NOT_DISPATCHED)
                            .nonRunReason(NonRunReason.DISABLED)
                            .edges(List.of())
                            .notes(List.of())
                            .build(),
                    ResolverExecutionResult.ran(running, List.of(new RawEdge(from, to, null)))));

            assertAll("The count of a merge with a disabled resolver",
                    () -> assertEquals(1, result.dispatchedResolverCount(),
                            "Only the dispatched resolver is counted"),
                    () -> assertEquals(ResolverStatus.NOT_DISPATCHED, report(result, disabled).status(),
                            "The disabled resolver is still reported"),
                    () -> assertEquals(0, report(result, disabled).contributedEdgeCount(),
                            "The disabled resolver contributes nothing"),
                    () -> assertEquals(1, result.edges().size(), "The running resolver still contributes"));
        }

        @Test
        @DisplayName("drops the candidates a non-run resolver carries and reports them")
        void dropsTheCandidatesOfANonRunResolver() {
            var resolverId = word();
            var from = word();
            var to = word();

            var result = merge.merge(Set.of(from, to), List.of(ResolverExecutionResult.builder()
                    .resolverId(resolverId)
                    .status(ResolverStatus.NOT_RUN)
                    .nonRunReason(NonRunReason.TIMEOUT)
                    .edges(List.of(new RawEdge(from, to, null)))
                    .notes(List.of())
                    .build()));

            assertAll("The candidates of a resolver that did not run",
                    () -> assertTrue(result.edges().isEmpty(), "A non-run resolver contributes no edge"),
                    () -> assertEquals(0, report(result, resolverId).contributedEdgeCount(),
                            "A non-run resolver counts no contributed pair"),
                    () -> assertEquals("merge: dropped 1 candidate(s) of a resolver that did not run (status NOT_RUN)",
                            report(result, resolverId).notes().getFirst(),
                            "The dropped candidate of a non-run resolver is reported"));
        }

        @Test
        @DisplayName("distinguishes a zero-edge scan from a merge in which no resolver ran")
        void distinguishesAZeroEdgeScanFromNoResolver() {
            var ranButFoundNothing = merge.merge(Set.of(word(), word()), List.of(ResolverExecutionResult.ran(word(),
                    List.of())));
            var noResolverRan = merge.merge(Set.of(word(), word()), List.of());

            assertAll("The two empty graphs",
                    () -> assertEquals(1, ranButFoundNothing.dispatchedResolverCount(),
                            "A resolver that ran is counted dispatched"),
                    () -> assertEquals(0, noResolverRan.dispatchedResolverCount(),
                            "No resolver ran in the second merge"),
                    () -> assertTrue(ranButFoundNothing.edges().isEmpty() && noResolverRan.edges().isEmpty(),
                            "Both graphs hold no edge, so only the count tells them apart"));
        }
    }

    @Nested
    @DisplayName("on a duplicate resolver id")
    class Duplicate {

        @Test
        @DisplayName("keeps the first registration and names the dropped duplicate on its report")
        void keepsTheFirstRegistration() {
            var resolverId = word();
            var from = word();
            var to = word();
            var otherFrom = word();
            var otherTo = word();

            var result = merge.merge(Set.of(from, to, otherFrom, otherTo), List.of(
                    ResolverExecutionResult.ran(resolverId, List.of(new RawEdge(from, to, null))),
                    ResolverExecutionResult.ran(resolverId, List.of(new RawEdge(otherFrom, otherTo, null)))));

            assertAll("The registration of a duplicate resolver id",
                    () -> assertEquals(1, result.edges().size(), "Only the first registration contributes"),
                    () -> assertEquals(from, result.edges().getFirst().fromModule(),
                            "The edge is the first registration's"),
                    () -> assertEquals(1, result.resolverReports().size(), "The duplicate gets no report of its own"),
                    () -> assertTrue(report(result, resolverId).notes().stream()
                                    .anyMatch(note -> note.contains("dropped duplicate registration")),
                            "The surviving report names the dropped duplicate"));
        }
    }

    @Nested
    @DisplayName("on the order of the result")
    class Order {

        @Test
        @DisplayName("orders the reports by resolver id whatever order the caller passes")
        void ordersReportsByResolverId() {
            var ids = new ArrayList<>(List.of(word(), word(), word()));
            ids.sort(Comparator.naturalOrder());
            var results = new ArrayList<ResolverExecutionResult>();
            for (var id : ids.reversed()) {
                results.add(ResolverExecutionResult.ran(id, List.of()));
            }

            var result = merge.merge(Set.of(), results);

            assertEquals(ids, result.resolverReports().stream().map(ResolverStatusReport::resolverId).toList(),
                    "The reports are ordered by resolver id");
        }

        @Test
        @DisplayName("orders the edges by (from, to) whatever order the caller passes")
        void ordersEdgesByFromThenTo() {
            var modules = List.of(word(), word(), word(), word());
            var edges = List.of(new RawEdge(modules.get(3), modules.get(0), null),
                    new RawEdge(modules.get(0), modules.get(2), null),
                    new RawEdge(modules.get(0), modules.get(1), null));
            var expected = edges.stream()
                    .sorted(Comparator.comparing(RawEdge::fromModule).thenComparing(RawEdge::toModule))
                    .map(edge -> edge.fromModule() + "->" + edge.toModule())
                    .toList();

            var result = merge.merge(Set.copyOf(modules), List.of(ResolverExecutionResult.ran(word(), edges)));

            assertEquals(expected, result.edges().stream()
                            .map(edge -> edge.fromModule() + "->" + edge.toModule()).toList(),
                    "The merged edges are ordered by (from, to)");
        }

        @Test
        @DisplayName("serialises two runs over one input byte-identically")
        void serialisesTwoRunsIdentically() {
            var first = word();
            var second = word();
            var from = word();
            var to = word();
            var one = ResolverExecutionResult.ran(first, List.of(new RawEdge(to, from, null)));
            var two = ResolverExecutionResult.ran(second, List.of(new RawEdge(from, to, word())));
            var known = Set.of(from, to);

            var forward = merge.merge(known, List.of(one, two));
            var backward = merge.merge(known, List.of(two, one));

            assertEquals(render(forward), render(backward), "Two runs over one input serialise identically");
        }

        @Test
        @DisplayName("sorts and deduplicates the resolver ids of a directly built edge")
        void sortsTheResolverIdsOfADirectEdge() {
            var from = word();
            var to = word();
            var lower = word();
            var higher = word();
            var sorted = Stream.of(lower, higher).sorted().toList();

            var edge = new MergedDependencyEdge(from, to, List.of(higher, lower, higher), Map.of());

            assertEquals(sorted, edge.resolverIds(), "A directly built edge carries the sorted union");
        }

        @Test
        @DisplayName("orders the edges and reports of a directly built result")
        void ordersADirectlyBuiltResult() {
            var endpoints = new ArrayList<>(List.of(word(), word()));
            endpoints.sort(Comparator.naturalOrder());
            var lower = endpoints.getFirst();
            var higher = endpoints.getLast();
            var ids = new ArrayList<>(List.of(word(), word()));
            ids.sort(Comparator.naturalOrder());
            var reports = ids.reversed().stream()
                    .map(id -> ResolverStatusReport.builder()
                            .resolverId(id)
                            .status(ResolverStatus.RAN)
                            .nonRunReason(NonRunReason.NONE)
                            .contributedEdgeCount(0)
                            .notes(List.of())
                            .build())
                    .toList();

            var result = new DerivationMergeResult(
                    List.of(new MergedDependencyEdge(higher, lower, List.of(), Map.of()),
                            new MergedDependencyEdge(lower, higher, List.of(), Map.of())),
                    reports, 2);

            assertAll("The order of a directly built result",
                    () -> assertEquals(ids,
                            result.resolverReports().stream().map(ResolverStatusReport::resolverId).toList(),
                            "The reports are ordered by resolver id"),
                    () -> assertEquals(List.of(new MergedDependencyEdge(lower, higher, List.of(), Map.of()),
                                    new MergedDependencyEdge(higher, lower, List.of(), Map.of())),
                            result.edges(), "The edges are ordered by (from, to)"));
        }
    }

    @Nested
    @DisplayName("on an unchecked failure, an absent result and the coherence of a report")
    class Hardening {

        @Test
        @DisplayName("folds an unchecked failure into an ERROR result with a bounded single-line note")
        void foldsAnUncheckedFailureIntoAnErrorResult() throws Exception {
            var resolverId = word();
            var longMessage = word() + "\n" + "x".repeat(400) + (char) 0x85 + (char) 0;
            var failure = new IllegalStateException(longMessage);

            var result = DerivationMerge.invoke(uncheckedFailingCall(resolverId, failure), CONTEXT);

            var note = result.notes().getFirst();
            assertAll("The unchecked failure of a resolver",
                    () -> assertEquals(ResolverStatus.ERROR, result.status(), "The failure is an ERROR"),
                    () -> assertEquals(resolverId, result.resolverId(), "The result keeps the called id"),
                    () -> assertTrue(result.edges().isEmpty(), "A failing resolver contributes no edge"),
                    () -> assertTrue(note.startsWith("merge: deriveEdges() failed: "),
                            "The note carries the merge failure prefix"),
                    () -> assertTrue(note.contains("IllegalStateException"),
                            "The note names the failure type"),
                    () -> assertEquals(1L, note.lines().count(), "The note stays one single line"),
                    () -> assertTrue(note.length() <= "merge: deriveEdges() failed: ".length()
                            + MergeDiagnostics.MAX_FAILURE_TEXT,
                            "The failure stays inside the declared bound"),
                    () -> assertFalse(note.chars().anyMatch(character -> character < 0x20
                                    || character == 0x85 || character == 0x2028 || character == 0x2029),
                            "The note carries no control or line terminator"));
        }

        @Test
        @DisplayName("folds a null result into an ERROR result with a note")
        void foldsANullResultIntoAnErrorResult() throws Exception {
            var resolverId = word();

            var result = DerivationMerge.invoke(nullReturningCall(resolverId), CONTEXT);

            assertAll("The null result of a resolver",
                    () -> assertEquals(ResolverStatus.ERROR, result.status(), "The null result is an ERROR"),
                    () -> assertEquals(resolverId, result.resolverId(), "The result keeps the called id"),
                    () -> assertTrue(result.edges().isEmpty(), "A null result contributes no edge"),
                    () -> assertEquals(List.of("merge: deriveEdges() returned null"), result.notes(),
                            "The note states the absent result"));
        }

        @Test
        @DisplayName("refuses a result of another resolver id as ERROR and names both ids")
        void refusesAResultOfAnotherResolverId() throws Exception {
            var calledId = word();
            var returnedId = word();
            var returned = ResolverExecutionResult.ran(returnedId,
                    List.of(new RawEdge(word(), word(), null)));

            var result = DerivationMerge.invoke(call(calledId, returned), CONTEXT);

            assertAll("The result of another resolver id",
                    () -> assertEquals(ResolverStatus.ERROR, result.status(), "The mismatch is an ERROR"),
                    () -> assertEquals(calledId, result.resolverId(), "The result stays under the called id"),
                    () -> assertTrue(result.edges().isEmpty(), "The mismatched edges are not merged"),
                    () -> assertTrue(result.notes().getFirst().contains(calledId)
                            && result.notes().getFirst().contains(returnedId),
                            "The note names both resolver ids"));
        }

        @ParameterizedTest(name = "{0} with {1} is refused")
        @MethodSource("incoherentPairs")
        @DisplayName("refuses status and non-run reason pairs that do not cohere")
        void refusesIncoherentPairs(ResolverStatus status, NonRunReason reason) {
            var resolverId = word();

            assertThrows(IllegalArgumentException.class,
                    () -> new ResolverExecutionResult(resolverId, status, reason, null, List.of(), List.of()),
                    "An incoherent status and reason pair is refused");
        }

        private static Stream<Arguments> incoherentPairs() {
            return Stream.of(ResolverStatus.values())
                    .flatMap(status -> Stream.of(NonRunReason.values())
                            .filter(reason -> !coherent(status, reason))
                            .map(reason -> Arguments.of(status, reason)));
        }

        private static boolean coherent(ResolverStatus status, NonRunReason reason) {
            return switch (status) {
                case RAN, ERROR -> reason == NonRunReason.NONE;
                case NOT_DISPATCHED -> reason == NonRunReason.DISABLED;
                case NOT_RUN -> reason != NonRunReason.NONE && reason != NonRunReason.DISABLED;
            };
        }

        @Test
        @DisplayName("removes every Unicode line terminator and every control character")
        void removesEveryLineTerminatorAndControl() {
            var text = "a" + (char) 0x85 + "b" + (char) 0x2028 + "c" + (char) 0x2029 + "d"
                    + (char) 0 + "e" + (char) 7 + "f";

            var sanitized = MergeDiagnostics.sanitize(new ResolverException(text));

            assertAll("The sanitizer of producer text",
                    () -> assertEquals("ResolverException: a b c d e f", sanitized,
                            "Every terminator and control becomes one space"),
                    () -> assertEquals(1L, sanitized.lines().count(), "The sanitized text is one line"));
        }

        @Test
        @DisplayName("sanitizes and bounds the producer text a drop note echoes")
        void sanitizesAndBoundsDropNotes() {
            var known = word();
            var longText = word() + "\n" + (char) 0x2028 + (char) 0x85 + (char) 0 + "x".repeat(400);
            var unknown = word() + "\n" + (char) 0x2028 + "y".repeat(400);
            var malformed = new RawEdge(null, longText, longText);
            var unresolved = new RawEdge(known, unknown, null);

            var result = merge.merge(Set.of(known),
                    List.of(ResolverExecutionResult.ran(word(), List.of(malformed, unresolved))));
            var notes = result.resolverReports().getFirst().notes();
            var malformedNotes = notes.stream().filter(note -> note.contains("malformed")).toList();
            var unknownModuleNotes = notes.stream().filter(note -> note.contains("unknown module")).toList();

            assertAll("The echoed producer text of a drop note",
                    () -> assertEquals(2, notes.size(), "Each dropped candidate yields one note"),
                    () -> assertTrue(notes.stream().allMatch(note -> note.lines().count() == 1),
                            "Every drop note is single-line"),
                    () -> assertTrue(notes.stream().allMatch(note -> note.chars().noneMatch(
                                    character -> character < 0x20 || character == 0x85 || character == 0x2028
                                            || character == 0x2029)),
                            "Every drop note carries no control character"),
                    () -> assertFalse(malformedNotes.isEmpty(), "A malformed-candidate note is present"),
                    () -> assertTrue(malformedNotes.stream().allMatch(note -> note.length() <= 300),
                            "The malformed-candidate note stays bounded"),
                    () -> assertFalse(unknownModuleNotes.isEmpty(), "An unknown-module note is present"),
                    () -> assertTrue(unknownModuleNotes.stream().allMatch(note -> note.length() <= 500),
                            "The unknown-module note stays bounded"));
        }
    }

    @Nested
    @DisplayName("on the invocation of a resolver")
    class Invocation {

        @Test
        @DisplayName("folds a thrown resolver exception into an ERROR result with a sanitised note")
        void foldsAThrownExceptionIntoAnErrorResult() throws Exception {
            var resolverId = word();
            var failure = new ResolverException("cannot read\nthe build file\there");

            var result = DerivationMerge.invoke(failingCall(resolverId, failure), CONTEXT);

            assertAll("The result of a failing resolver",
                    () -> assertEquals(ResolverStatus.ERROR, result.status(), "The failure is reported as ERROR"),
                    () -> assertTrue(result.edges().isEmpty(), "A failing resolver contributes no edge"),
                    () -> assertEquals("merge: deriveEdges() failed: ResolverException: cannot read the build file here",
                            result.notes().getFirst(), "The note carries the single-line class and message"));
        }

        @Test
        @DisplayName("bounds the sanitised failure and never carries a stack trace")
        void boundsTheSanitisedFailure() throws Exception {
            var longMessage = "x".repeat(400);

            var result = DerivationMerge.invoke(failingCall(word(), new ResolverException(longMessage)), CONTEXT);

            var note = result.notes().getFirst();
            var untruncated = "merge: deriveEdges() failed: ResolverException: " + longMessage;
            assertAll("The bound of a long failure",
                    () -> assertTrue(note.endsWith("..."), "A truncated failure ends with an ellipsis"),
                    () -> assertTrue(note.length() <= "merge: deriveEdges() failed: ".length() + 200,
                            "The failure stays within the declared 200 character bound"),
                    () -> assertTrue(note.length() < untruncated.length(),
                            "The truncated failure is shorter than the untruncated one"),
                    () -> assertEquals(1L, note.lines().count(), "The failure is one line, never a stack trace"));
        }

        @Test
        @DisplayName("keeps a failure text of exactly 200 characters whole and cuts one of 201 to exactly 200")
        void cutsAtTheBoundAndNotBefore() {
            // the bound of 200 characters and the ellipsis of three dots are the contract
            var prefix = "ResolverException: ";
            var atTheBound = Generators.letterStrings(200 - prefix.length(), 200 - prefix.length()).next();
            var oneMore = atTheBound + Generators.letterStrings(1, 1).next();

            var whole = DerivationMerge.sanitize(new ResolverException(atTheBound));
            var cut = DerivationMerge.sanitize(new ResolverException(oneMore));

            assertAll("The bound of a failure text",
                    () -> assertEquals(prefix + atTheBound, whole, "A text of 200 characters stays whole"),
                    () -> assertEquals(200, cut.length(), "A text of 201 characters is cut to exactly 200"),
                    () -> assertEquals((prefix + oneMore).substring(0, 197) + "...", cut,
                            "The ellipsis is part of the 200 characters"));
        }

        @Test
        @DisplayName("collapses a carriage return, and names an exception without a message by its class alone")
        void carriageReturnAndMissingMessage() throws Exception {
            var first = word();
            var second = word();

            var withReturn = DerivationMerge.sanitize(new ResolverException(first + "\r\n" + second + "\r"));
            var withoutMessage = DerivationMerge.invoke(uncheckedFailingCall(word(), new IllegalStateException()),
                    CONTEXT);

            assertAll("The single-line failure text",
                    () -> assertEquals("ResolverException: " + first + " " + second, withReturn,
                            "A carriage return collapses to one space"),
                    () -> assertEquals("merge: deriveEdges() failed: IllegalStateException",
                            withoutMessage.notes().getFirst(), "A failure without a message names its class"));
        }

        @Test
        @DisplayName("counts a throwing resolver as dispatched while its sibling contributes")
        void countsAThrowingResolverAsDispatched() throws Exception {
            var failing = word();
            var running = word();
            var from = word();
            var to = word();

            var result = merge.merge(Set.of(from, to), List.of(
                    DerivationMerge.invoke(failingCall(failing, new ResolverException(word())), CONTEXT),
                    DerivationMerge.invoke(call(running,
                            ResolverExecutionResult.ran(running, List.of(new RawEdge(from, to, null)))), CONTEXT)));

            assertAll("The isolation of a failing resolver",
                    () -> assertEquals(2, result.dispatchedResolverCount(), "Both resolvers count as dispatched"),
                    () -> assertEquals(ResolverStatus.ERROR, report(result, failing).status(),
                            "The failing resolver is reported as ERROR"),
                    () -> assertEquals(1, result.edges().size(), "The sibling resolver still contributes"));
        }
    }
}
