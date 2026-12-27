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
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.architecture.PathAttributionMerge.ActivePathClaim;
import de.planmarshall.core.architecture.PathAttributionMerge.AttributionTable;
import de.planmarshall.core.architecture.PathAttributionMerge.AttributorReport;
import de.planmarshall.core.architecture.PathAttributionMerge.AttributorStatus;
import de.planmarshall.core.architecture.PathAttributionMerge.PathClaimCollision;
import de.planmarshall.core.domain.AttributorException;
import de.planmarshall.core.domain.PathClaimSet;
import de.planmarshall.core.domain.PathOwnershipClaim;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The path attribution merge over the Axis-D claims (Domain Extensions § Path Attribution Merge &amp; Collision Rejection,
 * rules 1 to 6): the single spelling normalizer, the drop-and-report validity filters, the isolation of a failing
 * attributor, the collision without a winner, one report per attributor, the zero-attributor table and the
 * segment-boundary longest-prefix lookup.
 * <p>
 * The module ids and the free prefixes are generated; {@code .marshall} is the specification's own example of the
 * segment boundary and is kept as the contract. An attributor that has to fail is an EasyMock double of
 * {@link AttributorCall}, never a hand-written fake and never an implementation of the sealed axis.
 */
@EnableGeneratorController
@DisplayName("Path attribution merge")
class PathAttributionMergeTest {

    private final PathAttributionMerge merge = new PathAttributionMerge();

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    /**
     * @return a generated word made unique by a counter, so no two ids of one test can collide
     */
    private static String word() {
        return CoreGenerators.lowerCaseWords(3, 12).next() + "-" + SEQUENCE.incrementAndGet();
    }

    private static PathClaimSet claimsOf(PathOwnershipClaim... claims) {
        return new PathClaimSet(List.of(claims), List.of());
    }

    private static PathOwnershipClaim claim(String prefix, String module) {
        return new PathOwnershipClaim(prefix, module);
    }

    private static AttributorCall call(String attributorId, PathClaimSet claimSet) throws AttributorException {
        AttributorCall call = createMock(AttributorCall.class);
        expect(call.attributorId()).andStubReturn(attributorId);
        expect(call.claimPaths()).andReturn(claimSet);
        replay(call);
        return call;
    }

    private static AttributorCall failing(String attributorId, AttributorException failure) throws AttributorException {
        AttributorCall call = createMock(AttributorCall.class);
        expect(call.attributorId()).andStubReturn(attributorId);
        expect(call.claimPaths()).andThrow(failure);
        replay(call);
        return call;
    }

    private static AttributorCall uncheckedFailing(String attributorId, RuntimeException failure)
            throws AttributorException {
        AttributorCall call = createMock(AttributorCall.class);
        expect(call.attributorId()).andStubReturn(attributorId);
        expect(call.claimPaths()).andThrow(failure);
        replay(call);
        return call;
    }

    private static AttributorCall returningNull(String attributorId) throws AttributorException {
        AttributorCall call = createMock(AttributorCall.class);
        expect(call.attributorId()).andStubReturn(attributorId);
        expect(call.claimPaths()).andReturn(null);
        replay(call);
        return call;
    }

    /**
     * @param attributorId the id the call reports
     * @return a strict call that answers its id and fails on any other invocation, so a test proves the call is not asked
     *         for its claims
     */
    private static AttributorCall idOnly(String attributorId) {
        AttributorCall call = createStrictMock(AttributorCall.class);
        expect(call.attributorId()).andStubReturn(attributorId);
        replay(call);
        return call;
    }

    private static String render(AttributionTable attribution) {
        var lines = new ArrayList<String>();
        attribution.claimsByDescendingLength()
                .forEach(claim -> lines.add("claim " + claim.normalizedPrefix() + " -> " + claim.targetModule()
                        + " by " + claim.producers()));
        attribution.collisions().forEach(collision -> lines.add("collision " + collision.normalizedPrefix()
                + " " + collision.producersByTargetModule()));
        attribution.attributorReports().forEach(report -> lines.add("report " + report.attributorId() + " "
                + report.status() + " " + report.claimCount() + " " + report.notes()));
        return String.join("\n", lines);
    }

    private static AttributorReport report(AttributionTable attribution, String attributorId) {
        return attribution.attributorReports().stream()
                .filter(entry -> entry.attributorId().equals(attributorId))
                .findFirst()
                .orElseThrow();
    }

    @Nested
    @DisplayName("on the spelling normalizer")
    class Spelling {

        @ParameterizedTest(name = "{0} normalizes to {1}")
        @CsvSource(delimiter = '|', textBlock = """
                '  a/b  '   | '  a/b  '
                '././a'     | a
                'a\\b'      | a/b
                'a/b///'    | a/b
                '././'      | ''
                'a/./b'     | a/./b
                'a/../b'    | a/../b
                '/a'        | /a
                '/'         | /
                '///'       | /
                '\\'        | /
                'a//b'      | a//b
                """)
        @DisplayName("preserves whitespace, folds backslashes, strips leading ./ runs and trailing slashes only")
        void normalizesTheSpellingOnly(String raw, String expected) {
            assertEquals(expected, PathAttributionMerge.normalizeSpelling(raw),
                    "The normalizer is spelling-only");
        }

        @Test
        @DisplayName("strips a long ./ run in linear time")
        void normalizesALongDotSlashRunLinearly() {
            var raw = "./".repeat(200_000) + "a/b";

            var normalized = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> PathAttributionMerge.normalizeSpelling(raw),
                    "The normalizer must be linear in the ./ run");

            assertEquals("a/b", normalized, "The long ./ run is stripped");
        }
    }

    @Nested
    @DisplayName("on a collision between two attributors")
    class Collisions {

        @Test
        @DisplayName("suppresses the claim, records the collision and names every contender")
        void suppressesACollidedClaim() throws Exception {
            var prefix = word() + "/" + word();
            var first = word();
            var second = word();
            var firstAttributor = word();
            var secondAttributor = word();

            var table = merge.buildTable(Set.of(first, second), List.of(
                    call(firstAttributor, claimsOf(claim(prefix, first))),
                    call(secondAttributor, claimsOf(claim(prefix, second)))));

            assertAll("The collision of one prefix",
                    () -> assertTrue(table.claimsByDescendingLength().isEmpty(), "A collision yields no claim"),
                    () -> assertEquals(1, table.collisions().size(), "The collision is recorded"),
                    () -> assertEquals(prefix, table.collisions().getFirst().normalizedPrefix(),
                            "The collision names the contested prefix"),
                    () -> assertEquals(Set.of(first, second),
                            table.collisions().getFirst().producersByTargetModule().keySet(),
                            "The collision names both contending modules"),
                    () -> assertTrue(report(table, firstAttributor).notes().stream()
                                    .anyMatch(note -> note.startsWith("merge: ") && note.contains(second)),
                            "The first contender is told about the collision"),
                    () -> assertEquals(0, report(table, firstAttributor).claimCount(),
                            "A collided claim is not counted"));
        }

        @Test
        @DisplayName("tells every contender of a collision, with the prefix and all contending modules")
        void tellsEveryContender() throws Exception {
            var prefix = word() + "/" + word();
            var modules = Stream.of(word(), word(), word()).sorted().toList();
            var attributors = List.of(word(), word(), word());
            // the wording of the note is the contract of the merge
            var note = "merge: suppressed claim on prefix '" + prefix + "' - contested by more than one module ("
                    + String.join(", ", modules) + ")";

            var table = merge.buildTable(Set.copyOf(modules), List.of(
                    call(attributors.get(0), claimsOf(claim(prefix, modules.get(2)))),
                    call(attributors.get(1), claimsOf(claim(prefix, modules.get(0)))),
                    call(attributors.get(2), claimsOf(claim(prefix, modules.get(1))))));

            assertAll("The notes of a collision of three",
                    () -> assertEquals(List.of(note), report(table, attributors.get(0)).notes(),
                            "The first contender is told the collision"),
                    () -> assertEquals(List.of(note), report(table, attributors.get(1)).notes(),
                            "The second contender is told the collision"),
                    () -> assertEquals(List.of(note), report(table, attributors.get(2)).notes(),
                            "The third contender is told the collision"));
        }

        @Test
        @DisplayName("merges identical claims with the sorted union of their producers")
        void mergesIdenticalClaims() throws Exception {
            var prefix = word();
            var module = word();
            var ids = new ArrayList<>(List.of(word(), word()));
            ids.sort(String::compareTo);

            var table = merge.buildTable(Set.of(module), List.of(
                    call(ids.get(1), claimsOf(claim(prefix, module))),
                    call(ids.get(0), claimsOf(claim(prefix, module)))));

            assertAll("The merge of two identical claims",
                    () -> assertEquals(1, table.claimsByDescendingLength().size(), "The claims merge into one"),
                    () -> assertEquals(ids, table.claimsByDescendingLength().getFirst().producers(),
                            "The claim carries the sorted union of its producers"),
                    () -> assertEquals(2, table.attributorReports().stream()
                                    .mapToInt(AttributorReport::claimCount).sum(),
                            "Each producer counts the surviving claim"));
        }

        @Test
        @DisplayName("does not treat differently scoped prefixes as a collision")
        void keepsDifferentlyScopedPrefixesApart() throws Exception {
            var module = word();
            var localModule = word();

            var table = merge.buildTable(Set.of(module, localModule), List.of(
                    call(word(), claimsOf(claim(".marshall", module))),
                    call(word(), claimsOf(claim(".marshall/local", localModule)))));

            assertEquals(2, table.claimsByDescendingLength().size(),
                    "The differently scoped prefixes are two claims");
        }
    }

    @Nested
    @DisplayName("on an inadmissible claim")
    class Validity {

        @ParameterizedTest(name = "drops the prefix [{0}]")
        @CsvSource(delimiter = '|', textBlock = """
                ''              | blank
                '.'             | root
                '..'            | parent
                '/'             | absolute
                'C:/drive'      | drive letter
                '../outside'    | leading parent
                'doc/../../x'   | inner parent
                './ /'          | blank after normalization
                """)
        @DisplayName("drops a prefix that bounds no subtree inside the repository")
        void dropsAPrefixOutsideTheRepository(String prefix, String reason) throws Exception {
            var module = word();
            var attributorId = word();

            var table = merge.buildTable(Set.of(module),
                    List.of(call(attributorId, claimsOf(claim(prefix, module)))));

            assertAll("The drop of a repository-escaping prefix (" + reason + ")",
                    () -> assertTrue(table.claimsByDescendingLength().isEmpty(), "The claim is dropped"),
                    () -> assertTrue(report(table, attributorId).notes().stream()
                                    .anyMatch(note -> note.startsWith("merge: ") && note.contains("does not bound")),
                            "The producing report carries the drop note"));
        }

        @Test
        @DisplayName("normalizes a dot-relative prefix instead of dropping it")
        void admitsADotRelativePrefix() throws Exception {
            var folder = word();
            var module = word();

            var table = merge.buildTable(Set.of(module),
                    List.of(call(word(), claimsOf(claim("./" + folder, module)))));

            assertEquals(folder, table.claimsByDescendingLength().getFirst().normalizedPrefix(),
                    "A dot-relative prefix is normalized, not dropped");
        }

        @Test
        @DisplayName("drops a drive-letter prefix that carries a line terminator")
        void dropsADriveLetterPrefixWithALineTerminator() throws Exception {
            var module = word();
            var attributorId = word();
            var prefix = "C:/dir\n" + word();

            var table = merge.buildTable(Set.of(module),
                    List.of(call(attributorId, claimsOf(claim(prefix, module)))));

            assertAll("A drive-letter prefix with a line terminator",
                    () -> assertTrue(table.claimsByDescendingLength().isEmpty(), "The claim is dropped"),
                    () -> assertTrue(report(table, attributorId).notes().stream()
                                    .anyMatch(note -> note.startsWith("merge: ")),
                            "The producing report carries the drop note"));
        }

        @Test
        @DisplayName("drops a claim naming an unknown module and a malformed claim")
        void dropsAnUnknownModuleAndAMalformedClaim() throws Exception {
            var attributorId = word();
            var module = word();

            var table = merge.buildTable(Set.of(module), List.of(call(attributorId, claimsOf(
                    claim(word(), word() + "-absent"), new PathOwnershipClaim(null, module)))));

            var notes = report(table, attributorId).notes();
            assertAll("The drops of an unknown module and a malformed claim",
                    () -> assertTrue(table.claimsByDescendingLength().isEmpty(), "Neither claim survives"),
                    () -> assertEquals(2, notes.size(), "Each dropped claim yields one note"),
                    () -> assertTrue(notes.stream().anyMatch(note -> note.contains("unknown module")),
                            "The note names the unknown module"),
                    () -> assertTrue(notes.stream().anyMatch(note -> note.contains("malformed")),
                            "The note names the malformed claim"));
        }
    }

    @Nested
    @DisplayName("on the lookup")
    class Lookup {

        @Test
        @DisplayName("resolves only at a segment boundary")
        void resolvesOnlyAtASegmentBoundary() throws Exception {
            var module = word();

            var table = merge.buildTable(Set.of(module),
                    List.of(call(word(), claimsOf(claim(".marshall", module)))));

            assertAll("The segment boundary of a prefix",
                    () -> assertTrue(table.attributePath(".marshalls/" + word()).isEmpty(),
                            "A sibling directory never resolves through the prefix"),
                    () -> assertEquals(module, table.attributePath(".marshall/" + word()).orElseThrow().targetModule(),
                            "A path below the prefix resolves"),
                    () -> assertEquals(module, table.attributePath(".marshall").orElseThrow().targetModule(),
                            "The prefix itself resolves"));
        }

        @ParameterizedTest(name = "refuses {0}")
        @ValueSource(strings = {
                ".marshall/../outside/X.java",
                "../x",
                "/x",
                "C:/x",
                "C:\\x",
                "/",
                "///",
                "\\"
        })
        @DisplayName("refuses a repository-escaping path (.marshall fixture contract)")
        void refusesARepositoryEscapingPath(String path) throws Exception {
            var module = word();
            var table = merge.buildTable(Set.of(module),
                    List.of(call(word(), claimsOf(claim(".marshall", module)))));

            assertTrue(table.attributePath(path).isEmpty(),
                    "A path that leaves the repository is refused");
        }

        @Test
        @DisplayName("keeps the matched control below the claim that resolves")
        void resolvesTheMatchedControl() throws Exception {
            var module = word();
            var table = merge.buildTable(Set.of(module),
                    List.of(call(word(), claimsOf(claim(".marshall", module)))));

            assertEquals(module, table.attributePath(".marshall/X.java").orElseThrow().targetModule(),
                    "The matched control still resolves the path");
        }

        @Test
        @DisplayName("picks the longest matching prefix and normalizes the looked-up path")
        void picksTheLongestPrefix() throws Exception {
            var outer = word();
            var inner = word();
            var folder = word();
            var file = word() + ".adoc";

            var table = merge.buildTable(Set.of(outer, inner), List.of(
                    call(word(), claimsOf(claim(folder, outer))),
                    call(word(), claimsOf(claim(folder + "/" + word(), inner)))));

            var deepest = table.claimsByDescendingLength().getFirst();
            assertAll("The longest-prefix lookup",
                    () -> assertEquals(inner, table.attributePath("./" + deepest.normalizedPrefix() + "\\" + file + "/")
                            .orElseThrow().targetModule(), "The longest prefix wins and the path is normalized"),
                    () -> assertEquals(outer, table.attributePath(folder + "/" + file).orElseThrow().targetModule(),
                            "The shorter prefix still resolves its own files"),
                    () -> assertTrue(table.attributePath(word()).isEmpty(), "A path no claim bounds resolves nothing"));
        }
    }

    @Nested
    @DisplayName("on the attributors of a merge")
    class Attributors {

        @Test
        @DisplayName("reports a failing attributor while its sibling contributes")
        void isolatesAFailingAttributor() throws Exception {
            var failingId = word();
            var runningId = word();
            var module = word();
            var prefix = word();

            var table = merge.buildTable(Set.of(module), List.of(
                    failing(failingId, new AttributorException("cannot read\nthe descriptor")),
                    call(runningId, claimsOf(claim(prefix, module)))));

            var failingReport = report(table, failingId);
            assertAll("The isolation of a failing attributor",
                    () -> assertEquals(AttributorStatus.ERROR, failingReport.status(), "The failure is an ERROR"),
                    () -> assertEquals(0, failingReport.claimCount(), "A failing attributor claims nothing"),
                    () -> assertEquals("merge: claimPaths() failed: AttributorException: cannot read the descriptor",
                            failingReport.notes().getFirst(), "The note carries the sanitised failure"),
                    () -> assertEquals(1, table.claimsByDescendingLength().size(),
                            "The sibling attributor still contributes"));
        }

        @Test
        @DisplayName("isolates an attributor that throws an unchecked exception")
        void isolatesAnUncheckedFailure() throws Exception {
            var failingId = word();
            var runningId = word();
            var module = word();
            var prefix = word();
            var failure = new IllegalStateException(word() + "\n" + (char) 0x2028 + word());

            var table = merge.buildTable(Set.of(module), List.of(
                    uncheckedFailing(failingId, failure),
                    call(runningId, claimsOf(claim(prefix, module)))));
            var failingReport = report(table, failingId);

            assertAll("The isolation of an unchecked failing attributor",
                    () -> assertEquals(AttributorStatus.ERROR, failingReport.status(), "The failure is an ERROR"),
                    () -> assertEquals(0, failingReport.claimCount(), "A failing attributor claims nothing"),
                    () -> assertEquals(1L, failingReport.notes().getFirst().lines().count(),
                            "The failure note stays one line"),
                    () -> assertTrue(failingReport.notes().getFirst().contains("IllegalStateException"),
                            "The note names the failure type"),
                    () -> assertTrue(failingReport.notes().getFirst().chars()
                                    .noneMatch(character -> character < 0x20 || character == 0x2028),
                            "The failure note carries no control character"),
                    () -> assertEquals(1, table.claimsByDescendingLength().size(),
                            "The sibling attributor still contributes"));
        }

        @Test
        @DisplayName("isolates an attributor that returns a null claim set")
        void isolatesANullClaimSet() throws Exception {
            var failingId = word();
            var runningId = word();
            var module = word();
            var prefix = word();

            var table = merge.buildTable(Set.of(module), List.of(
                    returningNull(failingId),
                    call(runningId, claimsOf(claim(prefix, module)))));
            var failingReport = report(table, failingId);

            assertAll("The isolation of a null claim set",
                    () -> assertEquals(AttributorStatus.ERROR, failingReport.status(), "The null set is an ERROR"),
                    () -> assertEquals(0, failingReport.claimCount(), "A null claim set claims nothing"),
                    () -> assertEquals(List.of("merge: claimPaths() returned null"), failingReport.notes(),
                            "The note states the absent claim set"),
                    () -> assertEquals(1, table.claimsByDescendingLength().size(),
                            "The sibling attributor still contributes"));
        }

        @Test
        @DisplayName("sanitizes and bounds the producer text a drop note echoes")
        void sanitizesAndBoundsDropNotes() throws Exception {
            var attributorId = word();
            var module = word();
            var longModule = word() + "\n" + (char) 0x85 + "z".repeat(400);
            var longPrefix = word() + "/" + "y".repeat(400);
            var malformed = new PathOwnershipClaim(null, word() + (char) 0x2028 + "x".repeat(400));
            var unknown = new PathOwnershipClaim(longPrefix, longModule);

            var table = merge.buildTable(Set.of(module),
                    List.of(call(attributorId, claimsOf(malformed, unknown))));
            var notes = report(table, attributorId).notes();
            var malformedNotes = notes.stream().filter(note -> note.contains("malformed")).toList();
            var unknownModuleNotes = notes.stream().filter(note -> note.contains("unknown module")).toList();

            assertAll("The echoed producer text of a drop note",
                    () -> assertEquals(2, notes.size(), "Each dropped claim yields one note"),
                    () -> assertTrue(notes.stream().allMatch(note -> note.lines().count() == 1),
                            "Every drop note is single-line"),
                    () -> assertTrue(notes.stream().allMatch(note -> note.chars().noneMatch(
                                    character -> character < 0x20 || character == 0x85 || character == 0x2028
                                            || character == 0x2029)),
                            "Every drop note carries no control character"),
                    () -> assertFalse(malformedNotes.isEmpty(), "A malformed-claim note is present"),
                    () -> assertTrue(malformedNotes.stream().allMatch(note -> note.length() <= 300),
                            "The malformed-claim note stays bounded"),
                    () -> assertFalse(unknownModuleNotes.isEmpty(), "An unknown-module note is present"),
                    () -> assertTrue(unknownModuleNotes.stream().allMatch(note -> note.length() <= 500),
                            "The unknown-module note stays bounded"));
        }

        @Test
        @DisplayName("sanitizes the failure note of an AttributorException")
        void sanitizesTheFailureNote() throws Exception {
            var attributorId = word();
            var failure = new AttributorException(word() + (char) 0x85 + word() + (char) 0x2028 + word());

            var table = merge.buildTable(Set.of(word()), List.of(failing(attributorId, failure)));
            var note = report(table, attributorId).notes().getFirst();

            assertAll("The failure note of an attributor",
                    () -> assertEquals(1L, note.lines().count(), "The failure note stays one line"),
                    () -> assertTrue(note.chars().noneMatch(character -> character == 0x85
                                    || character == 0x2028 || character == 0x2029),
                            "The failure note carries no line terminator"));
        }

        @Test
        @DisplayName("reports the attributors in id order whatever order the caller passes")
        void registersInIdOrder() throws Exception {
            var ids = new ArrayList<>(List.of(word(), word(), word()));
            ids.sort(String::compareTo);
            var calls = new ArrayList<AttributorCall>();
            for (var id : ids.reversed()) {
                calls.add(call(id, new PathClaimSet(List.of(), List.of())));
            }

            var table = merge.buildTable(Set.of(), calls);

            assertEquals(ids, table.attributorReports().stream().map(AttributorReport::attributorId).toList(),
                    "The reports are ordered by attributor id");
        }

        @Test
        @DisplayName("keeps the first of two attributors that share an id")
        void keepsTheFirstDuplicate() throws Exception {
            var attributorId = word();
            var module = word();
            var prefix = word();

            var table = merge.buildTable(Set.of(module), List.of(
                    call(attributorId, claimsOf(claim(prefix, module))),
                    idOnly(attributorId)));

            assertAll("The registration of a duplicate attributor id",
                    () -> assertEquals(1, table.attributorReports().size(), "The duplicate gets no report of its own"),
                    () -> assertEquals(1, table.claimsByDescendingLength().size(),
                            "The first registration's claim survives"),
                    () -> assertTrue(report(table, attributorId).notes().stream()
                                    .anyMatch(note -> note.contains("dropped duplicate registration")),
                            "The surviving report names the dropped duplicate"));
        }

        @Test
        @DisplayName("answers zero attributors as an empty table, never an exception")
        void answersZeroAttributors() {
            var table = merge.buildTable(Set.of(word()), List.of());

            assertAll("The table of a merge without attributors",
                    () -> assertTrue(table.claimsByDescendingLength().isEmpty(),
                            "A merge without attributors holds no claim"),
                    () -> assertTrue(table.collisions().isEmpty(),
                            "A merge without attributors records no collision"),
                    () -> assertTrue(table.attributorReports().isEmpty(),
                            "A merge without attributors reports none"),
                    () -> assertTrue(table.attributePath(word()).isEmpty(),
                            "No path resolves without an attributor"));
        }
    }

    @Nested
    @DisplayName("on the order of the result")
    class Order {

        @Test
        @DisplayName("serialises two runs over one input byte-identically")
        void serialisesTwoRunsIdentically() throws Exception {
            var first = word();
            var second = word();
            var folder = word();
            var nested = folder + "/" + word();
            var attributor = word();
            var other = word();
            var claims = claimsOf(claim(folder, first), claim(nested, second));
            var single = claimsOf(claim(folder, first));

            var forward = merge.buildTable(Set.of(first, second), List.of(
                    call(attributor, claims),
                    call(other, single)));
            var backward = merge.buildTable(Set.of(second, first), List.of(
                    call(other, single),
                    call(attributor, claims)));

            assertEquals(render(forward), render(backward), "Two runs over one input serialise identically");
        }
    }

    @Nested
    @DisplayName("on the table of surviving claims")
    class SurvivingClaims {

        @Test
        @DisplayName("orders the surviving claims by descending prefix length")
        void ordersClaimsByDescendingLength() throws Exception {
            var module = word();
            var shortPrefix = word();
            var longPrefix = shortPrefix + "/" + word() + "/" + word();

            var table = merge.buildTable(Set.of(module),
                    List.of(call(word(), claimsOf(claim(shortPrefix, module), claim(longPrefix, module)))));

            assertEquals(List.of(longPrefix, shortPrefix),
                    table.claimsByDescendingLength().stream().map(ActivePathClaim::normalizedPrefix).toList(),
                    "The longest prefix is looked up first");
        }

        @Test
        @DisplayName("orders the claims of a directly built table by descending prefix length")
        void ordersADirectlyBuiltTable() {
            var module = word();
            var shortPrefix = word();
            var longPrefix = shortPrefix + "/" + word() + "/" + word();
            var producers = List.of(word());

            var table = new AttributionTable(List.of(new ActivePathClaim(shortPrefix, module, producers),
                    new ActivePathClaim(longPrefix, module, producers)), List.of(), List.of());

            assertEquals(longPrefix, table.claimsByDescendingLength().getFirst().normalizedPrefix(),
                    "A directly built table holds its claims longest first");
        }

        @Test
        @DisplayName("orders the collisions and reports of a directly built table")
        void ordersTheCollisionsAndReportsOfADirectlyBuiltTable() {
            var module = word();
            var prefixes = new ArrayList<>(List.of(word(), word()));
            prefixes.sort(Comparator.naturalOrder());
            var ids = new ArrayList<>(List.of(word(), word()));
            ids.sort(Comparator.naturalOrder());
            var collision = new PathClaimCollision(prefixes.getLast(), Map.of(module, List.of(ids.getFirst())));
            var earlier = new PathClaimCollision(prefixes.getFirst(), Map.of(module, List.of(ids.getLast())));
            var report = new AttributorReport(ids.getLast(), AttributorStatus.OK, 0, List.of());
            var earlierReport = new AttributorReport(ids.getFirst(), AttributorStatus.OK, 0, List.of());

            var table = new AttributionTable(List.of(), List.of(collision, earlier),
                    List.of(report, earlierReport));

            assertAll("The order of a directly built table",
                    () -> assertEquals(List.of(earlier, collision), table.collisions(),
                            "The collisions are ordered by prefix"),
                    () -> assertEquals(List.of(earlierReport, report), table.attributorReports(),
                            "The reports are ordered by attributor id"));
        }

        @Test
        @DisplayName("sorts the producers of a directly built claim and collision")
        void sortsTheProducersOfADirectClaim() {
            var module = word();
            var ids = new ArrayList<>(List.of(word(), word()));
            ids.sort(Comparator.naturalOrder());
            var unsorted = List.of(ids.get(1), ids.get(0));

            var claim = new ActivePathClaim(word(), module, List.of(ids.get(1), ids.get(0), ids.get(1)));
            var collision = new PathClaimCollision(word(), Map.of(module, unsorted));

            assertAll("The producer order of a directly built claim",
                    () -> assertEquals(ids, claim.producers(), "A directly built claim sorts its producers"),
                    () -> assertEquals(ids, collision.producersByTargetModule().get(module),
                            "A directly built collision sorts its producers"));
        }
    }
}
